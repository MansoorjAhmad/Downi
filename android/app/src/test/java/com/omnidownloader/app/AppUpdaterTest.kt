package com.omnidownloader.app

import com.omnidownloader.app.updater.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdaterTest {
    private val hash = "A".repeat(64)

    @Test
    fun parsesChecksumFromReleaseNotes() {
        val notes = "DOWNI v4.1.0\nSHA256: ${hash.lowercase()}\nSigned build."
        assertEquals(hash, AppUpdater.parseSha256(notes))
    }

    @Test
    fun parsesBareHashFromSha256Asset() {
        assertEquals(hash, AppUpdater.parseSha256("$hash  DOWNI-v4.1.0-release.apk"))
    }

    @Test
    fun rejectsTextWithoutChecksum() {
        assertNull(AppUpdater.parseSha256("no checksum here"))
        assertNull(AppUpdater.parseSha256(null))
    }

    @Test
    fun rejectsShortOrMalformedHash() {
        assertNull(AppUpdater.parseSha256("SHA256: ${"A".repeat(63)}"))
        assertNull(AppUpdater.parseSha256("SHA256: ${"Z".repeat(64)}"))
    }
}
