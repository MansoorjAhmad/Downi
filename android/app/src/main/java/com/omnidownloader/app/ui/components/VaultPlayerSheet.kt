package com.omnidownloader.app.ui.components

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.ui.PlayerView
import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.service.DowniMediaService
import com.omnidownloader.app.service.PipParamsHelper
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing

/**
 * Slice 4B: Full-screen Media3 Player route in MainActivity backed by DowniMediaService.
 * Supports enterPictureInPictureMode(), 1-tap Background Audio mode, 0.5x-2.0x speed, and loop.
 */
@Composable
fun FullScreenVaultPlayer(
    item: DownloadJobEntity,
    actionBusy: Boolean,
    isInPipMode: Boolean,
    onDismiss: () -> Unit,
    onShare: (String, String) -> Unit,
    onOpenExternal: (String, String) -> Unit,
    onRerunShield: (DownloadJobEntity, String) -> Unit,
    onExtractAudio: (DownloadJobEntity) -> Unit,
    connectToService: Boolean = true,
    videoSurface: @Composable (MediaController?, Boolean) -> Unit = { mc, pip ->
        DefaultMedia3PlayerSurface(controller = mc, isInPipMode = pip)
    }
) {
    val context = LocalContext.current
    val playbackState by DowniMediaService.playbackState.collectAsStateWithLifecycle()
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var speed by remember(item.id) { mutableFloatStateOf(playbackState.playbackSpeed) }
    var repeatOne by remember(item.id) { mutableStateOf(playbackState.repeatOne) }
    var comparingOriginal by remember(item.id) { mutableStateOf(false) }

    fun stopIfVideoAndDismiss() {
        if (!playbackState.isAudioOnly) {
            controller?.pause()
            controller?.stop()
        }
        onDismiss()
    }

    BackHandler(enabled = !isInPipMode) {
        stopIfVideoAndDismiss()
    }

    DisposableEffect(item.mediaUri, connectToService) {
        if (!connectToService) {
            onDispose { controller = null }
        } else {
            val future = DowniMediaService.connectController(context) { mc ->
                controller = mc
                val audioDefault = item.mimeType.startsWith("audio/")
                DowniMediaService.loadAndPlay(
                    controller = mc,
                    mediaUri = item.mediaUri,
                    title = item.title.ifBlank { "Saved Media" },
                    audioOnly = audioDefault
                )
            }
            onDispose {
                if (!playbackState.isAudioOnly) {
                    controller?.pause()
                    controller?.stop()
                }
                MediaController.releaseFuture(future)
                controller = null
            }
        }
    }

    LaunchedEffect(speed, controller) {
        controller?.setPlaybackSpeed(speed)
    }

    val isAudioMode = playbackState.isAudioOnly || item.mimeType.startsWith("audio/")
    val isVideo = !isAudioMode

    Surface(
        color = DowniPalette.Obsidian,
        contentColor = DowniPalette.TextPrimary,
        modifier = Modifier
            .fillMaxSize()
            .testTag("fullscreen_player")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isInPipMode) Modifier else Modifier.statusBarsPadding().navigationBarsPadding()
                )
        ) {
            if (!isInPipMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = DowniSpacing.md, vertical = DowniSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = { stopIfVideoAndDismiss() },
                            modifier = Modifier.accessibleTapTarget()
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Vault",
                                tint = DowniPalette.TextPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.title.ifBlank { "Saved Media" },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${DowniNativeUtils.formatBytes(item.fileBytes)} · ${item.destinationLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = DowniPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(DowniSpacing.xs)) {
                        IconButton(
                            onClick = {
                                val nextAudioOnly = !playbackState.isAudioOnly
                                DowniMediaService.setAudioOnlyMode(nextAudioOnly, controller)
                            },
                            modifier = Modifier
                                .accessibleTapTarget()
                                .testTag("btn_player_audio_mode")
                        ) {
                            Icon(
                                Icons.Rounded.Headphones,
                                contentDescription = "Toggle Background Audio",
                                tint = if (playbackState.isAudioOnly) DowniPalette.Lime else DowniPalette.TextSecondary
                            )
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isAudioMode) {
                            IconButton(
                                onClick = {
                                    val activity = context as? Activity ?: return@IconButton
                                    val params = PipParamsHelper.buildPipParams(
                                        playbackState.videoWidth,
                                        playbackState.videoHeight
                                    )
                                    activity.enterPictureInPictureMode(params)
                                },
                                modifier = Modifier
                                    .accessibleTapTarget()
                                    .testTag("btn_player_pip")
                            ) {
                                Icon(
                                    Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = "Picture in Picture",
                                    tint = DowniPalette.Cyan
                                )
                            }
                        }
                    }
                }
            }

            // Video surface OR Background Audio visualizer card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(DowniPalette.Obsidian),
                contentAlignment = Alignment.Center
            ) {
                if (isVideo) {
                    videoSurface(controller, isInPipMode)
                    if (!isInPipMode) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (comparingOriginal) DowniPalette.AmberDim else DowniPalette.Surface.copy(alpha = 0.85f),
                            border = BorderStroke(
                                1.dp,
                                if (comparingOriginal) DowniPalette.Amber else DowniPalette.Lime.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(DowniSpacing.md)
                                .pointerInput(item.id) {
                                    detectTapGestures(
                                        onPress = {
                                            comparingOriginal = true
                                            DowniMediaService.setShieldPreviewEffects(false)
                                            tryAwaitRelease()
                                            comparingOriginal = false
                                            DowniMediaService.setShieldPreviewEffects(true)
                                        }
                                    )
                                }
                                .testTag("btn_player_hold_compare")
                        ) {
                            Text(
                                text = if (comparingOriginal) "ORIGINAL" else "Hold to Compare",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (comparingOriginal) DowniPalette.Amber else DowniPalette.Lime,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(DowniSpacing.xxl)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(CircleShape)
                                .background(DowniPalette.LimeDim),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = DowniPalette.Lime,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Spacer(Modifier.height(DowniSpacing.lg))
                        StatusPill(
                            text = "BACKGROUND AUDIO ACTIVE",
                            color = DowniPalette.Lime,
                            background = DowniPalette.LimeDim,
                            showDot = true
                        )
                        Spacer(Modifier.height(DowniSpacing.sm))
                        Text(
                            "Audio continues when you leave or lock your screen.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DowniPalette.TextSecondary
                        )
                    }
                }
            }

            if (!isInPipMode) {
                Surface(
                    color = DowniPalette.Surface,
                    border = BorderStroke(1.dp, DowniPalette.Border),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(DowniSpacing.lg)) {
                        // Speed + Loop row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(DowniSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { candidate ->
                                DowniFilterChip(
                                    selected = speed == candidate,
                                    onClick = { speed = candidate },
                                    label = "${candidate}x"
                                )
                            }
                            DowniFilterChip(
                                selected = repeatOne,
                                onClick = {
                                    repeatOne = !repeatOne
                                    controller?.repeatMode =
                                        if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                },
                                label = if (repeatOne) "Loop: ON" else "Loop: OFF"
                            )
                            Icon(
                                if (repeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = if (repeatOne) DowniPalette.Lime else DowniPalette.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (actionBusy) {
                            Spacer(Modifier.height(DowniSpacing.md))
                            LinearProgressIndicator(
                                color = DowniPalette.Lime,
                                trackColor = DowniPalette.SurfaceHighlight,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (!item.mimeType.startsWith("audio/")) {
                            Spacer(Modifier.height(DowniSpacing.md))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(DowniSpacing.sm)
                            ) {
                                OutlinedButton(
                                    onClick = { onRerunShield(item, "standard") },
                                    enabled = !actionBusy,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Re-run S2+")
                                }
                                OutlinedButton(
                                    onClick = { onRerunShield(item, "deep") },
                                    enabled = !actionBusy,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Deep Shield")
                                }
                                OutlinedButton(
                                    onClick = { onExtractAudio(item) },
                                    enabled = !actionBusy,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Extract M4A")
                                }
                            }
                        }

                        Spacer(Modifier.height(DowniSpacing.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DowniSpacing.sm)
                        ) {
                            Button(
                                onClick = { onShare(item.mediaUri, item.mimeType) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DowniPalette.Lime,
                                    contentColor = DowniPalette.Obsidian
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DowniSpacing.xs))
                                Text("Share", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onOpenExternal(item.mediaUri, item.mimeType) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DowniSpacing.xs))
                                Text("Open In…")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DefaultMedia3PlayerSurface(
    controller: MediaController?,
    isInPipMode: Boolean
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = !isInPipMode
                player = controller
            }
        },
        update = { pv ->
            pv.useController = !isInPipMode
            if (pv.player !== controller) {
                pv.player = controller
            }
        },
        onRelease = { pv ->
            pv.player = null
        },
        modifier = Modifier.fillMaxSize()
    )
}
