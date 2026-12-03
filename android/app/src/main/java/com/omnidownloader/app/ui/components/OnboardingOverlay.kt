package com.omnidownloader.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing

/**
 * Slice 4B: Clean, skippable 1-screen onboarding overlay explaining
 * DowniDrop, Quick Settings Clipboard Grab, and Tasker Intent API.
 */
@Composable
fun OnboardingOverlay(
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(DowniSpacing.lg)
            .navigationBarsPadding()
            .testTag("onboarding_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = DowniPalette.Surface,
            border = BorderStroke(1.dp, DowniPalette.BorderBright),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(DowniSpacing.xl)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "WELCOME TO DOWNI v4.1",
                        color = DowniPalette.Lime,
                        background = DowniPalette.LimeDim,
                        showDot = true
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_onboarding_skip")
                    ) {
                        Text("Skip", color = DowniPalette.TextSecondary)
                    }
                }

                Spacer(Modifier.height(DowniSpacing.md))
                Text(
                    "Fast, local, zero-cookie media grabbing.",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(DowniSpacing.lg))

                OnboardingFeatureRow(
                    icon = Icons.Rounded.Bolt,
                    title = "DowniDrop Ghost Sheet",
                    detail = "Share from YouTube, Instagram, TikTok, or X to grab in < 1s without leaving your app."
                )
                Spacer(Modifier.height(DowniSpacing.md))
                OnboardingFeatureRow(
                    icon = Icons.Rounded.ContentPaste,
                    title = "Quick Settings Tile",
                    detail = "Add 'DOWNI Grab' to your notification shade to grab your clipboard from anywhere."
                )
                Spacer(Modifier.height(DowniSpacing.md))
                OnboardingFeatureRow(
                    icon = Icons.Rounded.Tune,
                    title = "Tasker / MacroDroid API",
                    detail = "Automate grabs via broadcast intent com.omnidownloader.GRAB with url & format extras."
                )

                Spacer(Modifier.height(DowniSpacing.xl))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DowniPalette.Lime,
                        contentColor = DowniPalette.Obsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("btn_onboarding_start")
                ) {
                    Text("Get Started", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun OnboardingFeatureRow(
    icon: ImageVector,
    title: String,
    detail: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = DowniPalette.SurfaceElevated,
            border = BorderStroke(1.dp, DowniPalette.Border),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = DowniPalette.Lime, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(DowniSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = DowniPalette.TextSecondary)
        }
    }
}

/**
 * Shown on first install or first open after an app update so the user sees
 * an upfront explanation for Notifications and Install Unknown Apps permissions.
 */
@Composable
fun StartupPermissionsOverlay(
    versionName: String,
    isUpdate: Boolean,
    notificationsGranted: Boolean,
    canInstallUpdates: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(DowniSpacing.lg)
            .navigationBarsPadding()
            .testTag("startup_permissions_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = DowniPalette.Surface,
            border = BorderStroke(1.dp, DowniPalette.BorderBright),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(DowniSpacing.xl)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = if (isUpdate) "UPDATED TO v$versionName" else "IMPORTANT ALLOW",
                        color = DowniPalette.Lime,
                        background = DowniPalette.LimeDim,
                        showDot = true
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_permissions_skip")
                    ) {
                        Text("Not Now", color = DowniPalette.TextSecondary)
                    }
                }

                Spacer(Modifier.height(DowniSpacing.md))
                Text(
                    "Allow notifications & updates",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "DOWNI needs these permissions for reliable background downloads and one-tap verified updates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DowniPalette.TextSecondary
                )
                Spacer(Modifier.height(DowniSpacing.lg))

                PermissionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Notifications",
                    detail = "Shows live download progress, completion alerts, and background audio controls.",
                    granted = notificationsGranted,
                    actionLabel = null,
                    onAction = null
                )
                Spacer(Modifier.height(DowniSpacing.md))
                PermissionRow(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "Install App Updates",
                    detail = "Allows DOWNI to install SHA-256 verified APK updates directly from Settings.",
                    granted = canInstallUpdates,
                    actionLabel = if (canInstallUpdates) null else "Allow",
                    onAction = if (canInstallUpdates) null else onOpenInstallPermission
                )

                Spacer(Modifier.height(DowniSpacing.xl))
                Button(
                    onClick = {
                        if (!notificationsGranted) {
                            onRequestNotifications()
                        } else {
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DowniPalette.Lime,
                        contentColor = DowniPalette.Obsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("btn_permissions_allow")
                ) {
                    Text(
                        if (!notificationsGranted) "Allow Notifications & Continue" else "Continue",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    detail: String,
    granted: Boolean,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = DowniPalette.SurfaceElevated,
            border = BorderStroke(1.dp, DowniPalette.Border),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = DowniPalette.Lime, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(DowniSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DowniSpacing.xs)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                StatusPill(
                    text = if (granted) "ALLOWED" else "NEEDED",
                    color = if (granted) DowniPalette.Lime else DowniPalette.Amber,
                    background = if (granted) DowniPalette.LimeDim else DowniPalette.AmberDim
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = DowniPalette.TextSecondary)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(DowniSpacing.xs))
                OutlinedButton(
                    onClick = onAction,
                    border = BorderStroke(1.dp, DowniPalette.BorderBright),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("btn_permission_action_${title.lowercase().replace(' ', '_')}")
                ) {
                    Text(actionLabel, color = DowniPalette.Lime)
                }
            }
        }
    }
}
