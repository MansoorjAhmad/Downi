package com.omnidownloader.app

import android.content.Context
import com.omnidownloader.app.engine.AdaptiveChunkFetcher
import com.omnidownloader.app.engine.ChunkFetchOutcome
import com.omnidownloader.app.engine.DiagCheck
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.Engine
import com.omnidownloader.app.engine.EngineInfo
import com.omnidownloader.app.engine.EnginePackManager
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.engine.NativeFastPathEngine
import com.omnidownloader.app.engine.PlaylistInspectResult
import com.omnidownloader.app.engine.PythonDownloadResult
import com.omnidownloader.app.engine.SponsorBlockClient
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Slice2ATransportAndPackTest {

    @Test
    fun canonicalUrl_preservesFunctionalIdsAndStripsOnlyTrackingParams() {
        val ytWatch = DownloadCoordinator.canonicalUrl(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345&si=track999&utm_source=share"
        )
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345", ytWatch)

        val genericId = DownloadCoordinator.canonicalUrl(
            "https://example.com/video?id=98765&fbclid=fb123&igshid=ig456&utm_campaign=fall/"
        )
        assertEquals("https://example.com/video?id=98765", genericId)
    }

    @Test
    fun adaptiveChunkFetcher_parallelRangeFetch_and_403_429_fallbackToSingleStream() {
        val context: Context = RuntimeEnvironment.getApplication()
        val payload = ByteArray(1024) { (it % 251).toByte() }

        // 1. Parallel range success
        val rangeClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                if (req.method == "HEAD") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Accept-Ranges", "bytes")
                        .header("Content-Length", payload.size.toString())
                        .body(ByteArray(0).toResponseBody(null))
                        .build()
                } else {
                    val rangeHeader = req.header("Range").orEmpty().removePrefix("bytes=")
                    val (sStr, eStr) = rangeHeader.split("-")
                    val start = sStr.toInt()
                    val end = eStr.toInt()
                    val slice = payload.copyOfRange(start, end + 1)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .header("Content-Range", "bytes $start-$end/${payload.size}")
                        .body(slice.toResponseBody("video/mp4".toMediaType()))
                        .build()
                }
            })
            .build()

        val workDir = File(context.cacheDir, "slice2a_range_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val fallbackCalls = AtomicInteger(0)
        val fastPath = NativeFastPathEngine(
            fallback = countingFallbackEngine(fallbackCalls),
            chunkFetcher = AdaptiveChunkFetcher(
                client = rangeClient,
                minChunkedSizeBytes = 256L,
                maxConnections = 4
            )
        )
        val okRes = fastPath.downloadBlocking(
            context = context,
            url = "https://cdn.example.com/clip.mp4",
            workDir = workDir,
            formatId = "best",
            optsJson = "{}",
            listener = NoOpListener
        )
        assertEquals(0, fallbackCalls.get())
        assertArrayEquals(payload, File(okRes.singlePath).readBytes())

        // 2. HTTP 403 & 429 must immediately fall back to single-stream engine
        for (statusCode in listOf(403, 429)) {
            val blockedClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request()
                    if (req.method == "HEAD") {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Accept-Ranges", "bytes")
                            .header("Content-Length", payload.size.toString())
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(statusCode)
                            .message("Blocked")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    }
                })
                .build()

            val fetcher = AdaptiveChunkFetcher(
                client = blockedClient,
                minChunkedSizeBytes = 256L,
                maxConnections = 4
            )
            val dest = File(workDir, "blocked_$statusCode.mp4")
            val outcome = fetcher.fetch("https://cdn.example.com/clip.mp4", dest)
            assertTrue(outcome is ChunkFetchOutcome.FallbackToSingleStream)
            assertEquals(statusCode, (outcome as ChunkFetchOutcome.FallbackToSingleStream).httpCode)
            assertFalse("Temp file must be deleted on fallback", dest.exists())

            val before = fallbackCalls.get()
            val hybrid = NativeFastPathEngine(
                fallback = countingFallbackEngine(fallbackCalls),
                chunkFetcher = fetcher
            )
            hybrid.downloadBlocking(
                context = context,
                url = "https://cdn.example.com/clip.mp4",
                workDir = workDir,
                formatId = "best",
                optsJson = "{}",
                listener = NoOpListener
            )
            assertEquals(before + 1, fallbackCalls.get())
        }
        workDir.deleteRecursively()
    }

    @Test
    fun sponsorBlock_sha256Prefix4_kAnonymityAndLocalFiltering() {
        val videoId = "dQw4w9WgXcQ"
        val expectedPrefix = SponsorBlockClient.sha256Prefix4(videoId)
        assertEquals(4, expectedPrefix.length)

        var requestedUrl = ""
        val sbClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                requestedUrl = req.url.toString()
                val json = """
                    [
                      {
                        "videoID": "otherVideo1",
                        "segments": [{"UUID": "u0", "category": "sponsor", "actionType": "skip", "segment": [1.0, 5.0]}]
                      },
                      {
                        "videoID": "$videoId",
                        "segments": [
                          {"UUID": "u1", "category": "sponsor", "actionType": "skip", "segment": [10.0, 22.0]},
                          {"UUID": "u2", "category": "intro", "actionType": "skip", "segment": [20.0, 25.0]},
                          {"UUID": "u3", "category": "music_offtopic", "actionType": "skip", "segment": [30.0, 40.0]}
                        ]
                      }
                    ]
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

        val client = SponsorBlockClient(client = sbClient, baseUrl = "https://sponsor.ajay.app")
        val segments = client.fetchSegments("https://www.youtube.com/watch?v=$videoId&si=abc")

        // k-Anonymity: raw video ID must NEVER be sent in the request URL
        assertTrue(requestedUrl.contains("/api/skipSegments/$expectedPrefix"))
        assertFalse(requestedUrl.contains(videoId))

        // Overlapping segments [10..22] + [20..25] merge to [10..25]; unrelated video & category filtered out
        assertEquals(1, segments.size)
        assertEquals(10.0, segments[0].startSec, 0.001)
        assertEquals(25.0, segments[0].endSec, 0.001)
    }

    @Test
    fun enginePackManager_verifyAndActivate_rollsBackToPreviousOrBundledOnFailure() {
        val context: Context = RuntimeEnvironment.getApplication()
        val root = File(context.filesDir, "engine_pack").apply {
            deleteRecursively()
            mkdirs()
        }

        // Case 1: v1 is good, v2 is broken -> rolls back to v1
        File(root, "v1").apply { mkdirs(); File(this, "downloader.py").writeText("# good") }
        File(root, "v2").apply { mkdirs(); File(this, "downloader.py").writeText("# broken") }
        File(root, "previous.version").writeText("v1")
        File(root, "active.version").writeText("v2")

        val res1 = EnginePackManager.verifyAndActivate(context) { dir ->
            dir.name == "v1"
        }
        assertFalse(res1.usedPack)
        assertEquals("v1", res1.activeVersion)
        assertEquals("v2", res1.rolledBackFrom)
        assertEquals("v1", EnginePackManager.activeVersion(context))
        assertEquals("v2", EnginePackManager.failedVersion(context))
        assertFalse(File(root, "v2").exists())

        // Case 2: v1 also fails (no previous left) -> clears to bundled engine (null)
        val res2 = EnginePackManager.verifyAndActivate(context) { _ ->
            throw IllegalStateException("Import crashed")
        }
        assertFalse(res2.usedPack)
        assertNull(res2.activeVersion)
        assertEquals("v1", res2.rolledBackFrom)
        assertNull(EnginePackManager.activeVersion(context))
        assertNull(EnginePackManager.activePackDir(context))

        root.deleteRecursively()
    }

    private fun countingFallbackEngine(counter: AtomicInteger): Engine = object : Engine {
        override suspend fun inspect(context: Context, url: String) = InspectResult(
            url, "Fallback", "", "other", "", 0, false, emptyList(), emptyList()
        )
        override suspend fun playlistInspect(context: Context, url: String, offset: Int, limit: Int) =
            PlaylistInspectResult("Fallback", emptyList(), 0, false, 0)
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
            counter.incrementAndGet()
            return PythonDownloadResult("Fallback", false, "", "", "", "mp4", "", emptyList(), emptyList())
        }
    }

    private object NoOpListener : DownloadProgressListener {
        override fun onProgress(
            percent: Double,
            downloadedBytes: Long,
            totalBytes: Long,
            speedBytesPerSec: Double,
            etaSeconds: Long
        ) = Unit
        override fun isCancelled(): Boolean = false
    }
}
