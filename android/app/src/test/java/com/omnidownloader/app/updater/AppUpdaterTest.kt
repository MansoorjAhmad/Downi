package com.omnidownloader.app.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun `isNewerVersion handles prefixes, suffixes, and multi-digit segments`() {
        assertTrue(AppUpdater.isNewerVersion("4.3.1", "4.3.0"))
        assertTrue(AppUpdater.isNewerVersion("v4.3.1", "4.3.0"))
        assertTrue(AppUpdater.isNewerVersion("V4.3.1-hotfix", "4.3.0"))
        assertTrue(AppUpdater.isNewerVersion("4.10.0", "4.3.0"))
        assertFalse(AppUpdater.isNewerVersion("4.3.0", "4.3.0"))
        assertFalse(AppUpdater.isNewerVersion("4.2.0", "4.3.0"))
    }
}
