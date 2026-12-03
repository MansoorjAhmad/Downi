package com.omnidownloader.app.engine

/**
 * v4.2.0 Context-aware Shield Advisor.
 * Evaluates (platform, isAudio, durationSec, heightPx) to produce a 1-line
 * recommendation chip without silently overriding D-003 opt-in settings.
 */
object ShieldAdvisor {

    data class ShieldRecommendation(
        val recommendedTier: ShieldTier,
        val chipText: String,
        val estimatedUltraSec: Int?
    )

    fun estimateUltraPassSeconds(durationSec: Long, heightPx: Int): Int {
        val dur = durationSec.coerceAtLeast(5L)
        val resFactor = when {
            heightPx >= 2160 -> 0.28
            heightPx >= 1440 -> 0.16
            heightPx >= 1080 -> 0.09
            else -> 0.05
        }
        return (dur * resFactor).toInt().coerceAtLeast(2)
    }

    fun recommend(
        platform: String,
        isAudio: Boolean,
        durationSec: Long,
        heightPx: Int
    ): ShieldRecommendation {
        if (isAudio) {
            return ShieldRecommendation(
                recommendedTier = ShieldTier.STANDARD_S2_PLUS,
                chipText = "S2+ Lossless · Instant Tag & Header Purge",
                estimatedUltraSec = null
            )
        }

        val estSec = estimateUltraPassSeconds(durationSec, heightPx)
        val normPlatform = platform.trim().lowercase()
        val isShortForm = normPlatform in setOf("tiktok", "instagram", "twitter") ||
            (durationSec in 1L..180L)

        return if (isShortForm && durationSec <= 180L) {
            ShieldRecommendation(
                recommendedTier = ShieldTier.DEEP_ULTRA,
                chipText = "Deep Ultra recommended (~${estSec}s GPU)",
                estimatedUltraSec = estSec
            )
        } else {
            val resTag = if (heightPx >= 2160) "4K" else if (heightPx > 0) "${heightPx}p" else "HD"
            ShieldRecommendation(
                recommendedTier = ShieldTier.STANDARD_S2_PLUS,
                chipText = "S2+ Lossless · $resTag in <0.5s (Ultra ~${estSec}s)",
                estimatedUltraSec = estSec
            )
        }
    }
}
