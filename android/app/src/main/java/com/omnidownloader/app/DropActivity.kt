package com.omnidownloader.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.EnqueueStatus
import com.omnidownloader.app.engine.ShieldAdvisor
import com.omnidownloader.app.engine.ShieldTier
import com.omnidownloader.app.ui.components.DowniFilterChip
import com.omnidownloader.app.ui.components.StatusPill
import com.omnidownloader.app.ui.components.accessibleTapTarget
import com.omnidownloader.app.ui.components.platformAccentColor
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing
import com.omnidownloader.app.ui.theme.DowniTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * DowniDrop Ghost Sheet (Slice 3B) — lightweight translucent share overlay
 * (taskAffinity="", noHistory, excluded from recents) in OLED Obsidian + Electric Lime.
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

        setContent {
            DowniTheme {
                var selectedFormat by remember { mutableStateOf("best") }
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                val haptic = LocalHapticFeedback.current

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { finishAndRemoveTask() },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = DowniPalette.Surface,
                        border = BorderStroke(1.dp, DowniPalette.BorderBright),
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(DowniSpacing.lg)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(
                                        text = label.uppercase(),
                                        color = platformAccentColor(platform),
                                        background = DowniPalette.SurfaceHighlight,
                                        showDot = true
                                    )
                                    Spacer(Modifier.width(DowniSpacing.sm))
                                    Text(
                                        "DowniDrop",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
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

                            Spacer(Modifier.height(DowniSpacing.xs))
                            Text(
                                text = url,
                                style = MaterialTheme.typography.bodySmall,
                                color = DowniPalette.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(Modifier.height(DowniSpacing.md))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DowniSpacing.xs)
                            ) {
                                listOf(
                                    "best" to "Best",
                                    "1080p" to "1080p",
                                    "720p" to "720p",
                                    "audio" to "M4A"
                                ).forEach { (id, text) ->
                                    DowniFilterChip(
                                        label = text,
                                        selected = selectedFormat == id,
                                        onClick = { selectedFormat = id }
                                    )
                                }
                            }

                            Spacer(Modifier.height(DowniSpacing.sm))
                            val dropAdvisor = remember(platform, selectedFormat) {
                                ShieldAdvisor.recommend(
                                    platform = platform,
                                    isAudio = selectedFormat == "audio",
                                    durationSec = 30L,
                                    heightPx = if (selectedFormat == "720p") 720 else 1080
                                )
                            }
                            StatusPill(
                                text = dropAdvisor.chipText,
                                color = if (dropAdvisor.recommendedTier == ShieldTier.DEEP_ULTRA) DowniPalette.Lime else DowniPalette.Success,
                                background = if (dropAdvisor.recommendedTier == ShieldTier.DEEP_ULTRA) DowniPalette.LimeDim else DowniPalette.SuccessDim,
                                showDot = true
                            )
                            Spacer(Modifier.height(DowniSpacing.md))
                            Button(
                                onClick = {
                                    if (busy) return@Button
                                    busy = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val outcome = withContext(Dispatchers.IO) {
                                            DownloadCoordinator.enqueueChecked(
                                                context = applicationContext,
                                                url = url,
                                                formatId = selectedFormat,
                                                platform = platform,
                                                isDrop = true
                                            )
                                        }
                                        val msg = when (outcome.status) {
                                            EnqueueStatus.QUEUED -> "⚡ DowniDrop: grabbing $label…"
                                            EnqueueStatus.DUPLICATE_ACTIVE -> "⚡ DowniDrop: already grabbing this link"
                                            EnqueueStatus.INSUFFICIENT_STORAGE -> "Not enough free storage space"
                                        }
                                        Toast.makeText(this@DropActivity, msg, Toast.LENGTH_SHORT).show()
                                        finishAndRemoveTask()
                                    }
                                },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DowniPalette.Lime,
                                    contentColor = DowniPalette.Obsidian
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DowniSpacing.xs))
                                Text("Grab Now", fontWeight = FontWeight.Bold)
                            }
                        }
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
