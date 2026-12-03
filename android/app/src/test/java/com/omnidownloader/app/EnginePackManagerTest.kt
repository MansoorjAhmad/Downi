package com.omnidownloader.app

import com.omnidownloader.app.engine.EnginePackManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EnginePackManagerTest {

    @Test
    fun parsesValidManifest() {
        val json = """{"version":"2026.11.28","asset":"engine-pack-2026.11.28.zip","sha256":"${"ab".repeat(32)}"}"""
        val manifest = EnginePackManager.parseManifest(json)
        assertNotNull(manifest)
        assertEquals("2026.11.28", manifest!!.version)
        assertEquals("engine-pack-2026.11.28.zip", manifest.asset)
        assertEquals("AB".repeat(32), manifest.sha256)
    }

    @Test
    fun rejectsMalformedManifest() {
        assertNull(EnginePackManager.parseManifest("""{"version":"1","asset":"pack.zip"}"""))
        assertNull(EnginePackManager.parseManifest("""{"version":"1","asset":"../evil.zip","sha256":"${"ab".repeat(32)}"}"""))
        assertNull(EnginePackManager.parseManifest("not json"))
    }

    @Test
    fun rejectsUnsafeZipEntries() {
        assertFalse(EnginePackManager.isSafeEntry("../outside.py"))
        assertFalse(EnginePackManager.isSafeEntry("/absolute.py"))
        assertFalse(EnginePackManager.isSafeEntry("a/../../b.py"))
        assertFalse(EnginePackManager.isSafeEntry(""))
        assertTrue(EnginePackManager.isSafeEntry("downloader.py"))
        assertTrue(EnginePackManager.isSafeEntry("yt_dlp/extractor/youtube.py"))
    }

    @Test
    fun activationSnippetReloadsModule() {
        val snippet = EnginePackManager.activationSnippet(File("/data/user/0/app/files/engine_pack/v1"))
        assertTrue(snippet.contains("sys.path.insert(0,"))
        assertTrue(snippet.contains("sys.modules.pop('downloader', None)"))
    }
}
