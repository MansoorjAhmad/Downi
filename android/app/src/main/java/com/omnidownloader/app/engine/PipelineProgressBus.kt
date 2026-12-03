package com.omnidownloader.app.engine

import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.data.DownloadJobEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.net.URI

sealed interface PipelinePhase {
    data object Resolving : PipelinePhase
    data class Fetching(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val etaSec: Int
    ) : PipelinePhase
    data class MuxingAndTrimming(val label: String) : PipelinePhase
    data class ShieldingS2(val stepLabel: String) : PipelinePhase
    data class ShieldingUltra(val percent: Int, val etaSec: Int) : PipelinePhase
    data object VerifyingD003 : PipelinePhase
    data class Completed(val tier: ShieldTier, val sha256Prefix: String) : PipelinePhase
    data class Failed(val stage: String, val reason: String, val diagnosticBundle: String) : PipelinePhase
}

data class PipelineProgressState(
    val jobId: String,
    val title: String,
    val phase: PipelinePhase,
    val overallPercent: Int,
    val shieldEnabled: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    /** Step index within 4 steps (Shield ON) or 3 steps (Shield OFF: Fetch -> Mux -> Verify). */
    val stepIndex: Int
        get() = when (phase) {
            is PipelinePhase.Resolving, is PipelinePhase.Fetching -> 1
            is PipelinePhase.MuxingAndTrimming -> 2
            is PipelinePhase.ShieldingS2, is PipelinePhase.ShieldingUltra -> if (shieldEnabled) 3 else 2
            is PipelinePhase.VerifyingD003, is PipelinePhase.Completed -> if (shieldEnabled) 4 else 3
            is PipelinePhase.Failed -> 0
        }

    fun notificationHeader(): String {
        val shortTitle = title.ifBlank { "Media" }.take(34)
        val total = if (shieldEnabled) 4 else 3
        val verifyStep = total
        return when (val p = phase) {
            is PipelinePhase.Resolving -> "[1/$total] Resolving · $shortTitle"
            is PipelinePhase.Fetching -> "[1/$total] Fetching · $shortTitle"
            is PipelinePhase.MuxingAndTrimming -> "[2/$total] ${p.label} · $shortTitle"
            is PipelinePhase.ShieldingS2 -> "[3/$total] Standard S2+ · $shortTitle"
            is PipelinePhase.ShieldingUltra -> "[3/$total] Deep Ultra · $shortTitle"
            is PipelinePhase.VerifyingD003 -> "[$verifyStep/$total] D-003 Verified · $shortTitle"
            is PipelinePhase.Completed -> "[$verifyStep/$total] Saved (${p.tier.displayLabel})"
            is PipelinePhase.Failed -> "Failed at ${p.stage}"
        }
    }

    fun notificationSubtext(): String = when (val p = phase) {
        is PipelinePhase.Resolving -> "Connecting without cookies or JS…"
        is PipelinePhase.Fetching -> {
            val parts = mutableListOf<String>()
            if (p.totalBytes > 0L) {
                parts.add("${DowniNativeUtils.formatBytes(p.downloadedBytes)} / ${DowniNativeUtils.formatBytes(p.totalBytes)}")
            } else if (p.downloadedBytes > 0L) {
                parts.add(DowniNativeUtils.formatBytes(p.downloadedBytes))
            }
            val spd = DowniNativeUtils.formatSpeed(p.speedBytesPerSec.toDouble())
            if (spd.isNotBlank()) parts.add(spd)
            val eta = DowniNativeUtils.formatEta(p.etaSec.toLong())
            if (eta.isNotBlank()) parts.add(eta)
            parts.joinToString(" · ").ifBlank { "Resolving stream…" }
        }
        is PipelinePhase.MuxingAndTrimming -> "Lossless container mux & trim"
        is PipelinePhase.ShieldingS2 -> "Purging C2PA / XMP / SEI · 0 frames re-encoded"
        is PipelinePhase.ShieldingUltra -> {
            val eta = if (p.etaSec > 0) " · ~${p.etaSec}s" else ""
            "GPU Shader + PCM · ${p.percent}%$eta"
        }
        is PipelinePhase.VerifyingD003 -> "Validating tracks & duration…"
        is PipelinePhase.Completed -> "SHA ${p.sha256Prefix} · Saved to Vault"
        is PipelinePhase.Failed -> p.reason
    }
}

/**
 * Single source of truth for multi-phase Download + Shield progress across:
 * 1) DowniDownloadService notifications (350ms throttled)
 * 2) QueueScreen 4-node micro-stepper
 * 3) HistoryScreen post-download Vault escalation overlay
 */
object PipelineProgressBus {
    const val NOTIFICATION_THROTTLE_MS = 350L
    const val MAX_ACTIVE_ENTRIES = 64

    private val _states = MutableStateFlow<Map<String, PipelineProgressState>>(emptyMap())
    val states: StateFlow<Map<String, PipelineProgressState>> = _states.asStateFlow()

    fun emit(
        jobId: String,
        title: String,
        phase: PipelinePhase,
        overallPercent: Int,
        shieldEnabled: Boolean = true
    ) {
        if (jobId.isBlank()) return
        if (phase is PipelinePhase.Completed || phase is PipelinePhase.Failed) {
            clear(jobId)
            return
        }
        val next = PipelineProgressState(
            jobId = jobId,
            title = title,
            phase = phase,
            overallPercent = overallPercent.coerceIn(0, 100),
            shieldEnabled = shieldEnabled,
            updatedAtMs = System.currentTimeMillis()
        )
        _states.update { current ->
            val updated = current.toMutableMap()
            updated[jobId] = next
            if (updated.size > MAX_ACTIVE_ENTRIES) {
                val oldestKey = updated.entries.minByOrNull { it.value.updatedAtMs }?.key
                if (oldestKey != null && oldestKey != jobId) {
                    updated.remove(oldestKey)
                }
            }
            updated
        }
    }

    fun clear(jobId: String) {
        if (jobId.isBlank()) return
        _states.update { it - jobId }
    }

    fun clearAll() {
        _states.value = emptyMap()
    }

    fun shouldPostNotification(
        lastPostedMs: Long,
        nowMs: Long,
        phaseChanged: Boolean,
        isTerminal: Boolean
    ): Boolean {
        if (phaseChanged || isTerminal || lastPostedMs <= 0L) return true
        return (nowMs - lastPostedMs) >= NOTIFICATION_THROTTLE_MS
    }

    fun buildSanitizedDiagnostic(job: DownloadJobEntity): String {
        val host = runCatching { URI(job.url).host.orEmpty() }.getOrDefault("")
        return JSONObject().apply {
            put("platform", job.platform)
            put("host", host)
            put("formatId", job.formatId)
            put("shieldTier", job.shieldTier)
            put("failedStage", job.status.name)
            put("errorCause", job.errorCause.ifBlank { "unknown" })
            put("statusText", job.statusText)
        }.toString(2)
    }
}
