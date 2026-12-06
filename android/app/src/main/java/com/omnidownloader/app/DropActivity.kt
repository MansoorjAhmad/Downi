package com.omnidownloader.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.omnidownloader.app.data.QuickMetadataPeek
import com.omnidownloader.app.data.QuickPreview
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.EnqueueStatus
import com.omnidownloader.app.engine.FormatOption
import com.omnidownloader.app.engine.ShieldAdvisor
import com.omnidownloader.app.engine.ShieldTier
import com.omnidownloader.app.ui.components.accessibleTapTarget
import com.omnidownloader.app.ui.spatial.SpatialCaptureButton
import com.omnidownloader.app.ui.spatial.SpatialQualityPillBar
import com.omnidownloader.app.ui.spatial.spatialGlass
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing
import com.omnidownloader.app.ui.theme.DowniTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * DowniDrop Spatial Glass Overlay — lightweight translucent share sheet
 * (taskAffinity="", noHistory, excluded from recents) matching v4.3 Spatial Glass.
 */
class DropActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = extractSanitizedShareUrl(intent)

        if (url.isNullOrBlank()) {
            Toast.makeText(this, "DowniDrop: no valid link found in that share", Toast.LENGTH_SHORT).show()
            finishAndRemoveTask()
            return
        }

        val platform = ExternalEntrySanitizer.detectPlatform(url)
        val label = ExternalEntrySanitizer.platformLabel(platform)
        val dropFormats = listOf(
            FormatOption("bestvideo[height<=2160]+bestaudio/best", "2160p", "4K", ""),
            FormatOption("bestvideo[height<=1080]+bestaudio/best", "1080p", "FHD", ""),
            FormatOption("bestvideo[height<=720]+bestaudio/best", "720p", "HD", ""),
            FormatOption("bestaudio/best", "Audio", "OPUS", "", isAudio = true)
        )

        setContent {
            DowniTheme {
                var selectedIdx by remember { mutableIntStateOf(0) }
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                val haptic = LocalHapticFeedback.current

                var quickPreview by remember(url) {
                    val ytId = QuickMetadataPeek.extractYouTubeId(url)
                    mutableStateOf(
                        if (ytId != null) {
                            QuickPreview(thumbnailUrl = "https://i.ytimg.com/vi/$ytId/hqdefault.jpg")
                        } else {
                            QuickPreview()
                        }
                    )
                }
                LaunchedEffect(url) {
                    quickPreview = QuickMetadataPeek.fetch(url)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { finishAndRemoveTask() },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                            .spatialGlass(
                                hazeState = null,
                                shape = RoundedCornerShape(28.dp),
                                tintAlpha = 0.86f,
                                highlightLime = true
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .padding(DowniSpacing.lg)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = DowniPalette.Lime.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DowniPalette.Lime,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                                Spacer(Modifier.width(DowniSpacing.sm))
                                Text(
                                    text = "DowniDrop",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = DowniPalette.TextPrimary
                                )
                            }
                            IconButton(
                                onClick = { finishAndRemoveTask() },
                                modifier = Modifier.accessibleTapTarget()
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = DowniPalette.TextSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(DowniSpacing.sm))

                        // Thumbnail + Title preview row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(width = 88.dp, height = 56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF172114), Color(0xFF0A0D10))
                                        )
                                    )
                            ) {
                                if (quickPreview.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = quickPreview.thumbnailUrl,
                                        contentDescription = quickPreview.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = DowniPalette.Lime.copy(alpha = 0.7f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(DowniSpacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = quickPreview.title.ifBlank { label },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DowniPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                val selectedOption = dropFormats[selectedIdx]
                                val dropAdvisor = remember(platform, selectedOption.isAudio, selectedOption.label) {
                                    ShieldAdvisor.recommend(
                                        platform = platform,
                                        isAudio = selectedOption.isAudio,
                                        durationSec = 30L,
                                        heightPx = if ("720" in selectedOption.label) 720 else 1080
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = if (dropAdvisor.recommendedTier == ShieldTier.DEEP_ULTRA) {
                                            DowniPalette.Lime
                                        } else {
                                            DowniPalette.Success
                                        },
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = dropAdvisor.chipText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DowniPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(DowniSpacing.lg))

                        SpatialQualityPillBar(
                            formats = dropFormats,
                            selectedIndex = selectedIdx,
                            hazeState = null,
                            onSelect = { selectedIdx = it }
                        )

                        Spacer(Modifier.height(DowniSpacing.lg))

                        SpatialCaptureButton(
                            isCapturing = false,
                            enabled = !busy,
                            label = if (busy) "STARTING…" else "CAPTURE",
                            onCapture = {
                                if (busy) return@SpatialCaptureButton
                                busy = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val chosen = dropFormats[selectedIdx]
                                scope.launch {
                                    val outcome = withContext(Dispatchers.IO) {
                                        DownloadCoordinator.enqueueChecked(
                                            context = applicationContext,
                                            url = url,
                                            formatId = chosen.formatId,
                                            title = quickPreview.title,
                                            thumbnailUrl = quickPreview.thumbnailUrl,
                                            platform = platform,
                                            isDrop = true
                                        )
                                    }
                                    val msg = when (outcome.status) {
                                        EnqueueStatus.QUEUED -> "⚡ DowniDrop: capturing $label…"
                                        EnqueueStatus.DUPLICATE_ACTIVE -> "⚡ DowniDrop: already capturing this link"
                                        EnqueueStatus.INSUFFICIENT_STORAGE -> "Not enough free storage space"
                                    }
                                    Toast.makeText(this@DropActivity, msg, Toast.LENGTH_SHORT).show()
                                    finishAndRemoveTask()
                                }
                            },
                            onCancel = {},
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    companion object {
        internal fun extractSharedText(intent: Intent?): String? {
            if (intent == null) return null
            return when (intent.action) {
                Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                Intent.ACTION_PROCESS_TEXT -> {
                    intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                        ?: intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT_READONLY)?.toString()
                }
                else -> null
            }
        }

        internal fun extractSanitizedShareUrl(intent: Intent?): String? =
            ExternalEntrySanitizer.sanitizeExternalUrl(extractSharedText(intent))
    }
}
