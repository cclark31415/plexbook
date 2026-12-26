package com.chrisclark.plexbook.data.parser

import com.chrisclark.plexbook.domain.model.ParsedChapter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToLong

/**
 * Pure-Kotlin parsers for podcast chapter metadata across standard formats:
 * 1. Podcasting 2.0 JSON Chapters (`<podcast:chapters url="..." type="application/json+chapters" />`)
 * 2. Podlove Simple Chapters (`<psc:chapters>` / `<psc:chapter start="..." title="..." />`)
 * 3. Show-notes timestamp fallback (e.g. `00:12:34 - Topic Title`)
 */
object PodcastChapterParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val PSC_CONTAINER_REGEX = Regex(
        "<(?:[a-zA-Z0-9_-]+:)?chapters(?:\\s[^>]*)?>([\\s\\S]*?)</(?:[a-zA-Z0-9_-]+:)?chapters>",
        RegexOption.IGNORE_CASE
    )
    private val PSC_CHAPTER_TAG_REGEX = Regex(
        "<(?:[a-zA-Z0-9_-]+:)?chapter\\s+([^>]+?)/?>",
        RegexOption.IGNORE_CASE
    )

    // Matches timestamps like:
    //   00:00 Intro
    //   0:04:32 - Topic Name
    //   (12:34) Segment Title
    //   [01:05:10] Q&A
    private val DESCRIPTION_TIMESTAMP_REGEX = Regex(
        """(?:^|[\r\n])\s*(?:[-*•]\s*)?[\[(]?(\d{1,2}:\d{2}(?::\d{2})?)[\])]?\s*(?:[-–—:|]\s*|\s+)(.+?)(?=\r?\n|$)"""
    )

    /**
     * Parses a Podcasting 2.0 JSON Chapters document (`application/json+chapters`).
     */
    fun parsePodcasting20Json(rawJson: String): List<ParsedChapter> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val root = json.parseToJsonElement(trimmed).jsonObject
            val chaptersArray = root["chapters"]?.jsonArray ?: return emptyList()
            val parsed = mutableListOf<ParsedChapter>()
            chaptersArray.forEachIndexed { idx, element ->
                val obj = element as? JsonObject ?: return@forEachIndexed
                // Per Podcasting 2.0 spec, toc == false marks hidden chapters excluded from chapter lists
                val toc = obj["toc"]?.jsonPrimitive?.booleanOrNull
                if (toc == false) return@forEachIndexed

                val startSec = obj["startTime"]?.jsonPrimitive?.let { prim ->
                    prim.doubleOrNull ?: prim.contentOrNull?.trim()?.toDoubleOrNull()
                } ?: return@forEachIndexed
                if (startSec < 0.0 || startSec.isNaN() || startSec.isInfinite()) return@forEachIndexed

                val startMs = (startSec * 1000.0).roundToLong().coerceAtLeast(0L)
                val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Chapter ${idx + 1}"

                parsed.add(ParsedChapter(title = title, startTimeMs = startMs))
            }
            normalizeChapters(parsed)
        }.getOrDefault(emptyList())
    }

    /**
     * Parses Podlove Simple Chapters (`<psc:chapters>`) embedded directly inside an RSS `<item>`.
     */
    fun parsePodloveChapters(itemXml: String): List<ParsedChapter> {
        val containerBody = PSC_CONTAINER_REGEX.find(itemXml)?.groupValues?.get(1) ?: return emptyList()
        val parsed = mutableListOf<ParsedChapter>()
        var idx = 0
        for (match in PSC_CHAPTER_TAG_REGEX.findAll(containerBody)) {
            val attrs = match.groupValues[1]
            val startRaw = parseAttribute(attrs, "start") ?: continue
            val startMs = parseNormalPlayTimeMs(startRaw) ?: continue
            val rawTitle = parseAttribute(attrs, "title")
                ?.let { PodcastFeedParser.unescapeXml(it) }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "Chapter ${idx + 1}"
            parsed.add(ParsedChapter(title = rawTitle, startTimeMs = startMs))
            idx++
        }
        return normalizeChapters(parsed)
    }

    /**
     * Fallback parser that extracts chapter lists from podcast episode show notes / descriptions
     * (e.g., `00:00 Intro`, `05:42 - Main Story`, `(1:12:00) Wrap-up`).
     * Requires at least 2 monotonically increasing chapters to avoid false positives.
     */
    fun parseDescriptionTimestamps(description: String?): List<ParsedChapter> {
        val text = description?.trim()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val candidates = mutableListOf<ParsedChapter>()
        for (match in DESCRIPTION_TIMESTAMP_REGEX.findAll(text)) {
            val tsRaw = match.groupValues[1]
            val startMs = parseNormalPlayTimeMs(tsRaw) ?: continue
            val title = match.groupValues[2]
                .trim()
                .trimStart('-', '–', '—', ':', '|', '•', ' ')
                .trim()
                .take(160)
            if (title.isBlank()) continue
            candidates.add(ParsedChapter(title = title, startTimeMs = startMs))
        }
        if (candidates.size < 2) return emptyList()

        // Ensure timestamps are broadly ascending (tolerate duplicates, reject random prose times)
        var nonDecreasingCount = 0
        for (i in 1 until candidates.size) {
            if (candidates[i].startTimeMs >= candidates[i - 1].startTimeMs) {
                nonDecreasingCount++
            }
        }
        if (nonDecreasingCount < candidates.size - 1) return emptyList()
        return normalizeChapters(candidates)
    }

    /**
     * Parses Normal Play Time strings (`HH:MM:SS.mmm`, `MM:SS.mmm`, `SS.mmm`) into milliseconds.
     */
    fun parseNormalPlayTimeMs(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val parts = text.split(':')
        return when (parts.size) {
            1 -> {
                val secs = parts[0].toDoubleOrNull() ?: return null
                if (secs < 0.0) null else (secs * 1000.0).roundToLong()
            }
            2 -> {
                val mins = parts[0].trim().toLongOrNull() ?: return null
                val secs = parts[1].trim().toDoubleOrNull() ?: return null
                if (mins < 0L || secs < 0.0) null else (mins * 60_000L) + (secs * 1000.0).roundToLong()
            }
            3 -> {
                val hours = parts[0].trim().toLongOrNull() ?: return null
                val mins = parts[1].trim().toLongOrNull() ?: return null
                val secs = parts[2].trim().toDoubleOrNull() ?: return null
                if (hours < 0L || mins < 0L || secs < 0.0) {
                    null
                } else {
                    (hours * 3_600_000L) + (mins * 60_000L) + (secs * 1000.0).roundToLong()
                }
            }
            else -> null
        }
    }

    internal fun normalizeChapters(raw: List<ParsedChapter>): List<ParsedChapter> {
        if (raw.isEmpty()) return emptyList()
        val sorted = raw.sortedBy { it.startTimeMs }
        val deduped = mutableListOf<ParsedChapter>()
        for (ch in sorted) {
            val prev = deduped.lastOrNull()
            if (prev != null && prev.startTimeMs == ch.startTimeMs && prev.title == ch.title) {
                continue
            }
            deduped.add(ch)
        }
        return deduped
    }

    private fun parseAttribute(attrs: String, attrName: String): String? {
        val escaped = Regex.escape(attrName)
        val dq = Regex("(?:^|\\s)$escaped\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        dq.find(attrs)?.groupValues?.get(1)?.let { return it }
        val sq = Regex("(?:^|\\s)$escaped\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE)
        return sq.find(attrs)?.groupValues?.get(1)
    }
}
