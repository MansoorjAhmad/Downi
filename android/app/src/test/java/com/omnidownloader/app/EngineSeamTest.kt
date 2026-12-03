package com.omnidownloader.app

import android.content.Context
import com.omnidownloader.app.DownloadProgressListener
import com.omnidownloader.app.engine.DiagCheck
import com.omnidownloader.app.engine.DownloadCoordinator
import com.omnidownloader.app.engine.Engine
import com.omnidownloader.app.engine.EngineInfo
import com.omnidownloader.app.engine.InspectResult
import com.omnidownloader.app.engine.PlaylistInspectResult
import com.omnidownloader.app.engine.PythonDownloadResult
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

/** A1 guard: the engine boundary must be swappable and always restorable. */
class EngineSeamTest {

    private class FakeEngine : Engine {
        override suspend fun inspect(context: Context, url: String) = InspectResult(
            url = url, title = "Fake", uploader = "", platform = "youtube",
            thumbnail = "", durationSec = 1, isPlaylist = false,
            formats = emptyList(), subtitleLangs = emptyList()
        )

        override suspend fun playlistInspect(
            context: Context, url: String, offset: Int, limit: Int
        ) = PlaylistInspectResult("Fake", emptyList(), 0, false, 0)

        override suspend fun engineInfo(context: Context) = EngineInfo("fake", "3.11")
        override suspend fun diagnose(context: Context) = emptyList<DiagCheck>()
        override suspend fun clearCaches() = Unit

        override fun downloadBlocking(
            context: Context, url: String, workDir: File, formatId: String,
            optsJson: String, listener: DownloadProgressListener
        ) = PythonDownloadResult("Fake", false, "", "", "", "mp4", "", emptyList(), emptyList())
    }

    @Test
    fun engineBoundaryIsSwappableAndRestored() {
        val original = DownloadCoordinator.currentEngine
        val fake = FakeEngine()
        try {
            DownloadCoordinator.installEngineForTests(fake)
            assertSame(fake, DownloadCoordinator.currentEngine)
        } finally {
            DownloadCoordinator.installEngineForTests(original)
        }
        assertSame(original, DownloadCoordinator.currentEngine)
    }
}
