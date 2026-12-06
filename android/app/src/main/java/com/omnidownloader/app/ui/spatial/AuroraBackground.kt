package com.omnidownloader.app.ui.spatial

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import com.omnidownloader.app.ui.theme.DowniPalette
import kotlin.math.cos
import kotlin.math.sin

/**
 * SG-003: Volumetric Electric Lime aurora light ribbon on pure OLED black.
 * Renders a static frame when dormant (0 idle frames); gently flows when
 * sensing or capturing, and respects system ANIMATOR_DURATION_SCALE == 0.
 */
@Composable
fun AuroraBackground(
    active: Boolean,
    intensity: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    var phase by remember { mutableFloatStateOf(0f) }
    val glowScale by animateFloatAsState(
        targetValue = intensity.coerceIn(0.45f, 1.35f),
        animationSpec = tween(420),
        label = "auroraIntensity"
    )

    LaunchedEffect(active, reduceMotion) {
        if (!active || reduceMotion) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { frame ->
                val dt = ((frame - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = frame
                phase += dt * 0.85f
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = Color.Black)

        val w = size.width
        val h = size.height
        val driftX = sin(phase) * w * 0.04f
        val driftY = cos(phase * 0.7f) * h * 0.03f

        // Primary diagonal volumetric lime ribbon
        val ribbon = Path().apply {
            moveTo(-w * 0.15f, h * 0.56f + driftY)
            cubicTo(
                w * 0.25f + driftX, h * 0.42f,
                w * 0.65f - driftX, h * 0.48f,
                w * 1.15f, h * 0.20f - driftY
            )
        }
        drawPath(
            path = ribbon,
            color = DowniPalette.Lime.copy(alpha = 0.11f * glowScale),
            style = Stroke(width = w * 0.46f, cap = StrokeCap.Round)
        )
        drawPath(
            path = ribbon,
            color = DowniPalette.Lime.copy(alpha = 0.18f * glowScale),
            style = Stroke(width = w * 0.22f, cap = StrokeCap.Round)
        )

        // Soft upper-right & lower-left ambient blooms for glass refraction
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    DowniPalette.Lime.copy(alpha = 0.22f * glowScale),
                    Color.Transparent
                ),
                center = Offset(w * 0.82f + driftX, h * 0.24f + driftY),
                radius = w * 0.65f
            ),
            radius = w * 0.65f,
            center = Offset(w * 0.82f + driftX, h * 0.24f + driftY)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    DowniPalette.Lime.copy(alpha = 0.18f * glowScale),
                    Color.Transparent
                ),
                center = Offset(w * 0.18f - driftX, h * 0.52f - driftY),
                radius = w * 0.58f
            ),
            radius = w * 0.58f,
            center = Offset(w * 0.18f - driftX, h * 0.52f - driftY)
        )
    }
}
