package com.chrisclark.plexbook.data.parser

import com.chrisclark.plexbook.data.remote.PlexApiClient
import com.chrisclark.plexbook.domain.model.ParsedChapter

/**
 * Pure-Kotlin MP4/M4B chapter parser supporting:
 * 1. Nero chapter atoms (`moov > udta > chpl`)
 * 2. QuickTime chapter text tracks (`tref > chap` or `mdia > hdlr == "text"`)
 */
object Mp4ChapterParser {

    private const val RANGE_CHUNK_SIZE = 4L * 1024L * 1024L // 4 MB

    private data class Atom(
        val offset: Int,
        val size: Int
    ) {
        val end: Int get() = offset + size
    }

    fun parseFromBytes(bytes: ByteArray, baseFileOffset: Long = 0L): List<ParsedChapter> {
        if (bytes.size < 8) return emptyList()
        val moov = findAtom(bytes, 0, bytes.size, "moov") ?: return emptyList()

        val chpl = findChplChapters(bytes, moov.offset, moov.end)
        if (chpl.isNotEmpty()) return chpl

        return findQuickTimeChapters(bytes, moov.offset, moov.end, baseFileOffset)
    }

    suspend fun parseFromRemoteUrl(url: String, apiClient: PlexApiClient): List<ParsedChapter> {
        // 1. Try first 4 MB (fast-start M4B where moov is at the front)
        val head = apiClient.fetchByteRange(url, 0L, RANGE_CHUNK_SIZE - 1L) ?: return emptyList()
        val headChapters = parseFromBytes(head.bytes, baseFileOffset = 0L)
        if (headChapters.isNotEmpty()) return headChapters

        // 2. Fallback: moov may be at the end of the file
        val totalSize = head.totalSize ?: return emptyList()
        if (totalSize <= RANGE_CHUNK_SIZE) return emptyList()

        val tailStart = (totalSize - RANGE_CHUNK_SIZE).coerceAtLeast(0L)
        val tail = apiClient.fetchByteRange(url, tailStart, totalSize - 1L) ?: return emptyList()
        val moovOffset = findMoovOffset(tail.bytes)
        if (moovOffset < 0) return emptyList()

        val moovSlice = tail.bytes.copyOfRange(moovOffset, tail.bytes.size)
        return parseFromBytes(moovSlice, baseFileOffset = tailStart + moovOffset)
    }

    fun findMoovOffset(bytes: ByteArray): Int {
        var pos = 0
        while (pos + 8 <= bytes.size) {
            val rawSize = readUInt32(bytes, pos)
            val type = readFourCC(bytes, pos + 4)
            val atomSize = if (rawSize == 1L && pos + 16 <= bytes.size) {
                readUInt64(bytes, pos + 8)
            } else {
                rawSize
            }
            if (type == "moov") return pos
            if (atomSize < 8L || atomSize > Int.MAX_VALUE) break
            val next = pos + atomSize.toInt()
            if (next <= pos || next > bytes.size) break
            pos = next
        }
        return -1
    }

    // --- Nero chpl format: moov > udta > chpl ---
    private fun findChplChapters(bytes: ByteArray, moovStart: Int, moovEnd: Int): List<ParsedChapter> {
        val chpl = findAtomPath(bytes, moovStart, moovEnd, listOf("udta", "chpl")) ?: return emptyList()
        var pos = chpl.offset
        val end = chpl.end

        if (pos + 9 > end) return emptyList()
        val version = bytes[pos].toInt() and 0xFF
        pos += 4 // version (1) + flags (3)
        if (version == 1) {
            pos += 4 // reserved/unknown 4 bytes in version 1
            if (pos + 1 > end) return emptyList()
        }
        val count = bytes[pos].toInt() and 0xFF
        pos += 1

        val chapters = ArrayList<ParsedChapter>(count)
        for (i in 0 until count) {
            if (pos + 9 > end) break
            val timestamp100ns = readUInt64(bytes, pos)
            val startMs = (timestamp100ns / 10_000L).coerceAtLeast(0L)
            pos += 8

            val titleLen = bytes[pos].toInt() and 0xFF
            pos += 1
            if (pos + titleLen > end) break

            val title = bytes.decodeToString(pos, pos + titleLen).trim().ifEmpty { "Chapter ${i + 1}" }
            pos += titleLen

            chapters.add(ParsedChapter(title = title, startTimeMs = startMs))
        }
        return chapters
    }

    // --- QuickTime chapter text track format ---
    private fun findQuickTimeChapters(
        bytes: ByteArray,
        moovStart: Int,
        moovEnd: Int,
        baseFileOffset: Long
    ): List<ParsedChapter> {
        val traks = findAllAtoms(bytes, moovStart, moovEnd, "trak")
        if (traks.isEmpty()) return emptyList()

        var chapterTrackRef: Long? = null
        for (trak in traks) {
            val tref = findAtom(bytes, trak.offset, trak.end, "tref") ?: continue
            val chap = findAtom(bytes, tref.offset, tref.end, "chap")
            if (chap != null && chap.size >= 4) {
                chapterTrackRef = readUInt32(bytes, chap.offset)
                break
            }
        }

        var chapterTrak: Atom? = null
        for (trak in traks) {
            val tkhd = findAtom(bytes, trak.offset, trak.end, "tkhd")
            if (tkhd != null && tkhd.size >= 16) {
                val version = bytes[tkhd.offset].toInt() and 0xFF
                val idOffset = if (version == 1) tkhd.offset + 20 else tkhd.offset + 12
                if (idOffset + 4 <= tkhd.end) {
                    val trackId = readUInt32(bytes, idOffset)
                    if (chapterTrackRef != null && trackId == chapterTrackRef) {
                        chapterTrak = trak
                        break
                    }
                }
            }

            val hdlr = findAtomPath(bytes, trak.offset, trak.end, listOf("mdia", "hdlr"))
            if (hdlr != null && hdlr.size >= 12) {
                val handlerType = readFourCC(bytes, hdlr.offset + 8)
                if (handlerType == "text") {
                    chapterTrak = trak
                }
            }
        }

        val targetTrak = chapterTrak ?: return emptyList()
        return extractChaptersFromTrak(bytes, targetTrak, baseFileOffset)
    }

    private fun extractChaptersFromTrak(
        bytes: ByteArray,
        trak: Atom,
        baseFileOffset: Long
    ): List<ParsedChapter> {
        val mdia = findAtom(bytes, trak.offset, trak.end, "mdia") ?: return emptyList()
        val mdhd = findAtom(bytes, mdia.offset, mdia.end, "mdhd") ?: return emptyList()
        if (mdhd.size < 16) return emptyList()

        val mdhdVersion = bytes[mdhd.offset].toInt() and 0xFF
        val timescaleOffset = if (mdhdVersion == 1) mdhd.offset + 20 else mdhd.offset + 12
        if (timescaleOffset + 4 > mdhd.end) return emptyList()
        val timescale = readUInt32(bytes, timescaleOffset)
        if (timescale <= 0L) return emptyList()

        val stbl = findAtomPath(bytes, mdia.offset, mdia.end, listOf("minf", "stbl")) ?: return emptyList()

        // Sample durations from stts
        val stts = findAtom(bytes, stbl.offset, stbl.end, "stts") ?: return emptyList()
        if (stts.size < 8) return emptyList()
        val sttsEntryCount = readUInt32(bytes, stts.offset + 4).toInt().coerceAtMost(10_000)
        val durations = ArrayList<Long>()
        var sttsPos = stts.offset + 8
        for (i in 0 until sttsEntryCount) {
            if (sttsPos + 8 > stts.end) break
            val sampleCount = readUInt32(bytes, sttsPos).toInt().coerceAtMost(10_000)
            val sampleDuration = readUInt32(bytes, sttsPos + 4)
            repeat(sampleCount) { durations.add(sampleDuration) }
            sttsPos += 8
        }

        // Chunk offsets from stco or co64
        val sampleOffsets = ArrayList<Long>()
        val stco = findAtom(bytes, stbl.offset, stbl.end, "stco")
        val co64 = findAtom(bytes, stbl.offset, stbl.end, "co64")
        if (stco != null && stco.size >= 8) {
            val count = readUInt32(bytes, stco.offset + 4).toInt().coerceAtMost(10_000)
            var p = stco.offset + 8
            for (i in 0 until count) {
                if (p + 4 > stco.end) break
                sampleOffsets.add(readUInt32(bytes, p))
                p += 4
            }
        } else if (co64 != null && co64.size >= 8) {
            val count = readUInt32(bytes, co64.offset + 4).toInt().coerceAtMost(10_000)
            var p = co64.offset + 8
            for (i in 0 until count) {
                if (p + 8 > co64.end) break
                sampleOffsets.add(readUInt64(bytes, p))
                p += 8
            }
        }

        // Sample sizes from stsz
        val stsz = findAtom(bytes, stbl.offset, stbl.end, "stsz") ?: return emptyList()
        if (stsz.size < 12) return emptyList()
        val defaultSize = readUInt32(bytes, stsz.offset + 4).toInt()
        val sizeCount = readUInt32(bytes, stsz.offset + 8).toInt().coerceAtMost(10_000)
        val sampleSizes = ArrayList<Int>(sizeCount)
        if (defaultSize != 0) {
            repeat(sizeCount) { sampleSizes.add(defaultSize) }
        } else {
            var p = stsz.offset + 12
            for (i in 0 until sizeCount) {
                if (p + 4 > stsz.end) break
                sampleSizes.add(readUInt32(bytes, p).toInt())
                p += 4
            }
        }

        val numSamples = minOf(durations.size, sampleOffsets.size, sampleSizes.size)
        val chapters = ArrayList<ParsedChapter>(numSamples)
        var currentTimeTicks = 0L

        for (i in 0 until numSamples) {
            val fileOffset = sampleOffsets[i]
            val localOffset = (fileOffset - baseFileOffset).toInt()
            val sampleSize = sampleSizes[i]
            val startMs = (currentTimeTicks * 1000L) / timescale

            val title = if (localOffset >= 0 && sampleSize >= 2 && localOffset + sampleSize <= bytes.size) {
                val textLen = readUInt16(bytes, localOffset)
                when {
                    textLen > 0 && textLen <= sampleSize - 2 -> {
                        bytes.decodeToString(localOffset + 2, localOffset + 2 + textLen).trim()
                    }
                    sampleSize > 2 -> {
                        bytes.decodeToString(localOffset, localOffset + sampleSize)
                            .replace("\u0000", "")
                            .trim()
                    }
                    else -> ""
                }
            } else {
                ""
            }.ifEmpty { "Chapter ${i + 1}" }

            chapters.add(ParsedChapter(title = title, startTimeMs = startMs))
            currentTimeTicks += durations[i]
        }

        return chapters
    }

    private fun findAtomPath(bytes: ByteArray, start: Int, end: Int, path: List<String>): Atom? {
        var current = Atom(start, end - start)
        for (segment in path) {
            current = findAtom(bytes, current.offset, current.end, segment) ?: return null
        }
        return current
    }

    private fun findAtom(bytes: ByteArray, start: Int, end: Int, targetType: String): Atom? {
        var pos = start
        val safeEnd = end.coerceAtMost(bytes.size)
        while (pos + 8 <= safeEnd) {
            val rawSize = readUInt32(bytes, pos)
            val type = readFourCC(bytes, pos + 4)
            val headerSize: Int
            val totalSize: Long
            if (rawSize == 1L && pos + 16 <= safeEnd) {
                headerSize = 16
                totalSize = readUInt64(bytes, pos + 8)
            } else if (rawSize == 0L) {
                headerSize = 8
                totalSize = (safeEnd - pos).toLong()
            } else {
                headerSize = 8
                totalSize = rawSize
            }
            if (totalSize < headerSize) break
            val payloadSize = (totalSize - headerSize).coerceAtMost((safeEnd - (pos + headerSize)).toLong()).toInt()
            if (type == targetType) {
                return Atom(offset = pos + headerSize, size = payloadSize.coerceAtLeast(0))
            }
            val next = pos + totalSize
            if (next <= pos || next > safeEnd) break
            pos = next.toInt()
        }
        return null
    }

    private fun findAllAtoms(bytes: ByteArray, start: Int, end: Int, targetType: String): List<Atom> {
        val results = ArrayList<Atom>()
        var pos = start
        val safeEnd = end.coerceAtMost(bytes.size)
        while (pos + 8 <= safeEnd) {
            val rawSize = readUInt32(bytes, pos)
            val type = readFourCC(bytes, pos + 4)
            val headerSize: Int
            val totalSize: Long
            if (rawSize == 1L && pos + 16 <= safeEnd) {
                headerSize = 16
                totalSize = readUInt64(bytes, pos + 8)
            } else if (rawSize == 0L) {
                headerSize = 8
                totalSize = (safeEnd - pos).toLong()
            } else {
                headerSize = 8
                totalSize = rawSize
            }
            if (totalSize < headerSize) break
            val payloadSize = (totalSize - headerSize).coerceAtMost((safeEnd - (pos + headerSize)).toLong()).toInt()
            if (type == targetType) {
                results.add(Atom(offset = pos + headerSize, size = payloadSize.coerceAtLeast(0)))
            }
            val next = pos + totalSize
            if (next <= pos || next > safeEnd) break
            pos = next.toInt()
        }
        return results
    }

    private fun readFourCC(bytes: ByteArray, offset: Int): String {
        return charArrayOf(
            (bytes[offset].toInt() and 0xFF).toChar(),
            (bytes[offset + 1].toInt() and 0xFF).toChar(),
            (bytes[offset + 2].toInt() and 0xFF).toChar(),
            (bytes[offset + 3].toInt() and 0xFF).toChar()
        ).concatToString()
    }

    private fun readUInt16(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)
    }

    private fun readUInt32(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)
    }

    private fun readUInt64(bytes: ByteArray, offset: Int): Long {
        val hi = readUInt32(bytes, offset)
        val lo = readUInt32(bytes, offset + 4)
        return (hi shl 32) or lo
    }
}
