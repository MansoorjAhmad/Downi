package com.omnidownloader.app

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.test.core.app.ApplicationProvider
import com.omnidownloader.app.engine.DeepShieldUltraProcessor
import com.omnidownloader.app.engine.EbmlSanitizer
import com.omnidownloader.app.engine.NalUnitSanitizer
import com.omnidownloader.app.engine.ShieldAudioProcessor
import com.omnidownloader.app.engine.ShieldReceipt
import com.omnidownloader.app.engine.ShieldTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase1ShieldV2Test {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun isoBmff_sanitizeMp4AtomsDetailed_stripsC2paAndXmpAndPreservesLength() {
        val out = ByteArrayOutputStream()
        // ftyp box (16 bytes)
        out.write(box("ftyp", byteArrayOf('i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 0, 0)))
        // C2PA JUMBF uuid box
        val c2paPayload = ByteArray(20)
        c2paPayload[0] = 0xD8.toByte()
        c2paPayload[1] = 0xFE.toByte()
        c2paPayload[2] = 0xC3.toByte()
        c2paPayload[3] = 0xD6.toByte()
        out.write(box("uuid", c2paPayload))
        // XMP uuid box
        val xmpPayload = ByteArray(20)
        xmpPayload[0] = 0xBE.toByte()
        xmpPayload[1] = 0x7A.toByte()
        xmpPayload[2] = 0xCF.toByte()
        xmpPayload[3] = 0xCB.toByte()
        out.write(box("uuid", xmpPayload))
        // udta box
        out.write(box("udta", "CapCut".toByteArray()))

        val file = tmp.newFile("c2pa_test.mp4")
        file.writeBytes(out.toByteArray())
        val originalLen = file.length()

        val stripped = IsoBmff.sanitizeMp4AtomsDetailed(file)
        assertEquals(originalLen, file.length())
        assertTrue(stripped.contains("C2PA JUMBF Box"))
        assertTrue(stripped.contains("XMP Provenance Box"))
        assertTrue(stripped.contains("Container Box (udta)"))
        assertFalse(file.readBytes().decodeToString().contains("CapCut"))
    }

    @Test
    fun ebmlSanitizer_stripsMuxingAppWritingAppAndTagsInPlace() {
        // Minimal EBML header (ID 0x1A45DFA3, size 0x81 = 1 byte, payload 0x01)
        // + Segment (ID 0x18538067, unknown size 0xFF)
        //   + Info (ID 0x1549A966) containing MuxingApp (0x4D80) & WritingApp (0x5741)
        //   + Tags (ID 0x1254C367)
        val muxApp = ebmlEl(intArrayOf(0x4D, 0x80), "Lavf60.16".toByteArray())
        val writeApp = ebmlEl(intArrayOf(0x57, 0x41), "yt-dlp".toByteArray())
        val info = ebmlEl(intArrayOf(0x15, 0x49, 0xA9, 0x66), muxApp + writeApp)
        val tags = ebmlEl(intArrayOf(0x12, 0x54, 0xC3, 0x67), "secret-tag".toByteArray())

        val out = ByteArrayOutputStream()
        out.write(ebmlEl(intArrayOf(0x1A, 0x45, 0xDF, 0xA3), byteArrayOf(0x42)))
        out.write(byteArrayOf(0x18, 0x53, 0x80.toByte(), 0x67, 0xFF.toByte()))
        out.write(info)
        out.write(tags)

        val file = tmp.newFile("meta_test.webm")
        file.writeBytes(out.toByteArray())
        val origLen = file.length()

        val stripped = EbmlSanitizer.sanitizeInPlace(file)
        assertEquals(origLen, file.length())
        assertTrue(stripped.contains("EBML MuxingApp"))
        assertTrue(stripped.contains("EBML WritingApp"))
        assertTrue(stripped.contains("EBML Tags"))
        val after = file.readBytes().decodeToString()
        assertFalse(after.contains("Lavf60.16"))
        assertFalse(after.contains("secret-tag"))
    }

    @Test
    fun nalUnitSanitizer_stripsUnregisteredSeiFromAvcAndHevc() {
        // Sample: [NAL1: unregistered SEI type 6, payload 5] + [NAL2: IDR slice type 5]
        val seiNal = byteArrayOf(0x06, 0x05, 0x04, 0x41, 0x49, 0x49, 0x44)
        val idrNal = byteArrayOf(0x65, 0x88.toByte(), 0x84.toByte(), 0x21)
        val avcBuf = ByteBuffer.allocate(4 + seiNal.size + 4 + idrNal.size)
        avcBuf.putInt(seiNal.size).put(seiNal)
        avcBuf.putInt(idrNal.size).put(idrNal)
        avcBuf.flip()

        val res = NalUnitSanitizer.stripUnregisteredSei(avcBuf, avcBuf.remaining(), isHevc = false)
        assertEquals(1, res.strippedSeiCount)
        assertEquals(4 + idrNal.size, res.buffer.remaining())

        // HEVC sample: PREFIX_SEI (nalType = 39 -> (39 << 1) = 0x4E), payload type 5
        val hevcSei = byteArrayOf(0x4E, 0x01, 0x05, 0x02, 0x7A)
        val hevcIdr = byteArrayOf(0x26, 0x01, 0xAF.toByte())
        val hevcBuf = ByteBuffer.allocate(4 + hevcSei.size + 4 + hevcIdr.size)
        hevcBuf.putInt(hevcSei.size).put(hevcSei)
        hevcBuf.putInt(hevcIdr.size).put(hevcIdr)
        hevcBuf.flip()

        val hevcRes = NalUnitSanitizer.stripUnregisteredSei(hevcBuf, hevcBuf.remaining(), isHevc = true)
        assertEquals(1, hevcRes.strippedSeiCount)
        assertEquals(4 + hevcIdr.size, hevcRes.buffer.remaining())
    }

    @Test
    fun shieldAudioProcessor_preservesSampleCountWithZeroDrift() {
        val processor = ShieldAudioProcessor()
        val format = AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        val outFormat = processor.configure(format)
        assertEquals(format, outFormat)
        processor.flush()

        val inBuf = ByteBuffer.allocateDirect(64).order(ByteOrder.LITTLE_ENDIAN)
        repeat(32) { inBuf.putShort(1000) }
        inBuf.flip()

        processor.queueInput(inBuf)
        val outBuf = processor.output
        assertEquals(64, outBuf.remaining())
    }

    @Test
    fun shieldReceipt_roundTripsJson() {
        val receipt = ShieldReceipt(
            tier = ShieldTier.DEEP_ULTRA,
            pipelinePath = "Media3 Hardware GPU + PCM",
            bitstreamMode = "Single-Pass Surface Encode",
            strippedItems = listOf("C2PA JUMBF Box", "TPDF PCM Dither (-78 dBFS)"),
            beforeBytes = 10_000L,
            afterBytes = 10_240L,
            beforeSha256Prefix = "aaaa1111bbbb2222",
            afterSha256Prefix = "cccc3333dddd4444",
            durationDeltaMs = 4L,
            elapsedMs = 1250L
        )
        val decoded = ShieldReceipt.fromJson(receipt.toJson())
        assertNotNull(decoded)
        assertEquals(receipt, decoded)
        assertNull(ShieldReceipt.fromJson(null))
        assertNull(ShieldReceipt.fromJson("{not-valid-json"))
    }

    @Test
    fun nalUnitSanitizer_stripsAnnexBSeiAndPreservesSpsIdr() {
        val sps = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E)
        val sei = byteArrayOf(0x00, 0x00, 0x01, 0x06, 0x05, 0x02, 0x33, 0x44)
        val idr = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte())
        val raw = sps + sei + idr
        val buf = ByteBuffer.wrap(raw)

        val res = NalUnitSanitizer.stripUnregisteredSei(buf, raw.size, isHevc = false)
        assertEquals(1, res.strippedSeiCount)
        assertEquals(sps.size + idr.size, res.buffer.remaining())
    }

    @Test
    fun isoBmff_and_ebml_handleTruncatedFilesWithoutCrashing() {
        val badMp4 = tmp.newFile("trunc.mp4")
        badMp4.writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x04, 'm'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'v'.code.toByte()))
        assertTrue(IsoBmff.sanitizeMp4AtomsDetailed(badMp4).isEmpty())

        val badWebm = tmp.newFile("trunc.webm")
        badWebm.writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x01, 0x02))
        assertTrue(EbmlSanitizer.sanitizeInPlace(badWebm).isEmpty())
    }

    @Test
    fun shieldAudioProcessor_mono44100_andNon16BitReturnsNotSet() {
        val processor = ShieldAudioProcessor()
        val mono44 = AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT)
        assertEquals(mono44, processor.configure(mono44))
        processor.flush()

        val inBuf = ByteBuffer.allocateDirect(32).order(ByteOrder.LITTLE_ENDIAN)
        repeat(16) { inBuf.putShort(500) }
        inBuf.flip()
        processor.queueInput(inBuf)
        assertEquals(32, processor.output.remaining())

        val floatFmt = AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(AudioFormat.NOT_SET, processor.configure(floatFmt))
    }

    @Test
    fun deepShieldUltraProcessor_fallsBackHonestlyWhenMedia3CannotRun() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val inFile = tmp.newFile("synthetic.mp4")
        inFile.writeBytes(box("ftyp", byteArrayOf('i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 0, 0)))
        val outFile = tmp.newFile("synthetic_out.mp4")

        val outcome = DeepShieldUltraProcessor.process(ctx, inFile, outFile)
        assertFalse(outcome.usedUltra)
        assertEquals(ShieldTier.STANDARD_S2_PLUS, outcome.receipt.tier)
        assertTrue(outcome.receipt.pipelinePath.startsWith("Fallback:"))
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        val bb = ByteBuffer.allocate(total)
        bb.putInt(total)
        bb.put(type.toByteArray(Charsets.ISO_8859_1))
        bb.put(payload)
        return bb.array()
    }

    private fun ebmlEl(idBytes: IntArray, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        idBytes.forEach { out.write(it) }
        out.write(0x80 or payload.size)
        out.write(payload)
        return out.toByteArray()
    }
}
