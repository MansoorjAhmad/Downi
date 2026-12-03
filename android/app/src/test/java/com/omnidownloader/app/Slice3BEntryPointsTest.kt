package com.omnidownloader.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.media3.common.C
import androidx.room.Room
import app.cash.turbine.test
import com.omnidownloader.app.data.DowniDatabase
import com.omnidownloader.app.data.JobStatus
import com.omnidownloader.app.data.SettingsRepository
import com.omnidownloader.app.engine.DiagCheck
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.Engine
import com.omnidownloader.app.engine.EngineInfo
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.engine.PlaylistInspectResult
import com.omnidownloader.app.engine.PythonDownloadResult
import com.omnidownloader.app.service.DowniMediaService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Slice3BEntryPointsTest {

    private lateinit var context: Context
    private lateinit var db: DowniDatabase
    private lateinit var originalEngine: Engine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        originalEngine = DownloadCoordinator.currentEngine
        DownloadCoordinator.resetForTests()
        DownloadCoordinator.scheduleWorkers = false
        DownloadCoordinator.freeSpaceProvider = { 10L * 1024L * 1024L * 1024L }
        DownloadCoordinator.gallerySaver = { _, _, title, ext ->
            MediaStoreSaver.SaveOutcome("Movies/DOWNI/$title.$ext", "content://media/1", "video/mp4", 1L, true)
        }
        db = Room.inMemoryDatabaseBuilder(context, DowniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        DowniDatabase.installForTests(db)
        runBlocking {
            SettingsRepository(context).setCooldownUntil("youtube", 0L)
        }
    }

    @After
    fun tearDown() {
        DownloadCoordinator.resetForTests()
        DownloadCoordinator.installEngineForTests(originalEngine)
        DowniDatabase.installForTests(null)
        db.close()
    }

    @Test
    fun downiMediaService_trackSelectionDisablesAndRestoresVideoTrack_and_onTaskRemovedStopsWhenIdle() {
        val controller = Robolectric.buildService(DowniMediaService::class.java).create()
        val service = controller.get()
        val player = service.player!!

        DowniMediaService.setAudioOnlyMode(true, player)
        assertTrue(C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes)

        DowniMediaService.setAudioOnlyMode(false, player)
        assertFalse(C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes)

        // When idle / not playing, onTaskRemoved must stop the service cleanly
        service.onTaskRemoved(null)
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun externalEntrySanitizer_acceptsHttpHttps_and_rejectsMaliciousOrOversizedPayloads() {
        assertEquals(
            "https://youtu.be/abc",
            ExternalEntrySanitizer.sanitizeExternalUrl("  https://youtu.be/abc?si=track123  ")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1",
            ExternalEntrySanitizer.sanitizeExternalUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1&utm_source=x")
        )
        assertNull(ExternalEntrySanitizer.sanitizeExternalUrl("file:///etc/passwd"))
        assertNull(ExternalEntrySanitizer.sanitizeExternalUrl("content://media/external/video/1"))
        assertNull(ExternalEntrySanitizer.sanitizeExternalUrl("javascript:alert(1)"))
        assertNull(ExternalEntrySanitizer.sanitizeExternalUrl("data:text/html,<script>"))
        assertNull(ExternalEntrySanitizer.sanitizeExternalUrl("intent://scan/#Intent;end"))
        assertNull(ExternalEntrySanitizer.sanitizeExternalUrl("https://example.com/" + "a".repeat(2050)))

        assertEquals("1080p", ExternalEntrySanitizer.sanitizeFormatId("1080p"))
        assertEquals("best", ExternalEntrySanitizer.sanitizeFormatId("--cookies /data/evil"))
    }

    @Test
    fun clipboardGrabActivity_readsClipboardOnFocus_and_enqueuesValidUrl() = runBlocking {
        DownloadCoordinator.installEngineForTests(quickSuccessEngine())
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("url", "Look at this https://youtu.be/clip123?si=trk"))

        val actCtrl = Robolectric.buildActivity(ClipboardGrabActivity::class.java).create()
        val activity = actCtrl.get()
        activity.onWindowFocusChanged(true)

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val items = awaitItem()
                    val match = items.firstOrNull { it.url == "https://youtu.be/clip123" }
                    if (match != null && match.status == JobStatus.COMPLETED) {
                        assertTrue(match.isDrop)
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun dropActivity_extractSanitizedShareUrl_handlesSendAndProcessText() {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Watch https://instagram.com/reel/xyz?igsh=123")
        }
        assertEquals("https://instagram.com/reel/xyz", DropActivity.extractSanitizedShareUrl(sendIntent))

        val evilIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            putExtra(Intent.EXTRA_PROCESS_TEXT, "javascript:alert(1)")
        }
        assertNull(DropActivity.extractSanitizedShareUrl(evilIntent))
    }

    @Test
    fun taskerGrabReceiver_enqueuesSanitizedGrabIntent_and_ignoresInvalidScheme() = runBlocking {
        DownloadCoordinator.installEngineForTests(quickSuccessEngine())
        val receiver = TaskerGrabReceiver()

        // 1. Blocked scheme must be ignored
        val badIntent = Intent(ExternalEntrySanitizer.ACTION_GRAB).apply {
            putExtra("url", "file:///sdcard/secret.mp4")
        }
        receiver.onReceive(context, badIntent)

        // 2. Valid GRAB intent must sanitize URL and whitelist format
        val goodIntent = Intent(ExternalEntrySanitizer.ACTION_GRAB).apply {
            putExtra("url", "https://www.youtube.com/watch?v=dQw4w9WgXcQ&utm_source=tasker")
            putExtra("format", "1080p")
        }
        receiver.onReceive(context, goodIntent)

        withTimeout(10_000L) {
            db.downloadJobDao().observeAll().test {
                while (true) {
                    val items = awaitItem()
                    assertFalse(items.any { it.url.startsWith("file://") })
                    val match = items.firstOrNull { it.url == "https://www.youtube.com/watch?v=dQw4w9WgXcQ" }
                    if (match != null && match.status == JobStatus.COMPLETED) {
                        assertEquals("1080p", match.formatId)
                        assertTrue(match.isDrop)
                        break
                    }
                }
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    private fun quickSuccessEngine(): Engine = object : Engine {
        override suspend fun inspect(context: Context, url: String) = InspectResult(
            url, "Quick", "", "youtube", "", 5, false, emptyList(), emptyList()
        )
        override suspend fun playlistInspect(context: Context, url: String, offset: Int, limit: Int) =
            PlaylistInspectResult("Quick", emptyList(), 0, false, 0)
        override suspend fun engineInfo(context: Context) = EngineInfo("2026.11.24", "3.11")
        override suspend fun diagnose(context: Context) = emptyList<DiagCheck>()
        override suspend fun clearCaches() = Unit
        override fun downloadBlocking(
            context: Context,
            url: String,
            workDir: File,
            formatId: String,
            optsJson: String,
            listener: DownloadProgressListener
        ): PythonDownloadResult {
            workDir.mkdirs()
            val out = File(workDir, "quick.jpg").apply { writeBytes(ByteArray(256) { 1 }) }
            return PythonDownloadResult("Quick", false, "", "", out.absolutePath, "jpg", "", emptyList(), emptyList())
        }
    }
}
