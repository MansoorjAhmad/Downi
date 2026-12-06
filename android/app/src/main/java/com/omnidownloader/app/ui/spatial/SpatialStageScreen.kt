package com.omnidownloader.app.ui.spatial

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.data.QuickMetadataPeek
import com.omnidownloader.app.data.QuickPreview
import com.omnidownloader.app.engine.FormatOption
import com.omnidownloader.app.engine.PipelineProgressBus
import com.omnidownloader.app.ui.InspectUiState
import com.omnidownloader.app.ui.components.accessibleTapTarget
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

private val DEFAULT_STAGE_FORMATS = listOf(
    FormatOption("bestvideo[height<=2160]+bestaudio/best", "2160p", "4K", ""),
    FormatOption("bestvideo[height<=1080]+bestaudio/best", "1080p", "FHD", ""),
    FormatOption("bestvideo[height<=720]+bestaudio/best", "720p", "HD", ""),
    FormatOption("bestaudio/best", "Audio", "OPUS", "", isAudio = true)
)

@Composable
fun SpatialStageScreen(
    urlInput: String,
    clipboardUrl: String?,
    inspectState: InspectUiState,
    jobs: List<DownloadJobEntity>,
    shieldLabel: String,
    onPasteFromClipboard: () -> Unit,
    onClearUrl: () -> Unit,
    onInspectUrl: (String) -> Unit,
    onDismissInspector: () -> Unit,
    onGrabFormat: (url: String, title: String, thumb: String, platform: String, formatId: String) -> Unit,
    onCancelJob: (String) -> Unit,
    onOpenVault: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSettings: () -> Unit,
    detectPlatform: (String) -> String,
    modifier: Modifier = Modifier
) {
    val hazeState = remember { HazeState() }
    val pipelineStates by PipelineProgressBus.states.collectAsStateWithLifecycle()

    val activeJobs = jobs.filter { it.status.isActive }
    val primaryJob = activeJobs.firstOrNull { it.status == JobStatus.RUNNING } ?: activeJobs.firstOrNull()
    val failedCount = jobs.count { it.status == JobStatus.FAILED }
    val completedCount = jobs.count { it.status == JobStatus.COMPLETED }

    val activeUrl = urlInput.trim().ifBlank { clipboardUrl.orEmpty() }.trim()
    val readyInspect = (inspectState as? InspectUiState.Ready)?.result

    var quickPreview by remember(activeUrl) {
        val ytId = if (activeUrl.isNotBlank()) QuickMetadataPeek.extractYouTubeId(activeUrl) else null
        mutableStateOf(
            if (ytId != null) {
                QuickPreview(thumbnailUrl = "https://i.ytimg.com/vi/$ytId/hqdefault.jpg")
            } else {
                QuickPreview()
            }
        )
    }
    LaunchedEffect(activeUrl, readyInspect?.url) {
        if (activeUrl.isNotBlank() && readyInspect == null) {
            quickPreview = QuickMetadataPeek.fetch(activeUrl)
        }
    }

    val formats = remember(readyInspect?.url, readyInspect?.formats) {
        val list = readyInspect?.formats?.takeIf { it.isNotEmpty() } ?: DEFAULT_STAGE_FORMATS
        list.take(6)
    }
    var selectedFormatIdx by remember(formats) { mutableIntStateOf(0) }
    LaunchedEffect(formats) {
        if (selectedFormatIdx !in formats.indices) selectedFormatIdx = 0
    }

    val cardState: SpatialCardState = when {
        primaryJob != null -> {
            val snap = pipelineStates[primaryJob.id]
            val pct = snap?.overallPercent ?: primaryJob.progress
            val spd = if (primaryJob.speedBps > 0.0) {
                "${DowniNativeUtils.formatBytes(primaryJob.speedBps.toLong())}/s"
            } else {
                ""
            }
            SpatialCardState.Capturing(
                title = primaryJob.title.ifBlank { primaryJob.url },
                thumbnailUrl = primaryJob.thumbnailUrl,
                percent = pct,
                speedText = spd,
                stageText = primaryJob.statusText.ifBlank { "Capturing" },
                shieldLabel = shieldLabel
            )
        }
        inspectState is InspectUiState.Loading -> {
            val p = detectPlatform(inspectState.url)
            SpatialCardState.Loading(platform = p, hostLabel = extractHost(inspectState.url))
        }
        readyInspect != null -> {
            val dur = formatDuration(readyInspect.durationSec)
            val selFmt = formats.getOrNull(selectedFormatIdx)
            val sub = listOfNotNull(
                dur.takeIf { it.isNotBlank() },
                selFmt?.label?.takeIf { it.isNotBlank() },
                selFmt?.sizeText?.takeIf { it.isNotBlank() }
            ).joinToString(" · ").ifBlank { readyInspect.uploader.ifBlank { readyInspect.platform } }
            SpatialCardState.Sensed(
                platform = readyInspect.platform,
                hostLabel = extractHost(readyInspect.url),
                title = readyInspect.title.ifBlank { extractHost(readyInspect.url) },
                subtitle = sub,
                thumbnailUrl = readyInspect.thumbnail,
                shieldLabel = shieldLabel
            )
        }
        inspectState is InspectUiState.Error -> {
            SpatialCardState.Rejected(reason = inspectState.cause, raw = inspectState.raw)
        }
        activeUrl.isNotBlank() -> {
            val platform = detectPlatform(activeUrl)
            val selFmt = formats.getOrNull(selectedFormatIdx)
            val host = extractHost(activeUrl)
            val displayTitle = quickPreview.title.ifBlank { host }
            val sub = listOfNotNull(
                quickPreview.author.takeIf { it.isNotBlank() },
                selFmt?.label ?: "2160p",
                "Ready to capture"
            ).joinToString(" · ")
            SpatialCardState.Sensed(
                platform = platform,
                hostLabel = host,
                title = displayTitle,
                subtitle = sub,
                thumbnailUrl = quickPreview.thumbnailUrl,
                shieldLabel = shieldLabel
            )
        }
        else -> SpatialCardState.Dormant
    }

    val auroraActive = primaryJob != null || inspectState is InspectUiState.Loading || activeUrl.isNotBlank()
    val auroraIntensity = when {
        primaryJob != null -> 1.25f
        inspectState is InspectUiState.Loading -> 1.1f
        activeUrl.isNotBlank() -> 0.95f
        else -> 0.6f
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Real backdrop layer for Haze frosted glass refraction
        AuroraBackground(
            active = auroraActive,
            intensity = auroraIntensity,
            modifier = Modifier
                .fillMaxSize()
                .haze(state = hazeState)
        )

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = DowniSpacing.xl, vertical = DowniSpacing.lg)
        ) {
            // Minimal Floating Top HUD (no legacy status clutter)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "DOWNI",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp,
                    color = Color.White
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeJobs.isNotEmpty() || failedCount > 0) {
                        val qLabel = if (activeJobs.isNotEmpty()) "QUEUE ${activeJobs.size}" else "ATTENTION $failedCount"
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .spatialGlass(
                                    hazeState = hazeState,
                                    shape = RoundedCornerShape(999.dp),
                                    blurRadius = 18.dp,
                                    tintAlpha = 0.6f,
                                    highlightLime = activeJobs.isNotEmpty()
                                )
                                .clickable(onClick = onOpenQueue)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = qLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (failedCount > 0 && activeJobs.isEmpty()) DowniPalette.Rose else DowniPalette.Lime
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .spatialGlass(
                                hazeState = hazeState,
                                shape = RoundedCornerShape(999.dp),
                                blurRadius = 18.dp,
                                tintAlpha = 0.6f
                            )
                            .clickable(onClick = onOpenVault)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (completedCount > 0) "VAULT $completedCount" else "VAULT",
                            style = MaterialTheme.typography.labelSmall,
                            color = DowniPalette.TextPrimary
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .accessibleTapTarget()
                            .spatialGlass(
                                hazeState = hazeState,
                                shape = CircleShape,
                                blurRadius = 18.dp,
                                tintAlpha = 0.6f
                            )
                            .clickable(onClick = onOpenSettings)
                    ) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = DowniPalette.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Centerpiece 3D Frosted Smoked-Glass Card
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                SpatialMediaCard(
                    state = cardState,
                    hazeState = hazeState,
                    onPasteOrSense = onPasteFromClipboard,
                    onRetryRejected = {
                        if (activeUrl.isNotBlank()) onInspectUrl(activeUrl) else onDismissInspector()
                    },
                    onDismissRejected = {
                        onDismissInspector()
                        onClearUrl()
                    }
                )

                if (activeUrl.isNotBlank() && primaryJob == null && inspectState !is InspectUiState.Loading) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (readyInspect == null) {
                            Text(
                                text = "Inspect formats",
                                style = MaterialTheme.typography.labelMedium,
                                color = DowniPalette.Lime,
                                modifier = Modifier
                                    .clickable { onInspectUrl(activeUrl) }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable {
                                    onDismissInspector()
                                    onClearUrl()
                                }
                                .padding(vertical = 4.dp, horizontal = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Clear link",
                                tint = DowniPalette.TextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelMedium,
                                color = DowniPalette.TextMuted
                            )
                        }
                    }
                }
            }

            // Bottom Floating Quality Pill Bar + Glowing CAPTURE Trigger (no bottom nav)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (primaryJob == null && activeUrl.isNotBlank()) {
                    SpatialQualityPillBar(
                        formats = formats,
                        selectedIndex = selectedFormatIdx,
                        hazeState = hazeState,
                        onSelect = { selectedFormatIdx = it }
                    )
                }

                val selectedOption = formats.getOrNull(selectedFormatIdx)
                SpatialCaptureButton(
                    isCapturing = primaryJob != null,
                    enabled = activeUrl.isNotBlank() && inspectState !is InspectUiState.Loading,
                    label = if (activeUrl.isNotBlank()) "CAPTURE" else "SENSE LINK",
                    onCapture = {
                        if (activeUrl.isBlank()) {
                            onPasteFromClipboard()
                        } else {
                            val target = readyInspect?.url ?: activeUrl
                            val title = readyInspect?.title?.ifBlank { quickPreview.title } ?: quickPreview.title
                            val thumb = readyInspect?.thumbnail?.ifBlank { quickPreview.thumbnailUrl } ?: quickPreview.thumbnailUrl
                            val platform = readyInspect?.platform ?: detectPlatform(target).lowercase()
                            val fmtId = selectedOption?.formatId ?: "bestvideo[height<=2160]+bestaudio/best"
                            onGrabFormat(target, title, thumb, platform, fmtId)
                        }
                    },
                    onCancel = {
                        primaryJob?.let { onCancelJob(it.id) }
                    }
                )
            }
        }
    }
}

private fun extractHost(url: String): String =
    runCatching {
        java.net.URI(url).host?.removePrefix("www.").orEmpty()
    }.getOrDefault("").ifBlank { url.take(32) }

private fun formatDuration(sec: Int): String {
    if (sec <= 0) return ""
    val m = sec / 60
    val s = sec % 60
    return "%02d:%02d".format(m, s)
}
