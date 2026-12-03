package com.omnidownloader.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Opt-in, on-device-only counters. Nothing is uploaded, no analytics SDK is
 * included, and no event is recorded unless the user switches this on in
 * Settings. Used to replace guessed percentages with real ones after release.
 */
object LocalMetrics {
    private const val FILE_NAME = "downi_metrics.jsonl"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun file(): File? = appContext?.let { File(it.filesDir, FILE_NAME) }

    fun record(event: String, detail: String = "") {
        val ctx = appContext ?: return
        scope.launch {
            if (!SettingsRepository(ctx).current().metricsOptIn) return@launch
            val line = JSONObject()
                .put("t", System.currentTimeMillis())
                .put("event", event)
                .put("detail", detail.take(160))
                .toString()
            runCatching { file()?.appendText(line + "\n") }
        }
    }

    suspend fun read(): String = withContext(Dispatchers.IO) {
        runCatching { file()?.takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { file()?.delete() }
    }
}
