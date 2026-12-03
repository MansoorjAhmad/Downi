package com.omnidownloader.app.ui.screens

import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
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
                    ActiveJobCard(job = job, onCancel = { onCancelJob(job.id) })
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
private fun ActiveJobCard(job: DownloadJobEntity, onCancel: () -> Unit) {
    val animatedProgress by animateFloatAsState(
        targetValue = (job.progress / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 200),
        label = "jobProgress"
    )
    val speed = DowniNativeUtils.formatSpeed(job.speedBps)
    val eta = DowniNativeUtils.formatEta(job.etaSec)
    val sizeText = if (job.totalBytes > 0) {
        "${DowniNativeUtils.formatBytes(job.downloadedBytes)} / ${DowniNativeUtils.formatBytes(job.totalBytes)}"
    } else {
        job.statusText
    }
    val isShielding = job.status == JobStatus.SHIELDING || job.status == JobStatus.SAVING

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
                "${job.progress}%",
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
        Spacer(Modifier.height(DowniSpacing.md))
        BoundedWavyProgressIndicator(
            progress = if (job.progress > 0) animatedProgress else null,
            active = job.status.isActive,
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
private fun BoundedWavyProgressIndicator(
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
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = DowniPalette.TextSecondary)
                }
            }
        }
    }
}
