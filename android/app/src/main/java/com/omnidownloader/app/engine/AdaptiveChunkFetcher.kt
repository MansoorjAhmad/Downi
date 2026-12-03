package com.omnidownloader.app.engine

import com.omnidownloader.app.DownloadProgressListener
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

sealed interface ChunkFetchOutcome {
    data class Success(val file: File, val bytesWritten: Long) : ChunkFetchOutcome
    data class FallbackToSingleStream(val reason: String, val httpCode: Int = 0) : ChunkFetchOutcome
    data object Cancelled : ChunkFetchOutcome
}

/**
 * Adaptive multi-connection HTTP range fetcher for direct/unthrottled streams.
 * Strictly D-001 compliant: writes to a single-shot destination file (never .part
 * resume) and deletes partial bytes on cancellation or fallback.
 *
 * Guardrail #4: On any 403, 429, or non-range response, immediately falls back to
 * single-stream yt-dlp without classifying a platform cooldown.
 */
class AdaptiveChunkFetcher(
    private val client: OkHttpClient = defaultClient(),
    private val minChunkedSizeBytes: Long = DEFAULT_MIN_CHUNKED_BYTES,
    private val maxConnections: Int = DEFAULT_MAX_CONNECTIONS
) {
    companion object {
        const val DEFAULT_MIN_CHUNKED_BYTES = 2L * 1024L * 1024L
        const val DEFAULT_MAX_CONNECTIONS = 4

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun fetch(
        url: String,
        destFile: File,
        headers: Map<String, String> = emptyMap(),
        listener: DownloadProgressListener? = null
    ): ChunkFetchOutcome {
        if (listener?.isCancelled() == true) return ChunkFetchOutcome.Cancelled

        val probe = probeRangeSupport(url, headers)
        if (probe is ProbeResult.Fallback) {
            return ChunkFetchOutcome.FallbackToSingleStream(probe.reason, probe.httpCode)
        }
        val info = probe as ProbeResult.Ready
        if (info.contentLength < minChunkedSizeBytes || maxConnections <= 1) {
            return ChunkFetchOutcome.FallbackToSingleStream("Stream below chunked threshold")
        }

        destFile.parentFile?.mkdirs()
        if (destFile.exists()) destFile.delete()

        val total = info.contentLength
        val workers = maxConnections.coerceIn(2, 6)
        val chunkSize = (total + workers - 1) / workers
        val downloaded = AtomicLong(0L)
        val startMs = System.currentTimeMillis()
        val fallbackCode = AtomicInteger(0)
        val fallbackReason = AtomicBoolean(false)
        val activeCalls = CopyOnWriteArrayList<Call>()
        var succeeded = false

        return try {
            RandomAccessFile(destFile, "rw").use { raf ->
                raf.setLength(total)
            }

            val pool = Executors.newFixedThreadPool(workers)
            try {
                val tasks = (0 until workers).mapNotNull { idx ->
                    val start = idx * chunkSize
                    if (start >= total) return@mapNotNull null
                    val end = minOf(total - 1, start + chunkSize - 1)
                    Callable<Unit> {
                        downloadChunk(
                            url = url,
                            destFile = destFile,
                            start = start,
                            end = end,
                            total = total,
                            startMs = startMs,
                            headers = headers,
                            downloaded = downloaded,
                            fallbackCode = fallbackCode,
                            fallbackFlag = fallbackReason,
                            activeCalls = activeCalls,
                            listener = listener
                        )
                    }
                }
                val futures = tasks.map { pool.submit(it) }
                for (f in futures) {
                    if (fallbackReason.get() || listener?.isCancelled() == true) {
                        activeCalls.forEach { runCatching { it.cancel() } }
                        futures.forEach { it.cancel(true) }
                        break
                    }
                    f.get()
                }
            } finally {
                activeCalls.forEach { runCatching { it.cancel() } }
                pool.shutdownNow()
            }

            if (listener?.isCancelled() == true) {
                return ChunkFetchOutcome.Cancelled
            }
            if (fallbackReason.get() || downloaded.get() != total) {
                val code = fallbackCode.get()
                val reason = if (code == 403 || code == 429) {
                    "HTTP $code on chunked range; falling back to single-stream"
                } else {
                    "Incomplete chunked transfer (${downloaded.get()}/$total)"
                }
                return ChunkFetchOutcome.FallbackToSingleStream(reason, code)
            }
            succeeded = true
            ChunkFetchOutcome.Success(destFile, total)
        } catch (t: Throwable) {
            if (listener?.isCancelled() == true) {
                ChunkFetchOutcome.Cancelled
            } else {
                ChunkFetchOutcome.FallbackToSingleStream(
                    t.message ?: "Chunked fetch failed",
                    fallbackCode.get()
                )
            }
        } finally {
            if (!succeeded) {
                runCatching { destFile.delete() }
            }
        }
    }

    private sealed interface ProbeResult {
        data class Ready(val contentLength: Long) : ProbeResult
        data class Fallback(val reason: String, val httpCode: Int = 0) : ProbeResult
    }

    private fun probeRangeSupport(url: String, headers: Map<String, String>): ProbeResult {
        val reqBuilder = Request.Builder().url(url).head()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429) {
                    return ProbeResult.Fallback("HTTP ${resp.code} on HEAD probe", resp.code)
                }
                if (!resp.isSuccessful) {
                    return ProbeResult.Fallback("HTTP ${resp.code} on HEAD probe", resp.code)
                }
                val acceptRanges = resp.header("Accept-Ranges").orEmpty()
                val length = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                if (!acceptRanges.equals("bytes", ignoreCase = true) || length <= 0L) {
                    return ProbeResult.Fallback("Server does not advertise byte-range support")
                }
                ProbeResult.Ready(length)
            }
        } catch (t: Throwable) {
            ProbeResult.Fallback(t.message ?: "HEAD probe failed")
        }
    }

    private fun downloadChunk(
        url: String,
        destFile: File,
        start: Long,
        end: Long,
        total: Long,
        startMs: Long,
        headers: Map<String, String>,
        downloaded: AtomicLong,
        fallbackCode: AtomicInteger,
        fallbackFlag: AtomicBoolean,
        activeCalls: CopyOnWriteArrayList<Call>,
        listener: DownloadProgressListener?
    ) {
        if (fallbackFlag.get() || listener?.isCancelled() == true) return
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Range", "bytes=$start-$end")
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        val call = client.newCall(reqBuilder.build())
        activeCalls.add(call)
        try {
            call.execute().use { resp ->
                if (resp.code == 403 || resp.code == 429) {
                    fallbackCode.compareAndSet(0, resp.code)
                    fallbackFlag.set(true)
                    activeCalls.forEach { if (it !== call) runCatching { it.cancel() } }
                    return
                }
                if (resp.code != 206) {
                    fallbackCode.compareAndSet(0, resp.code)
                    fallbackFlag.set(true)
                    activeCalls.forEach { if (it !== call) runCatching { it.cancel() } }
                    return
                }
                val body = resp.body ?: run {
                    fallbackFlag.set(true)
                    return
                }
                val expectedChunkLen = end - start + 1
                var chunkWritten = 0L
                val buf = ByteArray(16 * 1024)
                RandomAccessFile(destFile, "rw").use { raf ->
                    raf.seek(start)
                    body.byteStream().use { input ->
                        while (true) {
                            if (fallbackFlag.get() || listener?.isCancelled() == true) return
                            val n = input.read(buf)
                            if (n <= 0) break
                            raf.write(buf, 0, n)
                            chunkWritten += n
                            val totalNow = downloaded.addAndGet(n.toLong())
                            if (listener != null && total > 0L) {
                                val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000.0
                                val speed = totalNow / elapsedSec
                                val eta = if (speed > 0.0) ((total - totalNow) / speed).toLong().coerceAtLeast(0L) else 0L
                                val pct = (totalNow * 95.0) / total
                                listener.onProgress(pct, totalNow, total, speed, eta)
                            }
                        }
                    }
                }
                if (chunkWritten != expectedChunkLen) {
                    fallbackFlag.set(true)
                }
            }
        } finally {
            activeCalls.remove(call)
        }
    }
}
