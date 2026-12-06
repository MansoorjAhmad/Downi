package com.omnidownloader.app.ui.spatial

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnidownloader.app.engine.FormatOption
import com.omnidownloader.app.ui.components.accessibleTapTarget
import com.omnidownloader.app.ui.components.pressScale
import com.omnidownloader.app.ui.theme.DowniPalette
import dev.chrisbanes.haze.HazeState

/**
 * Floating frosted-glass quality pill bar populated from real engine formats
 * (or default quality tiers before inspect).
 */
@Composable
fun SpatialQualityPillBar(
    formats: List<FormatOption>,
    selectedIndex: Int,
    hazeState: HazeState?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (formats.isEmpty()) return
    val pillShape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .spatialGlass(
                hazeState = hazeState,
                shape = pillShape,
                blurRadius = 20.dp,
                tintAlpha = 0.62f
            )
            .padding(4.dp)
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(formats) { idx, option ->
                val selected = idx == selectedIndex
                val label = shortFormatTag(option)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(pillShape)
                        .background(if (selected) DowniPalette.Lime else Color.Transparent)
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (selected) DowniPalette.Obsidian else DowniPalette.TextSecondary
                    )
                }
            }
        }
    }
}

private fun shortFormatTag(option: FormatOption): String {
    if (option.isAudio) return "OPUS"
    val raw = option.label.trim()
    return when {
        "2160" in raw || "4K" in raw.uppercase() -> "4K"
        "1440" in raw -> "1440"
        "1080" in raw -> "1080"
        "720" in raw -> "720"
        "480" in raw -> "480"
        "360" in raw -> "360"
        else -> raw.take(8).uppercase()
    }
}

/**
 * Tactile white pill CAPTURE trigger with Electric Lime halo glow.
 * Morphs into Cancel-only when a download is active (D-001).
 */
@Composable
fun SpatialCaptureButton(
    isCapturing: Boolean,
    enabled: Boolean,
    label: String,
    onCapture: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isCapturing) {
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(999.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DowniPalette.Rose.copy(alpha = 0.65f)),
            modifier = modifier
                .fillMaxWidth(0.56f)
                .height(54.dp)
                .accessibleTapTarget()
                .pressScale()
        ) {
            Text(
                "CANCEL",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = DowniPalette.Rose
            )
        }
    } else {
        Button(
            onClick = onCapture,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = Color.Black,
                disabledContainerColor = Color.White.copy(alpha = 0.14f),
                disabledContentColor = Color.White.copy(alpha = 0.4f)
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = modifier
                .fillMaxWidth(0.56f)
                .height(54.dp)
                .then(
                    if (enabled) {
                        Modifier.shadow(
                            elevation = 22.dp,
                            shape = RoundedCornerShape(999.dp),
                            ambientColor = DowniPalette.Lime,
                            spotColor = DowniPalette.Lime
                        )
                    } else Modifier
                )
                .accessibleTapTarget()
                .pressScale(enabled)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
