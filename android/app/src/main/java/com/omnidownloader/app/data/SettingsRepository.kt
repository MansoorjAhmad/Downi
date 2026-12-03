package com.omnidownloader.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.omnidownloader.app.DowniNativeUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.downiDataStore by preferencesDataStore(name = "downi_prefs")

data class AppSettings(
    val autoUnique: Boolean = true,
    val shieldTier: String = "standard",
    val clipboardDetect: Boolean = true,
    val oneTapQuality: String = "best",
    val saveTreeUri: String = "",
    val saveTreeLabel: String = "Gallery / Movies & Music",
    val platformQualityMap: Map<String, String> = emptyMap(),
    val platformShieldMap: Map<String, String> = emptyMap(),
    val metricsOptIn: Boolean = false,
    val onboardingDismissed: Boolean = false,
    val lastSeenVersionCode: Int = 0,
    val loaded: Boolean = false
) {
    fun qualityForPlatform(platform: String): String {
        val key = platform.trim().lowercase()
        return platformQualityMap[key]?.takeIf { it.isNotBlank() } ?: oneTapQuality
    }

    fun shieldTierForPlatform(platform: String): String {
        val key = platform.trim().lowercase()
        return platformShieldMap[key]?.takeIf { it.isNotBlank() } ?: shieldTier
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_UNIQUE = booleanPreferencesKey("auto_unique")
        val SHIELD_TIER = stringPreferencesKey("shield_tier")
        val CLIPBOARD_DETECT = booleanPreferencesKey("clipboard_detect")
        val ONE_TAP_QUALITY = stringPreferencesKey("one_tap_quality")
        val SAVE_TREE_URI = stringPreferencesKey("save_tree_uri")
        val SAVE_TREE_LABEL = stringPreferencesKey("save_tree_label")
        val PLATFORM_QUALITY_JSON = stringPreferencesKey("platform_quality_json")
        val PLATFORM_SHIELD_JSON = stringPreferencesKey("platform_shield_json")
        val COOLDOWN_UNTIL_JSON = stringPreferencesKey("cooldown_until_json")
        val METRICS_OPT_IN = booleanPreferencesKey("metrics_opt_in")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val LAST_SEEN_VERSION_CODE = intPreferencesKey("last_seen_version_code")
    }

    val settings: Flow<AppSettings> = context.downiDataStore.data.map { prefs ->
        AppSettings(
            autoUnique = prefs[Keys.AUTO_UNIQUE] ?: true,
            shieldTier = DowniNativeUtils.normalizeShieldTier(prefs[Keys.SHIELD_TIER] ?: "standard"),
            clipboardDetect = prefs[Keys.CLIPBOARD_DETECT] ?: true,
            oneTapQuality = prefs[Keys.ONE_TAP_QUALITY] ?: "best",
            saveTreeUri = prefs[Keys.SAVE_TREE_URI] ?: "",
            saveTreeLabel = prefs[Keys.SAVE_TREE_LABEL] ?: "Gallery / Movies & Music",
            platformQualityMap = parseMap(prefs[Keys.PLATFORM_QUALITY_JSON].orEmpty()),
            platformShieldMap = parseMap(prefs[Keys.PLATFORM_SHIELD_JSON].orEmpty()),
            metricsOptIn = prefs[Keys.METRICS_OPT_IN] ?: false,
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
            lastSeenVersionCode = prefs[Keys.LAST_SEEN_VERSION_CODE] ?: 0,
            loaded = true
        )
    }

    private fun parseMap(raw: String): Map<String, String> {
        if (raw.isBlank() || raw == "{}") return emptyMap()
        return raw.split('\n')
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null
                else line.substring(0, idx).trim().lowercase() to line.substring(idx + 1).trim()
            }
            .toMap()
    }

    private fun serializeMap(map: Map<String, String>): String =
        map.entries.joinToString("\n") { "${it.key}=${it.value}" }

    suspend fun current(): AppSettings = settings.first()

    /** Q5: rate-limit cooldowns survive process death. */
    suspend fun cooldowns(): Map<String, Long> {
        val raw = context.downiDataStore.data.first()[Keys.COOLDOWN_UNTIL_JSON].orEmpty()
        return parseMap(raw).mapValues { (_, value) -> value.toLongOrNull() ?: 0L }
            .filterValues { it > System.currentTimeMillis() }
    }

    suspend fun setCooldownUntil(platform: String, untilMs: Long) {
        if (platform.isBlank()) return
        context.downiDataStore.edit { prefs ->
            val map = parseMap(prefs[Keys.COOLDOWN_UNTIL_JSON].orEmpty()).toMutableMap()
            val key = platform.trim().lowercase()
            if (untilMs <= System.currentTimeMillis()) {
                map.remove(key)
            } else {
                map[key] = untilMs.toString()
            }
            prefs[Keys.COOLDOWN_UNTIL_JSON] = serializeMap(map)
        }
    }

    suspend fun setMetricsOptIn(enabled: Boolean) {
        context.downiDataStore.edit { it[Keys.METRICS_OPT_IN] = enabled }
        if (!enabled) LocalMetrics.clear()
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.downiDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setLastSeenVersionCode(versionCode: Int) {
        context.downiDataStore.edit { it[Keys.LAST_SEEN_VERSION_CODE] = versionCode }
    }

    suspend fun setPlatformShield(platform: String, tier: String) {
        if (platform.isBlank()) return
        context.downiDataStore.edit { prefs ->
            val map = parseMap(prefs[Keys.PLATFORM_SHIELD_JSON].orEmpty()).toMutableMap()
            val key = platform.trim().lowercase()
            if (tier.isBlank()) {
                map.remove(key)
            } else {
                map[key] = DowniNativeUtils.normalizeShieldTier(tier)
            }
            prefs[Keys.PLATFORM_SHIELD_JSON] = serializeMap(map)
        }
    }

    suspend fun setAutoUnique(enabled: Boolean) {
        context.downiDataStore.edit { it[Keys.AUTO_UNIQUE] = enabled }
    }

    suspend fun setShieldTier(tier: String) {
        context.downiDataStore.edit {
            it[Keys.SHIELD_TIER] = DowniNativeUtils.normalizeShieldTier(tier)
        }
    }

    suspend fun setClipboardDetect(enabled: Boolean) {
        context.downiDataStore.edit { it[Keys.CLIPBOARD_DETECT] = enabled }
    }

    suspend fun setOneTapQuality(quality: String) {
        context.downiDataStore.edit { it[Keys.ONE_TAP_QUALITY] = quality.ifBlank { "best" } }
    }

    suspend fun rememberPlatformQuality(platform: String, quality: String) {
        if (platform.isBlank() || quality.isBlank()) return
        context.downiDataStore.edit { prefs ->
            val map = parseMap(prefs[Keys.PLATFORM_QUALITY_JSON].orEmpty()).toMutableMap()
            map[platform.trim().lowercase()] = quality.trim()
            prefs[Keys.PLATFORM_QUALITY_JSON] = serializeMap(map)
        }
    }

    suspend fun setSaveFolder(uri: String, label: String) {
        context.downiDataStore.edit {
            it[Keys.SAVE_TREE_URI] = uri
            it[Keys.SAVE_TREE_LABEL] = label.ifBlank { "Custom folder" }
        }
        context.getSharedPreferences(DowniNativeUtils.PREFS_SETTINGS, Context.MODE_PRIVATE)
            .edit().putString("treeUri", uri).apply()
    }

    suspend fun clearSaveFolder() {
        context.downiDataStore.edit {
            it.remove(Keys.SAVE_TREE_URI)
            it.remove(Keys.SAVE_TREE_LABEL)
        }
        context.getSharedPreferences(DowniNativeUtils.PREFS_SETTINGS, Context.MODE_PRIVATE)
            .edit().remove("treeUri").apply()
    }
}
