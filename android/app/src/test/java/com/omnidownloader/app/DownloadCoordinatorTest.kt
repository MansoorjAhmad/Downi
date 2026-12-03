package com.omnidownloader.app

import android.content.Context
import androidx.room.Room
import app.cash.turbine.test
import com.omnidownloader.app.data.DowniDatabase
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.data.SettingsRepository
import com.omnidownloader.app.engine.DiagCheck
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.Engine
import com.omnidownloader.app.engine.EngineInfo
import com.omnidownloader.app.engine.EnqueueStatus
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.engine.PlaylistInspectResult
import com.omnidownloader.app.engine.PythonDownloadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadCoordinatorTest {

    private lateinit var context: Context
    private lateinit var db: DowniDatabase
    private lateinit var originalEngine: Engine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        originalEngine = DownloadCoordinator.currentEngine
        DownloadCoordinator.resetForTests()
        DownloadCoordinator.scheduleWorkers = false
        DownloadCoordinator.freeSpaceProvider = { 10L * 1024L * 1024L * 1024L } // 10 GB free
        DownloadCoordinator.gallerySaver = { _, _, title, ext ->
            MediaStoreSaver.SaveOutcome(
                "Movies/DOWNI/$title.$ext",
                "content://media/external/video/media/999",
                if (ext == "m4a") "audio/mp4" else "video/mp4",
                999L,
                ext != "m4a"
            )
        }
        db = Room.inMemoryDatabaseBuilder(context, DowniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        DowniDatabase.installForTests(db)
        runBlocking {
            val repo = SettingsRepository(context)
            repo.setCooldownUntil("instagram", 0L)
            repo.setCooldownUntil("youtube", 0L)
            repo.setCooldownUntil("tiktok", 0L)
        }
    }

    @After
    fun tearDown() {
        DownloadCoordinator.resetForTests()
        DownloadCoordinator.installEngineForTests(originalEngine)
        DowniDatabase.installForTests(null)
        db.close()
    }

    @Test
    fun jobStatus_enforcesD001_noPauseOrResumeStates() {
        val names = JobStatus.entries.map { it.name.lowercase() }
        assertFalse(names.any { "pause" in it || "resume" in it || "hold" in it || "suspend" in it })
        assertTrue(JobStatus.COMPLETED.isTerminal)
        assertTrue(JobStatus.FAILED.isTerminal)
        assertTrue(JobStatus.CANCELLED.isTerminal)
        assertFalse(JobStatus.QUEUED.isTerminal)
        assertFalse(JobStatus.RUNNING.isTerminal)
    }

    @Test
    fun grabToCompleted_persistsMonotonicProgressAndMediaUri() = runBlocking {
        val fake = object : BaseFakeEngine() {
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                workDir.mkdirs()
                val out = File(workDir, "sample.jpg").apply { writeBytes(ByteArray(2048) { 1 }) }
                listener.onProgress(20.0, 400, 2048, 1000.0, 2)
                Thread.sleep(360)
                listener.onProgress(65.0, 1300, 2048, 1200.0, 1)
                Thread.sleep(360)
                listener.onProgress(95.0, 1950, 2048, 1500.0, 0)
                return PythonDownloadResult(
                    title = "Sample Clip",
                    merge = false,
                    videoPath = "",
                    audioPath = "",
                    singlePath = out.absolutePath,
                    ext = "jpg",
                    thumbnailUrl = "",
                    extraPaths = emptyList(),
                    subtitlePaths = emptyList()
                )
            }
        }
        DownloadCoordinator.installEngineForTests(fake)

        val outcome = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://example.com/watch?v=abc",
            platform = "youtube",
            title = "Sample Clip"
        )
        assertEquals(EnqueueStatus.QUEUED, outcome.status)
        val jobId = outcome.jobId!!

        var lastProgress = 0
        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val item = awaitItem().firstOrNull { it.id == jobId } ?: continue
                    assertTrue("Progress regressed: ${item.progress} < $lastProgress", item.progress >= lastProgress)
                    lastProgress = item.progress
                    if (item.status == JobStatus.COMPLETED) {
                        assertEquals(100, item.progress)
                        assertEquals("content://media/external/video/media/999", item.mediaUri)
                        assertEquals(2048L, item.fileBytes)
                        assertTrue(item.status.isTerminal)
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun cancelDuringActiveDownload_transitionsToCancelled() = runBlocking {
        val started = CountDownLatch(1)
        val fake = object : BaseFakeEngine() {
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                started.countDown()
                while (!listener.isCancelled()) {
                    Thread.sleep(25)
                }
                throw RuntimeException("[cause:cancelled] Cancelled by user")
            }
        }
        DownloadCoordinator.installEngineForTests(fake)

        val outcome = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://example.com/watch?v=cancel-me",
            platform = "youtube"
        )
        assertEquals(EnqueueStatus.QUEUED, outcome.status)
        val jobId = outcome.jobId!!
        assertTrue(started.await(5, TimeUnit.SECONDS))

        DownloadCoordinator.cancel(context, jobId)

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val item = awaitItem().firstOrNull { it.id == jobId } ?: continue
                    if (item.status == JobStatus.CANCELLED) {
                        assertTrue(item.status.isTerminal)
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun rateLimit429_persistsCooldownAndMarksFailed() = runBlocking {
        val fake = object : BaseFakeEngine() {
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                throw RuntimeException("[cause:rate_limited] HTTP Error 429: Too Many Requests")
            }
        }
        DownloadCoordinator.installEngineForTests(fake)

        val outcome = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://instagram.com/reel/xyz",
            platform = "instagram"
        )
        assertEquals(EnqueueStatus.QUEUED, outcome.status)
        val jobId = outcome.jobId!!

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val item = awaitItem().firstOrNull { it.id == jobId } ?: continue
                    if (item.status == JobStatus.FAILED) {
                        assertEquals("rate_limited", item.errorCause)
                        assertTrue(item.status.isTerminal)
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }

        val cooldownUntil = SettingsRepository(context).cooldowns()["instagram"] ?: 0L
        assertTrue("Expected persisted cooldown > now, got $cooldownUntil", cooldownUntil > System.currentTimeMillis())
    }

    @Test
    fun duplicateUrlGuard_and_preFlightStorageGuard() = runBlocking {
        val engineCalls = AtomicInteger(0)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val fake = object : BaseFakeEngine() {
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                engineCalls.incrementAndGet()
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                workDir.mkdirs()
                val out = File(workDir, "dup.jpg").apply { writeBytes(ByteArray(512) { 2 }) }
                return PythonDownloadResult("Dup", false, "", "", out.absolutePath, "jpg", "", emptyList(), emptyList())
            }
        }
        DownloadCoordinator.installEngineForTests(fake)

        val first = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://example.com/same-video",
            platform = "youtube"
        )
        assertEquals(EnqueueStatus.QUEUED, first.status)
        assertTrue(started.await(5, TimeUnit.SECONDS))

        // Duplicate URL while active must be rejected without launching engine again.
        val dup = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://example.com/same-video",
            platform = "youtube"
        )
        assertEquals(EnqueueStatus.DUPLICATE_ACTIVE, dup.status)
        assertEquals(first.jobId, dup.jobId)
        release.countDown()
        assertEquals(1, engineCalls.get())

        // Pre-flight storage guard: simulate 20 MB free when 200 MB estimated (requires 400 MB headroom).
        DownloadCoordinator.freeSpaceProvider = { 20L * 1024L * 1024L }
        val lowSpace = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://example.com/huge-4k-video",
            platform = "youtube",
            estimatedBytes = 200L * 1024L * 1024L
        )
        assertEquals(EnqueueStatus.INSUFFICIENT_STORAGE, lowSpace.status)
        val failedJob = db.downloadJobDao().getById(lowSpace.jobId!!)
        assertNotNull(failedJob)
        assertEquals(JobStatus.FAILED, failedJob!!.status)
        assertEquals("storage", failedJob.errorCause)
        assertEquals(1, engineCalls.get())
    }

    @Test
    fun concurrentDuplicateEnqueue_withTrackingParams_runsEngineOnlyOnce() = runBlocking {
        val engineCalls = AtomicInteger(0)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val fake = object : BaseFakeEngine() {
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                engineCalls.incrementAndGet()
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                workDir.mkdirs()
                val out = File(workDir, "concurrent.jpg").apply { writeBytes(ByteArray(256) { 3 }) }
                return PythonDownloadResult("Concurrent", false, "", "", out.absolutePath, "jpg", "", emptyList(), emptyList())
            }
        }
        DownloadCoordinator.installEngineForTests(fake)

        val outcomes = listOf(
            async(Dispatchers.IO) {
                DownloadCoordinator.enqueueChecked(context, "https://youtu.be/xyz123", platform = "youtube")
            },
            async(Dispatchers.IO) {
                DownloadCoordinator.enqueueChecked(context, "https://youtu.be/xyz123?si=track123/", platform = "youtube")
            }
        ).awaitAll()

        assertTrue(started.await(5, TimeUnit.SECONDS))
        release.countDown()

        assertEquals(1, outcomes.count { it.status == EnqueueStatus.QUEUED })
        assertEquals(1, outcomes.count { it.status == EnqueueStatus.DUPLICATE_ACTIVE })
        assertEquals(outcomes[0].jobId, outcomes[1].jobId)
        assertEquals(1, engineCalls.get())
    }

    @Test
    fun cooldownPersistedAcrossCoordinatorReset_blocksImmediateReEnqueue() = runBlocking {
        val engineCalls = AtomicInteger(0)
        val fake = object : BaseFakeEngine() {
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                engineCalls.incrementAndGet()
                throw RuntimeException("[cause:rate_limited] HTTP Error 429: Too Many Requests")
            }
        }
        DownloadCoordinator.installEngineForTests(fake)

        val first = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://instagram.com/reel/cool1",
            platform = "instagram"
        )
        assertEquals(EnqueueStatus.QUEUED, first.status)

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val item = awaitItem().firstOrNull { it.id == first.jobId } ?: continue
                    if (item.status == JobStatus.FAILED) break
                }
                cancelAndIgnoreRemainingEvents()
            }
        }
        assertEquals(1, engineCalls.get())

        // Simulate process restart: clear in-memory coordinator state, keep DB + DataStore.
        DownloadCoordinator.resetForTests()
        DownloadCoordinator.scheduleWorkers = false
        DownloadCoordinator.freeSpaceProvider = { 10L * 1024L * 1024L * 1024L }

        val retry = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://instagram.com/reel/cool1",
            platform = "instagram"
        )
        assertEquals(EnqueueStatus.QUEUED, retry.status)

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val item = awaitItem().firstOrNull { it.id == retry.jobId } ?: continue
                    if (item.status == JobStatus.QUEUED && item.statusText.startsWith("Cooling down")) {
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }
        // Engine must NOT be called while restored DataStore cooldown is active.
        assertEquals(1, engineCalls.get())
        DownloadCoordinator.cancel(context, retry.jobId!!)
    }

    private open class BaseFakeEngine : Engine {
        override suspend fun inspect(context: Context, url: String) = InspectResult(
            url = url, title = "Fake", uploader = "", platform = "youtube",
            thumbnail = "", durationSec = 10, isPlaylist = false,
            formats = emptyList(), subtitleLangs = emptyList()
        )

        override suspend fun playlistInspect(context: Context, url: String, offset: Int, limit: Int) =
            PlaylistInspectResult("Fake", emptyList(), 0, false, 0)

        override suspend fun engineInfo(context: Context) = EngineInfo("fake", "3.11")
        override suspend fun diagnose(context: Context) = emptyList<DiagCheck>()
        override suspend fun clearCaches() = Unit

        override fun downloadBlocking(
            context: Context,
            url: String,
            workDir: File,
            formatId: String,
            optsJson: String,
            listener: DownloadProgressListener
        ) = PythonDownloadResult("Fake", false, "", "", "", "mp4", "", emptyList(), emptyList())
    }
}
