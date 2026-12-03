package com.omnidownloader.app.engine

import org.json.JSONArray
import org.json.JSONObject

enum class ShieldTier(val id: String, val displayLabel: String) {
    NONE("none", "Standard Save"),
    STANDARD_S2_PLUS("standard", "Standard S2+"),
    DEEP_ULTRA("deep", "Deep Ultra");

    companion object {
        fun fromId(raw: String?): ShieldTier = when (raw?.trim()?.lowercase()) {
            "deep", "deep_ultra", "ultra" -> DEEP_ULTRA
            "none", "off" -> NONE
            else -> STANDARD_S2_PLUS
        }
    }
}

/**
 * D-003 Honest Before-vs-After sanitization receipt persisted in Room.
 * Records only operations actually executed on the media file.
 */
data class ShieldReceipt(
    val tier: ShieldTier,
    val pipelinePath: String,
    val bitstreamMode: String,
    val strippedItems: List<String>,
    val beforeBytes: Long,
    val afterBytes: Long,
    val beforeSha256Prefix: String,
    val afterSha256Prefix: String,
    val durationDeltaMs: Long,
    val elapsedMs: Long
) {
    fun toJson(): String = JSONObject().apply {
        put("tier", tier.id)
        put("pipelinePath", pipelinePath)
        put("bitstreamMode", bitstreamMode)
        put("strippedItems", JSONArray(strippedItems))
        put("beforeBytes", beforeBytes)
        put("afterBytes", afterBytes)
        put("beforeSha256Prefix", beforeSha256Prefix)
        put("afterSha256Prefix", afterSha256Prefix)
        put("durationDeltaMs", durationDeltaMs)
        put("elapsedMs", elapsedMs)
    }.toString()

    companion object {
        fun fromJson(raw: String?): ShieldReceipt? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val itemsArr = obj.optJSONArray("strippedItems") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until itemsArr.length()) {
                        val s = itemsArr.optString(i, "")
                        if (s.isNotBlank()) add(s)
                    }
                }
                ShieldReceipt(
                    tier = ShieldTier.fromId(obj.optString("tier")),
                    pipelinePath = obj.optString("pipelinePath", ""),
                    bitstreamMode = obj.optString("bitstreamMode", ""),
                    strippedItems = items,
                    beforeBytes = obj.optLong("beforeBytes", 0L),
                    afterBytes = obj.optLong("afterBytes", 0L),
                    beforeSha256Prefix = obj.optString("beforeSha256Prefix", ""),
                    afterSha256Prefix = obj.optString("afterSha256Prefix", ""),
                    durationDeltaMs = obj.optLong("durationDeltaMs", 0L),
                    elapsedMs = obj.optLong("elapsedMs", 0L)
                )
            }.getOrNull()
        }
    }
}
