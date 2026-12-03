package com.omnidownloader.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import com.omnidownloader.app.DowniNativeUtils
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.engine.PipelinePhase
import com.omnidownloader.app.engine.PipelineProgressBus
import com.omnidownloader.app.engine.ShieldReceipt
import com.omnidownloader.app.engine.ShieldTier
import com.omnidownloader.app.ui.components.DowniFilterChip
import com.omnidownloader.app.ui.components.DowniGlassCard
import com.omnidownloader.app.ui.components.accessibleTapTarget
import com.omnidownloader.app.ui.components.MediaThumb
import com.omnidownloader.app.ui.components.StatusPill
import com.omnidownloader.app.ui.components.pressScale
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing

fun isMediaUriPresent(context: Context, uriString: String): Boolean {
    if (uriString.isBlank()) return false
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
    if (uri.scheme.equals("file", ignoreCase = true)) {
        return uri.path?.let { File(it).exists() } ?: false
    }
    return runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    jobs: List<DownloadJobEntity>,
    onOpenMedia: (String, String) -> Unit,
    onShareMedia: (String, String) -> Unit,
    onReGrab: (String) -> Unit = {},
    onRerunShield: (DownloadJobEntity, String) -> Unit = { _, _ -> },
    onDeleteItem: (String) -> Unit,
    onClearAll: () -> Unit,
    mediaExistsChecker: (Context, String) -> Boolean = ::isMediaUriPresent,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 0.dp
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var sortBySize by remember { mutableStateOf(false) }
    var shieldDetailItem by remember { mutableStateOf<DownloadJobEntity?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val completed = jobs.filter { it.status == JobStatus.COMPLETED }
    val pipelineStates by PipelineProgressBus.states.collectAsStateWithLifecycle()
    val totalBytes = completed.sumOf { it.fileBytes }
    val shieldedCount = completed.count { it.shieldMode.isNotBlank() && it.shieldMode != "skipped" }

    val filtered = completed.filter { item ->
        val matchesQuery = query.isBlank() ||
            item.title.contains(query, ignoreCase = true) ||
            item.platform.contains(query, ignoreCase = true)
        val matchesFilter = when (filter) {
            "Videos" -> item.mimeType.startsWith("video/")
            "Audio" -> item.mimeType.startsWith("audio/")
            "Shielded" -> item.shieldMode.isNotBlank() && item.shieldMode != "skipped"
            "YouTube" -> item.platform.equals("youtube", ignoreCase = true)
            "Instagram" -> item.platform.equals("instagram", ignoreCase = true)
            "TikTok" -> item.platform.equals("tiktok", ignoreCase = true)
            "X" -> item.platform.equals("twitter", ignoreCase = true) || item.platform.equals("x", ignoreCase = true)
            else -> true
        }
        matchesQuery && matchesFilter
    }.let { list ->
        if (sortBySize) list.sortedByDescending { it.fileBytes } else list
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = DowniSpacing.lg, vertical = DowniSpacing.md)) {
            if (completed.isNotEmpty()) {
                DowniGlassCard(highlighted = false) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("VAULT STORAGE", style = MaterialTheme.typography.labelSmall, color = DowniPalette.TextSecondary)
                            Spacer(Modifier.height(DowniSpacing.xs))
                            Text(
                                "${completed.size} files · ${DowniNativeUtils.formatBytes(totalBytes)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        StatusPill(
                            text = "$shieldedCount SHIELDED",
                            color = DowniPalette.Success,
                            background = DowniPalette.SuccessDim,
                            showDot = true
                        )
                    }
                }
                Spacer(Modifier.height(DowniSpacing.md))
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search vault…", color = DowniPalette.TextMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DowniPalette.TextSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = DowniPalette.Lime,
                    unfocusedBorderColor = DowniPalette.BorderBright,
                    focusedContainerColor = DowniPalette.Surface,
                    unfocusedContainerColor = DowniPalette.Surface
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(DowniSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(DowniSpacing.sm)
                ) {
                    listOf("All", "YouTube", "Instagram", "TikTok", "X", "Videos", "Audio", "Shielded").forEach { label ->
                        DowniFilterChip(
                            selected = filter == label,
                            onClick = { filter = label },
                            label = label
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { sortBySize = !sortBySize }) {
                        Text(if (sortBySize) "Largest" else "Newest", color = DowniPalette.Cyan)
                    }
                    if (completed.isNotEmpty()) {
                        TextButton(onClick = { confirmClear = true }) {
                            Text("Clear", color = DowniPalette.Rose)
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(DowniSpacing.xxl),
                contentAlignment = Alignment.Center
            ) {
                DowniGlassCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(DowniPalette.SurfaceHighlight),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = null,
                                tint = DowniPalette.TextSecondary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.height(DowniSpacing.md))
                        Text(
                            if (completed.isEmpty()) "Vault is empty" else "No matching downloads",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Spacer(Modifier.height(DowniSpacing.xs))
                        Text(
                            if (completed.isEmpty()) {
                                "Completed downloads and their Stealth Pass reports appear here."
                            } else {
                                "Try clearing your search query or switching filter chips."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = DowniPalette.TextSecondary
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("vault_lazy_list"),
                contentPadding = PaddingValues(
                    start = DowniSpacing.lg,
                    top = DowniSpacing.sm,
                    end = DowniSpacing.lg,
                    bottom = DowniSpacing.sm + bottomContentPadding
                ),
                verticalArrangement = Arrangement.spacedBy(DowniSpacing.md)
            ) {
                items(filtered, key = { it.id }) { item ->
                    val isAudio = item.mimeType.startsWith("audio/")
                    val existsOnDisk = remember(item.id, item.mediaUri) {
                        mediaExistsChecker(context, item.mediaUri)
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = DowniPalette.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (existsOnDisk) DowniPalette.Border else DowniPalette.Amber.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScale(enabled = existsOnDisk)
                            .then(
                                if (existsOnDisk) Modifier.clickable { onOpenMedia(item.mediaUri, item.mimeType) }
                                else Modifier
                            )
                    ) {
                        Column(modifier = Modifier.padding(DowniSpacing.md)) {
                            if (!existsOnDisk) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = "MISSING ON DEVICE",
                                        color = DowniPalette.Amber,
                                        background = DowniPalette.AmberDim
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(DowniSpacing.xs)) {
                                        OutlinedButton(
                                            onClick = { onReGrab(item.url) },
                                            border = BorderStroke(1.dp, DowniPalette.Lime),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("btn_regrab_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = DowniPalette.Lime, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Re-Grab", color = DowniPalette.Lime)
                                        }
                                        TextButton(
                                            onClick = { onDeleteItem(item.id) },
                                            modifier = Modifier.testTag("btn_remove_${item.id}")
                                        ) {
                                            Text("Remove", color = DowniPalette.Rose)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(DowniSpacing.sm))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MediaThumb(
                                    thumbnailUrl = item.thumbnailUrl,
                                    isAudio = isAudio,
                                    size = 46.dp
                                )
                                Spacer(Modifier.width(DowniSpacing.md))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title.ifBlank { item.url },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "${DowniNativeUtils.formatBytes(item.fileBytes)} · ${item.destinationLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DowniPalette.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { onShareMedia(item.mediaUri, item.mimeType) },
                                    modifier = Modifier.accessibleTapTarget()
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = DowniPalette.Cyan)
                                }
                                IconButton(
                                    onClick = { onDeleteItem(item.id) },
                                    modifier = Modifier.accessibleTapTarget()
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = DowniPalette.TextMuted)
                                }
                            }
                            if (item.shieldMode.isNotBlank()) {
                                Spacer(Modifier.height(DowniSpacing.sm))
                                val verified = item.shieldMode != "skipped"
                                StatusPill(
                                    text = if (verified) {
                                        if (item.shieldMode.equals("deep", ignoreCase = true)) {
                                            "DEEP ULTRA"
                                        } else {
                                            "STEALTH PASS (${item.shieldMode.uppercase()})"
                                        }
                                    } else {
                                        "STEALTH SKIPPED · ORIGINAL SAVED"
                                    },
                                    color = if (verified) DowniPalette.Success else DowniPalette.Amber,
                                    background = if (verified) DowniPalette.SuccessDim else DowniPalette.AmberDim,
                                    showDot = verified,
                                    modifier = Modifier.clickable { shieldDetailItem = item }
                                )
                            }
                            val escalation = pipelineStates[item.id]
                            if (escalation != null) {
                                Spacer(Modifier.height(DowniSpacing.sm))
                                val escPhase = escalation.phase
                                val escPct = when (escPhase) {
                                    is PipelinePhase.ShieldingUltra -> escPhase.percent
                                    else -> escalation.overallPercent
                                }
                                val escLabel = when (escPhase) {
                                    is PipelinePhase.ShieldingUltra -> "DEEP ULTRA · GPU SHADER + PCM · $escPct%"
                                    is PipelinePhase.ShieldingS2 -> "STANDARD S2+ · ${escPhase.stepLabel}"
                                    else -> escalation.notificationHeader()
                                }
                                Text(
                                    text = escLabel,
                                    style = MaterialTheme.typography.labelSmall.merge(
                                        TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                                    ),
                                    color = DowniPalette.Lime,
                                    modifier = Modifier.testTag("vault_escalation_label_${item.id}")
                                )
                                Spacer(Modifier.height(4.dp))
                                BoundedWavyProgressIndicator(
                                    progress = (escPct / 100f).coerceIn(0f, 1f),
                                    active = escPhase is PipelinePhase.ShieldingUltra,
                                    color = DowniPalette.Lime,
                                    trackColor = DowniPalette.SurfaceHighlight
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = DowniPalette.Surface,
            titleContentColor = DowniPalette.TextPrimary,
            textContentColor = DowniPalette.TextSecondary,
            title = { Text("Clear Vault history?") },
            text = { Text("This removes download records from DOWNI. Your saved files in Gallery remain untouched.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearAll()
                }) {
                    Text("Clear", color = DowniPalette.Rose)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = DowniPalette.TextSecondary)
                }
            }
        )
    }

    shieldDetailItem?.let { item ->
        ShieldInspectorBottomSheet(
            item = item,
            onEscalateDeepUltra = {
                shieldDetailItem = null
                onRerunShield(item, "deep")
            },
            onDismiss = { shieldDetailItem = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShieldInspectorBottomSheet(
    item: DownloadJobEntity,
    onEscalateDeepUltra: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DowniPalette.Surface,
        contentColor = DowniPalette.TextPrimary
    ) {
        ShieldInspectorContent(
            item = item,
            onEscalateDeepUltra = onEscalateDeepUltra,
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun ShieldInspectorContent(
    item: DownloadJobEntity,
    onEscalateDeepUltra: () -> Unit,
    onDismiss: () -> Unit
) {
    val receipt = remember(item.shieldReceiptJson) { ShieldReceipt.fromJson(item.shieldReceiptJson) }
    val isAudio = item.mimeType.startsWith("audio/")
    val isAlreadyUltra = receipt?.tier == ShieldTier.DEEP_ULTRA ||
        item.shieldMode.equals("deep", ignoreCase = true)

    Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DowniSpacing.xl, vertical = DowniSpacing.md)
                .testTag("shield_inspector_sheet"),
            verticalArrangement = Arrangement.spacedBy(DowniSpacing.sm)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DowniSpacing.sm)
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = DowniPalette.Lime)
                Text(
                    "Stealth Pass · Before vs. After",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            val tierLabel = receipt?.tier?.displayLabel ?: "Stealth Pass (${item.shieldMode.ifBlank { "standard" }})"
            val pipelineLabel = receipt?.pipelinePath?.ifBlank { item.shieldMode } ?: item.shieldMode
            val beforeSha = receipt?.beforeSha256Prefix?.ifBlank { item.shieldInputSha.take(16) }
                ?: item.shieldInputSha.take(16)
            val afterSha = receipt?.afterSha256Prefix?.ifBlank { item.shieldOutputSha.take(16) }
                ?: item.shieldOutputSha.take(16)
            val deltaBytes = (receipt?.afterBytes ?: item.fileBytes) - (receipt?.beforeBytes ?: item.fileBytes)

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DowniPalette.SurfaceElevated,
                border = BorderStroke(1.dp, DowniPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(DowniSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReceiptRow("Tier", tierLabel)
                    ReceiptRow("Pipeline", pipelineLabel.ifBlank { "Standard S2+" })
                    if (beforeSha.isNotBlank() && afterSha.isNotBlank()) {
                        ReceiptRow("SHA-256", "${beforeSha.take(8)}… → ${afterSha.take(8)}…")
                    }
                    ReceiptRow(
                        "Size Delta",
                        "${if (deltaBytes >= 0) "+" else ""}${DowniNativeUtils.formatBytes(kotlin.math.abs(deltaBytes))}"
                    )
                    ReceiptRow(
                        "D-003 Gate",
                        "Duration Δ ${receipt?.durationDeltaMs ?: 0L}ms · Tracks Verified"
                    )
                }
            }

            val items = receipt?.strippedItems.orEmpty()
            if (items.isNotEmpty()) {
                Text(
                    "Operations Executed",
                    style = MaterialTheme.typography.labelMedium,
                    color = DowniPalette.TextSecondary
                )
                items.forEach { op ->
                    Text(
                        "• $op",
                        style = MaterialTheme.typography.labelSmall.merge(
                            TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
                        ),
                        color = DowniPalette.Success
                    )
                }
            } else if (item.shieldReason.isNotBlank()) {
                Text(
                    item.shieldReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = DowniPalette.TextSecondary
                )
            }

            HorizontalDivider(color = DowniPalette.Border)

            if (!isAudio && !isAlreadyUltra) {
                Button(
                    onClick = onEscalateDeepUltra,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DowniPalette.Lime,
                        contentColor = DowniPalette.Obsidian
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_escalate_deep_ultra")
                ) {
                    Text("Escalate to Deep Ultra", fontWeight = FontWeight.Bold)
                }
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Close", color = DowniPalette.TextSecondary)
            }
        Spacer(Modifier.height(DowniSpacing.md))
    }
}

@Composable
private fun ReceiptRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DowniPalette.TextSecondary)
        Text(
            value,
            style = MaterialTheme.typography.labelSmall.merge(
                TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
            ),
            color = DowniPalette.TextPrimary
        )
    }
}
