package com.chrisclark.plexbook.data.parser

import com.chrisclark.plexbook.domain.model.ParsedChapter

/**
 * Pure-Kotlin ID3v2.3 / ID3v2.4 `CHAP` chapter frame parser for MP3 podcast episodes.
 * Operates directly on the header bytes of a local or streamed MP3 file with zero platform dependencies.
 */
object Id3ChapterParser {

    fun parseFromBytes(bytes: ByteArray): List<ParsedChapter> {
        if (bytes.size < 10) return emptyList()
        // Check "ID3" magic header
        if (bytes[0] != 'I'.code.toByte() ||
            bytes[1] != 'D'.code.toByte() ||
            bytes[2] != '3'.code.toByte()
        ) {
            return emptyList()
        }

        val majorVersion = bytes[3].toInt() and 0xFF
        if (majorVersion != 3 && majorVersion != 4) return emptyList()
        val flags = bytes[5].toInt() and 0xFF
        val tagSize = readSynchsafeInt(bytes, 6)
        if (tagSize <= 0) return emptyList()

        val tagEnd = (10 + tagSize).coerceAtMost(bytes.size)
        var pos = 10

        // Skip optional extended header (bit 6)
        if ((flags and 0x40) != 0 && pos + 4 <= tagEnd) {
            val extSize = if (majorVersion == 4) {
                readSynchsafeInt(bytes, pos)
            } else {
                readUint32BE(bytes, pos).toInt() + 4
            }
            if (extSize > 0) {
                pos += extSize
            }
        }

        val chapters = mutableListOf<ParsedChapter>()
        while (pos + 10 <= tagEnd) {
            // Padding zero byte signals end of ID3 frames
            if (bytes[pos] == 0.toByte()) break

            val frameId = readAscii(bytes, pos, 4)
            val frameSize = if (majorVersion == 4) {
                readSynchsafeInt(bytes, pos + 4)
            } else {
                readUint32BE(bytes, pos + 4).toInt()
            }
            if (frameSize <= 0 || pos + 10 + frameSize > tagEnd) break

            val frameStart = pos + 10
            val frameEnd = frameStart + frameSize
            if (frameId == "CHAP") {
                parseChapFrame(bytes, frameStart, frameEnd, majorVersion)?.let {
                    chapters.add(it)
                }
            }
            pos = frameEnd
        }

        return PodcastChapterParser.normalizeChapters(chapters)
    }

    private fun parseChapFrame(
        bytes: ByteArray,
        start: Int,
        end: Int,
        majorVersion: Int
    ): ParsedChapter? {
        // 1. Null-terminated element ID
        var cursor = start
        while (cursor < end && bytes[cursor] != 0.toByte()) {
            cursor++
        }
        if (cursor >= end) return null
        val elementId = readAscii(bytes, start, cursor - start).trim()
        cursor++ // skip null terminator

        // 2. startTimeMs (4), endTimeMs (4), startOffset (4), endOffset (4)
        if (cursor + 16 > end) return null
        val startTimeMs = readUint32BE(bytes, cursor)
        cursor += 16

        // 3. Embedded sub-frames: look for TIT2 (chapter title)
        var title: String? = null
        while (cursor + 10 <= end) {
            if (bytes[cursor] == 0.toByte()) break
            val subId = readAscii(bytes, cursor, 4)
            val subSize = if (majorVersion == 4) {
                readSynchsafeInt(bytes, cursor + 4)
            } else {
                readUint32BE(bytes, cursor + 4).toInt()
            }
            if (subSize <= 0 || cursor + 10 + subSize > end) break
            val subStart = cursor + 10
            val subEnd = subStart + subSize
            if (subId == "TIT2") {
                title = decodeId3TextFrame(bytes, subStart, subEnd)?.trim()?.takeIf { it.isNotBlank() }
                break
            }
            cursor = subEnd
        }

        return ParsedChapter(
            title = title ?: elementId.ifBlank { "Chapter" },
            startTimeMs = startTimeMs
        )
    }

    private fun decodeId3TextFrame(bytes: ByteArray, start: Int, end: Int): String? {
        if (start >= end) return null
        val encoding = bytes[start].toInt() and 0xFF
        val payloadStart = start + 1
        if (payloadStart >= end) return null

        return when (encoding) {
            // 0 = ISO-8859-1
            0 -> {
                var effectiveEnd = end
                while (effectiveEnd > payloadStart && bytes[effectiveEnd - 1] == 0.toByte()) {
                    effectiveEnd--
                }
                val chars = CharArray(effectiveEnd - payloadStart) { i ->
                    (bytes[payloadStart + i].toInt() and 0xFF).toChar()
                }
                chars.concatToString()
            }
            // 1 = UTF-16 with BOM
            1 -> decodeUtf16(bytes, payloadStart, end, defaultBigEndian = true, checkBom = true)
            // 2 = UTF-16BE without BOM
            2 -> decodeUtf16(bytes, payloadStart, end, defaultBigEndian = true, checkBom = false)
            // 3 = UTF-8
            3 -> {
                var effectiveEnd = end
                while (effectiveEnd > payloadStart && bytes[effectiveEnd - 1] == 0.toByte()) {
                    effectiveEnd--
                }
                bytes.decodeToString(payloadStart, effectiveEnd)
            }
            else -> null
        }
    }

    private fun decodeUtf16(
        bytes: ByteArray,
        start: Int,
        end: Int,
        defaultBigEndian: Boolean,
        checkBom: Boolean
    ): String {
        var pos = start
        var bigEndian = defaultBigEndian
        if (checkBom && pos + 2 <= end) {
            val b0 = bytes[pos].toInt() and 0xFF
            val b1 = bytes[pos + 1].toInt() and 0xFF
            when {
                b0 == 0xFE && b1 == 0xFF -> {
                    bigEndian = true
                    pos += 2
                }
                b0 == 0xFF && b1 == 0xFE -> {
                    bigEndian = false
                    pos += 2
                }
            }
        }
        val sb = StringBuilder()
        while (pos + 1 < end) {
            val b0 = bytes[pos].toInt() and 0xFF
            val b1 = bytes[pos + 1].toInt() and 0xFF
            val codeUnit = if (bigEndian) (b0 shl 8) or b1 else (b1 shl 8) or b0
            if (codeUnit == 0) break
            sb.append(codeUnit.toChar())
            pos += 2
        }
        return sb.toString()
    }

    private fun readSynchsafeInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)
    }

    private fun readUint32BE(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
    }

    private fun readAscii(bytes: ByteArray, offset: Int, length: Int): String {
        val sb = StringBuilder(length)
        for (i in 0 until length) {
            sb.append((bytes[offset + i].toInt() and 0xFF).toChar())
        }
        return sb.toString()
    }
}
