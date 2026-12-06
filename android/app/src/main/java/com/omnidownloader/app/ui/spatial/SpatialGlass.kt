package com.omnidownloader.app.ui.spatial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.omnidownloader.app.ui.theme.DowniPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeChild

/**
 * SG-001: Real frosted smoked-glass surface modifier using Haze live backdrop blur,
 * translucent smoked-obsidian tint, and a 1dp specular rim gradient.
 */
fun Modifier.spatialGlass(
    hazeState: HazeState?,
    shape: Shape = RoundedCornerShape(24.dp),
    blurRadius: Dp = 24.dp,
    tintAlpha: Float = 0.64f,
    highlightLime: Boolean = false,
    borderWidth: Dp = 1.dp
): Modifier = composed {
    val borderBrush = if (highlightLime) {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.34f),
                DowniPalette.Lime.copy(alpha = 0.65f),
                Color.White.copy(alpha = 0.14f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.08f),
                DowniPalette.Lime.copy(alpha = 0.18f)
            )
        )
    }

    this
        .clip(shape)
        .then(
            if (hazeState != null) {
                Modifier.hazeChild(
                    state = hazeState,
                    shape = shape,
                    style = HazeStyle(
                        tint = Color(0xFF0C0E10).copy(alpha = tintAlpha),
                        blurRadius = blurRadius,
                        noiseFactor = 0f
                    )
                )
            } else {
                Modifier.background(Color(0xFF0E1114).copy(alpha = 0.86f))
            }
        )
        .background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.22f)
                )
            )
        )
        .border(width = borderWidth, brush = borderBrush, shape = shape)
}
