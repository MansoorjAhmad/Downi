package com.omnidownloader.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class QuickPreview(
    val title: String = "",
    val thumbnailUrl: String = "",
    val author: String = ""
)

/**
 * Lightweight, zero-cookie, zero-Python metadata peek for instant
 * thumbnail + title display on the Spatial Glass card when a link is sensed.
 */
object QuickMetadataPeek {
    private val cache = ConcurrentHashMap<String, QuickPreview>()

    private val YT_ID_REGEX = Regex(
        """(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|embed/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})"""
    )

    fun extractYouTubeId(url: String): String? =
        YT_ID_REGEX.find(url)?.groupValues?.getOrNull(1)

    suspend fun fetch(url: String): QuickPreview = withContext(Dispatchers.IO) {
        cache[url]?.let { return@withContext it }

        val ytId = extractYouTubeId(url)
        val result = when {
            ytId != null -> {
                val thumb = "https://i.ytimg.com/vi/$ytId/hqdefault.jpg"
                val oembed = fetchOembed("https://www.youtube.com/oembed?format=json&url=", url)
                QuickPreview(
                    title = oembed?.title.orEmpty(),
                    thumbnailUrl = oembed?.thumbnailUrl?.ifBlank { thumb } ?: thumb,
                    author = oembed?.author.orEmpty()
                )
            }
            "tiktok.com" in url.lowercase() -> {
                fetchOembed("https://www.tiktok.com/oembed?url=", url)
                    ?: fetchOpenGraph(url)
            }
            else -> fetchOpenGraph(url)
        }

        if (result.thumbnailUrl.isNotBlank() || result.title.isNotBlank()) {
            cache[url] = result
        }
        result
    }

    private fun fetchOembed(endpointPrefix: String, targetUrl: String): QuickPreview? {
        return runCatching {
            val encoded = URLEncoder.encode(targetUrl, "UTF-8")
            val conn = (URL("$endpointPrefix$encoded").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2200
                readTimeout = 2200
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                QuickPreview(
                    title = json.optString("title").trim(),
                    thumbnailUrl = json.optString("thumbnail_url").trim(),
                    author = json.optString("author_name").trim()
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun fetchOpenGraph(targetUrl: String): QuickPreview {
        return runCatching {
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 2400
                readTimeout = 2400
                instanceFollowRedirects = true
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
                )
            }
            try {
                if (conn.responseCode !in 200..299) return QuickPreview()
                val buf = CharArray(32_768)
                val read = conn.inputStream.bufferedReader().use { reader ->
                    var total = 0
                    while (total < buf.size) {
                        val n = reader.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    String(buf, 0, total)
                }
                val img = extractMeta(read, "og:image")
                    ?: extractMeta(read, "twitter:image")
                    ?: ""
                val title = extractMeta(read, "og:title")
                    ?: extractMeta(read, "twitter:title")
                    ?: ""
                QuickPreview(title = decodeHtmlEntities(title), thumbnailUrl = img)
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(QuickPreview())
    }

    private fun extractMeta(html: String, key: String): String? {
        val p1 = Regex(
            """<meta[^>]+(?:property|name)=["']${Regex.escape(key)}["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        p1.find(html)?.groupValues?.getOrNull(1)?.let { return it.trim() }
        val p2 = Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']${Regex.escape(key)}["']""",
            RegexOption.IGNORE_CASE
        )
        return p2.find(html)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun decodeHtmlEntities(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
}
