package com.omnidownloader.app

import java.net.URI

/**
 * Shared strict D-005 URL sanitizer & platform classifier for all external entry points
 * (DowniDrop Ghost Sheet, Quick Settings Tile Clipboard Grab, and Tasker GRAB Intent API).
 */
object ExternalEntrySanitizer {
    const val ACTION_GRAB = "com.omnidownloader.GRAB"
    const val MAX_PAYLOAD_LEN = 2048

    private val BLOCKED_SCHEMES = listOf("javascript:", "file:", "content:", "data:", "intent:")
    private val ALLOWED_FORMATS = setOf("best", "1080p", "720p", "1440p", "4k", "audio", "audio_opus")

    fun sanitizeExternalUrl(raw: String?, maxLength: Int = MAX_PAYLOAD_LEN): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.length > maxLength) return null
        val lower = trimmed.lowercase()
        if (BLOCKED_SCHEMES.any { lower.startsWith(it) }) return null

        val extracted = DowniNativeUtils.extractAndCleanUrl(trimmed) ?: return null
        val uri = runCatching { URI(extracted) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        return extracted
    }

    fun sanitizeFormatId(raw: String?): String {
        val clean = raw?.trim()?.lowercase().orEmpty()
        return if (clean in ALLOWED_FORMATS) clean else "best"
    }

    fun detectPlatform(url: String): String {
        val lower = url.lowercase()
        return when {
            "youtube.com" in lower || "youtu.be" in lower -> "youtube"
            "instagram.com" in lower -> "instagram"
            "tiktok.com" in lower -> "tiktok"
            "twitter.com" in lower || "x.com" in lower -> "twitter"
            "facebook.com" in lower || "fb.watch" in lower -> "facebook"
            else -> "other"
        }
    }

    fun platformLabel(platform: String): String = when (platform) {
        "youtube" -> "YouTube"
        "instagram" -> "Instagram"
        "tiktok" -> "TikTok"
        "twitter" -> "X"
        "facebook" -> "Facebook"
        else -> "Media"
    }
}
