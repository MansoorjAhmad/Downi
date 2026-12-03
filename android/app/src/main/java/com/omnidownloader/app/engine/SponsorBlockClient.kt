package com.omnidownloader.app.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class SponsorSegment(
    val uuid: String,
    val category: String,
    val actionType: String,
    val startSec: Double,
    val endSec: Double
) {
    val durationSec: Double get() = (endSec - startSec).coerceAtLeast(0.0)
}

/**
 * Privacy-preserving SponsorBlock client (D-005 + Guardrail #3).
 * Uses k-Anonymity SHA-256 4-hex-char prefix lookup so raw YouTube video IDs
 * are never transmitted externally.
 */
class SponsorBlockClient(
    private val client: OkHttpClient = defaultClient(),
    private val baseUrl: String = "https://sponsor.ajay.app"
) {
    companion object {
        val DEFAULT_CATEGORIES = listOf("sponsor", "intro", "outro", "selfpromo", "interaction")
        private val YT_ID_REGEX = Regex(
            """(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|embed/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})"""
        )

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        fun extractYouTubeVideoId(url: String): String? =
            YT_ID_REGEX.find(url)?.groupValues?.getOrNull(1)

        fun sha256Prefix4(videoId: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(videoId.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
            return hex.substring(0, 4)
        }

        internal fun parseSegmentsForVideo(
            jsonBody: String,
            targetVideoId: String,
            allowedCategories: Set<String> = DEFAULT_CATEGORIES.toSet()
        ): List<SponsorSegment> {
            val root = runCatching { JSONArray(jsonBody) }.getOrNull() ?: return emptyList()
            val raw = mutableListOf<SponsorSegment>()
            for (i in 0 until root.length()) {
                val item = root.optJSONObject(i) ?: continue
                if (item.optString("videoID") != targetVideoId) continue
                val segs = item.optJSONArray("segments") ?: continue
                for (j in 0 until segs.length()) {
                    val seg = segs.optJSONObject(j) ?: continue
                    val cat = seg.optString("category", "")
                    if (cat !in allowedCategories) continue
                    val action = seg.optString("actionType", "skip")
                    if (action != "skip") continue
                    val bounds = seg.optJSONArray("segment") ?: continue
                    if (bounds.length() < 2) continue
                    val start = bounds.optDouble(0, -1.0)
                    val end = bounds.optDouble(1, -1.0)
                    if (start < 0.0 || end <= start) continue
                    raw.add(
                        SponsorSegment(
                            uuid = seg.optString("UUID", ""),
                            category = cat,
                            actionType = action,
                            startSec = start,
                            endSec = end
                        )
                    )
                }
            }
            return mergeOverlapping(raw)
        }

        private fun mergeOverlapping(segments: List<SponsorSegment>): List<SponsorSegment> {
            if (segments.size <= 1) return segments
            val sorted = segments.sortedBy { it.startSec }
            val merged = mutableListOf<SponsorSegment>()
            for (seg in sorted) {
                val last = merged.lastOrNull()
                if (last != null && seg.startSec <= last.endSec) {
                    merged[merged.lastIndex] = last.copy(endSec = maxOf(last.endSec, seg.endSec))
                } else {
                    merged.add(seg)
                }
            }
            return merged
        }
    }

    fun fetchSegments(
        videoUrlOrId: String,
        categories: List<String> = DEFAULT_CATEGORIES
    ): List<SponsorSegment> {
        val videoId = if (videoUrlOrId.length == 11 && !videoUrlOrId.contains('/')) {
            videoUrlOrId
        } else {
            extractYouTubeVideoId(videoUrlOrId) ?: return emptyList()
        }

        val prefix = sha256Prefix4(videoId)
        val catsParam = categories.joinToString(prefix = "[\"", postfix = "\"]", separator = "\",\"")
        val endpoint = "${baseUrl.trimEnd('/')}/api/skipSegments/$prefix?categories=$catsParam"

        val req = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/json")
            .build()

        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                parseSegmentsForVideo(body, videoId, categories.toSet())
            }
        }.getOrDefault(emptyList())
    }
}
