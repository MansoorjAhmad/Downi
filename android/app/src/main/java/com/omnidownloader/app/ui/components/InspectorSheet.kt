package com.omnidownloader.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.omnidownloader.app.engine.CreatorEditOptions
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.engine.PlaylistInspectResult
import com.omnidownloader.app.engine.ShieldAdvisor
import com.omnidownloader.app.engine.ShieldTier
import com.omnidownloader.app.engine.SponsorBlockClient
import com.omnidownloader.app.ui.InspectUiState
import com.omnidownloader.app.ui.theme.DowniPalette
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorModalHost(
    state: InspectUiState,
    loadingMorePlaylist: Boolean,
    onDismiss: () -> Unit,
    onLoadMorePlaylist: () -> Unit,
    onRetryInspect: () -> Unit = {},
    onGrabBestAnyway: () -> Unit = {},
    onGrabFormat: (InspectResult, String, Boolean, String, CreatorEditOptions) -> Unit,
    onGrabBatch: (List<String>, String) -> Unit
) {
    if (state is InspectUiState.Idle) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DowniPalette.Surface,
        contentColor = DowniPalette.TextPrimary
    ) {
        InspectSheetBody(
            state = state,
            loadingMorePlaylist = loadingMorePlaylist,
            onDismiss = onDismiss,
            onLoadMorePlaylist = onLoadMorePlaylist,
            onRetryInspect = onRetryInspect,
            onGrabBestAnyway = onGrabBestAnyway,
            onGrabFormat = onGrabFormat,
            onGrabBatch = onGrabBatch
        )
    }
}

@Composable
internal fun InspectSheetBody(
    state: InspectUiState,
    loadingMorePlaylist: Boolean,
    onDismiss: () -> Unit,
    onLoadMorePlaylist: () -> Unit,
    onRetryInspect: () -> Unit,
    onGrabBestAnyway: () -> Unit,
    onGrabFormat: (InspectResult, String, Boolean, String, CreatorEditOptions) -> Unit,
    onGrabBatch: (List<String>, String) -> Unit
) {
    when (state) {
        is InspectUiState.Loading -> InspectLoadingSkeleton(url = state.url)

        is InspectUiState.Error -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Text(
                    "COULD NOT INSPECT (${state.cause.uppercase()})",
                    style = MaterialTheme.typography.labelMedium,
                    color = DowniPalette.Rose
                )
                Spacer(Modifier.height(8.dp))
                Text(state.raw, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRetryInspect,
                        border = BorderStroke(1.dp, DowniPalette.BorderBright),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Retry")
                    }
                    Button(
                        onClick = onGrabBestAnyway,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DowniPalette.Lime,
                            contentColor = DowniPalette.Obsidian
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Grab Best", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Close", color = DowniPalette.TextSecondary)
                }
            }
        }

        is InspectUiState.Ready -> {
            SingleVideoSheetContent(
                info = state.result,
                onGrab = { fmt, subs, lang, editOpts ->
                    onGrabFormat(state.result, fmt, subs, lang, editOpts)
                }
            )
        }

        is InspectUiState.PlaylistReady -> {
            PlaylistSheetContent(
                playlist = state.result,
                loadingMore = loadingMorePlaylist,
                onLoadMore = onLoadMorePlaylist,
                onGrabSelected = { urls, fmt -> onGrabBatch(urls, fmt) }
            )
        }

        InspectUiState.Idle -> Unit
    }
}

@Composable
private fun InspectLoadingSkeleton(url: String) {
    val transition = rememberInfiniteTransition(label = "inspectShimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerAlpha"
    )
    val shimmerColor = DowniPalette.SurfaceHighlight.copy(alpha = alpha)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
            .testTag("inspect_skeleton")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(shimmerColor)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.35f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmerColor)
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmerColor)
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmerColor)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            url,
            style = MaterialTheme.typography.labelSmall,
            color = DowniPalette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(14.dp))
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(shimmerColor)
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun SingleVideoSheetContent(
    info: InspectResult,
    onGrab: (formatId: String, subtitles: Boolean, subLang: String, editOptions: CreatorEditOptions) -> Unit
) {
    val formats = info.formats
    var selectedFormat by remember(info.url) {
        mutableStateOf(formats.firstOrNull()?.formatId ?: "best")
    }
    var includeSubs by remember(info.url) { mutableStateOf(false) }
    val selectedLang = info.subtitleLangs.firstOrNull() ?: "en"

    var showCreatorTools by remember(info.url) { mutableStateOf(false) }
    var trimEnabled by remember(info.url) { mutableStateOf(false) }
    val maxSec = info.durationSec.coerceAtLeast(1).toFloat()
    var trimRange by remember(info.url) { mutableStateOf(0f..maxSec) }
    var sponsorBlockEnabled by remember(info.url) { mutableStateOf(false) }
    val sbCategories = remember(info.url) {
        mutableStateListOf<String>().apply { addAll(SponsorBlockClient.DEFAULT_CATEGORIES) }
    }

    val ambientTint = platformAccentColor(info.platform).copy(alpha = 0.09f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.horizontalGradient(listOf(ambientTint, Color.Transparent)))
                .padding(8.dp)
        ) {
            if (info.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = info.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    info.platform.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = DowniPalette.Lime
                )
                Text(
                    info.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (info.uploader.isNotBlank()) {
                    Text(
                        info.uploader,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowniPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("SELECT QUALITY", style = MaterialTheme.typography.labelMedium, color = DowniPalette.TextSecondary)
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(formats, key = { it.formatId }) { fmt ->
                val selected = fmt.formatId == selectedFormat
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) DowniPalette.LimeDim else DowniPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) DowniPalette.Lime else DowniPalette.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedFormat = fmt.formatId }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                fmt.label,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) DowniPalette.Lime else DowniPalette.TextPrimary
                            )
                            if (fmt.detail.isNotBlank()) {
                                Text(
                                    fmt.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DowniPalette.TextSecondary
                                )
                            }
                        }
                        if (fmt.sizeText.isNotBlank()) {
                            Text(
                                fmt.sizeText,
                                style = MaterialTheme.typography.labelMedium.merge(
                                    TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                                ),
                                color = DowniPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        if (info.subtitleLangs.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Include subtitles ($selectedLang)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = includeSubs, onCheckedChange = { includeSubs = it })
            }
        }

        val advisor = remember(info.platform, selectedFormat, info.durationSec) {
            val isAudioFmt = selectedFormat.startsWith("audio", ignoreCase = true)
            val heightPx = when (selectedFormat.lowercase()) {
                "4k" -> 2160
                "1440p" -> 1440
                "1080p" -> 1080
                "720p" -> 720
                else -> 1080
            }
            ShieldAdvisor.recommend(
                platform = info.platform,
                isAudio = isAudioFmt,
                durationSec = info.durationSec.toLong(),
                heightPx = heightPx
            )
        }
        Spacer(Modifier.height(8.dp))
        StatusPill(
            text = advisor.chipText,
            color = if (advisor.recommendedTier == ShieldTier.DEEP_ULTRA) DowniPalette.Lime else DowniPalette.Success,
            background = if (advisor.recommendedTier == ShieldTier.DEEP_ULTRA) DowniPalette.LimeDim else DowniPalette.SuccessDim,
            showDot = true,
            modifier = Modifier.testTag("shield_advisor_chip")
        )

        // Unobtrusive Creator Controls (Range Trim + SponsorBlock k-Anonymity)
        if (info.durationSec > 0 || info.platform.equals("youtube", ignoreCase = true)) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showCreatorTools = !showCreatorTools }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.ContentCut,
                        contentDescription = null,
                        tint = DowniPalette.Lime,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Creator Trim & SponsorBlock",
                        style = MaterialTheme.typography.labelMedium,
                        color = DowniPalette.TextPrimary
                    )
                }
                Text(
                    if (showCreatorTools) "Hide" else "Options",
                    style = MaterialTheme.typography.labelSmall,
                    color = DowniPalette.Lime
                )
            }

            AnimatedVisibility(visible = showCreatorTools) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = DowniPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, DowniPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (info.durationSec > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Range Trim", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = trimEnabled,
                                    onCheckedChange = { trimEnabled = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = DowniPalette.Obsidian,
                                        checkedTrackColor = DowniPalette.Lime
                                    ),
                                    modifier = Modifier.testTag("toggle_range_trim")
                                )
                            }
                            if (trimEnabled) {
                                val startSec = trimRange.start.roundToLong()
                                val endSec = trimRange.endInclusive.roundToLong()
                                Text(
                                    "${formatClock(startSec)} → ${formatClock(endSec)}",
                                    style = MaterialTheme.typography.labelSmall.merge(
                                        TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                                    ),
                                    color = DowniPalette.Lime
                                )
                                RangeSlider(
                                    value = trimRange,
                                    onValueChange = { trimRange = it },
                                    valueRange = 0f..maxSec,
                                    colors = SliderDefaults.colors(
                                        thumbColor = DowniPalette.Lime,
                                        activeTrackColor = DowniPalette.Lime
                                    )
                                )
                            }
                        }

                        if (info.platform.equals("youtube", ignoreCase = true)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = DowniPalette.Cyan,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("SponsorBlock (k-Anon)", style = MaterialTheme.typography.bodyMedium)
                                }
                                Switch(
                                    checked = sponsorBlockEnabled,
                                    onCheckedChange = { sponsorBlockEnabled = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = DowniPalette.Obsidian,
                                        checkedTrackColor = DowniPalette.Lime
                                    ),
                                    modifier = Modifier.testTag("toggle_sponsorblock")
                                )
                            }
                            if (sponsorBlockEnabled) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("sponsor", "intro", "outro", "selfpromo").forEach { cat ->
                                        val selected = cat in sbCategories
                                        DowniFilterChip(
                                            label = cat,
                                            selected = selected,
                                            onClick = {
                                                if (selected && sbCategories.size > 1) {
                                                    sbCategories.remove(cat)
                                                } else if (!selected) {
                                                    sbCategories.add(cat)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                val editOptions = CreatorEditOptions(
                    userTrimStartMs = if (trimEnabled && info.durationSec > 0) {
                        (trimRange.start * 1000f).roundToLong()
                    } else null,
                    userTrimEndMs = if (trimEnabled && info.durationSec > 0) {
                        (trimRange.endInclusive * 1000f).roundToLong()
                    } else null,
                    sponsorBlockEnabled = sponsorBlockEnabled,
                    sponsorBlockCategories = sbCategories.toList()
                )
                onGrab(selectedFormat, includeSubs, selectedLang, editOptions)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = DowniPalette.Lime,
                contentColor = DowniPalette.Obsidian
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("btn_inspect_grab"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Grab Now", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
    }
}

private fun formatClock(totalSec: Long): String {
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

@Composable
private fun PlaylistSheetContent(
    playlist: PlaylistInspectResult,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onGrabSelected: (List<String>, String) -> Unit
) {
    val selectedUrls = remember(playlist) {
        mutableStateListOf<String>().apply { addAll(playlist.items.map { it.url }) }
    }
    var search by remember(playlist) { mutableStateOf("") }
    var batchQuality by remember(playlist) { mutableStateOf("best") }

    val visibleItems = playlist.items.filter {
        search.isBlank() || it.title.contains(search, ignoreCase = true)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            "PLAYLIST · ${playlist.items.size} / ${playlist.totalCount} LOADED",
            style = MaterialTheme.typography.labelSmall,
            color = DowniPalette.Lime
        )
        Text(
            playlist.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Filter playlist items…", color = DowniPalette.TextMuted) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = DowniPalette.Lime,
                unfocusedBorderColor = DowniPalette.Border,
                focusedContainerColor = DowniPalette.SurfaceElevated,
                unfocusedContainerColor = DowniPalette.SurfaceElevated
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("best" to "Best", "1080" to "1080p", "720" to "720p", "audio" to "Audio").forEach { (id, label) ->
                DowniFilterChip(
                    selected = batchQuality == id,
                    onClick = { batchQuality = id },
                    label = label
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                selectedUrls.clear()
                selectedUrls.addAll(visibleItems.map { it.url })
            }) { Text("Select All") }
            OutlinedButton(onClick = { selectedUrls.clear() }) { Text("Clear") }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(visibleItems, key = { it.url }) { item ->
                val checked = item.url in selectedUrls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (checked) selectedUrls.remove(item.url) else selectedUrls.add(item.url)
                        }
                        .padding(vertical = 2.dp)
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { isChecked ->
                            if (isChecked) {
                                if (item.url !in selectedUrls) selectedUrls.add(item.url)
                            } else {
                                selectedUrls.remove(item.url)
                            }
                        }
                    )
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (playlist.hasMore) {
                item {
                    TextButton(
                        onClick = onLoadMore,
                        enabled = !loadingMore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (loadingMore) "Loading more…" else "Load More")
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { onGrabSelected(selectedUrls.toList(), batchQuality) },
            enabled = selectedUrls.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(
                containerColor = DowniPalette.Lime,
                contentColor = DowniPalette.Obsidian
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Grab ${selectedUrls.size} Selected", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
    }
}
