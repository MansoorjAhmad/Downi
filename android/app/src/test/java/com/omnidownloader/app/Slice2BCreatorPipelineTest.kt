package com.omnidownloader.app

import android.content.Context
import com.omnidownloader.app.engine.CreatorPipeline
import com.omnidownloader.app.engine.CreatorPipelineRequest
import com.omnidownloader.app.engine.KeepInterval
import com.omnidownloader.app.engine.MediaProbeResult
import com.omnidownloader.app.engine.PipelineStage
import com.omnidownloader.app.engine.SponsorSegment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Slice2BCreatorPipelineTest {

    @Test
    fun computeKeepIntervals_handlesStartSkip_backToBackSkips_userTrim_and_fullSkipGuard() {
        val skips = listOf(
            SponsorSegment("1", "intro", "skip", 0.0, 10.0),
            SponsorSegment("2", "sponsor", "skip", 20.0, 30.0),
            SponsorSegment("3", "selfpromo", "skip", 30.0, 45.0)
        )
        val keeps = CreatorPipeline.computeKeepIntervals(
            durationMs = 60_000L,
            userStartMs = 5_000L,
            userEndMs = 55_000L,
            skipSegments = skips
        )
        assertEquals(
            listOf(KeepInterval(10_000L, 20_000L), KeepInterval(45_000L, 55_000L)),
            keeps
        )

        // Full-video skip guard: must return emptyList() instead of invalid empty edit
        val fullSkip = CreatorPipeline.computeKeepIntervals(
            durationMs = 60_000L,
            userStartMs = null,
            userEndMs = null,
            skipSegments = listOf(SponsorSegment("4", "sponsor", "skip", 0.0, 60.0))
        )
        assertTrue(fullSkip.isEmpty())
    }

    @Test
    fun creatorPipeline_enforcesExactStageOrder_trimMetadataShieldValidateSave() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val workDir = File(context.cacheDir, "slice2b_order_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val source = File(workDir, "raw.mp4").apply { writeBytes(ByteArray(1024) { 1 }) }
        val order = mutableListOf<String>()

        val hooks = object : CreatorPipeline.StageHooks {
            override fun probe(context: Context, file: File): MediaProbeResult {
                order.add("probe")
                return MediaProbeResult(durationMs = 30_000L, hasVideo = true, hasAudio = true)
            }

            override fun trimAndCut(
                context: Context,
                input: File,
                ext: String,
                keepIntervals: List<KeepInterval>,
                isAudio: Boolean
            ): File {
                order.add("trim")
                return File(workDir, "trimmed.mp4").apply { writeBytes(ByteArray(900) { 2 }) }
            }

            override fun embedMetadataAndArt(
                context: Context,
                input: File,
                title: String,
                uploader: String,
                thumbnailUrl: String,
                ext: String
            ): File {
                order.add("metadata")
                return input
            }

            override fun applyShield(
                input: File,
                title: String,
                ext: String,
                makeUnique: Boolean,
                formatId: String,
                shieldTier: String,
                isCancelled: () -> Boolean
            ): MediaStoreSaver.ShieldOutcome {
                order.add("shield")
                val shielded = File(workDir, "shielded.mp4").apply { writeBytes(ByteArray(920) { 3 }) }
                return MediaStoreSaver.ShieldOutcome(shielded, "mp4", null, true)
            }

            override fun saveToGallery(
                context: Context,
                file: File,
                title: String,
                ext: String
            ): MediaStoreSaver.SaveOutcome {
                order.add("save")
                return MediaStoreSaver.SaveOutcome(
                    "Movies/DOWNI/$title.$ext",
                    "content://media/external/video/media/777",
                    "video/mp4",
                    777L,
                    true
                )
            }
        }

        val res = CreatorPipeline.execute(
            context = context,
            req = CreatorPipelineRequest(
                sourceFile = source,
                title = "Creator Video",
                uploader = "Creator",
                thumbnailUrl = "https://img.example.com/thumb.jpg",
                ext = "mp4",
                formatId = "best",
                makeUnique = true,
                shieldTier = "standard",
                isAudio = false,
                isImage = false,
                skipSegments = listOf(SponsorSegment("s1", "sponsor", "skip", 5.0, 10.0))
            ),
            hooks = hooks
        )

        assertEquals(
            listOf(
                PipelineStage.TRIM_AND_CUT,
                PipelineStage.METADATA_AND_ART,
                PipelineStage.SHIELD,
                PipelineStage.D003_VALIDATE,
                PipelineStage.MEDIASTORE_SAVE
            ),
            res.stagesExecuted
        )
        assertEquals(listOf("probe", "trim", "metadata", "shield", "probe", "save"), order)
        assertEquals("content://media/external/video/media/777", res.saveOutcome.mediaUri)
        workDir.deleteRecursively()
        Unit
    }

    @Test
    fun creatorPipeline_rejectsCorruptZeroDurationOrMissingTrackBeforeMediaStore() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val workDir = File(context.cacheDir, "slice2b_corrupt_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val corruptFile = File(workDir, "corrupt.mp4").apply { writeBytes(ByteArray(512) { 9 }) }
        val savedCalled = AtomicBoolean(false)

        val corruptHooks = object : CreatorPipeline.StageHooks {
            override fun probe(context: Context, file: File) =
                MediaProbeResult(durationMs = 0L, hasVideo = false, hasAudio = false)

            override fun trimAndCut(
                context: Context,
                input: File,
                ext: String,
                keepIntervals: List<KeepInterval>,
                isAudio: Boolean
            ) = input

            override fun embedMetadataAndArt(
                context: Context,
                input: File,
                title: String,
                uploader: String,
                thumbnailUrl: String,
                ext: String
            ) = input

            override fun applyShield(
                input: File,
                title: String,
                ext: String,
                makeUnique: Boolean,
                formatId: String,
                shieldTier: String,
                isCancelled: () -> Boolean
            ) = MediaStoreSaver.ShieldOutcome(input, ext, null, false)

            override fun saveToGallery(
                context: Context,
                file: File,
                title: String,
                ext: String
            ): MediaStoreSaver.SaveOutcome {
                savedCalled.set(true)
                return MediaStoreSaver.SaveOutcome("Movies/DOWNI/$title.$ext", "", "video/mp4", 0L, true)
            }
        }

        try {
            CreatorPipeline.execute(
                context = context,
                req = CreatorPipelineRequest(
                    sourceFile = corruptFile,
                    title = "Broken",
                    ext = "mp4",
                    formatId = "best",
                    makeUnique = true,
                    shieldTier = "standard",
                    isAudio = false,
                    isImage = false
                ),
                hooks = corruptHooks
            )
            fail("Expected corrupt output to be rejected before MediaStoreSaver")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("[cause:format]"))
        }
        assertFalse("MediaStoreSaver must NEVER be called for corrupt output", savedCalled.get())
        assertFalse("Corrupt file should be deleted on rejection", corruptFile.exists())
        workDir.deleteRecursively()
        Unit
    }
}
