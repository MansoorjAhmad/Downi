package com.omnidownloader.app.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.omnidownloader.app.IsoBmff
import com.omnidownloader.app.VideoUniquifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * v4.2.0 Deep Shield Ultra: single-pass Media3 Transformer (1.7.1) hardware GPU + PCM engine.
 * Runs micro-scale + sub-pixel phase shift + blue-noise luma/chroma dither (GLSL) and
 * sub-audible TPDF PCM dither (ShieldAudioProcessor) in one zero-copy pass, polling
 * Transformer.getProgress() every 150ms. Falls back cleanly to legacy MediaCodec / S2+.
 */
object DeepShieldUltraProcessor {

    data class UltraOutcome(
        val file: File,
        val receipt: ShieldReceipt,
        val usedUltra: Boolean
    )

    data class MediaTrackInfo(
        val durationMs: Long,
        val hasVideo: Boolean,
        val hasAudio: Boolean
    )

    internal fun isDurationWithinD003(
        expectedMs: Long,
        actualMs: Long,
        toleranceMs: Long = 150L
    ): Boolean {
        if (actualMs <= 0L) return false
        if (expectedMs <= 0L) return true
        return abs(actualMs - expectedMs) <= toleranceMs
    }

    fun createPreviewVideoEffects(): List<Effect> = listOf(
        ScaleAndRotateTransformation.Builder()
            .setScale(1.006f, 1.006f)
            .build(),
        ShieldMicroDitherEffect()
    )

    fun process(
        context: Context,
        inputFile: File,
        outputFile: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (percent: Int, etaSec: Int) -> Unit = { _, _ -> }
    ): UltraOutcome {
        val startedMs = System.currentTimeMillis()
        val beforeBytes = inputFile.length()
        val beforeSha = IsoBmff.computeSha256(inputFile).take(16)
        val trackInfo = probeMediaTracks(context, inputFile)
        val inDurationMs = trackInfo.durationMs

        val tempUltra = File(
            outputFile.parentFile ?: inputFile.parentFile,
            "${outputFile.nameWithoutExtension}-ultra-${System.currentTimeMillis()}.mp4"
        )

        val ultraOk = if (isCancelled()) {
            false
        } else {
            runCatching {
                runMedia3Pass(
                    context = context,
                    inputFile = inputFile,
                    outFile = tempUltra,
                    hasVideo = trackInfo.hasVideo,
                    hasAudio = trackInfo.hasAudio,
                    startedMs = startedMs,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            }.getOrDefault(false)
        }

        if (!isCancelled() && ultraOk && tempUltra.exists() && tempUltra.length() > 0L) {
            val outDurationMs = probeDurationMs(context, tempUltra)
            val deltaMs = if (inDurationMs > 0L && outDurationMs > 0L) abs(outDurationMs - inDurationMs) else 0L
            if (isDurationWithinD003(inDurationMs, outDurationMs)) {
                val stripped = IsoBmff.sanitizeMp4AtomsDetailed(tempUltra)
                if (outputFile.exists()) outputFile.delete()
                val finalFile = if (tempUltra.renameTo(outputFile)) outputFile else tempUltra
                val afterSha = IsoBmff.computeSha256(finalFile).take(16)
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                return UltraOutcome(
                    file = finalFile,
                    receipt = ShieldReceipt(
                        tier = ShieldTier.DEEP_ULTRA,
                        pipelinePath = "Media3 Hardware GPU + PCM",
                        bitstreamMode = "Single-Pass Surface Encode (H.264/AAC)",
                        strippedItems = listOf(
                            "Optical Micro-Scale (1.006x)",
                            "Sub-Pixel Phase Shift (0.35/0.25px)",
                            "Blue-Noise Micro-Dither + 1.003 Gamma",
                            "TPDF PCM Dither (-78 dBFS)"
                        ) + stripped,
                        beforeBytes = beforeBytes,
                        afterBytes = finalFile.length(),
                        beforeSha256Prefix = beforeSha,
                        afterSha256Prefix = afterSha,
                        durationDeltaMs = deltaMs,
                        elapsedMs = elapsed
                    ),
                    usedUltra = true
                )
            }
        }
        runCatching { tempUltra.delete() }

        if (isCancelled()) {
            return UltraOutcome(
                file = inputFile,
                receipt = ShieldReceipt(
                    tier = ShieldTier.NONE,
                    pipelinePath = "Cancelled",
                    bitstreamMode = "Cancelled by user",
                    strippedItems = emptyList(),
                    beforeBytes = beforeBytes,
                    afterBytes = beforeBytes,
                    beforeSha256Prefix = beforeSha,
                    afterSha256Prefix = beforeSha,
                    durationDeltaMs = 0L,
                    elapsedMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                ),
                usedUltra = false
            )
        }

        // Automatic fallback to legacy Deep / Standard S2+ (never FFmpeg).
        val legacyRes = VideoUniquifier.process(inputFile, outputFile, "deep")
        val finalFile = legacyRes.file ?: inputFile
        val outDur = probeDurationMs(context, finalFile)
        val deltaMs = if (inDurationMs > 0L && outDur > 0L) abs(outDur - inDurationMs) else 0L
        val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        return UltraOutcome(
            file = finalFile,
            receipt = ShieldReceipt(
                tier = if (legacyRes.mode.contains("deep", ignoreCase = true)) {
                    ShieldTier.DEEP_ULTRA
                } else {
                    ShieldTier.STANDARD_S2_PLUS
                },
                pipelinePath = "Fallback: ${legacyRes.mode}",
                bitstreamMode = legacyRes.reason,
                strippedItems = listOf("Fallback Shield (${legacyRes.mode})"),
                beforeBytes = beforeBytes,
                afterBytes = finalFile.length(),
                beforeSha256Prefix = beforeSha,
                afterSha256Prefix = legacyRes.outputSha256.take(16),
                durationDeltaMs = deltaMs,
                elapsedMs = elapsed
            ),
            usedUltra = false
        )
    }

    private fun runMedia3Pass(
        context: Context,
        inputFile: File,
        outFile: File,
        hasVideo: Boolean,
        hasAudio: Boolean,
        startedMs: Long,
        isCancelled: () -> Boolean,
        onProgress: (percent: Int, etaSec: Int) -> Unit
    ): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            // Never deadlock the Main Looper waiting on a posted Transformer callback.
            return false
        }
        val audioEffects = if (hasAudio) listOf(ShieldAudioProcessor()) else emptyList()
        val videoEffects = if (hasVideo) createPreviewVideoEffects() else emptyList()
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(inputFile)))
            .setEffects(Effects(audioEffects, videoEffects))
            .build()

        val done = CompletableDeferred<Boolean>()
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            try {
                val transformer = Transformer.Builder(context.applicationContext)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            done.complete(true)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            done.complete(false)
                        }
                    })
                    .build()

                transformer.start(edited, outFile.absolutePath)

                val holder = ProgressHolder()
                val pollTask = object : Runnable {
                    override fun run() {
                        if (done.isCompleted) return
                        if (isCancelled()) {
                            runCatching { transformer.cancel() }
                            done.complete(false)
                            return
                        }
                        val state = transformer.getProgress(holder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = holder.progress.coerceIn(0, 99)
                            val elapsedSec = ((System.currentTimeMillis() - startedMs) / 1000.0).coerceAtLeast(0.2)
                            val etaSec = if (pct > 3) {
                                ((elapsedSec * (100 - pct)) / pct).toInt().coerceAtLeast(1)
                            } else {
                                0
                            }
                            onProgress(pct, etaSec)
                        }
                        mainHandler.postDelayed(this, 150L)
                    }
                }
                mainHandler.postDelayed(pollTask, 150L)
            } catch (_: Throwable) {
                done.complete(false)
            }
        }
        return runBlocking { done.await() }
    }

    private fun probeDurationMs(context: Context, file: File): Long =
        probeMediaTracks(context, file).durationMs

    private fun probeMediaTracks(context: Context, file: File): MediaTrackInfo {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, Uri.fromFile(file))
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasVideo = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                ?.equals("yes", ignoreCase = true) == true
            val hasAudio = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                ?.equals("yes", ignoreCase = true) == true
            MediaTrackInfo(dur, hasVideo, hasAudio)
        } catch (_: Throwable) {
            MediaTrackInfo(0L, hasVideo = true, hasAudio = true)
        } finally {
            runCatching { mmr.release() }
        }
    }
}

/**
 * Custom Media3 GlEffect applying sub-pixel phase shift (0.35px X, 0.25px Y),
 * deterministic blue-noise micro-dither (±0.4/255), and 1.003 micro-gamma in one GPU pass.
 */
class ShieldMicroDitherEffect : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return ShieldMicroDitherShaderProgram(useHdr)
    }
}

private class ShieldMicroDitherShaderProgram(useHdr: Boolean) :
    BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
    private var frameWidth = 1
    private var frameHeight = 1

    init {
        glProgram.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        frameWidth = inputWidth.coerceAtLeast(1)
        frameHeight = inputHeight.coerceAtLeast(1)
        return Size(frameWidth, frameHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        glProgram.use()
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        glProgram.setFloatsUniform("uTexelSize", floatArrayOf(1f / frameWidth, 1f / frameHeight))
        glProgram.setFloatUniform("uPhase", ((presentationTimeUs / 1000L) % 997L) / 997f)
        glProgram.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    override fun release() {
        super.release()
        glProgram.delete()
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uTexelSize;
            uniform float uPhase;
            varying vec2 vTexSamplingCoord;
            void main() {
                vec2 shifted = clamp(vTexSamplingCoord + vec2(0.35, 0.25) * uTexelSize, 0.0, 1.0);
                vec4 c = texture2D(uTexSampler, shifted);
                float n = fract(sin(dot(gl_FragCoord.xy + uPhase * 37.0, vec2(12.9898, 78.233))) * 43758.5453);
                float dither = (n - 0.5) * (0.8 / 255.0);
                vec3 rgb = pow(clamp(c.rgb, 0.0, 1.0), vec3(1.003)) + vec3(dither);
                gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), c.a);
            }
        """
    }
}

/**
 * Phase-safe acoustic renewal processor: applies sub-audible (-78 dBFS) TPDF dither
 * on 16-bit PCM without altering sample count or introducing duration drift.
 */
class ShieldAudioProcessor : BaseAudioProcessor() {

    private var rngState: Int = 0x5A17C3

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val out = replaceOutputBuffer(remaining)
        val inBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = out.order(ByteOrder.LITTLE_ENDIAN)

        while (inBuf.remaining() >= 2) {
            val sample = inBuf.short.toInt()
            val tpdf = (nextBit() - nextBit()) // {-1, 0, +1} LSB (~ -90..-78 dBFS)
            val dithered = (sample + tpdf).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outBuf.putShort(dithered.toShort())
        }
        if (inBuf.hasRemaining()) {
            outBuf.put(inBuf)
        }
        out.flip()
    }

    private fun nextBit(): Int {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return x and 1
    }
}
