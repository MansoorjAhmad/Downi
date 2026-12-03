package com.omnidownloader.app.engine

import android.content.Context
import com.omnidownloader.app.DownloadProgressListener
import java.io.File
import java.net.URI

/**
 * 2A: Hybrid Native Kotlin Fast-Path + Adaptive Chunked Acceleration + PythonEngine fallback.
 * Direct/unthrottled media URLs are fetched via AdaptiveChunkFetcher; any 403, 429,
 * non-range server, or extractor URL seamlessly falls back to single-stream yt-dlp.
 */
class NativeFastPathEngine(
    private val fallback: Engine = PythonEngine,
    private val chunkFetcher: AdaptiveChunkFetcher = AdaptiveChunkFetcher()
) : Engine {

    companion object {
        private val DIRECT_EXTS = setOf("mp4", "m4a", "webm", "mp3", "mov")

        internal fun directExtensionOrNull(url: String): String? {
            val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("")
            val dot = path.lastIndexOf('.')
            if (dot < 0 || dot == path.length - 1) return null
            val ext = path.substring(dot + 1).lowercase()
            return if (ext in DIRECT_EXTS) ext else null
        }
    }

    override suspend fun inspect(context: Context, url: String): InspectResult =
        fallback.inspect(context, url)

    override suspend fun playlistInspect(
        context: Context,
        url: String,
        offset: Int,
        limit: Int
    ): PlaylistInspectResult = fallback.playlistInspect(context, url, offset, limit)

    override suspend fun engineInfo(context: Context): EngineInfo =
        fallback.engineInfo(context)

    override suspend fun diagnose(context: Context): List<DiagCheck> =
        fallback.diagnose(context)

    override suspend fun clearCaches() =
        fallback.clearCaches()

    override fun downloadBlocking(
        context: Context,
        url: String,
        workDir: File,
        formatId: String,
        optsJson: String,
        listener: DownloadProgressListener
    ): PythonDownloadResult {
        val directExt = directExtensionOrNull(url)
        if (directExt != null) {
            workDir.mkdirs()
            val outFile = File(workDir, "fastpath_${System.currentTimeMillis()}.$directExt")
            when (val outcome = chunkFetcher.fetch(url, outFile, listener = listener)) {
                is ChunkFetchOutcome.Success -> {
                    val title = runCatching {
                        URI(url).path.substringAfterLast('/').substringBeforeLast('.')
                    }.getOrDefault("Media").ifBlank { "Media" }
                    return PythonDownloadResult(
                        title = title,
                        merge = false,
                        videoPath = "",
                        audioPath = "",
                        singlePath = outcome.file.absolutePath,
                        ext = directExt,
                        thumbnailUrl = "",
                        subtitlePaths = emptyList()
                    )
                }
                ChunkFetchOutcome.Cancelled -> {
                    throw RuntimeException("[cause:cancelled] Cancelled by user")
                }
                is ChunkFetchOutcome.FallbackToSingleStream -> {
                    // Guardrail #4: immediately fall back to single-stream yt-dlp
                    // without classifying a platform cooldown on chunked 403/429.
                }
            }
        }
        return fallback.downloadBlocking(context, url, workDir, formatId, optsJson, listener)
    }
}
