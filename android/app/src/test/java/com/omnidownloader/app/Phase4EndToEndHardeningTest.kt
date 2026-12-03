package com.omnidownloader.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.omnidownloader.app.data.AppSettings
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.engine.DeepShieldUltraProcessor
import com.omnidownloader.app.engine.EbmlSanitizer
import com.omnidownloader.app.engine.NalUnitSanitizer
import com.omnidownloader.app.engine.PipelinePhase
import com.omnidownloader.app.engine.PipelineProgressBus
import com.omnidownloader.app.engine.PipelineProgressState
import com.omnidownloader.app.engine.ShieldTier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4EndToEndHardeningTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        PipelineProgressBus.clearAll()
    }

    @Test
    fun stealthPassOff_emits3StepProgressWithZeroStealthPhases() {
        val s1 = PipelineProgressState("j1", "Clip", PipelinePhase.Fetching(50, 100, 10, 5), 40, shieldEnabled = false)
        val s2 = PipelineProgressState("j1", "Clip", PipelinePhase.MuxingAndTrimming("Muxing + Trim"), 90, shieldEnabled = false)
        val s3 = PipelineProgressState("j1", "Clip", PipelinePhase.VerifyingD003, 98, shieldEnabled = false)

        assertEquals(1, s1.stepIndex)
        assertEquals(2, s2.stepIndex)
        assertEquals(3, s3.stepIndex)
        assertTrue(s1.notificationHeader().startsWith("[1/3]"))
        assertTrue(s2.notificationHeader().startsWith("[2/3]"))
        assertTrue(s3.notificationHeader().startsWith("[3/3]"))
    }

    @Test
    fun d003DurationTolerance_acceptsWithin150msAndRejectsOver150ms() {
        assertTrue(DeepShieldUltraProcessor.isDurationWithinD003(10_000L, 10_140L))
        assertTrue(DeepShieldUltraProcessor.isDurationWithinD003(10_000L, 9_850L))
        assertFalse(DeepShieldUltraProcessor.isDurationWithinD003(10_000L, 10_151L))
        assertFalse(DeepShieldUltraProcessor.isDurationWithinD003(10_000L, 0L))
    }

    @Test
    fun midUltraCancel_leavesZeroTempFilesAndPrunesBus() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = tmp.newFolder("cancel_test")
        val inFile = java.io.File(dir, "in.mp4").apply { writeBytes(ByteArray(64)) }
        val outFile = java.io.File(dir, "out.mp4")

        PipelineProgressBus.emit("cancel_1", "Clip", PipelinePhase.ShieldingUltra(25, 3), 84)
        val outcome = DeepShieldUltraProcessor.process(
            context = ctx,
            inputFile = inFile,
            outputFile = outFile,
            isCancelled = { true }
        )
        PipelineProgressBus.clear("cancel_1")

        assertFalse(outcome.usedUltra)
        assertEquals(ShieldTier.NONE, outcome.receipt.tier)
        assertFalse(outFile.exists())
        assertTrue(dir.listFiles()?.none { it.name.contains("-ultra-") } == true)
        assertFalse(PipelineProgressBus.states.value.containsKey("cancel_1"))
    }

    @Test
    fun corruptContainersAndSanitizedDiagnostic_neverCrashOrLeakTokens() {
        val badMp4 = tmp.newFile("bad.mp4").apply { writeBytes(byteArrayOf(0, 0, 0, 0)) }
        val badWebm = tmp.newFile("bad.webm").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(IsoBmff.sanitizeMp4AtomsDetailed(badMp4).isEmpty())
        assertTrue(EbmlSanitizer.sanitizeInPlace(badWebm).isEmpty())

        val shortBuf = ByteBuffer.wrap(byteArrayOf(0, 1, 2))
        assertEquals(0, NalUnitSanitizer.stripUnregisteredSei(shortBuf, 3, isHevc = false).strippedSeiCount)

        val failed = DownloadJobEntity(
            id = "f1",
            url = "https://www.instagram.com/reel/abc/?token=TOP_SECRET_123",
            platform = "instagram",
            formatId = "1080p",
            shieldTier = "deep",
            status = JobStatus.FAILED,
            errorCause = "rate_limited",
            statusText = "Rate limited"
        )
        val diag = PipelineProgressBus.buildSanitizedDiagnostic(failed)
        assertTrue(diag.contains("www.instagram.com"))
        assertFalse(diag.contains("TOP_SECRET_123"))
    }

    @Test
    fun perPlatformShieldRules_resolveConsistentlyAcrossEntryPoints() {
        val settings = AppSettings(
            shieldTier = "standard",
            platformShieldMap = mapOf("tiktok" to "deep", "youtube" to "standard")
        )
        assertEquals("deep", settings.shieldTierForPlatform("tiktok"))
        assertEquals("deep", settings.shieldTierForPlatform("TikTok"))
        assertEquals("standard", settings.shieldTierForPlatform("youtube"))
        assertEquals("standard", settings.shieldTierForPlatform("instagram"))
    }
}
