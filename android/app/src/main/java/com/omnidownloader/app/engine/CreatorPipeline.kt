package com.omnidownloader.app.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.omnidownloader.app.MediaStoreSaver
import com.omnidownloader.app.TitleSanitizer
import com.omnidownloader.app.VideoUniquifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import java.io.File

enum class PipelineStage {
    TRIM_AND_CUT,
    METADATA_AND_ART,
    SHIELD,
    D003_VALIDATE,
    MEDIASTORE_SAVE
}

data class KeepInterval(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class MediaProbeResult(
    val durationMs: Long,
    val hasVideo: Boolean,
    val hasAudio: Boolean
)

data class CreatorPipelineRequest(
    val sourceFile: File,
    val title: String,
    val uploader: String = "",
    val thumbnailUrl: String = "",
    val ext: String,
    val formatId: String,
    val makeUnique: Boolean,
    val shieldTier: String,
    val isAudio: Boolean,
    val isImage: Boolean,
    val userTrimStartMs: Long? = null,
    val userTrimEndMs: Long? = null,
    val skipSegments: List<SponsorSegment> = emptyList(),
    val isCancelled: () -> Boolean = { false },
    val onShieldUltraProgress: (percent: Int, etaSec: Int) -> Unit = { _, _ -> }
)

data class CreatorPipelineResult(
    val saveOutcome: MediaStoreSaver.SaveOutcome,
    val shieldResult: VideoUniquifier.Result?,
    val fileBytes: Long,
    val stagesExecuted: List<PipelineStage>,
    val trimApplied: Boolean = false,
    val trimReason: String = "not_requested",
    val shieldReceipt: ShieldReceipt? = null
)

/**
 * Slice 2B: Enforces the strict Creator Pipeline order (Guardrail #3):
 * Download -> Optional Media3 Range Trim / SponsorBlock Cut -> Metadata & Cover Art
 * -> Anti-Repost Shield (S2+/Deep) -> D-003 Validation -> MediaStore Save.
 */
object CreatorPipeline {

    private const val MIN_KEEP_TOTAL_MS = 500L

    interface StageHooks {
        fun probe(context: Context, file: File): MediaProbeResult
        fun trimAndCut(
            context: Context,
            input: File,
            ext: String,
            keepIntervals: List<KeepInterval>,
            isAudio: Boolean
        ): File
        fun embedMetadataAndArt(
            context: Context,
            input: File,
            title: String,
            uploader: String,
            thumbnailUrl: String,
            ext: String
        ): File
        fun applyShield(
            input: File,
            title: String,
            ext: String,
            makeUnique: Boolean,
            formatId: String,
            shieldTier: String,
            isCancelled: () -> Boolean
        ): MediaStoreSaver.ShieldOutcome

        fun applyDeepUltra(
            context: Context,
            input: File,
            output: File,
            isCancelled: () -> Boolean,
            onProgress: (percent: Int, etaSec: Int) -> Unit = { _, _ -> }
        ): DeepShieldUltraProcessor.UltraOutcome? = null
        fun saveToGallery(
            context: Context,
            file: File,
            title: String,
            ext: String
        ): MediaStoreSaver.SaveOutcome
    }

    val defaultHooks = object : StageHooks {
        override fun probe(context: Context, file: File): MediaProbeResult =
            probeWithRetriever(context, file)

        override fun trimAndCut(
            context: Context,
            input: File,
            ext: String,
            keepIntervals: List<KeepInterval>,
            isAudio: Boolean
        ): File = runTransformerCut(context, input, ext, keepIntervals, isAudio)

        override fun embedMetadataAndArt(
            context: Context,
            input: File,
            title: String,
            uploader: String,
            thumbnailUrl: String,
            ext: String
        ): File = input // Metadata/cover-art hook; non-destructive pass-through when container muxer preserves tags.

        override fun applyShield(
            input: File,
            title: String,
            ext: String,
            makeUnique: Boolean,
            formatId: String,
            shieldTier: String,
            isCancelled: () -> Boolean
        ): MediaStoreSaver.ShieldOutcome = MediaStoreSaver.applyShieldIfEnabled(
            input, title, ext, makeUnique, formatId, shieldTier
        ) { isCancelled() }

        override fun applyDeepUltra(
            context: Context,
            input: File,
            output: File,
            isCancelled: () -> Boolean,
            onProgress: (percent: Int, etaSec: Int) -> Unit
        ): DeepShieldUltraProcessor.UltraOutcome =
            DeepShieldUltraProcessor.process(
                context = context,
                inputFile = input,
                outputFile = output,
                isCancelled = isCancelled,
                onProgress = onProgress
            )

        override fun saveToGallery(
            context: Context,
            file: File,
            title: String,
            ext: String
        ): MediaStoreSaver.SaveOutcome = DownloadCoordinator.gallerySaver(context, file, title, ext)
    }

    /**
     * Inverts sorted/merged SponsorBlock skip intervals within [userStartMs, userEndMs]
     * into keep intervals. Returns emptyList() if the entire range is skipped (< 500ms kept).
     */
    fun computeKeepIntervals(
        durationMs: Long,
        userStartMs: Long?,
        userEndMs: Long?,
        skipSegments: List<SponsorSegment>
    ): List<KeepInterval> {
        if (durationMs <= 0L) return emptyList()
        val windowStart = (userStartMs ?: 0L).coerceIn(0L, durationMs)
        val windowEnd = (userEndMs ?: durationMs).coerceIn(windowStart, durationMs)
        if (windowEnd - windowStart < MIN_KEEP_TOTAL_MS) return emptyList()

        val skips = skipSegments
            .mapNotNull { seg ->
                val s = (seg.startSec * 1000.0).toLong().coerceIn(windowStart, windowEnd)
                val e = (seg.endSec * 1000.0).toLong().coerceIn(windowStart, windowEnd)
                if (e > s) s to e else null
            }
            .sortedBy { it.first }
            .fold(mutableListOf<Pair<Long, Long>>()) { acc, cur ->
                val last = acc.lastOrNull()
                if (last != null && cur.first <= last.second) {
                    acc[acc.lastIndex] = last.first to maxOf(last.second, cur.second)
                } else {
                    acc.add(cur)
                }
                acc
            }

        val keeps = mutableListOf<KeepInterval>()
        var cursor = windowStart
        for ((skipStart, skipEnd) in skips) {
            if (skipStart > cursor) {
                keeps.add(KeepInterval(cursor, skipStart))
            }
            cursor = maxOf(cursor, skipEnd)
        }
        if (cursor < windowEnd) {
            keeps.add(KeepInterval(cursor, windowEnd))
        }

        val totalKept = keeps.sumOf { it.durationMs }
        return if (totalKept < MIN_KEEP_TOTAL_MS) emptyList() else keeps
    }

    fun validateOutput(
        file: File,
        probe: MediaProbeResult,
        isAudio: Boolean,
        isImage: Boolean
    ) {
        if (!file.exists() || file.length() <= 0L) {
            throw IllegalStateException("[cause:format] Post-process validation failed: output file missing or empty.")
        }
        if (isImage) return
        if (probe.durationMs <= 0L) {
            runCatching { file.delete() }
            throw IllegalStateException("[cause:format] Post-process validation failed: media has zero duration.")
        }
        if (isAudio && !probe.hasAudio) {
            runCatching { file.delete() }
            throw IllegalStateException("[cause:format] Post-process validation failed: audio track missing.")
        }
        if (!isAudio && !probe.hasVideo) {
            runCatching { file.delete() }
            throw IllegalStateException("[cause:format] Post-process validation failed: video track missing.")
        }
    }

    suspend fun execute(
        context: Context,
        req: CreatorPipelineRequest,
        hooks: StageHooks = defaultHooks,
        onStage: suspend (PipelineStage) -> Unit = {}
    ): CreatorPipelineResult {
        val stages = mutableListOf<PipelineStage>()
        var workingFile = req.sourceFile
        var workingExt = MediaStoreSaver.normalizeExt(req.ext)
        var trimApplied = false
        var trimReason = "not_requested"

        try {
            if (req.isCancelled()) throw CancellationException("Cancelled")

            // 1. Optional Media3 Range Trim / SponsorBlock Cut
            val wantsEdit = !req.isImage && (
                req.userTrimStartMs != null ||
                    req.userTrimEndMs != null ||
                    req.skipSegments.isNotEmpty()
                )
            if (wantsEdit) {
                onStage(PipelineStage.TRIM_AND_CUT)
                stages.add(PipelineStage.TRIM_AND_CUT)
                val probe = hooks.probe(context, workingFile)
                val keeps = computeKeepIntervals(
                    durationMs = probe.durationMs,
                    userStartMs = req.userTrimStartMs,
                    userEndMs = req.userTrimEndMs,
                    skipSegments = req.skipSegments
                )
                if (keeps.isEmpty()) {
                    trimReason = "skipped_full_video_guard"
                } else {
                    val trimmed = runCatching {
                        hooks.trimAndCut(context, workingFile, workingExt, keeps, req.isAudio)
                    }.getOrNull()
                    if (trimmed != null && trimmed.exists() && trimmed.length() > 0L && trimmed != workingFile) {
                        runCatching { workingFile.delete() }
                        workingFile = trimmed
                        trimApplied = true
                        trimReason = "applied"
                    } else {
                        trimReason = "fallback_untrimmed"
                    }
                }
            }

            if (req.isCancelled()) throw CancellationException("Cancelled")

            // 2. Metadata & Cover Art Embedding
            if (!req.isImage) {
                onStage(PipelineStage.METADATA_AND_ART)
                stages.add(PipelineStage.METADATA_AND_ART)
                val tagged = runCatching {
                    hooks.embedMetadataAndArt(
                        context = context,
                        input = workingFile,
                        title = req.title,
                        uploader = req.uploader,
                        thumbnailUrl = req.thumbnailUrl,
                        ext = workingExt
                    )
                }.getOrNull()
                if (tagged != null && tagged.exists() && tagged.length() > 0L) {
                    if (tagged != workingFile) runCatching { workingFile.delete() }
                    workingFile = tagged
                }
            }

            if (req.isCancelled()) throw CancellationException("Cancelled")

            // 3. Anti-Repost Shield (S2+ / Deep)
            onStage(PipelineStage.SHIELD)
            stages.add(PipelineStage.SHIELD)
            val shieldStartedMs = System.currentTimeMillis()
            val beforeShieldBytes = workingFile.length()
            var ultraOutcome: DeepShieldUltraProcessor.UltraOutcome? = null
            val shieldOutcome = if (req.isImage) {
                MediaStoreSaver.ShieldOutcome(workingFile, workingExt, null, false)
            } else if (
                req.makeUnique &&
                !req.isAudio &&
                workingExt.equals("mp4", ignoreCase = true) &&
                req.shieldTier.equals("deep", ignoreCase = true)
            ) {
                val ultraOut = File(
                    workingFile.parentFile,
                    "${TitleSanitizer.sanitize(req.title)}-ultra-final-${System.currentTimeMillis()}.mp4"
                )
                val uo = runCatching {
                    hooks.applyDeepUltra(
                        context = context,
                        input = workingFile,
                        output = ultraOut,
                        isCancelled = req.isCancelled,
                        onProgress = req.onShieldUltraProgress
                    )
                }.getOrNull()
                if (uo != null && uo.file.exists() && uo.file.length() > 0L) {
                    ultraOutcome = uo
                    if (uo.file != workingFile) runCatching { workingFile.delete() }
                    val vRes = com.omnidownloader.app.VideoUniquifier.Result(
                        true,
                        uo.file,
                        "mp4",
                        "video/mp4",
                        if (uo.usedUltra) "deep" else uo.receipt.pipelinePath,
                        uo.receipt.bitstreamMode,
                        uo.receipt.beforeSha256Prefix,
                        uo.receipt.afterSha256Prefix
                    )
                    MediaStoreSaver.ShieldOutcome(uo.file, "mp4", vRes, true)
                } else {
                    runCatching { ultraOut.delete() }
                    hooks.applyShield(
                        input = workingFile,
                        title = req.title,
                        ext = workingExt,
                        makeUnique = req.makeUnique,
                        formatId = req.formatId,
                        shieldTier = req.shieldTier,
                        isCancelled = req.isCancelled
                    )
                }
            } else {
                hooks.applyShield(
                    input = workingFile,
                    title = req.title,
                    ext = workingExt,
                    makeUnique = req.makeUnique,
                    formatId = req.formatId,
                    shieldTier = req.shieldTier,
                    isCancelled = req.isCancelled
                )
            }
            workingFile = shieldOutcome.fileToSave
            workingExt = shieldOutcome.ext
            val shieldElapsedMs = (System.currentTimeMillis() - shieldStartedMs).coerceAtLeast(1L)

            if (req.isCancelled()) throw CancellationException("Cancelled")

            // 4. D-003 Output Validation (never save corrupt output to MediaStore)
            onStage(PipelineStage.D003_VALIDATE)
            stages.add(PipelineStage.D003_VALIDATE)
            val finalProbe = if (req.isImage) {
                MediaProbeResult(durationMs = 1L, hasVideo = false, hasAudio = false)
            } else {
                hooks.probe(context, workingFile)
            }
            validateOutput(workingFile, finalProbe, req.isAudio, req.isImage)

            if (req.isCancelled()) throw CancellationException("Cancelled")

            // 5. Atomic MediaStore Save
            onStage(PipelineStage.MEDIASTORE_SAVE)
            stages.add(PipelineStage.MEDIASTORE_SAVE)
            val finalBytes = workingFile.length()
            val saveOutcome = hooks.saveToGallery(context, workingFile, req.title, workingExt)

            val receipt = ultraOutcome?.receipt ?: shieldOutcome.result?.let { sr ->
                ShieldReceipt(
                    tier = ShieldTier.fromId(req.shieldTier),
                    pipelinePath = sr.mode,
                    bitstreamMode = sr.reason,
                    strippedItems = listOfNotNull(
                        sr.mode.takeIf { it.isNotBlank() }
                    ),
                    beforeBytes = beforeShieldBytes,
                    afterBytes = finalBytes,
                    beforeSha256Prefix = sr.inputSha256.take(16),
                    afterSha256Prefix = sr.outputSha256.take(16),
                    durationDeltaMs = 0L,
                    elapsedMs = shieldElapsedMs
                )
            }

            return CreatorPipelineResult(
                saveOutcome = saveOutcome,
                shieldResult = shieldOutcome.result,
                fileBytes = finalBytes,
                stagesExecuted = stages,
                trimApplied = trimApplied,
                trimReason = trimReason,
                shieldReceipt = receipt
            )
        } catch (t: Throwable) {
            if (workingFile != req.sourceFile) {
                runCatching { workingFile.delete() }
            }
            runCatching { req.sourceFile.delete() }
            throw t
        }
    }

    private fun probeWithRetriever(context: Context, file: File): MediaProbeResult {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, Uri.fromFile(file))
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasVideo = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                ?.equals("yes", ignoreCase = true) == true
            val hasAudio = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                ?.equals("yes", ignoreCase = true) == true
            MediaProbeResult(dur, hasVideo, hasAudio)
        } catch (_: Throwable) {
            MediaProbeResult(0L, hasVideo = false, hasAudio = false)
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun runTransformerCut(
        context: Context,
        input: File,
        ext: String,
        keepIntervals: List<KeepInterval>,
        isAudio: Boolean
    ): File {
        val outExt = if (isAudio) "m4a" else if (ext.equals("webm", true)) "webm" else "mp4"
        val outFile = File(
            input.parentFile,
            "${TitleSanitizer.sanitize(input.nameWithoutExtension)}-cut-${System.currentTimeMillis()}.$outExt"
        )
        val items = keepIntervals.map { keep ->
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(input))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(keep.startMs)
                        .setEndPositionMs(keep.endMs)
                        .build()
                )
                .build()
            EditedMediaItem.Builder(mediaItem).build()
        }
        val sequence = EditedMediaItemSequence.Builder(items).build()
        val composition = Composition.Builder(sequence).build()

        val done = CompletableDeferred<Boolean>()
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val transformer = Transformer.Builder(context.applicationContext)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        done.complete(true)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        done.complete(false)
                    }
                })
                .build()
            transformer.start(composition, outFile.absolutePath)
        }
        val ok = runBlocking { done.await() }
        if (!ok) {
            runCatching { outFile.delete() }
            return input
        }
        return outFile
    }
}
