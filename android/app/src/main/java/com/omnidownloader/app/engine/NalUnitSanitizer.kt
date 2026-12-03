package com.omnidownloader.app.engine

import java.nio.ByteBuffer

/**
 * Pure-Kotlin H.264 (AVC) & H.265 (HEVC) lossless NAL unit sanitizer.
 * Strips unregistered user-data SEI NAL units (payload type 5, commonly used by
 * hardware encoders and AI video generators for serial/tool signatures) from both:
 *  - Length-prefixed (AVCC/HVCC 4-byte) sample buffers
 *  - Annex-B start-code (0x000001 / 0x00000001) sample buffers
 * without decoding macroblocks or ever dropping SPS/PPS/VPS/VCL slices.
 */
object NalUnitSanitizer {

    data class SanitizeResult(
        val buffer: ByteBuffer,
        val strippedSeiCount: Int
    )

    @JvmStatic
    fun stripUnregisteredSei(
        input: ByteBuffer,
        size: Int,
        isHevc: Boolean
    ): SanitizeResult {
        if (size < 6) return SanitizeResult(input, 0)
        val dup = input.duplicate()
        dup.position(0)
        dup.limit(size)

        if (isAnnexBStart(dup, size)) {
            return stripAnnexB(input, dup, size, isHevc)
        }
        return stripLengthPrefixed(input, dup, size, isHevc)
    }

    private fun isAnnexBStart(buf: ByteBuffer, size: Int): Boolean {
        if (size >= 4 &&
            buf.get(0).toInt() == 0 && buf.get(1).toInt() == 0 &&
            buf.get(2).toInt() == 0 && buf.get(3).toInt() == 1
        ) {
            return true
        }
        return size >= 3 &&
            buf.get(0).toInt() == 0 && buf.get(1).toInt() == 0 && buf.get(2).toInt() == 1
    }

    private fun stripLengthPrefixed(
        original: ByteBuffer,
        dup: ByteBuffer,
        size: Int,
        isHevc: Boolean
    ): SanitizeResult {
        val keptRanges = ArrayList<Int>(8)
        var pos = 0
        var stripped = 0

        while (pos + 4 <= size) {
            val nalLen = ((dup.get(pos).toInt() and 0xFF) shl 24) or
                ((dup.get(pos + 1).toInt() and 0xFF) shl 16) or
                ((dup.get(pos + 2).toInt() and 0xFF) shl 8) or
                (dup.get(pos + 3).toInt() and 0xFF)
            if (nalLen <= 0 || pos + 4 + nalLen > size) {
                return SanitizeResult(original, 0)
            }
            val nalStart = pos + 4
            if (isUnregisteredUserDataSei(dup, nalStart, nalLen, isHevc)) {
                stripped++
            } else {
                keptRanges.add(pos)
                keptRanges.add(4 + nalLen)
            }
            pos += 4 + nalLen
        }

        if (pos != size || stripped == 0 || keptRanges.isEmpty()) {
            return SanitizeResult(original, 0)
        }
        return copyRanges(dup, size, keptRanges, stripped)
    }

    private fun stripAnnexB(
        original: ByteBuffer,
        dup: ByteBuffer,
        size: Int,
        isHevc: Boolean
    ): SanitizeResult {
        val keptRanges = ArrayList<Int>(8)
        var stripped = 0
        var i = 0

        while (i < size) {
            val scLen = startCodeLenAt(dup, i, size)
            if (scLen == 0) {
                i++
                continue
            }
            val nalStart = i + scLen
            var nextSc = nalStart
            while (nextSc < size && startCodeLenAt(dup, nextSc, size) == 0) {
                nextSc++
            }
            val nalLen = nextSc - nalStart
            if (nalLen > 0 && isUnregisteredUserDataSei(dup, nalStart, nalLen, isHevc)) {
                stripped++
            } else {
                keptRanges.add(i)
                keptRanges.add(nextSc - i)
            }
            i = nextSc
        }

        if (stripped == 0 || keptRanges.isEmpty()) {
            return SanitizeResult(original, 0)
        }
        return copyRanges(dup, size, keptRanges, stripped)
    }

    private fun startCodeLenAt(buf: ByteBuffer, pos: Int, size: Int): Int {
        if (pos + 3 <= size &&
            buf.get(pos).toInt() == 0 && buf.get(pos + 1).toInt() == 0
        ) {
            if (buf.get(pos + 2).toInt() == 1) return 3
            if (pos + 4 <= size && buf.get(pos + 2).toInt() == 0 && buf.get(pos + 3).toInt() == 1) {
                return 4
            }
        }
        return 0
    }

    private fun copyRanges(
        dup: ByteBuffer,
        size: Int,
        keptRanges: List<Int>,
        stripped: Int
    ): SanitizeResult {
        var outLen = 0
        for (idx in keptRanges.indices step 2) {
            outLen += keptRanges[idx + 1]
        }
        val out = ByteBuffer.allocate(outLen)
        val raw = ByteArray(size)
        dup.position(0)
        dup.get(raw, 0, size)
        for (idx in keptRanges.indices step 2) {
            out.put(raw, keptRanges[idx], keptRanges[idx + 1])
        }
        out.flip()
        return SanitizeResult(out, stripped)
    }

    private fun isUnregisteredUserDataSei(
        buf: ByteBuffer,
        nalStart: Int,
        nalLen: Int,
        isHevc: Boolean
    ): Boolean {
        if (isHevc) {
            if (nalLen < 3) return false
            val nalType = (buf.get(nalStart).toInt() ushr 1) and 0x3F
            if (nalType != 39 && nalType != 40) return false
            val payloadType = buf.get(nalStart + 2).toInt() and 0xFF
            return payloadType == 5
        } else {
            if (nalLen < 2) return false
            val nalType = buf.get(nalStart).toInt() and 0x1F
            if (nalType != 6) return false
            val payloadType = buf.get(nalStart + 1).toInt() and 0xFF
            return payloadType == 5
        }
    }
}
