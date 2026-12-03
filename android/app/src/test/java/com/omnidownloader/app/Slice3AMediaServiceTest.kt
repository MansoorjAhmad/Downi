package com.omnidownloader.app

import android.content.Context
import android.os.Build
import com.omnidownloader.app.service.DowniMediaService
import com.omnidownloader.app.service.PipParamsHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Slice3AMediaServiceTest {

    @Test
    fun downiMediaService_initializesMediaSession_and_releasesCleanlyOnDestroy() {
        val controller = Robolectric.buildService(DowniMediaService::class.java).create()
        val service = controller.get()

        assertNotNull(service.player)
        // Session exists and is attached to player
        val sessionField = DowniMediaService::class.java.getDeclaredField("mediaSession").apply {
            isAccessible = true
        }
        assertNotNull(sessionField.get(service))

        controller.destroy()
        assertNull(service.player)
        assertFalse(DowniMediaService.playbackState.value.hasActiveMedia)
    }

    @Test
    fun loadAndPlay_and_backgroundAudioMode_persistsWithoutRestart() {
        val controller = Robolectric.buildService(DowniMediaService::class.java).create()
        val service = controller.get()
        val player = service.player!!

        val uri = "content://media/external/video/media/101"
        DowniMediaService.loadAndPlay(player, uri, "Creator Clip", audioOnly = false)

        val state1 = DowniMediaService.playbackState.value
        assertTrue(state1.hasActiveMedia)
        assertEquals(uri, state1.currentUri)
        assertEquals("Creator Clip", state1.title)
        assertFalse(state1.isAudioOnly)
        assertEquals(1, player.mediaItemCount)

        // 1-tap Background Audio mode: detaches UI surface without restarting the same stream
        DowniMediaService.setAudioOnlyMode(true)
        assertTrue(DowniMediaService.playbackState.value.isAudioOnly)

        DowniMediaService.loadAndPlay(player, uri, "Creator Clip", audioOnly = true)
        assertEquals(1, player.mediaItemCount)
        assertTrue(DowniMediaService.playbackState.value.isAudioOnly)

        controller.destroy()
    }

    @Test
    fun pipParamsHelper_clampsAspectRatioWithinAndroidBounds() {
        val minAllowed = 1.0 / 2.39
        val maxAllowed = 2.39

        val fallback = PipParamsHelper.clampedAspectRatio(0, 0)
        assertEquals(16.0 / 9.0, fallback.toDouble(), 0.01)

        val ultraWide = PipParamsHelper.clampedAspectRatio(3840, 800)
        assertTrue("Expected <= $maxAllowed, got ${ultraWide.toDouble()}", ultraWide.toDouble() <= maxAllowed + 0.001)

        val ultraTall = PipParamsHelper.clampedAspectRatio(500, 2000)
        assertTrue("Expected >= $minAllowed, got ${ultraTall.toDouble()}", ultraTall.toDouble() >= minAllowed - 0.001)

        val standard = PipParamsHelper.clampedAspectRatio(1920, 1080)
        assertEquals(16.0 / 9.0, standard.toDouble(), 0.01)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PipParamsHelper.buildPipParams(1920, 1080, autoEnter = true)
            assertNotNull(params)
        }
    }
}
