package com.chrisclark.plexbook

import com.chrisclark.plexbook.data.parser.Mp4ChapterParser
import kotlin.test.Test
import kotlin.test.assertEquals

class Mp4ChapterParserTest {

    @Test
    fun parsesNeroChplChaptersFromSyntheticMp4() {
        // Build chpl payload: version(1) + flags(3) + reserved(4) + count(1) + entries
        val entries = mutableListOf<Byte>()
        entries.add(1) // version 1
        entries.addAll(listOf(0, 0, 0)) // flags
        entries.addAll(listOf(0, 0, 0, 0)) // reserved
        entries.add(2) // 2 chapters

        // Chapter 1: 0ms, "Opening Credits"
        entries.addAll(u64Bytes(0L))
        val ch1 = "Opening Credits".encodeToByteArray()
        entries.add(ch1.size.toByte())
        entries.addAll(ch1.toList())

        // Chapter 2: 90,000ms = 900,000,000 * 100ns, "Chapter One"
        entries.addAll(u64Bytes(900_000_000L))
        val ch2 = "Chapter One".encodeToByteArray()
        entries.add(ch2.size.toByte())
        entries.addAll(ch2.toList())

        val chplAtom = buildAtom("chpl", entries.toByteArray())
        val udtaAtom = buildAtom("udta", chplAtom)
        val moovAtom = buildAtom("moov", udtaAtom)
        val ftypAtom = buildAtom("ftyp", "M4B ".encodeToByteArray())

        val fileBytes = ftypAtom + moovAtom

        val parsed = Mp4ChapterParser.parseFromBytes(fileBytes)
        assertEquals(2, parsed.size)
        assertEquals("Opening Credits", parsed[0].title)
        assertEquals(0L, parsed[0].startTimeMs)
        assertEquals("Chapter One", parsed[1].title)
        assertEquals(90_000L, parsed[1].startTimeMs)
    }

    @Test
    fun findsMoovOffsetAfterFtypAndMdat() {
        val ftyp = buildAtom("ftyp", ByteArray(8))
        val mdat = buildAtom("mdat", ByteArray(24))
        val moov = buildAtom("moov", ByteArray(16))
        val combined = ftyp + mdat + moov

        assertEquals(ftyp.size + mdat.size, Mp4ChapterParser.findMoovOffset(combined))
    }

    private fun buildAtom(fourCC: String, payload: ByteArray): ByteArray {
        val totalSize = 8 + payload.size
        val out = ByteArray(totalSize)
        val sizeBytes = u32Bytes(totalSize.toLong())
        for (i in 0 until 4) out[i] = sizeBytes[i]
        for (i in 0 until 4) out[4 + i] = fourCC[i].code.toByte()
        payload.copyInto(out, destinationOffset = 8)
        return out
    }

    private fun u32Bytes(value: Long): List<Byte> = listOf(
        ((value shr 24) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )

    private fun u64Bytes(value: Long): List<Byte> = listOf(
        ((value shr 56) and 0xFF).toByte(),
        ((value shr 48) and 0xFF).toByte(),
        ((value shr 40) and 0xFF).toByte(),
        ((value shr 32) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )
}
