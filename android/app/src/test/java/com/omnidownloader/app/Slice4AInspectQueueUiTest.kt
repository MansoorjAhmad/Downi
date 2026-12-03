package com.omnidownloader.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.engine.CreatorEditOptions
import com.omnidownloader.app.engine.FormatOption
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.ui.InspectUiState
import com.omnidownloader.app.ui.components.InspectSheetBody
import com.omnidownloader.app.ui.components.SingleVideoSheetContent
import com.omnidownloader.app.ui.screens.QueueScreen
import com.omnidownloader.app.ui.theme.DowniTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Slice4AInspectQueueUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun inspectLoading_showsShimmerSkeleton() {
        composeRule.setContent {
            DowniTheme {
                InspectSheetBody(
                    state = InspectUiState.Loading("https://youtu.be/abc"),
                    loadingMorePlaylist = false,
                    onDismiss = {},
                    onLoadMorePlaylist = {},
                    onRetryInspect = {},
                    onGrabBestAnyway = {},
                    onGrabFormat = { _, _, _, _, _ -> },
                    onGrabBatch = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithTag("inspect_skeleton").assertIsDisplayed()
    }

    @Test
    fun inspectSheet_rangeTrimAndSponsorBlockToggles_wireCreatorEditOptions() {
        var capturedEdit: CreatorEditOptions? = null
        var capturedFormat = ""
        val sample = InspectResult(
            url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Sample 4K Clip",
            uploader = "Creator",
            platform = "youtube",
            thumbnail = "",
            durationSec = 60,
            isPlaylist = false,
            formats = listOf(FormatOption("1080p", "1080p Full HD", "H.264 · MP4", "24 MB")),
            subtitleLangs = emptyList()
        )

        composeRule.setContent {
            DowniTheme {
                SingleVideoSheetContent(
                    info = sample,
                    onGrab = { fmt, _, _, editOpts ->
                        capturedFormat = fmt
                        capturedEdit = editOpts
                    }
                )
            }
        }

        composeRule.onNodeWithText("Creator Trim & SponsorBlock").performClick()
        composeRule.onNodeWithTag("toggle_range_trim").performScrollTo().performClick()
        composeRule.onNodeWithTag("toggle_sponsorblock").performScrollTo().performClick()
        composeRule.onNodeWithTag("btn_inspect_grab").performScrollTo().performClick()

        assertEquals("1080p", capturedFormat)
        assertNotNull(capturedEdit)
        assertEquals(0L, capturedEdit!!.userTrimStartMs)
        assertEquals(60_000L, capturedEdit!!.userTrimEndMs)
        assertTrue(capturedEdit!!.sponsorBlockEnabled)
        assertTrue(capturedEdit!!.sponsorBlockCategories.isNotEmpty())
    }

    @Test
    fun queueScreen_enforcesD001_noPauseOrResume_and_dispatchesCancelAndShieldBadge() {
        var cancelledId = ""
        val shieldingJob = DownloadJobEntity(
            id = "job_1",
            url = "https://youtu.be/xyz",
            title = "Shielding Video",
            platform = "youtube",
            status = JobStatus.SHIELDING,
            progress = 97,
            statusText = "Applying Anti-Repost Shield…"
        )

        composeRule.setContent {
            DowniTheme {
                QueueScreen(
                    jobs = listOf(shieldingJob),
                    onCancelJob = { cancelledId = it },
                    onCancelAll = {},
                    onRetry = {},
                    onDismissJob = {}
                )
            }
        }

        composeRule.onNodeWithText("SHIELD · SCRUBBING").assertIsDisplayed()
        composeRule.onNodeWithText("Pause", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("Resume", substring = true, ignoreCase = true).assertDoesNotExist()

        composeRule.onNodeWithTag("btn_cancel_job_1").performClick()
        assertEquals("job_1", cancelledId)
    }
}
