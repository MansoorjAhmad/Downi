package com.omnidownloader.app

import android.content.Context
import androidx.room.Room
import app.cash.turbine.test
import com.omnidownloader.app.data.DowniDatabase
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.data.SettingsRepository
import com.omnidownloader.app.engine.AdaptiveChunkFetcher
import com.omnidownloader.app.engine.CreatorEditOptions
import com.omnidownloader.app.engine.CreatorPipeline
import com.omnidownloader.app.engine.DiagCheck
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.Engine
import com.omnidownloader.app.engine.EngineInfo
import com.omnidownloader.app.engine.EnqueueStatus
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.engine.KeepInterval
import com.omnidownloader.app.engine.MediaProbeResult
import com.omnidownloader.app.engine.NativeFastPathEngine
import com.omnidownloader.app.engine.PlaylistInspectResult
import com.omnidownloader.app.engine.PythonDownloadResult
import com.omnidownloader.app.engine.SponsorBlockClient
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class BackendEndToEndPipelineTest {

    private lateinit var context: Context
    private lateinit var db: DowniDatabase
    private lateinit var originalEngine: Engine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        originalEngine = DownloadCoordinator.currentEngine
        DownloadCoordinator.resetForTests()
        DownloadCoordinator.scheduleWorkers = false
        DownloadCoordinator.freeSpaceProvider = { 10L * 1024L * 1024L * 1024L }
        db = Room.inMemoryDatabaseBuilder(context, DowniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        DowniDatabase.installForTests(db)
        runBlocking {
            SettingsRepository(context).setCooldownUntil("youtube", 0L)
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
    fun endToEnd_chunked403Fallback_sponsorBlock_trim_shield_validate_save() = runBlocking {
        val videoId = "dQw4w9WgXcQ"
        val fallbackCalls = AtomicInteger(0)

        // Chunked fetcher gets 403 -> must fall back to single-stream engine WITHOUT cooldown
        val chunkClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .body(ByteArray(0).toResponseBody(null))
                    .build()
            })
            .build()

        val singleStreamFallback = object : Engine {
            override suspend fun inspect(context: Context, url: String) = InspectResult(
                url, "Demo", "", "youtube", "", 60, false, emptyList(), emptyList()
            )
            override suspend fun playlistInspect(context: Context, url: String, offset: Int, limit: Int) =
                PlaylistInspectResult("Demo", emptyList(), 0, false, 0)
            override suspend fun engineInfo(context: Context) = EngineInfo("2026.11.24", "3.11")
            override suspend fun diagnose(context: Context) = emptyList<DiagCheck>()
            override suspend fun clearCaches() = Unit
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                fallbackCalls.incrementAndGet()
                workDir.mkdirs()
                val raw = File(workDir, "video.mp4").apply { writeBytes(ByteArray(2048) { 7 }) }
                return PythonDownloadResult(
                    title = "E2E Video",
                    merge = false,
                    videoPath = "",
                    audioPath = "",
                    singlePath = raw.absolutePath,
                    ext = "mp4",
                    thumbnailUrl = "https://img.example.com/thumb.jpg",
                    subtitlePaths = emptyList()
                )
            }
        }

        val hybridEngine = NativeFastPathEngine(
            fallback = singleStreamFallback,
            chunkFetcher = AdaptiveChunkFetcher(client = chunkClient, minChunkedSizeBytes = 64L, maxConnections = 2)
        )
        DownloadCoordinator.installEngineForTests(hybridEngine)

        // SponsorBlock k-Anonymity stub
        var sbRequestUrl = ""
        val sbClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                sbRequestUrl = req.url.toString()
                val json = """
                    [{"videoID":"$videoId","segments":[{"UUID":"s1","category":"sponsor","actionType":"skip","segment":[10.0,20.0]}]}]
                """.trimIndent()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        DownloadCoordinator.sponsorBlockClient = SponsorBlockClient(client = sbClient)

        val stageTrace = mutableListOf<String>()
        var capturedKeepIntervals: List<KeepInterval> = emptyList()

        DownloadCoordinator.pipelineHooks = object : CreatorPipeline.StageHooks {
            override fun probe(context: Context, file: File) =
                MediaProbeResult(durationMs = 60_000L, hasVideo = true, hasAudio = true)

            override fun trimAndCut(
                context: Context,
                input: File,
                ext: String,
                keepIntervals: List<KeepInterval>,
                isAudio: Boolean
            ): File {
                stageTrace.add("trim")
                capturedKeepIntervals = keepIntervals
                return File(input.parentFile, "trimmed.mp4").apply { writeBytes(ByteArray(1800) { 8 }) }
            }

            override fun embedMetadataAndArt(
                context: Context,
                input: File,
                title: String,
                uploader: String,
                thumbnailUrl: String,
                ext: String
            ): File {
                stageTrace.add("metadata")
                return input
            }

            override fun applyShield(
                input: File,
                title: String,
                ext: String,
                makeUnique: Boolean,
                formatId: String,
                shieldTier: String,
                isCancelled: () -> Boolean
            ): MediaStoreSaver.ShieldOutcome {
                stageTrace.add("shield")
                val shielded = File(input.parentFile, "shielded.mp4").apply { writeBytes(ByteArray(1850) { 9 }) }
                val uRes = VideoUniquifier.Result(true, shielded, "mp4", "video/mp4", "remux", "Applied", "aaa", "bbb")
                return MediaStoreSaver.ShieldOutcome(shielded, "mp4", uRes, true)
            }

            override fun saveToGallery(
                context: Context,
                file: File,
                title: String,
                ext: String
            ): MediaStoreSaver.SaveOutcome {
                stageTrace.add("save")
                return MediaStoreSaver.SaveOutcome(
                    "Movies/DOWNI/$title.$ext",
                    "content://media/external/video/media/888",
                    "video/mp4",
                    888L,
                    true
                )
            }
        }

        val outcome = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://www.youtube.com/watch?v=$videoId&si=track",
            platform = "youtube",
            title = "E2E Video",
            editOptions = CreatorEditOptions(
                userTrimStartMs = 5_000L,
                userTrimEndMs = 50_000L,
                sponsorBlockEnabled = true
            )
        )
        assertEquals(EnqueueStatus.QUEUED, outcome.status)
        val jobId = outcome.jobId!!

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val item = awaitItem().firstOrNull { it.id == jobId } ?: continue
                    if (item.status == JobStatus.COMPLETED) {
                        assertEquals("remux", item.shieldMode)
                        assertEquals("content://media/external/video/media/888", item.mediaUri)
                        assertEquals(1850L, item.fileBytes)
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }

        assertEquals(1, fallbackCalls.get())
        assertFalse(sbRequestUrl.contains(videoId))
        assertEquals(listOf("trim", "metadata", "shield", "save"), stageTrace)
        // [5s..50s] minus [10s..20s] = [5s..10s] + [20s..50s]
        assertEquals(listOf(KeepInterval(5_000L, 10_000L), KeepInterval(20_000L, 50_000L)), capturedKeepIntervals)
    }

    @Test
    fun audioValidation_passesWithoutVideoTrack_and_midPipelineCancelCleansTemps() = runBlocking {
        // 1. Audio-only validation passes with hasVideo = false, hasAudio = true
        val workDir = File(context.cacheDir, "e2e_audio_check").apply {
            deleteRecursively()
            mkdirs()
        }
        val audioFile = File(workDir, "track.m4a").apply { writeBytes(ByteArray(512) { 4 }) }
        CreatorPipeline.validateOutput(
            file = audioFile,
            probe = MediaProbeResult(durationMs = 12_000L, hasVideo = false, hasAudio = true),
            isAudio = true,
            isImage = false
        )
        workDir.deleteRecursively()

        // 2. Mid-pipeline cancellation cleans temp workDir and transitions to CANCELLED
        val engineDone = CountDownLatch(1)
        val shieldStarted = CountDownLatch(1)
        val releaseShield = CountDownLatch(1)

        val engine = object : Engine {
            override suspend fun inspect(context: Context, url: String) = InspectResult(
                url, "Cancel", "", "youtube", "", 10, false, emptyList(), emptyList()
            )
            override suspend fun playlistInspect(context: Context, url: String, offset: Int, limit: Int) =
                PlaylistInspectResult("Cancel", emptyList(), 0, false, 0)
            override suspend fun engineInfo(context: Context) = EngineInfo("2026.11.24", "3.11")
            override suspend fun diagnose(context: Context) = emptyList<DiagCheck>()
            override suspend fun clearCaches() = Unit
            override fun downloadBlocking(
                context: Context,
                url: String,
                workDir: File,
                formatId: String,
                optsJson: String,
                listener: DownloadProgressListener
            ): PythonDownloadResult {
                workDir.mkdirs()
                val raw = File(workDir, "raw.mp4").apply { writeBytes(ByteArray(512) { 5 }) }
                engineDone.countDown()
                return PythonDownloadResult("Cancel", false, "", "", raw.absolutePath, "mp4", "", emptyList(), emptyList())
            }
        }
        DownloadCoordinator.installEngineForTests(engine)
        DownloadCoordinator.pipelineHooks = object : CreatorPipeline.StageHooks {
            override fun probe(context: Context, file: File) = MediaProbeResult(10_000L, true, true)
            override fun trimAndCut(context: Context, input: File, ext: String, keepIntervals: List<KeepInterval>, isAudio: Boolean) = input
            override fun embedMetadataAndArt(context: Context, input: File, title: String, uploader: String, thumbnailUrl: String, ext: String) = input
            override fun applyShield(input: File, title: String, ext: String, makeUnique: Boolean, formatId: String, shieldTier: String, isCancelled: () -> Boolean): MediaStoreSaver.ShieldOutcome {
                shieldStarted.countDown()
                releaseShield.await(5, TimeUnit.SECONDS)
                return MediaStoreSaver.ShieldOutcome(input, ext, null, false)
            }
            override fun saveToGallery(context: Context, file: File, title: String, ext: String) =
                MediaStoreSaver.SaveOutcome("Movies/DOWNI/$title.$ext", "", "video/mp4", 0L, true)
        }

        val outcome = DownloadCoordinator.enqueueChecked(
            context = context,
            url = "https://example.com/mid-cancel",
            platform = "youtube"
        )
        val jobId = outcome.jobId!!
        assertTrue(engineDone.await(5, TimeUnit.SECONDS))
        assertTrue(shieldStarted.await(5, TimeUnit.SECONDS))

        DownloadCoordinator.cancel(context, jobId)
        releaseShield.countDown()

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

        val jobDir = File(File(context.cacheDir, "DowniEngine"), jobId)
        // Give finally block a brief moment to finish deleteTree
        var cleaned = !jobDir.exists()
        var tries = 0
        while (!cleaned && tries < 20) {
            Thread.sleep(25)
            cleaned = !jobDir.exists()
            tries++
        }
        assertFalse("Temp workDir must be cleaned up after mid-pipeline cancel", jobDir.exists())
    }
}
