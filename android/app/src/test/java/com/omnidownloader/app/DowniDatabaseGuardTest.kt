package com.omnidownloader.app

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.omnidownloader.app.data.DowniDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Q3 guard: the schema must actually be exported, and a future version bump
 * must never reintroduce a destructive migration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DowniDatabaseGuardTest {

    @Test
    fun schemaIsExported() {
        val candidates = listOf(
            File("schemas/com.omnidownloader.app.data.DowniDatabase/3.json"),
            File("app/schemas/com.omnidownloader.app.data.DowniDatabase/3.json")
        )
        assertTrue(
            "Room schema v3 must be exported (ksp room.schemaLocation)",
            candidates.any { it.isFile }
        )
    }

    @Test
    fun explicitOneToManyMigrationExists() {
        val m12 = DowniDatabase.MIGRATION_1_2
        assertNotNull(m12)
        assertEquals(1, m12.startVersion)
        assertEquals(2, m12.endVersion)

        val m23 = DowniDatabase.MIGRATION_2_3
        assertNotNull(m23)
        assertEquals(2, m23.startVersion)
        assertEquals(3, m23.endVersion)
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

    @Test
    fun migration2To3_preservesExistingV2RowsWithDefaultReceipt() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_2_3_test.db"
        ctx.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS download_jobs (
                                id TEXT NOT NULL PRIMARY KEY,
                                url TEXT NOT NULL,
                                title TEXT NOT NULL,
                                thumbnailUrl TEXT NOT NULL,
                                platform TEXT NOT NULL,
                                formatId TEXT NOT NULL,
                                subtitles INTEGER NOT NULL,
                                subLang TEXT NOT NULL,
                                shieldTier TEXT NOT NULL,
                                makeUnique INTEGER NOT NULL,
                                isDrop INTEGER NOT NULL,
                                status TEXT NOT NULL,
                                progress INTEGER NOT NULL,
                                downloadedBytes INTEGER NOT NULL,
                                totalBytes INTEGER NOT NULL,
                                speedBps REAL NOT NULL,
                                etaSec INTEGER NOT NULL,
                                statusText TEXT NOT NULL,
                                destinationLabel TEXT NOT NULL,
                                mediaUri TEXT NOT NULL,
                                mimeType TEXT NOT NULL,
                                fileBytes INTEGER NOT NULL,
                                shieldMode TEXT NOT NULL,
                                shieldReason TEXT NOT NULL,
                                shieldInputSha TEXT NOT NULL,
                                shieldOutputSha TEXT NOT NULL,
                                errorCause TEXT NOT NULL,
                                errorRaw TEXT NOT NULL,
                                createdAt INTEGER NOT NULL,
                                updatedAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO download_jobs VALUES (
                                'job_1', 'https://youtu.be/abc', 'Test Video', '', 'youtube', 'best',
                                0, 'en', 'standard', 1, 0, 'COMPLETED', 100, 1000, 1000, 0.0, 0,
                                'Saved', 'Movies/DOWNI', 'content://media/1', 'video/mp4', 1000,
                                'remux', 'Verified', 'aaa', 'bbb', '', '', 100, 200
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        val db = helper.writableDatabase
        DowniDatabase.MIGRATION_2_3.migrate(db)

        db.query("SELECT id, title, shieldReceiptJson FROM download_jobs WHERE id = 'job_1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("job_1", cursor.getString(0))
            assertEquals("Test Video", cursor.getString(1))
            assertEquals("", cursor.getString(2))
        }
        helper.close()
        ctx.deleteDatabase(dbName)
    }
}
