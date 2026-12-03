package com.omnidownloader.app.engine

import java.io.File
import java.io.RandomAccessFile

/**
 * Pure-Kotlin lossless EBML (WebM / Matroska) metadata & provenance sanitizer.
 * Replaces Segment/Info creator strings (MuxingApp, WritingApp, DateUTC) and
 * Segment/Tags elements in-place with EBML Void (0xEC) elements of identical byte
 * length so all SeekHead, Cluster, and Cue offsets remain 100% valid.
 */
object EbmlSanitizer {

    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_INFO = 0x1549A966L
    private const val ID_TAGS = 0x1254C367L
    private const val ID_MUXING_APP = 0x4D80L
    private const val ID_WRITING_APP = 0x5741L
    private const val ID_DATE_UTC = 0x4461L

    fun sanitizeInPlace(file: File): List<String> {
        if (!file.exists() || file.length() < 16L) return emptyList()
        val stripped = linkedSetOf<String>()
        runCatching {
            RandomAccessFile(file, "rw").use { raf ->
                val len = raf.length()
                raf.seek(0L)
                val hdr = readElementHeader(raf, len) ?: return emptyList()
                if (hdr.id != ID_EBML || hdr.unknownSize) return emptyList()
                val segStart = hdr.dataOffset + hdr.dataSize
                if (segStart >= len) return emptyList()

                raf.seek(segStart)
                val seg = readElementHeader(raf, len) ?: return emptyList()
                if (seg.id != ID_SEGMENT) return emptyList()
                val segEnd = if (seg.unknownSize) len else minOf(len, seg.dataOffset + seg.dataSize)

                var pos = seg.dataOffset
                while (pos < segEnd) {
                    raf.seek(pos)
                    val child = readElementHeader(raf, segEnd) ?: break
                    if (child.unknownSize || child.totalSize <= 0L || pos + child.totalSize > segEnd) break

                    when (child.id) {
                        ID_TAGS -> {
                            if (overwriteWithVoid(raf, pos, child.totalSize)) {
                                stripped.add("EBML Tags")
                            }
                        }
                        ID_INFO -> {
                            sanitizeInfoChildren(raf, child.dataOffset, pos + child.totalSize, stripped)
                        }
                    }
                    pos += child.totalSize
                }
            }
        }
        return stripped.toList()
    }

    private fun sanitizeInfoChildren(
        raf: RandomAccessFile,
        start: Long,
        end: Long,
        stripped: MutableSet<String>
    ) {
        var pos = start
        while (pos < end) {
            raf.seek(pos)
            val el = readElementHeader(raf, end) ?: break
            if (el.unknownSize || el.totalSize <= 0L || pos + el.totalSize > end) break
            when (el.id) {
                ID_MUXING_APP -> if (overwriteWithVoid(raf, pos, el.totalSize)) stripped.add("EBML MuxingApp")
                ID_WRITING_APP -> if (overwriteWithVoid(raf, pos, el.totalSize)) stripped.add("EBML WritingApp")
                ID_DATE_UTC -> if (overwriteWithVoid(raf, pos, el.totalSize)) stripped.add("EBML DateUTC")
            }
            pos += el.totalSize
        }
    }

    private fun overwriteWithVoid(raf: RandomAccessFile, start: Long, totalSize: Long): Boolean {
        if (totalSize < 2L) return false
        val sizeWidth = neededVintWidth(totalSize - 1L) ?: return false
        val payloadLen = totalSize - 1L - sizeWidth
        if (payloadLen < 0L) return false

        raf.seek(start)
        raf.write(0xEC)
        raf.write(encodeVint(payloadLen, sizeWidth))
        var rem = payloadLen
        val zeros = ByteArray(minOf(rem, 4096L).toInt())
        while (rem > 0L) {
            val chunk = minOf(rem, zeros.size.toLong()).toInt()
            raf.write(zeros, 0, chunk)
            rem -= chunk
        }
        return true
    }

    private fun neededVintWidth(payloadLen: Long): Int? {
        for (w in 1..8) {
            val max = (1L shl (7 * w)) - 2L
            if (payloadLen <= max) return w
        }
        return null
    }

    private fun encodeVint(value: Long, width: Int): ByteArray {
        val out = ByteArray(width)
        var v = value
        for (i in width - 1 downTo 0) {
            out[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
        out[0] = (out[0].toInt() or (1 shl (8 - width))).toByte()
        return out
    }

    private data class ParsedElement(
        val id: Long,
        val headerSize: Long,
        val dataOffset: Long,
        val dataSize: Long,
        val unknownSize: Boolean
    ) {
        val totalSize: Long get() = headerSize + dataSize
    }

    private fun readElementHeader(raf: RandomAccessFile, limit: Long): ParsedElement? {
        val start = raf.filePointer
        if (start >= limit) return null
        val idFirst = raf.readUnsignedByte()
        if (idFirst == 0) return null
        val idWidth = Integer.numberOfLeadingZeros(idFirst) - 24 + 1
        if (idWidth !in 1..4 || start + idWidth >= limit) return null
        var id = idFirst.toLong()
        for (i in 1 until idWidth) {
            id = (id shl 8) or raf.readUnsignedByte().toLong()
        }

        val sizePos = raf.filePointer
        if (sizePos >= limit) return null
        val sizeFirst = raf.readUnsignedByte()
        if (sizeFirst == 0) return null
        val sizeWidth = Integer.numberOfLeadingZeros(sizeFirst) - 24 + 1
        if (sizeWidth !in 1..8 || sizePos + sizeWidth > limit) return null
        val mask = (1L shl (8 - sizeWidth)) - 1L
        var sizeVal = sizeFirst.toLong() and mask
        for (i in 1 until sizeWidth) {
            sizeVal = (sizeVal shl 8) or raf.readUnsignedByte().toLong()
        }
        val unknownSentinel = (1L shl (7 * sizeWidth)) - 1L
        val dataOffset = raf.filePointer
        return ParsedElement(
            id = id,
            headerSize = dataOffset - start,
            dataOffset = dataOffset,
            dataSize = sizeVal,
            unknownSize = sizeVal == unknownSentinel
        )
    }
}
