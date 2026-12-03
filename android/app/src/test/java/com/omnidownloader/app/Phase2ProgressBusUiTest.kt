package com.omnidownloader.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.engine.PipelinePhase
import com.omnidownloader.app.engine.PipelineProgressBus
import com.omnidownloader.app.ui.screens.HistoryScreen
import com.omnidownloader.app.ui.screens.QueueScreen
import com.omnidownloader.app.ui.theme.DowniTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase2ProgressBusUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        PipelineProgressBus.clearAll()
    }

    @Test
    fun pipelineProgressBus_throttleAndSanitizedDiagnosticWorkCorrectly() {
        // 350ms throttle: same phase within 100ms is throttled; phase change or >= 350ms passes.
        assertTrue(PipelineProgressBus.shouldPostNotification(0L, 1000L, phaseChanged = false, isTerminal = false))
        assertFalse(PipelineProgressBus.shouldPostNotification(1000L, 1100L, phaseChanged = false, isTerminal = false))
        assertTrue(PipelineProgressBus.shouldPostNotification(1000L, 1360L, phaseChanged = false, isTerminal = false))
        assertTrue(PipelineProgressBus.shouldPostNotification(1000L, 1050L, phaseChanged = true, isTerminal = false))
        assertTrue(PipelineProgressBus.shouldPostNotification(1000L, 1010L, phaseChanged = false, isTerminal = true))

        val failedJob = DownloadJobEntity(
            id = "fail_1",
            url = "https://www.youtube.com/watch?v=secretToken123",
            platform = "youtube",
            formatId = "1080p",
            shieldTier = "deep",
            status = JobStatus.FAILED,
            errorCause = "http_403",
            statusText = "Access denied"
        )
        val diag = PipelineProgressBus.buildSanitizedDiagnostic(failedJob)
        assertTrue(diag.contains("www.youtube.com"))
        assertTrue(diag.contains("http_403"))
        assertFalse(diag.contains("secretToken123"))
    }

    @Test
    fun queueScreen_rendersFourStageMicroStepperAndDeepUltraProgress() {
        val job = DownloadJobEntity(
            id = "job_ultra_1",
            url = "https://youtu.be/test",
            title = "4K Sample",
            platform = "youtube",
            status = JobStatus.SHIELDING,
            progress = 97
        )
        PipelineProgressBus.emit(
            jobId = "job_ultra_1",
            title = "4K Sample",
            phase = PipelinePhase.ShieldingUltra(percent = 64, etaSec = 2),
            overallPercent = 90
        )

        composeRule.setContent {
            DowniTheme {
                QueueScreen(
                    jobs = listOf(job),
                    onCancelJob = {},
                    onCancelAll = {},
                    onRetry = {},
                    onDismissJob = {},
                    onRetryAllFailed = {},
                    onClearFailed = {}
                )
            }
        }

        composeRule.onNodeWithTag("pipeline_micro_stepper").assertIsDisplayed()
        composeRule.onNodeWithText("✓ FETCH").assertIsDisplayed()
        composeRule.onNodeWithText("✓ MUX").assertIsDisplayed()
        composeRule.onNodeWithText("SHIELD").assertIsDisplayed()
        composeRule.onNodeWithText("VERIFY").assertIsDisplayed()
        composeRule.onNodeWithText("90%").assertIsDisplayed()
        composeRule.onNodeWithText("Deep Ultra · GPU + PCM (64%)").assertIsDisplayed()
    }

    @Test
    fun historyScreen_rendersInlineVaultEscalationProgressOverlay() {
        val item = DownloadJobEntity(
            id = "vault_esc_1",
            url = "https://youtu.be/esc1",
            title = "Vault Clip",
            platform = "youtube",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/10",
            mimeType = "video/mp4",
            fileBytes = 2_000_000L,
            shieldMode = "remux"
        )
        PipelineProgressBus.emit(
            jobId = "vault_esc_1",
            title = "Vault Clip",
            phase = PipelinePhase.ShieldingUltra(percent = 52, etaSec = 3),
            overallPercent = 52
        )

        composeRule.setContent {
            DowniTheme {
                HistoryScreen(
                    jobs = listOf(item),
                    onOpenMedia = { _, _ -> },
                    onShareMedia = { _, _ -> },
                    onDeleteItem = {},
                    onClearAll = {},
                    mediaExistsChecker = { _, _ -> true }
                )
            }
        }

        composeRule.onNodeWithTag("vault_escalation_label_vault_esc_1", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("DEEP ULTRA · GPU SHADER + PCM · 52%").assertIsDisplayed()
    }

    @Test
    fun queueScreen_hidesShieldStepWhenShieldDisabled() {
        val job = DownloadJobEntity(
            id = "job_noshield_1",
            url = "https://youtu.be/noshield",
            title = "Plain Clip",
            platform = "youtube",
            makeUnique = false,
            status = JobStatus.RUNNING,
            progress = 40
        )
        PipelineProgressBus.emit(
            jobId = "job_noshield_1",
            title = "Plain Clip",
            phase = PipelinePhase.Fetching(400, 1000, 100, 6),
            overallPercent = 40,
            shieldEnabled = false
        )

        composeRule.setContent {
            DowniTheme {
                QueueScreen(
                    jobs = listOf(job),
                    onCancelJob = {},
                    onCancelAll = {},
                    onRetry = {},
                    onDismissJob = {},
                    onRetryAllFailed = {},
                    onClearFailed = {}
                )
            }
        }

        composeRule.onNodeWithText("FETCH").assertIsDisplayed()
        composeRule.onNodeWithText("MUX").assertIsDisplayed()
        composeRule.onNodeWithText("VERIFY").assertIsDisplayed()
        composeRule.onNodeWithText("SHIELD").assertDoesNotExist()
    }
}
