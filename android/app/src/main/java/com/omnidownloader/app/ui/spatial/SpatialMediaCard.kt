package com.omnidownloader.app.ui.spatial

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing
import dev.chrisbanes.haze.HazeState
import kotlin.math.PI
import kotlin.math.sin

sealed interface SpatialCardState {
    data object Dormant : SpatialCardState
    data class Sensed(
        val platform: String,
        val hostLabel: String,
        val title: String,
        val subtitle: String,
        val thumbnailUrl: String,
        val shieldLabel: String
    ) : SpatialCardState
    data class Loading(val platform: String, val hostLabel: String) : SpatialCardState
    data class Capturing(
        val title: String,
        val thumbnailUrl: String,
        val percent: Int,
        val speedText: String,
        val stageText: String,
        val shieldLabel: String
    ) : SpatialCardState
    data class Rejected(val reason: String, val raw: String) : SpatialCardState
}

/**
 * 3D-tilted smoked-glass centerpiece card with glowing Electric Lime
 * perimeter progress trace (0% -> 100%).
 */
@Composable
fun SpatialMediaCard(
    state: SpatialCardState,
    hazeState: HazeState?,
    onPasteOrSense: () -> Unit,
    onRetryRejected: () -> Unit,
    onDismissRejected: () -> Unit,
    modifier: Modifier = Modifier
) {
    var targetRotX by remember { mutableFloatStateOf(0f) }
    var targetRotY by remember { mutableFloatStateOf(0f) }
    val rotX by animateFloatAsState(targetRotX, tween(180), label = "cardRotX")
    val rotY by animateFloatAsState(targetRotY, tween(180), label = "cardRotY")

    val progressFraction = when (state) {
        is SpatialCardState.Capturing -> (state.percent.coerceIn(0, 100) / 100f)
        else -> 0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction,
        animationSpec = tween(260),
        label = "perimeterTrace"
    )

    val cardShape = RoundedCornerShape(28.dp)
    val isError = state is SpatialCardState.Rejected

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(340.dp)
            .graphicsLayer {
                rotationX = rotX
                rotationY = rotY
                cameraDistance = 14f * density
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { targetRotX = 0f; targetRotY = 0f },
                    onDragCancel = { targetRotX = 0f; targetRotY = 0f }
                ) { change, dragAmount ->
                    change.consume()
                    targetRotY = (targetRotY + dragAmount.x * 0.08f).coerceIn(-10f, 10f)
                    targetRotX = (targetRotX - dragAmount.y * 0.08f).coerceIn(-10f, 10f)
                }
            }
            .spatialGlass(
                hazeState = hazeState,
                shape = cardShape,
                blurRadius = 26.dp,
                tintAlpha = 0.66f,
                highlightLime = state is SpatialCardState.Capturing
            )
    ) {
        // Dynamic specular glass sheen that shifts with 3D tilt
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.10f),
                            Color.Transparent,
                            DowniPalette.Lime.copy(alpha = 0.05f)
                        ),
                        start = Offset(x = (rotY + 10f) * 28f, y = 0f),
                        end = Offset(x = 600f - rotY * 24f, y = 900f + rotX * 24f)
                    )
                )
        )

        // Glowing Electric Lime perimeter progress trace
        if (animatedProgress > 0.005f || isError) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radiusPx = 28.dp.toPx()
                val fullPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 2f,
                            top = 2f,
                            right = size.width - 2f,
                            bottom = size.height - 2f,
                            cornerRadius = CornerRadius(radiusPx, radiusPx)
                        )
                    )
                }
                val pm = PathMeasure()
                pm.setPath(fullPath, false)
                val tracePath = Path()
                val frac = if (isError) 1f else animatedProgress
                val segLen = pm.length * frac
                pm.getSegment(0f, segLen, tracePath, true)
                val traceColor = if (isError) DowniPalette.Rose else DowniPalette.Lime
                drawPath(
                    path = tracePath,
                    color = traceColor.copy(alpha = 0.35f),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path = tracePath,
                    color = traceColor,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
                if (!isError && frac in 0.01f..0.995f) {
                    val tip = pm.getPosition(segLen)
                    drawCircle(
                        color = DowniPalette.Lime.copy(alpha = 0.45f),
                        radius = 8.dp.toPx(),
                        center = tip
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 3.dp.toPx(),
                        center = tip
                    )
                }
            }
        }

        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220)))
                    .togetherWith(fadeOut(tween(150)))
            },
            label = "spatialCardContent"
        ) { _ ->
        when (val target = state) {
            SpatialCardState.Dormant -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(DowniSpacing.xxl)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(DowniPalette.Lime.copy(alpha = 0.12f))
                    ) {
                        Icon(
                            Icons.Rounded.Link,
                            contentDescription = null,
                            tint = DowniPalette.Lime,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.height(DowniSpacing.lg))
                    Text(
                        "Ready for a link",
                        style = MaterialTheme.typography.headlineSmall,
                        color = DowniPalette.TextPrimary
                    )
                    Spacer(Modifier.height(DowniSpacing.xs))
                    Text(
                        "Copy a URL or share from any app",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowniPalette.TextSecondary
                    )
                    Spacer(Modifier.height(DowniSpacing.lg))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        onClick = onPasteOrSense
                    ) {
                        Text(
                            "PASTE FROM CLIPBOARD",
                            style = MaterialTheme.typography.labelMedium,
                            color = DowniPalette.Lime,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            is SpatialCardState.Loading -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(DowniSpacing.xl)
                ) {
                    Icon(
                        Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = DowniPalette.Lime,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.height(DowniSpacing.md))
                    Text(
                        "Inspecting ${target.platform}",
                        style = MaterialTheme.typography.titleMedium,
                        color = DowniPalette.TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        target.hostLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = DowniPalette.TextSecondary
                    )
                }
            }

            is SpatialCardState.Sensed -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF0A0C0E))
                    ) {
                        if (target.thumbnailUrl.isNotBlank()) {
                            AsyncImage(
                                model = target.thumbnailUrl,
                                contentDescription = target.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF172114), Color(0xFF0A0D10))
                                        )
                                    )
                            ) {
                                Icon(
                                    Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = DowniPalette.Lime.copy(alpha = 0.7f),
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                                    )
                                )
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Black.copy(alpha = 0.62f)
                            ) {
                                Text(
                                    target.platform.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DowniPalette.Lime,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Black.copy(alpha = 0.62f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = DowniPalette.Lime,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        target.shieldLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DowniPalette.TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        target.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = DowniPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        target.subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = DowniPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            is SpatialCardState.Capturing -> {
                val smoothPct by animateIntAsState(
                    targetValue = target.percent.coerceIn(0, 100),
                    animationSpec = tween(240),
                    label = "smoothPercent"
                )
                val fillFraction by animateFloatAsState(
                    targetValue = (target.percent.coerceIn(0, 100) / 100f),
                    animationSpec = tween(260),
                    label = "plasmaFill"
                )
                var wavePhase by remember { mutableFloatStateOf(0f) }
                LaunchedEffect(Unit) {
                    var last = withFrameNanos { it }
                    while (true) {
                        withFrameNanos { frame ->
                            val dt = ((frame - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                            last = frame
                            wavePhase += dt * 4.5f
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (target.thumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = target.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.20f)
                        )
                    }

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (fillFraction > 0.01f) {
                            val topY = size.height * (1f - fillFraction)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        DowniPalette.Lime.copy(alpha = 0.24f),
                                        DowniPalette.Lime.copy(alpha = 0.05f)
                                    ),
                                    startY = topY,
                                    endY = size.height
                                ),
                                topLeft = Offset(0f, topY),
                                size = Size(size.width, size.height - topY)
                            )
                            drawLine(
                                color = DowniPalette.Lime.copy(alpha = 0.80f),
                                start = Offset(0f, topY),
                                end = Offset(size.width, topY),
                                strokeWidth = 1.8.dp.toPx()
                            )
                            // Rising energy embers inside the plasma chamber
                            for (i in 0 until 18) {
                                val seedX = ((i * 73 + 19) % 100) / 100f
                                val speed = 0.22f + ((i * 37) % 10) * 0.03f
                                val life = ((wavePhase * speed * 0.14f) + i * 0.17f) % 1f
                                val py = size.height - life * (size.height - topY)
                                val px = size.width * seedX + sin(wavePhase * 0.6f + i).toFloat() * 6.dp.toPx()
                                val alpha = sin(life * PI).toFloat().coerceIn(0f, 1f) * 0.55f
                                drawCircle(
                                    color = DowniPalette.Lime.copy(alpha = alpha),
                                    radius = (1.6f + (i % 3) * 0.7f).dp.toPx(),
                                    center = Offset(px, py)
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(DowniSpacing.xl)
                    ) {
                        Text(
                            target.stageText.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = DowniPalette.Lime
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "$smoothPct%",
                            fontSize = 64.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFeatureSettings = "tnum"
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .height(26.dp)
                        ) {
                            val path = Path()
                            val steps = 40
                            for (i in 0..steps) {
                                val fx = i / steps.toFloat()
                                val env = sin(fx * PI).toFloat()
                                val px = size.width * fx
                                val py = size.height / 2f +
                                    sin(fx * PI * 4f + wavePhase).toFloat() * (size.height * 0.34f) * env +
                                    sin(fx * PI * 8f - wavePhase * 1.4f).toFloat() * (size.height * 0.12f) * env
                                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                            }
                            drawPath(
                                path = path,
                                color = DowniPalette.Lime.copy(alpha = 0.28f),
                                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawPath(
                                path = path,
                                color = DowniPalette.Lime,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            target.speedText.ifBlank { target.shieldLabel },
                            style = MaterialTheme.typography.labelMedium,
                            color = DowniPalette.Lime
                        )
                        Spacer(Modifier.height(DowniSpacing.md))
                        Text(
                            target.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DowniPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(DowniSpacing.md))
                        val activeStep = when {
                            "verif" in target.stageText.lowercase() || smoothPct >= 96 -> 3
                            "shield" in target.stageText.lowercase() || smoothPct >= 85 -> 2
                            "mux" in target.stageText.lowercase() || "trim" in target.stageText.lowercase() || smoothPct >= 70 -> 1
                            else -> 0
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("FETCH", "MUX", "SHIELD", "VERIFY").forEachIndexed { idx, stepLabel ->
                                val lit = idx <= activeStep
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (lit) DowniPalette.Lime.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(if (lit) DowniPalette.Lime else DowniPalette.TextMuted.copy(alpha = 0.4f))
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            stepLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (lit) DowniPalette.Lime else DowniPalette.TextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is SpatialCardState.Rejected -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(DowniSpacing.xl)
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = DowniPalette.Rose,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.height(DowniSpacing.md))
                    Text(
                        "Couldn't grab link",
                        style = MaterialTheme.typography.titleMedium,
                        color = DowniPalette.TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        target.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowniPalette.TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(DowniSpacing.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = onRetryRejected) {
                            Text("Retry", color = DowniPalette.Lime)
                        }
                        TextButton(onClick = onDismissRejected) {
                            Text("Dismiss", color = DowniPalette.TextSecondary)
                        }
                    }
                }
            }
        }
        }
    }
}
