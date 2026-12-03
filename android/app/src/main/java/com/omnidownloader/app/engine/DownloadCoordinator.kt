package com.omnidownloader.app.engine

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.util.Log
import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.DownloadProgressListener
import com.omnidownloader.app.EngineError
import com.omnidownloader.app.IsoBmff
import com.omnidownloader.app.MediaStoreSaver
import com.omnidownloader.app.Mp4Merger
import com.omnidownloader.app.TitleSanitizer
import com.omnidownloader.app.data.DowniDatabase
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.data.LocalMetrics
import com.omnidownloader.app.data.SettingsRepository
import com.omnidownloader.app.service.DowniDownloadService
import com.omnidownloader.app.service.QueueRecoveryWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

data class CreatorEditOptions(
    val userTrimStartMs: Long? = null,
    val userTrimEndMs: Long? = null,
    val sponsorBlockEnabled: Boolean = false,
    val sponsorBlockCategories: List<String> = SponsorBlockClient.DEFAULT_CATEGORIES
)

enum class EnqueueStatus {
    QUEUED,
    DUPLICATE_ACTIVE,
    INSUFFICIENT_STORAGE
}

data class EnqueueOutcome(
    val jobId: String?,
    val status: EnqueueStatus
)

object DownloadCoordinator {
    const val MAX_ACTIVE = 3
    const val MIN_FREE_STORAGE_BYTES = 100L * 1024L * 1024L
    private const val TAG = "DOWNI"

    /** A1/2A: injectable engine boundary; production uses NativeFastPathEngine wrapping PythonEngine. */
    @Volatile
    private var engine: Engine = NativeFastPathEngine(fallback = PythonEngine)
    val currentEngine: Engine get() = engine

    @Volatile
    internal var freeSpaceProvider: (Context) -> Long = { ctx ->
        val cacheAvail = runCatching { StatFs(ctx.cacheDir.absolutePath).availableBytes }.getOrNull()
        val extAvail = runCatching {
            val dir = Environment.getExternalStorageDirectory() ?: ctx.filesDir
            StatFs(dir.absolutePath).availableBytes
        }.getOrNull()
        listOfNotNull(cacheAvail, extAvail).minOrNull() ?: Long.MAX_VALUE
    }

    @Volatile
    internal var gallerySaver: (Context, File, String, String) -> MediaStoreSaver.SaveOutcome =
        { ctx, file, title, ext -> MediaStoreSaver.saveToGallery(ctx, file, title, ext) }

    @Volatile
    internal var scheduleWorkers: Boolean = true

    @Volatile
    internal var pipelineHooks: CreatorPipeline.StageHooks = CreatorPipeline.defaultHooks

    @Volatile
    internal var sponsorBlockClient: SponsorBlockClient = SponsorBlockClient()

    private val jobEditOptions = ConcurrentHashMap<String, CreatorEditOptions>()

    internal fun installEngineForTests(testEngine: Engine) {
        engine = testEngine
    }

    internal fun resetForTests() {
        runningJobs.values.forEach { it.cancel() }
        runningJobs.clear()
        activeUrls.clear()
        cancelFlags.clear()
        platformCooldownUntil.clear()
        lastInstagramRequestMs.set(0L)
        initJob?.cancel()
        initJob = null
        initialized.set(false)
        _activeCount.value = 0
        scheduleWorkers = true
        freeSpaceProvider = { ctx ->
            val cacheAvail = runCatching { StatFs(ctx.cacheDir.absolutePath).availableBytes }.getOrNull()
            val extAvail = runCatching {
                val dir = Environment.getExternalStorageDirectory() ?: ctx.filesDir
                StatFs(dir.absolutePath).availableBytes
            }.getOrNull()
            listOfNotNull(cacheAvail, extAvail).minOrNull() ?: Long.MAX_VALUE
        }
        gallerySaver = { ctx, file, title, ext -> MediaStoreSaver.saveToGallery(ctx, file, title, ext) }
        pipelineHooks = CreatorPipeline.defaultHooks
        sponsorBlockClient = SponsorBlockClient()
        jobEditOptions.clear()
    }

    fun requiredStorageBytes(estimatedBytes: Long = 0L): Long =
        if (estimatedBytes > 0L) {
            maxOf(MIN_FREE_STORAGE_BYTES, estimatedBytes * 2L + 50L * 1024L * 1024L)
        } else {
            MIN_FREE_STORAGE_BYTES
        }

    fun hasSufficientStorage(availableBytes: Long, estimatedBytes: Long = 0L): Boolean =
        availableBytes >= requiredStorageBytes(estimatedBytes)

    internal fun canonicalUrl(url: String): String {
        val trimmed = url.trim()
        val cleaned = DowniNativeUtils.extractAndCleanUrl(trimmed) ?: trimmed
        return cleaned.trimEnd('/')
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Q6: one writer at a time, so a slow write can never land after a newer
    // one and show progress going backwards in the UI.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val progressWriter = Dispatchers.IO.limitedParallelism(1)
    private val concurrencySemaphore = Semaphore(MAX_ACTIVE)
    private val enqueueMutex = Mutex()
    private val instagramMutex = Mutex()
    private val lastInstagramRequestMs = AtomicLong(0L)
    private val platformCooldownUntil = ConcurrentHashMap<String, Long>()
    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val activeUrls = ConcurrentHashMap<String, String>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val initialized = AtomicBoolean(false)
    @Volatile
    private var initJob: Job? = null

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    fun isUrlActive(url: String): Boolean = activeUrls.containsValue(canonicalUrl(url))

    fun activeJobIdForUrl(url: String): String? {
        val clean = canonicalUrl(url)
        return activeUrls.entries.firstOrNull { it.value == clean }?.key
    }

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val dao = DowniDatabase.get(appCtx).downloadJobDao()
        initJob = scope.launch {
            // Q5: restore rate-limit cooldowns before any queued job starts,
            // otherwise a process restart immediately re-requests a site that
            // just told us to back off (the v3.11.1 escalation).
            SettingsRepository(appCtx).cooldowns().forEach { (platform, until) ->
                platformCooldownUntil[platform] = until
            }
            dao.markInterruptedOnBoot()
            recoverQueuedJobs(appCtx)
        }
    }

    suspend fun recoverQueuedJobs(context: Context) {
        val appCtx = context.applicationContext
        val dao = DowniDatabase.get(appCtx).downloadJobDao()
        val queued = dao.getQueuedJobs()
        for (entity in queued) {
            if (!runningJobs.containsKey(entity.id)) {
                launchExistingEntity(appCtx, entity)
            }
        }
    }

    fun observeJobs(context: Context): Flow<List<DownloadJobEntity>> {
        init(context)
        return DowniDatabase.get(context).downloadJobDao().observeAll()
    }

    fun observeActiveJobs(context: Context): Flow<List<DownloadJobEntity>> {
        init(context)
        return DowniDatabase.get(context).downloadJobDao().observeActive()
    }

    suspend fun enqueueChecked(
        context: Context,
        url: String,
        formatId: String = "best",
        title: String = "",
        thumbnailUrl: String = "",
        platform: String = "other",
        subtitles: Boolean = false,
        subLang: String = "en",
        isDrop: Boolean = false,
        estimatedBytes: Long = 0L,
        editOptions: CreatorEditOptions = CreatorEditOptions()
    ): EnqueueOutcome = enqueueMutex.withLock {
        val appCtx = context.applicationContext
        val cleanUrl = canonicalUrl(url)
        activeJobIdForUrl(cleanUrl)?.let { existingId ->
            return@withLock EnqueueOutcome(existingId, EnqueueStatus.DUPLICATE_ACTIVE)
        }
        val dao = DowniDatabase.get(appCtx).downloadJobDao()
        dao.getActiveByUrl(cleanUrl)?.let { existing ->
            return@withLock EnqueueOutcome(existing.id, EnqueueStatus.DUPLICATE_ACTIVE)
        }

        val available = freeSpaceProvider(appCtx)
        if (!hasSufficientStorage(available, estimatedBytes)) {
            val failedId = DowniNativeUtils.nextJobId(if (isDrop) "drop_" else "job_")
            val needMb = (requiredStorageBytes(estimatedBytes) / (1024L * 1024L)).coerceAtLeast(1L)
            val availMb = (available / (1024L * 1024L)).coerceAtLeast(0L)
            dao.upsert(
                DownloadJobEntity(
                    id = failedId,
                    url = cleanUrl,
                    title = title.ifBlank { cleanUrl },
                    thumbnailUrl = thumbnailUrl,
                    platform = platform,
                    formatId = formatId.ifBlank { "best" },
                    subtitles = subtitles,
                    subLang = subLang,
                    isDrop = isDrop,
                    status = JobStatus.FAILED,
                    statusText = "Not enough free storage (${availMb} MB free, need ${needMb} MB)",
                    errorCause = "storage",
                    errorRaw = "Pre-flight storage guard: available=$available required=${requiredStorageBytes(estimatedBytes)}"
                )
            )
            return@withLock EnqueueOutcome(failedId, EnqueueStatus.INSUFFICIENT_STORAGE)
        }

        val jobId = enqueue(
            context = appCtx,
            url = cleanUrl,
            formatId = formatId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            platform = platform,
            subtitles = subtitles,
            subLang = subLang,
            isDrop = isDrop,
            estimatedBytes = estimatedBytes,
            editOptions = editOptions
        )
        EnqueueOutcome(jobId, EnqueueStatus.QUEUED)
    }

    fun enqueue(
        context: Context,
        url: String,
        formatId: String = "best",
        title: String = "",
        thumbnailUrl: String = "",
        platform: String = "other",
        subtitles: Boolean = false,
        subLang: String = "en",
        isDrop: Boolean = false,
        estimatedBytes: Long = 0L,
        editOptions: CreatorEditOptions = CreatorEditOptions()
    ): String {
        val appCtx = context.applicationContext
        init(appCtx)
        val cleanUrl = canonicalUrl(url)
        val prefix = if (isDrop) "drop_" else "job_"
        val jobId = DowniNativeUtils.nextJobId(prefix)
        val cancelFlag = AtomicBoolean(false)
        cancelFlags[jobId] = cancelFlag
        activeUrls[jobId] = cleanUrl
        jobEditOptions[jobId] = editOptions

        val coroutineJob = scope.launch {
            val dao = DowniDatabase.get(appCtx).downloadJobDao()
            val settings = SettingsRepository(appCtx).current()
            val effectiveFormat = if (isDrop && (formatId.isBlank() || formatId == "best")) {
                settings.qualityForPlatform(platform)
            } else {
                formatId.ifBlank { "best" }
            }
            val friendlyPlatform = platform.replaceFirstChar { it.uppercase() }.ifBlank { "Media" }
            val initialEntity = DownloadJobEntity(
                id = jobId,
                url = cleanUrl,
                title = title.ifBlank { if (isDrop) "Fetching $friendlyPlatform…" else cleanUrl },
                thumbnailUrl = thumbnailUrl,
                platform = platform,
                formatId = effectiveFormat,
                subtitles = subtitles,
                subLang = subLang,
                shieldTier = settings.shieldTierForPlatform(platform),
                makeUnique = settings.autoUnique,
                isDrop = isDrop,
                status = JobStatus.QUEUED,
                statusText = if (isDrop) "DowniDrop queued…" else "Queued"
            )
            dao.upsert(initialEntity)
            refreshActiveCount()
            if (scheduleWorkers) {
                runCatching { QueueRecoveryWorker.schedule(appCtx) }
                runCatching { DowniDownloadService.ensureRunning(appCtx, jobId, initialEntity.title) }
            }

            try {
                val available = freeSpaceProvider(appCtx)
                if (!hasSufficientStorage(available, estimatedBytes)) {
                    throw IllegalStateException("[cause:storage] Not enough free storage space to download safely.")
                }
                awaitPlatformCooldownAndPace(appCtx, initialEntity, cancelFlag)
                concurrencySemaphore.withPermit {
                    if (cancelFlag.get()) throw CancellationException("Cancelled")
                    if (platform.equals("instagram", ignoreCase = true)) {
                        instagramMutex.withLock {
                            val elapsed = System.currentTimeMillis() - lastInstagramRequestMs.get()
                            val minGap = Random.nextLong(1500L, 2500L)
                            if (elapsed < minGap) delay(minGap - elapsed)
                            lastInstagramRequestMs.set(System.currentTimeMillis())
                            runPipeline(appCtx, initialEntity, cancelFlag)
                        }
                    } else {
                        runPipeline(appCtx, initialEntity, cancelFlag)
                    }
                }
            } catch (_: CancellationException) {
                markCancelled(appCtx, jobId, isDrop, initialEntity.title)
            } catch (t: Throwable) {
                handleJobFailure(appCtx, dao, initialEntity, cancelFlag, t)
            } finally {
                runningJobs.remove(jobId)
                activeUrls.remove(jobId)
                cancelFlags.remove(jobId)
                jobEditOptions.remove(jobId)
                deleteTree(File(File(appCtx.cacheDir, "DowniEngine"), jobId))
                refreshActiveCount()
                if (runningJobs.isEmpty() && scheduleWorkers) runCatching { QueueRecoveryWorker.cancel(appCtx) }
            }
        }

        runningJobs[jobId] = coroutineJob
        return jobId
    }

    private fun launchExistingEntity(appCtx: Context, entity: DownloadJobEntity) {
        val cancelFlag = AtomicBoolean(false)
        cancelFlags[entity.id] = cancelFlag
        activeUrls[entity.id] = entity.url
        val coroutineJob = scope.launch {
            val dao = DowniDatabase.get(appCtx).downloadJobDao()
            refreshActiveCount()
            if (scheduleWorkers) {
                runCatching { DowniDownloadService.ensureRunning(appCtx, entity.id, entity.title) }
            }
            try {
                // Q5: a recovered queued job must honour a restored cooldown
                // just like a freshly enqueued one. Previously it skipped this
                // wait entirely after process death.
                awaitPlatformCooldownAndPace(appCtx, entity, cancelFlag)
                concurrencySemaphore.withPermit {
                    if (cancelFlag.get()) throw CancellationException("Cancelled")
                    runPipeline(appCtx, entity, cancelFlag)
                }
            } catch (_: CancellationException) {
                markCancelled(appCtx, entity.id, entity.isDrop, entity.title)
            } catch (t: Throwable) {
                handleJobFailure(appCtx, dao, entity, cancelFlag, t)
            } finally {
                runningJobs.remove(entity.id)
                activeUrls.remove(entity.id)
                cancelFlags.remove(entity.id)
                deleteTree(File(File(appCtx.cacheDir, "DowniEngine"), entity.id))
                refreshActiveCount()
                if (runningJobs.isEmpty() && scheduleWorkers) runCatching { QueueRecoveryWorker.cancel(appCtx) }
            }
        }
        runningJobs[entity.id] = coroutineJob
    }

    fun cancel(context: Context, jobId: String) {
        cancelFlags[jobId]?.set(true)
        runningJobs[jobId]?.cancel()
        scope.launch {
            val dao = DowniDatabase.get(context.applicationContext).downloadJobDao()
            val existing = dao.getById(jobId)
            if (existing != null && existing.status.isActive) {
                dao.upsert(
                    existing.copy(
                        status = JobStatus.CANCELLED,
                        statusText = "Cancelled",
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            refreshActiveCount()
        }
    }

    fun cancelAll(context: Context) {
        cancelFlags.values.forEach { it.set(true) }
        runningJobs.values.forEach { it.cancel() }
        QueueRecoveryWorker.cancel(context.applicationContext)
        scope.launch {
            val dao = DowniDatabase.get(context.applicationContext).downloadJobDao()
            dao.markAllCancelled()
            refreshActiveCount()
        }
    }

    fun deleteHistoryItem(context: Context, jobId: String) {
        scope.launch {
            DowniDatabase.get(context.applicationContext).downloadJobDao().deleteById(jobId)
        }
    }

    fun clearHistory(context: Context) {
        scope.launch {
            DowniDatabase.get(context.applicationContext).downloadJobDao().clearTerminal()
        }
    }

    fun clearFailedAndCancelled(context: Context) {
        scope.launch {
            DowniDatabase.get(context.applicationContext).downloadJobDao().clearFailedAndCancelled()
        }
    }

    private suspend fun runPipeline(
        context: Context,
        initial: DownloadJobEntity,
        cancelFlag: AtomicBoolean
    ) {
        val dao = DowniDatabase.get(context).downloadJobDao()
        var current = initial.copy(
            status = JobStatus.RUNNING,
            progress = 1,
            statusText = "Starting engine…",
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(current)
        PipelineProgressBus.emit(
            jobId = initial.id,
            title = initial.title.ifBlank { initial.url },
            phase = PipelinePhase.Resolving,
            overallPercent = 2,
            shieldEnabled = initial.makeUnique
        )

        val workDir = File(File(context.cacheDir, "DowniEngine"), initial.id)
        var lastPersistMs = 0L
        var smoothedSpeedBps = 0.0
        var highestOverallPct = 1
        // Q6: once the engine returns, no queued RUNNING write may land on top
        // of MERGING / SHIELDING / SAVING / COMPLETED.
        val acceptProgress = AtomicBoolean(true)

        val listener = object : DownloadProgressListener {
            override fun onProgress(
                percent: Double,
                downloadedBytes: Long,
                totalBytes: Long,
                speedBytesPerSec: Double,
                etaSeconds: Long
            ) {
                if (cancelFlag.get()) return
                val now = System.currentTimeMillis()
                if (now - lastPersistMs < 350L && percent < 95.0) return
                lastPersistMs = now

                if (speedBytesPerSec > 0.0) {
                    smoothedSpeedBps = if (smoothedSpeedBps <= 0.0) {
                        speedBytesPerSec
                    } else {
                        (0.25 * speedBytesPerSec) + (0.75 * smoothedSpeedBps)
                    }
                }
                val smoothedEtaSec = if (totalBytes > downloadedBytes && smoothedSpeedBps > 1024.0) {
                    ((totalBytes - downloadedBytes) / smoothedSpeedBps).toLong().coerceAtLeast(1L)
                } else {
                    etaSeconds.coerceAtLeast(0L)
                }
                val fetchCeiling = if (initial.makeUnique) 75.0 else 86.0
                val rawOverall = ((percent.coerceIn(0.0, 100.0) / 100.0) * fetchCeiling)
                    .toInt()
                    .coerceIn(1, fetchCeiling.toInt())
                if (rawOverall > highestOverallPct) {
                    highestOverallPct = rawOverall
                }
                val unifiedPct = highestOverallPct

                val snapshot = current.copy(
                    status = JobStatus.RUNNING,
                    progress = unifiedPct,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                    speedBps = smoothedSpeedBps,
                    etaSec = smoothedEtaSec,
                    statusText = "Fetching…",
                    updatedAt = now
                )
                current = snapshot
                PipelineProgressBus.emit(
                    jobId = initial.id,
                    title = current.title.ifBlank { initial.url },
                    phase = PipelinePhase.Fetching(
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = smoothedSpeedBps.toLong(),
                        etaSec = smoothedEtaSec.toInt()
                    ),
                    overallPercent = unifiedPct,
                    shieldEnabled = initial.makeUnique
                )
                // Immutable snapshot + single writer: ordered, monotonic writes.
                scope.launch(progressWriter) {
                    if (acceptProgress.get()) dao.upsert(snapshot)
                }
            }

            override fun isCancelled(): Boolean = cancelFlag.get()
        }

        val opts = JSONObject().apply {
            put("subtitles", initial.subtitles)
            if (initial.subLang.isNotBlank()) put("sub_lang", initial.subLang)
        }.toString()

        val result = engine.downloadBlocking(
            context = context,
            url = initial.url,
            workDir = workDir,
            formatId = initial.formatId,
            optsJson = opts,
            listener = listener
        )
        acceptProgress.set(false)
        if (cancelFlag.get()) throw CancellationException("Cancelled")

        val title = result.title.ifBlank { initial.title }
        val thumb = result.thumbnailUrl.ifBlank { initial.thumbnailUrl }
        current = current.copy(title = title, thumbnailUrl = thumb)

        val sourceFile: File
        val sourceExt: String
        val isAudio: Boolean
        val isImage: Boolean

        if (result.merge) {
            current = current.copy(
                status = JobStatus.MERGING,
                progress = 96,
                statusText = "Merging video + audio…",
                updatedAt = System.currentTimeMillis()
            )
            dao.upsert(current)
        PipelineProgressBus.emit(
            jobId = initial.id,
            title = initial.title.ifBlank { initial.url },
            phase = PipelinePhase.Resolving,
            overallPercent = 2,
            shieldEnabled = initial.makeUnique
        )

            val videoPart = File(result.videoPath)
            val audioPart = File(result.audioPath)
            val merged = File(videoPart.parentFile, "${TitleSanitizer.sanitize(title)}-merged.mp4")
            val mergedOk = Mp4Merger.merge(videoPart, audioPart, merged) { cancelFlag.get() }
            runCatching { videoPart.delete() }
            runCatching { audioPart.delete() }

            if (cancelFlag.get()) {
                runCatching { merged.delete() }
                throw CancellationException("Cancelled")
            }
            if (!mergedOk) {
                throw IllegalStateException("[cause:format] Could not merge video and audio on this device. Try 1080p Full HD or 720p HD.")
            }

            sourceFile = merged
            sourceExt = if (IsoBmff.isWebm(merged)) "webm" else "mp4"
            isAudio = false
            isImage = false
        } else {
            sourceFile = File(result.singlePath)
            sourceExt = result.ext
            isAudio = MediaStoreSaver.isAudioExtension(result.ext) ||
                initial.formatId.equals("audio", ignoreCase = true) ||
                initial.formatId.equals("audio_opus", ignoreCase = true)
            isImage = result.ext.lowercase() in setOf("jpg", "jpeg", "png", "webp")
        }

        if (cancelFlag.get()) throw CancellationException("Cancelled")

        val editOpts = jobEditOptions[initial.id] ?: CreatorEditOptions()
        val skipSegments = if (!isImage && editOpts.sponsorBlockEnabled &&
            initial.platform.equals("youtube", ignoreCase = true)
        ) {
            sponsorBlockClient.fetchSegments(initial.url, editOpts.sponsorBlockCategories)
        } else {
            emptyList()
        }

        val pipelineResult = CreatorPipeline.execute(
            context = context,
            req = CreatorPipelineRequest(
                sourceFile = sourceFile,
                title = title,
                thumbnailUrl = thumb,
                ext = sourceExt,
                formatId = initial.formatId,
                makeUnique = initial.makeUnique,
                shieldTier = initial.shieldTier,
                isAudio = isAudio,
                isImage = isImage,
                userTrimStartMs = editOpts.userTrimStartMs,
                userTrimEndMs = editOpts.userTrimEndMs,
                skipSegments = skipSegments,
                isCancelled = { cancelFlag.get() },
                onShieldUltraProgress = { pct, eta ->
                    val overall = 80 + ((pct * 16) / 100)
                    PipelineProgressBus.emit(
                        jobId = initial.id,
                        title = title.ifBlank { initial.url },
                        phase = PipelinePhase.ShieldingUltra(pct, eta),
                        overallPercent = overall.coerceIn(80, 96)
                    )
                }
            ),
            hooks = pipelineHooks,
            onStage = { stage ->
                when (stage) {
                    PipelineStage.TRIM_AND_CUT -> {
                        PipelineProgressBus.emit(
                            jobId = initial.id,
                            title = title.ifBlank { initial.url },
                            phase = PipelinePhase.MuxingAndTrimming("Muxing + Trim"),
                            overallPercent = if (initial.makeUnique) 78 else 90,
                            shieldEnabled = initial.makeUnique
                        )
                    }
                    PipelineStage.SHIELD -> if (initial.makeUnique && !isAudio && !isImage) {
                        val isUltra = initial.shieldTier.equals("deep", ignoreCase = true)
                        PipelineProgressBus.emit(
                            jobId = initial.id,
                            title = title.ifBlank { initial.url },
                            phase = if (isUltra) {
                                PipelinePhase.ShieldingUltra(0, 0)
                            } else {
                                PipelinePhase.ShieldingS2("ATOMS → SEI → D-003")
                            },
                            overallPercent = 82
                        )
                        current = current.copy(
                            status = JobStatus.SHIELDING,
                            progress = 82,
                            statusText = if (isUltra) "Deep Ultra…" else "Applying Standard S2+…",
                            updatedAt = System.currentTimeMillis()
                        )
                        withContext(progressWriter) { dao.upsert(current) }
                    }
                    PipelineStage.D003_VALIDATE -> {
                        PipelineProgressBus.emit(
                            jobId = initial.id,
                            title = title.ifBlank { initial.url },
                            phase = PipelinePhase.VerifyingD003,
                            overallPercent = 97,
                            shieldEnabled = initial.makeUnique
                        )
                    }
                    PipelineStage.MEDIASTORE_SAVE -> {
                        PipelineProgressBus.emit(
                            jobId = initial.id,
                            title = title.ifBlank { initial.url },
                            phase = PipelinePhase.VerifyingD003,
                            overallPercent = 98,
                            shieldEnabled = initial.makeUnique
                        )
                        current = current.copy(
                            status = JobStatus.SAVING,
                            progress = 98,
                            statusText = "Saving to gallery…",
                            updatedAt = System.currentTimeMillis()
                        )
                        withContext(progressWriter) { dao.upsert(current) }
                    }
                    else -> Unit
                }
            }
        )

        val saveOutcome = pipelineResult.saveOutcome
        val finalBytes = pipelineResult.fileBytes
        var totalSavedBytes = finalBytes
        for ((idx, extraPath) in result.extraPaths.withIndex()) {
            val extraFile = File(extraPath)
            if (!extraFile.exists() || extraFile.length() == 0L) continue
            totalSavedBytes += extraFile.length()
            val extraExt = extraFile.extension.ifBlank { sourceExt }
            runCatching {
                gallerySaver(context, extraFile, "$title (${idx + 2})", extraExt)
            }
        }

        for (subPath in result.subtitlePaths) {
            val subFile = File(subPath)
            if (!subFile.exists() || subFile.length() == 0L) continue
            val subName = subFile.name
            val dot = subName.lastIndexOf('.')
            val subExt = if (dot >= 0 && dot < subName.length - 1) subName.substring(dot + 1) else "vtt"
            runCatching { gallerySaver(context, subFile, title, subExt) }
        }

        val uRes = pipelineResult.shieldResult
        val itemCount = 1 + result.extraPaths.size
        val statusLabel = if (itemCount > 1) {
            "Saved $itemCount items to ${saveOutcome.destinationLabel}"
        } else {
            "Saved to ${saveOutcome.destinationLabel}"
        }
        val completed = current.copy(
            status = JobStatus.COMPLETED,
            progress = 100,
            statusText = statusLabel,
            destinationLabel = saveOutcome.destinationLabel,
            mediaUri = saveOutcome.mediaUri,
            mimeType = saveOutcome.mimeType,
            fileBytes = totalSavedBytes,
            shieldMode = uRes?.mode ?: "",
            shieldReason = uRes?.reason ?: "",
            shieldInputSha = uRes?.inputSha256 ?: "",
            shieldOutputSha = uRes?.outputSha256 ?: "",
            shieldReceiptJson = pipelineResult.shieldReceipt?.toJson().orEmpty(),
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(completed)
        PipelineProgressBus.clear(initial.id)
        LocalMetrics.record("job_completed", initial.platform)
        Log.i(TAG, "Saved ${initial.id} -> ${saveOutcome.destinationLabel}")

        if (initial.isDrop && scheduleWorkers) {
            runCatching {
                DowniDownloadService.postDropCompletion(
                    context = context,
                    title = title,
                    saveOutcome = saveOutcome,
                    fileBytes = finalBytes,
                    shieldMode = uRes?.mode ?: ""
                )
            }
        }
    }

    private suspend fun handleJobFailure(
        appCtx: Context,
        dao: com.omnidownloader.app.data.DownloadJobDao,
        entity: DownloadJobEntity,
        cancelFlag: AtomicBoolean,
        t: Throwable
    ) {
        val rawMsg = t.message ?: "Unknown download error"
        val cause = EngineError.cause(rawMsg)
        PipelineProgressBus.clear(entity.id)
        if (cause == "rate_limited") {
            val until = System.currentTimeMillis() + 60_000L
            platformCooldownUntil[entity.platform.lowercase()] = until
            SettingsRepository(appCtx).setCooldownUntil(entity.platform, until)
        }
        if (cancelFlag.get() || cause == "cancelled") {
            markCancelled(appCtx, entity.id, entity.isDrop, entity.title)
            return
        }
        val cleanRaw = EngineError.raw(rawMsg).ifBlank { rawMsg }
        val existing = dao.getById(entity.id) ?: entity
        dao.upsert(
            existing.copy(
                status = JobStatus.FAILED,
                statusText = EngineError.phrase(cause),
                errorCause = cause,
                errorRaw = cleanRaw,
                updatedAt = System.currentTimeMillis()
            )
        )
        LocalMetrics.record("job_failed", cause)
        if (entity.isDrop && scheduleWorkers) {
            runCatching {
                DowniDownloadService.postDropFailure(
                    context = appCtx,
                    title = existing.title,
                    cause = cause,
                    url = entity.url,
                    platform = entity.platform
                )
            }
        }
    }

    private suspend fun markCancelled(context: Context, jobId: String, isDrop: Boolean, title: String) {
        PipelineProgressBus.clear(jobId)
        val dao = DowniDatabase.get(context).downloadJobDao()
        val existing = dao.getById(jobId)
        if (existing != null) {
            dao.upsert(
                existing.copy(
                    status = JobStatus.CANCELLED,
                    statusText = "Cancelled",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        if (isDrop && scheduleWorkers) {
            runCatching { DowniDownloadService.postDropCancelled(context, title) }
        }
    }

    private suspend fun awaitPlatformCooldownAndPace(
        context: Context,
        entity: DownloadJobEntity,
        cancelFlag: AtomicBoolean
    ) {
        initJob?.join()
        val key = entity.platform.lowercase()
        val dao = DowniDatabase.get(context).downloadJobDao()
        while (!cancelFlag.get()) {
            val until = platformCooldownUntil[key] ?: 0L
            val remaining = until - System.currentTimeMillis()
            if (remaining <= 0L) break
            val sec = ((remaining + 999L) / 1000L).coerceAtLeast(1L)
            val existing = dao.getById(entity.id) ?: entity
            dao.upsert(
                existing.copy(
                    status = JobStatus.QUEUED,
                    statusText = "Cooling down (${sec}s) — toggle Wi-Fi/Data to reset IP",
                    updatedAt = System.currentTimeMillis()
                )
            )
            delay(minOf(remaining, 1000L))
        }
    }

    private fun refreshActiveCount() {
        _activeCount.value = runningJobs.size
    }

    private fun deleteTree(file: File) {
        try {
            if (!file.exists()) return
            if (file.isDirectory) {
                file.listFiles()?.forEach { deleteTree(it) }
            }
            file.delete()
        } catch (_: Exception) {
        }
    }
}
