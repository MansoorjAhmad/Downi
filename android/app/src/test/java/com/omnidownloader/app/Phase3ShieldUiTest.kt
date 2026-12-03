package com.omnidownloader.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.engine.PipelinePhase
import com.omnidownloader.app.engine.PipelineProgressBus
import com.omnidownloader.app.engine.ShieldAdvisor
import com.omnidownloader.app.engine.ShieldReceipt
import com.omnidownloader.app.engine.ShieldTier
import com.omnidownloader.app.ui.components.FullScreenVaultPlayer
import com.omnidownloader.app.ui.screens.ShieldInspectorContent
import com.omnidownloader.app.ui.theme.DowniTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase3ShieldUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        PipelineProgressBus.clearAll()
    }

    @Test
    fun pipelineProgressBus_prunesTerminalStatesAndBoundsMaxEntries() {
        PipelineProgressBus.emit("j1", "A", PipelinePhase.Fetching(10, 100, 10, 5), 10)
        assertTrue(PipelineProgressBus.states.value.containsKey("j1"))

        PipelineProgressBus.emit("j1", "A", PipelinePhase.Completed(ShieldTier.STANDARD_S2_PLUS, "abcd"), 100)
        assertFalse(PipelineProgressBus.states.value.containsKey("j1"))

        repeat(75) { idx ->
            PipelineProgressBus.emit("job_$idx", "T$idx", PipelinePhase.Fetching(1, 10, 1, 1), 10)
        }
        assertTrue(PipelineProgressBus.states.value.size <= PipelineProgressBus.MAX_ACTIVE_ENTRIES)
    }

    @Test
    fun shieldAdvisor_recommendsPerContextWithoutForcing() {
        val audio = ShieldAdvisor.recommend("youtube", isAudio = true, durationSec = 240, heightPx = 0)
        assertEquals(ShieldTier.STANDARD_S2_PLUS, audio.recommendedTier)
        assertTrue(audio.chipText.contains("S2+ Lossless"))

        val tiktok = ShieldAdvisor.recommend("tiktok", isAudio = false, durationSec = 30, heightPx = 1080)
        assertEquals(ShieldTier.DEEP_ULTRA, tiktok.recommendedTier)
        assertTrue(tiktok.chipText.contains("Deep Ultra recommended"))

        val long4k = ShieldAdvisor.recommend("youtube", isAudio = false, durationSec = 600, heightPx = 2160)
        assertEquals(ShieldTier.STANDARD_S2_PLUS, long4k.recommendedTier)
        assertTrue(long4k.chipText.contains("4K"))
    }

    @Test
    fun shieldInspectorBottomSheet_displaysReceiptAndTriggersEscalate() {
        val receipt = ShieldReceipt(
            tier = ShieldTier.STANDARD_S2_PLUS,
            pipelinePath = "remux",
            bitstreamMode = "100% Lossless Copy",
            strippedItems = listOf("C2PA JUMBF Box", "Container Box (udta)"),
            beforeBytes = 5_000_000L,
            afterBytes = 4_998_000L,
            beforeSha256Prefix = "11112222aaaa",
            afterSha256Prefix = "33334444bbbb",
            durationDeltaMs = 0L,
            elapsedMs = 120L
        )
        val item = DownloadJobEntity(
            id = "vault_s2_1",
            url = "https://youtu.be/s2",
            title = "Lossless Clip",
            platform = "youtube",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/22",
            mimeType = "video/mp4",
            fileBytes = 4_998_000L,
            shieldMode = "remux",
            shieldReceiptJson = receipt.toJson()
        )
        var escalated = false

        composeRule.setContent {
            DowniTheme {
                ShieldInspectorContent(
                    item = item,
                    onEscalateDeepUltra = { escalated = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("shield_inspector_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("• C2PA JUMBF Box").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Duration Δ 0ms · Tracks Verified").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_escalate_deep_ultra").performScrollTo().performClick()
        assertTrue(escalated)
    }

    @Test
    fun fullScreenVaultPlayer_showsHoldToCompareButtonForVideo() {
        val item = DownloadJobEntity(
            id = "play_cmp_1",
            url = "https://youtu.be/cmp",
            title = "Compare Clip",
            platform = "youtube",
            status = JobStatus.COMPLETED,
            mediaUri = "content://media/99",
            mimeType = "video/mp4",
            fileBytes = 1_500_000L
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
                    videoSurface = { _, _ -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier) }
                )
            }
        }

        composeRule.onNodeWithTag("btn_player_hold_compare").assertIsDisplayed()
        composeRule.onNodeWithText("Hold to Compare").assertIsDisplayed()
    }
}
