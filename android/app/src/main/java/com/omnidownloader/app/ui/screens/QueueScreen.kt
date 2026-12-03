package com.omnidownloader.app.ui.screens

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.engine.PipelinePhase
import com.omnidownloader.app.engine.PipelineProgressBus
import com.omnidownloader.app.engine.PipelineProgressState
import com.omnidownloader.app.ui.components.DowniGlassCard
import com.omnidownloader.app.ui.components.StatusPill
import com.omnidownloader.app.ui.components.pressScale
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun QueueScreen(
    jobs: List<DownloadJobEntity>,
    onCancelJob: (String) -> Unit,
    onCancelAll: () -> Unit,
    onRetry: (DownloadJobEntity) -> Unit,
    onRetryAllFailed: () -> Unit = {},
    onClearFailed: () -> Unit = {},
    onDismissJob: (String) -> Unit,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 0.dp
) {
    val active = jobs.filter { it.status.isActive }
    val failedOrCancelled = jobs.filter { it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED }
    val pipelineStates by PipelineProgressBus.states.collectAsStateWithLifecycle()

    if (active.isEmpty() && failedOrCancelled.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(DowniSpacing.xxl),
            contentAlignment = Alignment.Center
        ) {
            DowniGlassCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(DowniPalette.SurfaceHighlight),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = DowniPalette.Lime,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(Modifier.height(DowniSpacing.md))
                    Text("Queue is clear", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(DowniSpacing.xs))
                    Text(
                        "Paste a link in Grab, or share directly from YouTube, Instagram, or TikTok using DowniDrop.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowniPalette.TextSecondary
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = DowniSpacing.lg,
            top = DowniSpacing.lg,
            end = DowniSpacing.lg,
            bottom = DowniSpacing.lg + bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(DowniSpacing.md)
    ) {
        if (active.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "ACTIVE TRANSFERS · ${active.size}",
                        color = DowniPalette.Cyan,
                        background = DowniPalette.CyanDim,
                        showDot = true
                    )
                    TextButton(onClick = onCancelAll) {
                        Text("Cancel All", color = DowniPalette.Rose)
                    }
                }
            }
            items(active, key = { it.id }) { job ->
                SwipeableQueueCard(
                    actionLabel = "Cancel download",
                    actionColor = DowniPalette.Rose,
                    onSwiped = { onCancelJob(job.id) }
                ) {
                    ActiveJobCard(
                        job = job,
                        pipelineState = pipelineStates[job.id],
                        onCancel = { onCancelJob(job.id) }
                    )
                }
            }
        }

        if (failedOrCancelled.isNotEmpty()) {
            val hasFailed = failedOrCancelled.any { it.status == JobStatus.FAILED }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = DowniSpacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "ISSUES & CANCELLED",
                        style = MaterialTheme.typography.labelMedium,
                        color = DowniPalette.TextSecondary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hasFailed) {
                            TextButton(onClick = onRetryAllFailed) {
                                Text("Retry All", color = DowniPalette.Lime)
                            }
                        }
                        TextButton(onClick = onClearFailed) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                tint = DowniPalette.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", color = DowniPalette.TextSecondary)
                        }
                    }
                }
            }
            items(failedOrCancelled, key = { it.id }) { job ->
                SwipeableQueueCard(
                    actionLabel = "Dismiss item",
                    actionColor = DowniPalette.TextSecondary,
                    onSwiped = { onDismissJob(job.id) }
                ) {
                    FailedJobCard(
                        job = job,
                        onRetry = { onRetry(job) },
                        onDismiss = { onDismissJob(job.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableQueueCard(
    actionLabel: String,
    actionColor: Color,
    onSwiped: () -> Unit,
    content: @Composable () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onSwiped()
                true
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(actionColor.copy(alpha = 0.16f))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = actionColor,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(actionLabel) {
                    onSwiped()
                    true
                }
            )
        }
    ) {
        content()
    }
}

@Composable
internal fun ActiveJobCard(
    job: DownloadJobEntity,
    pipelineState: PipelineProgressState?,
    onCancel: () -> Unit
) {
    val phase = pipelineState?.phase
    val displayPercent = pipelineState?.overallPercent ?: job.progress
    val animatedProgress by animateFloatAsState(
        targetValue = (displayPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "jobProgress"
    )
    val speed = when (phase) {
        is PipelinePhase.Fetching -> DowniNativeUtils.formatSpeed(phase.speedBytesPerSec.toDouble())
        else -> DowniNativeUtils.formatSpeed(job.speedBps)
    }
    val eta = when (phase) {
        is PipelinePhase.Fetching -> DowniNativeUtils.formatEta(phase.etaSec.toLong())
        is PipelinePhase.ShieldingUltra -> if (phase.etaSec > 0) "${phase.etaSec}s" else ""
        else -> DowniNativeUtils.formatEta(job.etaSec)
    }
    val sizeText = when (phase) {
        is PipelinePhase.Resolving -> "Resolving stream…"
        is PipelinePhase.Fetching -> if (phase.totalBytes > 0L) {
            "${DowniNativeUtils.formatBytes(phase.downloadedBytes)} / ${DowniNativeUtils.formatBytes(phase.totalBytes)}"
        } else if (phase.downloadedBytes > 0L) {
            DowniNativeUtils.formatBytes(phase.downloadedBytes)
        } else {
            "Resolving stream…"
        }
        is PipelinePhase.MuxingAndTrimming -> "${phase.label} · Lossless"
        is PipelinePhase.ShieldingS2 -> "Standard S2+ · ${phase.stepLabel}"
        is PipelinePhase.ShieldingUltra -> "Deep Ultra · GPU + PCM (${phase.percent}%)"
        is PipelinePhase.VerifyingD003 -> "D-003 Integrity Gate · Saving…"
        else -> if (job.totalBytes > 0) {
            "${DowniNativeUtils.formatBytes(job.downloadedBytes)} / ${DowniNativeUtils.formatBytes(job.totalBytes)}"
        } else {
            job.statusText.ifBlank { "Resolving stream…" }
        }
    }
    val showShieldStep = pipelineState?.shieldEnabled ?: job.makeUnique
    val isShielding = showShieldStep && (
        job.status == JobStatus.SHIELDING ||
            phase is PipelinePhase.ShieldingS2 ||
            phase is PipelinePhase.ShieldingUltra
        ) || job.status == JobStatus.SAVING || phase is PipelinePhase.VerifyingD003
    val currentStep = pipelineState?.stepIndex ?: when (job.status) {
        JobStatus.MERGING -> 2
        JobStatus.SHIELDING -> if (showShieldStep) 3 else 2
        JobStatus.SAVING -> if (showShieldStep) 4 else 3
        else -> 1
    }
    val animateWave = when (phase) {
        is PipelinePhase.ShieldingS2,
        is PipelinePhase.Completed,
        is PipelinePhase.Failed -> false
        null -> job.status.isActive && job.status != JobStatus.QUEUED
        else -> true
    }

    DowniGlassCard(highlighted = job.status != JobStatus.QUEUED) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isShielding) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = DowniPalette.Success,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusPill(
                        text = if (job.status == JobStatus.SHIELDING) "SHIELD · SCRUBBING" else "VERIFYING · SAVING",
                        color = DowniPalette.Success,
                        background = DowniPalette.SuccessDim,
                        showDot = true
                    )
                }
            } else {
                StatusPill(
                    text = if (job.isDrop) "DOWNIDROP · ${job.status.name}" else job.status.name,
                    color = DowniPalette.Cyan,
                    background = DowniPalette.CyanDim,
                    showDot = job.status != JobStatus.QUEUED
                )
            }
            Text(
                "$displayPercent%",
                style = MaterialTheme.typography.titleMedium.merge(
                    TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                ),
                color = DowniPalette.Lime,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(DowniSpacing.md))
        Text(
            job.title.ifBlank { job.url },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(DowniSpacing.sm))
        PipelineMicroStepper(activeStep = currentStep, shieldEnabled = showShieldStep)
        Spacer(Modifier.height(DowniSpacing.sm))
        BoundedWavyProgressIndicator(
            progress = if (displayPercent > 0) animatedProgress else null,
            active = animateWave,
            color = if (isShielding) DowniPalette.Success else DowniPalette.Lime,
            trackColor = DowniPalette.SurfaceHighlight
        )
        Spacer(Modifier.height(DowniSpacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    sizeText,
                    style = MaterialTheme.typography.labelSmall.merge(
                        TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                    ),
                    color = DowniPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (speed.isNotBlank() || eta.isNotBlank()) {
                    Text(
                        listOf(speed, eta).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall.merge(
                            TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                        ),
                        color = DowniPalette.Cyan
                    )
                }
            }
            OutlinedButton(
                onClick = onCancel,
                border = BorderStroke(1.dp, DowniPalette.Rose.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .pressScale()
                    .testTag("btn_cancel_${job.id}")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = DowniPalette.Rose, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(DowniSpacing.xs))
                Text("Cancel", color = DowniPalette.Rose)
            }
        }
    }
}

/**
 * Restrained, bounded wavy progress indicator (Layer 7).
 * Animates phase ONLY while active and reduced-motion is off, guaranteeing 0 idle frames at rest.
 */
@Composable
private fun PipelineMicroStepper(
    activeStep: Int,
    shieldEnabled: Boolean = true
) {
    val steps = if (shieldEnabled) {
        listOf("FETCH", "MUX", "SHIELD", "VERIFY")
    } else {
        listOf("FETCH", "MUX", "VERIFY")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pipeline_micro_stepper"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { idx, label ->
            val stepNum = idx + 1
            val done = stepNum < activeStep
            val current = stepNum == activeStep
            val tint = if (done || current) DowniPalette.Lime else DowniPalette.TextMuted
            val bg = when {
                current -> DowniPalette.LimeDim
                done -> DowniPalette.SurfaceElevated
                else -> Color.Transparent
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = bg,
                border = BorderStroke(
                    1.dp,
                    if (current || done) DowniPalette.Lime.copy(alpha = if (current) 0.85f else 0.4f) else DowniPalette.Border
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (done) "✓ $label" else label,
                    style = MaterialTheme.typography.labelSmall.merge(
                        TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                    ),
                    color = tint,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
            if (idx < steps.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(2.dp)
                        .background(
                            if (done) DowniPalette.Lime else DowniPalette.Border
                        )
                )
            }
        }
    }
}

@Composable
internal fun BoundedWavyProgressIndicator(
    progress: Float?,
    active: Boolean,
    color: Color,
    trackColor: Color
) {
    val context = LocalContext.current
    val reduceMotion = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)

    val phase = if (active && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "wavyPhase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        ).value
    } else {
        0f
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
    ) {
        val midY = size.height / 2f
        val strokePx = 3.dp.toPx()
        val ampPx = if (active && !reduceMotion) 1.6.dp.toPx() else 0f

        drawLine(
            color = trackColor,
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        val fillFrac = (progress ?: 0.35f).coerceIn(0f, 1f)
        val activeWidth = size.width * fillFrac
        if (activeWidth <= 0f) return@Canvas

        val path = Path()
        val stepPx = 6f
        var x = 0f
        var first = true
        while (x <= activeWidth) {
            val y = midY + (sin((x / 18f) - phase) * ampPx)
            if (first) {
                path.moveTo(x, y)
                first = false
            } else {
                path.lineTo(x, y)
            }
            x += stepPx
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun FailedJobCard(
    job: DownloadJobEntity,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DowniPalette.Surface,
        border = BorderStroke(1.dp, DowniPalette.Rose.copy(alpha = 0.40f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(DowniSpacing.lg)) {
            StatusPill(
                text = job.errorCause.ifBlank { job.status.name }.uppercase(),
                color = DowniPalette.Rose,
                background = DowniPalette.RoseDim
            )
            Spacer(Modifier.height(DowniSpacing.sm))
            Text(
                job.title.ifBlank { job.url },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (job.errorRaw.isNotBlank()) {
                Spacer(Modifier.height(DowniSpacing.xs))
                Text(
                    job.errorRaw,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DowniPalette.TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(DowniSpacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(DowniSpacing.sm)) {
                OutlinedButton(
                    onClick = onRetry,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DowniPalette.Lime),
                    border = BorderStroke(1.dp, DowniPalette.Lime),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.pressScale()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(DowniSpacing.xs))
                    Text("Retry")
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(PipelineProgressBus.buildSanitizedDiagnostic(job)))
                    },
                    border = BorderStroke(1.dp, DowniPalette.BorderBright),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("btn_copy_diag_${job.id}")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = DowniPalette.TextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Diagnostic", color = DowniPalette.TextSecondary)
                }
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = DowniPalette.TextSecondary)
                }
            }
        }
    }
}
