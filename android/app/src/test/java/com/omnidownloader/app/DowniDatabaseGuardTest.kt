package com.omnidownloader.app

import com.omnidownloader.app.data.DowniDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Q3 guard: the schema must actually be exported, and a future version bump
 * must never reintroduce a destructive migration.
 */
class DowniDatabaseGuardTest {

    @Test
    fun schemaIsExported() {
        val candidates = listOf(
            File("schemas/com.omnidownloader.app.data.DowniDatabase/2.json"),
            File("app/schemas/com.omnidownloader.app.data.DowniDatabase/2.json")
        )
        assertTrue(
            "Room schema v2 must be exported (ksp room.schemaLocation)",
            candidates.any { it.isFile }
        )
    }

    @Test
    fun explicitOneToManyMigrationExists() {
        val migration = DowniDatabase.MIGRATION_1_2
        assertNotNull(migration)
        assertEquals(1, migration.startVersion)
        assertEquals(2, migration.endVersion)
    }

    @Test
    fun sourceHasNoDestructiveFallback() {
        val source = listOf(
            File("src/main/java/com/omnidownloader/app/data/DowniDatabase.kt"),
            File("app/src/main/java/com/omnidownloader/app/data/DowniDatabase.kt")
        ).firstOrNull { it.isFile } ?: return
        val text = source.readText()
        assertTrue(
            "fallbackToDestructiveMigration must never return",
            !text.contains("fallbackToDestructiveMigration")
        )
        assertTrue("exportSchema must stay on", text.contains("exportSchema = true"))
    }
}
