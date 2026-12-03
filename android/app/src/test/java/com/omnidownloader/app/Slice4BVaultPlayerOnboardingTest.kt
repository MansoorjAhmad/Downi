package com.omnidownloader.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.service.DowniMediaService
import com.omnidownloader.app.ui.components.FullScreenVaultPlayer
import com.omnidownloader.app.ui.components.OnboardingOverlay
import com.omnidownloader.app.ui.components.StartupPermissionsOverlay
import com.omnidownloader.app.ui.screens.HistoryScreen
import com.omnidownloader.app.ui.theme.DowniTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Slice4BVaultPlayerOnboardingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun vaultScreen_missingFileDetection_offersReGrabAndRemove() {
        var reGrabUrl = ""
        var removedId = ""
        val missingJob = DownloadJobEntity(
            id = "vault_missing_1",
            url = "https://youtu.be/missing123",
            title = "Deleted Video",
            platform = "youtube",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/external/video/media/404",
            mimeType = "video/mp4",
            fileBytes = 4_000_000L
        )

        composeRule.setContent {
            DowniTheme {
                HistoryScreen(
                    jobs = listOf(missingJob),
                    onOpenMedia = { _, _ -> },
                    onShareMedia = { _, _ -> },
                    onReGrab = { reGrabUrl = it },
                    onDeleteItem = { removedId = it },
                    onClearAll = {},
                    mediaExistsChecker = { _, _ -> false }
                )
            }
        }

        composeRule.onNodeWithText("MISSING ON DEVICE").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_regrab_vault_missing_1").performClick()
        assertEquals("https://youtu.be/missing123", reGrabUrl)

        composeRule.onNodeWithTag("btn_remove_vault_missing_1").performClick()
        assertEquals("vault_missing_1", removedId)
    }

    @Test
    fun vaultScreen_platformFilters_filterByYouTubeAndTikTok() {
        val yt = DownloadJobEntity(
            id = "yt_1",
            url = "https://youtu.be/1",
            title = "YouTube Documentary",
            platform = "youtube",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/1",
            mimeType = "video/mp4"
        )
        val tt = DownloadJobEntity(
            id = "tt_1",
            url = "https://tiktok.com/@u/video/1",
            title = "TikTok Clip",
            platform = "tiktok",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/2",
            mimeType = "video/mp4"
        )

        composeRule.setContent {
            DowniTheme {
                HistoryScreen(
                    jobs = listOf(yt, tt),
                    onOpenMedia = { _, _ -> },
                    onShareMedia = { _, _ -> },
                    onDeleteItem = {},
                    onClearAll = {},
                    mediaExistsChecker = { _, _ -> true }
                )
            }
        }

        composeRule.onNodeWithText("YouTube").performScrollTo().performClick()
        composeRule.onNodeWithText("YouTube Documentary").assertIsDisplayed()
        composeRule.onNodeWithText("TikTok Clip").assertDoesNotExist()

        composeRule.onNodeWithText("TikTok").performScrollTo().performClick()
        composeRule.onNodeWithText("TikTok Clip").assertIsDisplayed()
        composeRule.onNodeWithText("YouTube Documentary").assertDoesNotExist()
    }

    @Test
    fun fullScreenVaultPlayer_togglesBackgroundAudioMode() {
        DowniMediaService.setAudioOnlyMode(false)
        val item = DownloadJobEntity(
            id = "play_1",
            url = "https://youtu.be/play1",
            title = "Player Clip",
            platform = "youtube",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/external/video/media/555",
            mimeType = "video/mp4",
            fileBytes = 10_000_000L
        )

        composeRule.setContent {
            DowniTheme {
                FullScreenVaultPlayer(
                    item = item,
                    actionBusy = false,
                    isInPipMode = false,
                    onDismiss = {},
                    onShare = { _, _ -> },
                    onOpenExternal = { _, _ -> },
                    onRerunShield = { _, _ -> },
                    onExtractAudio = {},
                    connectToService = false,
                    videoSurface = { _, _ -> Box(Modifier.fillMaxSize()) }
                )
            }
        }

        composeRule.onNodeWithTag("fullscreen_player").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_player_audio_mode").performClick()
        composeRule.onNodeWithText("BACKGROUND AUDIO ACTIVE").assertIsDisplayed()
        assertTrue(DowniMediaService.playbackState.value.isAudioOnly)
        DowniMediaService.setAudioOnlyMode(false)
    }

    @Test
    fun onboardingOverlay_skipAndGetStarted_dismissCleanly() {
        var dismissed = false
        composeRule.setContent {
            DowniTheme {
                OnboardingOverlay(onDismiss = { dismissed = true })
            }
        }

        composeRule.onNodeWithTag("onboarding_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("DowniDrop Ghost Sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Quick Settings Tile").assertIsDisplayed()
        composeRule.onNodeWithText("Tasker / MacroDroid API").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_onboarding_skip").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun startupPermissionsOverlay_requestsNotificationsAndDismisses() {
        var notifRequested = false
        var installOpened = false
        var dismissed = false

        composeRule.setContent {
            DowniTheme {
                StartupPermissionsOverlay(
                    versionName = "4.1.0",
                    isUpdate = true,
                    notificationsGranted = false,
                    canInstallUpdates = false,
                    onRequestNotifications = { notifRequested = true },
                    onOpenInstallPermission = { installOpened = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("startup_permissions_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("UPDATED TO v4.1.0").assertIsDisplayed()
        composeRule.onNodeWithText("Allow notifications & updates").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_permission_action_install_app_updates").performScrollTo().performClick()
        assertTrue(installOpened)

        composeRule.onNodeWithTag("btn_permissions_allow").performScrollTo().performClick()
        assertTrue(notifRequested)

        composeRule.onNodeWithTag("btn_permissions_skip").performScrollTo().performClick()
        assertTrue(dismissed)
    }
}
