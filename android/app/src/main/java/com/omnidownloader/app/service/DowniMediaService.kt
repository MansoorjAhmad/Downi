package com.omnidownloader.app.service

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.omnidownloader.app.engine.DeepShieldUltraProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

data class MediaPlaybackState(
    val hasActiveMedia: Boolean = false,
    val currentUri: String = "",
    val title: String = "",
    val isPlaying: Boolean = false,
    val isAudioOnly: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val repeatOne: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L
)

/**
 * Slice 3A: Media3 MediaSessionService backing the full-screen Vault player,
 * 1-tap Background Audio mode, lockscreen/notification controls, and PiP handoff.
 */
class DowniMediaService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    internal var player: ExoPlayer? = null
        private set

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateState { it.copy(isPlaying = isPlaying) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            updateState {
                it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val uri = mediaItem?.localConfiguration?.uri?.toString().orEmpty()
            val title = mediaItem?.mediaMetadata?.title?.toString().orEmpty()
            updateState {
                it.copy(
                    hasActiveMedia = uri.isNotBlank(),
                    currentUri = uri,
                    title = title.ifBlank { it.title }
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            updateState {
                it.copy(
                    hasActiveMedia = p.currentMediaItem != null && playbackState != Player.STATE_IDLE,
                    durationMs = p.duration.coerceAtLeast(0L),
                    positionMs = p.currentPosition.coerceAtLeast(0L)
                )
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            updateState { it.copy(playbackSpeed = playbackParameters.speed) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            updateState { it.copy(repeatOne = repeatMode == Player.REPEAT_MODE_ONE) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.addListener(playerListener) }

        player = exo
        activePlayerRef = WeakReference(exo)
        mediaSession = MediaSession.Builder(this, exo).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 ||
            p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
            mediaSession = null
        }
        player = null
        activePlayerRef = null
        _playbackState.value = MediaPlaybackState()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activePlayerRef: WeakReference<ExoPlayer>? = null
        private val _playbackState = MutableStateFlow(MediaPlaybackState())
        val playbackState: StateFlow<MediaPlaybackState> = _playbackState.asStateFlow()

        fun setShieldPreviewEffects(enabled: Boolean) {
            val exo = activePlayerRef?.get() ?: return
            val effects = if (enabled) DeepShieldUltraProcessor.createPreviewVideoEffects() else emptyList()
            runCatching { exo.setVideoEffects(effects) }
        }

        private fun updateState(transform: (MediaPlaybackState) -> MediaPlaybackState) {
            _playbackState.update(transform)
        }

        fun setAudioOnlyMode(enabled: Boolean, controller: Player? = null) {
            controller?.let { p ->
                p.trackSelectionParameters = p.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled)
                    .build()
            }
            _playbackState.update { it.copy(isAudioOnly = enabled) }
        }

        fun loadAndPlay(
            controller: Player,
            mediaUri: String,
            title: String,
            audioOnly: Boolean = false
        ) {
            val current = _playbackState.value.currentUri
            if (current == mediaUri && controller.mediaItemCount > 0) {
                setAudioOnlyMode(audioOnly, controller)
                if (!controller.isPlaying) controller.play()
                return
            }
            setAudioOnlyMode(audioOnly, controller)
            val item = MediaItem.Builder()
                .setUri(Uri.parse(mediaUri))
                .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
                .build()
            _playbackState.update {
                it.copy(
                    hasActiveMedia = true,
                    currentUri = mediaUri,
                    title = title,
                    isAudioOnly = audioOnly
                )
            }
            controller.setMediaItem(item)
            controller.prepare()
            controller.playWhenReady = true
        }

        fun connectController(
            context: Context,
            onReady: (MediaController) -> Unit
        ): ListenableFuture<MediaController> {
            val token = SessionToken(
                context.applicationContext,
                ComponentName(context.applicationContext, DowniMediaService::class.java)
            )
            val future = MediaController.Builder(context.applicationContext, token).buildAsync()
            future.addListener(
                {
                    runCatching { future.get() }.onSuccess(onReady)
                },
                ContextCompat.getMainExecutor(context.applicationContext)
            )
            return future
        }
    }
}

/**
 * Picture-in-Picture aspect ratio clamping helper.
 * Android requires PiP Rational ratios strictly within [1/2.39, 2.39/1].
 */
object PipParamsHelper {
    private const val MIN_RATIO = 1.0 / 2.39
    private const val MAX_RATIO = 2.39

    fun clampedAspectRatio(width: Int, height: Int): Rational {
        if (width <= 0 || height <= 0) return Rational(16, 9)
        val raw = width.toDouble() / height.toDouble()
        val clamped = raw.coerceIn(MIN_RATIO, MAX_RATIO)
        val scaledW = (clamped * 1000.0).roundToInt().coerceAtLeast(1)
        return Rational(scaledW, 1000)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun buildPipParams(
        width: Int,
        height: Int,
        autoEnter: Boolean = false
    ): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(clampedAspectRatio(width, height))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }
        return builder.build()
    }
}
