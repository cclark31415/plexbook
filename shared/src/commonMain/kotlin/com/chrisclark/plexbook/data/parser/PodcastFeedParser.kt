package com.chrisclark.plexbook.data.parser

data class ParsedPodcastEpisode(
    val guid: String,
    val title: String,
    val audioUrl: String,
    val container: String,
    val durationMs: Long,
    val publishedAtMs: Long,
    val description: String?
)

data class ParsedPodcastFeed(
    val title: String,
    val author: String,
    val description: String?,
    val artworkUrl: String?,
    val episodes: List<ParsedPodcastEpisode>
)

/**
 * Pure-Kotlin RSS 2.0 / Atom / iTunes podcast XML feed parser.
 * Zero platform dependencies so it works identically on Android, iOS, and JVM unit tests.
 */
object PodcastFeedParser {

    private val COMMENT_REGEX = Regex("<!--[\\s\\S]*?-->")
    private val ITEM_REGEX = Regex("<(item|entry)(?:\\s[^>]*)?>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)
    private val CHANNEL_REGEX = Regex("<channel(?:\\s[^>]*)?>([\\s\\S]*?)</channel>", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun parse(xml: String): ParsedPodcastFeed {
        val cleaned = COMMENT_REGEX.replace(xml, "").trim()
        require(cleaned.isNotEmpty()) { "Empty RSS feed response" }

        val channelBody = CHANNEL_REGEX.find(cleaned)?.groupValues?.get(1) ?: cleaned
        val firstItemIdx = ITEM_REGEX.find(channelBody)?.range?.first ?: channelBody.length
        val headerSection = channelBody.substring(0, firstItemIdx)

        val feedTitle = extractTagText(headerSection, "title")
            ?.takeIf { it.isNotBlank() }
            ?: "Untitled Podcast"

        val feedAuthor = extractTagText(headerSection, "itunes:author")
            ?: extractNestedTagText(headerSection, "author", "name")
            ?: extractTagText(headerSection, "dc:creator")
            ?: extractTagText(headerSection, "author")
            ?: extractTagText(headerSection, "managingEditor")
            ?: feedTitle

        val feedDescription = (extractTagText(headerSection, "itunes:summary")
            ?: extractTagText(headerSection, "description")
            ?: extractTagText(headerSection, "subtitle"))
            ?.let(::stripHtml)
            ?.takeIf { it.isNotBlank() }

        val artworkUrl = extractAttribute(headerSection, "itunes:image", "href")
            ?: extractAttribute(headerSection, "media:thumbnail", "url")
            ?: extractNestedTagText(headerSection, "image", "url")
            ?: extractTagText(headerSection, "icon")
            ?: extractTagText(headerSection, "logo")

        val rawEpisodes = mutableListOf<ParsedPodcastEpisode>()
        val seenKeys = mutableSetOf<String>()

        for (match in ITEM_REGEX.findAll(channelBody)) {
            val block = match.groupValues[2]
            val enclosure = extractAudioEnclosure(block) ?: continue
            val audioUrl = enclosure.first.trim()
            if (audioUrl.isBlank()) continue

            val guid = (extractTagText(block, "guid")
                ?: extractTagText(block, "id")
                ?: audioUrl)
                .trim()
                .ifBlank { audioUrl }

            if (!seenKeys.add(guid)) continue

            val epTitle = extractTagText(block, "title")
                ?.takeIf { it.isNotBlank() }
                ?: "Episode ${rawEpisodes.size + 1}"

            val durationMs = parseDurationMs(extractTagText(block, "itunes:duration"))
            val pubDateStr = extractTagText(block, "pubDate")
                ?: extractTagText(block, "published")
                ?: extractTagText(block, "updated")
                ?: extractTagText(block, "dc:date")
            val publishedAtMs = parseDateToEpochMs(pubDateStr)

            val epDescription = (extractTagText(block, "itunes:summary")
                ?: extractTagText(block, "description")
                ?: extractTagText(block, "summary")
                ?: extractTagText(block, "content:encoded"))
                ?.let(::stripHtml)
                ?.takeIf { it.isNotBlank() }

            val container = inferAudioContainer(audioUrl, enclosure.second)

            rawEpisodes.add(
                ParsedPodcastEpisode(
                    guid = guid,
                    title = epTitle,
                    audioUrl = audioUrl,
                    container = container,
                    durationMs = durationMs,
                    publishedAtMs = publishedAtMs,
                    description = epDescription
                )
            )
        }

        // Preserve newest-first ordering when publication dates are present
        val hasPubDates = rawEpisodes.any { it.publishedAtMs > 0L }
        val orderedEpisodes = if (hasPubDates) {
            rawEpisodes.withIndex()
                .sortedWith(
                    compareByDescending<IndexedValue<ParsedPodcastEpisode>> { it.value.publishedAtMs }
                        .thenBy { it.index }
                )
                .map { it.value }
        } else {
            rawEpisodes
        }

        return ParsedPodcastFeed(
            title = feedTitle,
            author = feedAuthor.ifBlank { "Unknown Creator" },
            description = feedDescription,
            artworkUrl = artworkUrl?.trim()?.takeIf { it.isNotBlank() },
            episodes = orderedEpisodes
        )
    }

    /**
     * Parses iTunes duration strings:
     * - "HH:MM:SS" (e.g. "1:05:30")
     * - "MM:SS" (e.g. "42:15")
     * - Raw seconds (e.g. "3600" or "3600.5")
     */
    fun parseDurationMs(raw: String?): Long {
        val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return 0L
        val parts = text.split(':')
        return when (parts.size) {
            1 -> {
                val seconds = parts[0].toDoubleOrNull() ?: return 0L
                (seconds * 1000.0).toLong().coerceAtLeast(0L)
            }
            2 -> {
                val mins = parts[0].trim().toLongOrNull() ?: return 0L
                val secs = parts[1].trim().toDoubleOrNull() ?: return 0L
                ((mins * 60L) * 1000L + (secs * 1000.0).toLong()).coerceAtLeast(0L)
            }
            3 -> {
                val hours = parts[0].trim().toLongOrNull() ?: return 0L
                val mins = parts[1].trim().toLongOrNull() ?: return 0L
                val secs = parts[2].trim().toDoubleOrNull() ?: return 0L
                (((hours * 3600L) + (mins * 60L)) * 1000L + (secs * 1000.0).toLong()).coerceAtLeast(0L)
            }
            else -> 0L
        }
    }

    /**
     * Parses common RSS RFC-2822 dates (e.g. "Mon, 15 Jan 2024 14:30:00 +0000") and
     * Atom ISO-8601 timestamps (e.g. "2024-01-15T14:30:00Z") into UTC epoch milliseconds.
     */
    fun parseDateToEpochMs(raw: String?): Long {
        val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return 0L
        parseIso8601(text)?.let { return it }
        parseRfc2822(text)?.let { return it }
        return 0L
    }

    private fun parseIso8601(text: String): Long? {
        val regex = Regex(
            "^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.\\d+)?)?)?(Z|[+-]\\d{2}:?\\d{2})?$"
        )
        val m = regex.find(text) ?: return null
        val year = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val day = m.groupValues[3].toIntOrNull() ?: return null
        val hour = m.groupValues[4].toIntOrNull() ?: 0
        val minute = m.groupValues[5].toIntOrNull() ?: 0
        val second = m.groupValues[6].toIntOrNull() ?: 0
        val offsetSec = parseTimezoneOffsetSeconds(m.groupValues[7])
        return toEpochMillis(year, month, day, hour, minute, second, offsetSec)
    }

    private fun parseRfc2822(text: String): Long? {
        // Optional weekday: "Mon, 15 Jan 2024 14:30:00 +0000" or "15 Jan 2024 14:30 GMT"
        val regex = Regex(
            "(?:[A-Za-z]{3,9},?\\s+)?(\\d{1,2})\\s+([A-Za-z]{3,9})\\s+(\\d{2,4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?(?:\\s+([A-Za-z]{2,5}|[+-]\\d{4}))?"
        )
        val m = regex.find(text) ?: return null
        val day = m.groupValues[1].toIntOrNull() ?: return null
        val month = monthNameToNumber(m.groupValues[2]) ?: return null
        val rawYear = m.groupValues[3].toIntOrNull() ?: return null
        val year = if (rawYear < 100) {
            if (rawYear >= 70) 1900 + rawYear else 2000 + rawYear
        } else {
            rawYear
        }
        val hour = m.groupValues[4].toIntOrNull() ?: 0
        val minute = m.groupValues[5].toIntOrNull() ?: 0
        val second = m.groupValues[6].toIntOrNull() ?: 0
        val offsetSec = parseTimezoneOffsetSeconds(m.groupValues[7])
        return toEpochMillis(year, month, day, hour, minute, second, offsetSec)
    }

    private fun monthNameToNumber(raw: String): Int? = when (raw.take(3).lowercase()) {
        "jan" -> 1
        "feb" -> 2
        "mar" -> 3
        "apr" -> 4
        "may" -> 5
        "jun" -> 6
        "jul" -> 7
        "aug" -> 8
        "sep" -> 9
        "oct" -> 10
        "nov" -> 11
        "dec" -> 12
        else -> null
    }

    private fun parseTimezoneOffsetSeconds(tz: String): Long {
        if (tz.isBlank() || tz.equals("Z", true) || tz.equals("GMT", true) || tz.equals("UTC", true)) {
            return 0L
        }
        val numeric = Regex("^([+-])(\\d{2}):?(\\d{2})$").find(tz)
        if (numeric != null) {
            val sign = if (numeric.groupValues[1] == "-") -1L else 1L
            val h = numeric.groupValues[2].toLongOrNull() ?: 0L
            val m = numeric.groupValues[3].toLongOrNull() ?: 0L
            return sign * (h * 3600L + m * 60L)
        }
        return when (tz.uppercase()) {
            "EST" -> -5L * 3600L
            "EDT" -> -4L * 3600L
            "CST" -> -6L * 3600L
            "CDT" -> -5L * 3600L
            "MST" -> -7L * 3600L
            "MDT" -> -6L * 3600L
            "PST" -> -8L * 3600L
            "PDT" -> -7L * 3600L
            "CET" -> 1L * 3600L
            "CEST" -> 2L * 3600L
            else -> 0L
        }
    }

    /**
     * Howard Hinnant's civil-from-days inverse algorithm for UTC epoch milliseconds.
     */
    private fun toEpochMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int,
        offsetSeconds: Long
    ): Long? {
        if (month !in 1..12 || day !in 1..31 || year < 1970) return null
        val y = year.toLong() - if (month <= 2) 1L else 0L
        val era = (if (y >= 0L) y else y - 399L) / 400L
        val yoe = y - era * 400L
        val m = month.toLong()
        val doy = (153L * (m + if (m > 2L) -3L else 9L) + 2L) / 5L + day.toLong() - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        val daysSinceEpoch = era * 146097L + doe - 719468L
        val epochSec = daysSinceEpoch * 86400L + hour * 3600L + minute * 60L + second - offsetSeconds
        return epochSec * 1000L
    }

    private fun extractAudioEnclosure(itemXml: String): Pair<String, String?>? {
        // 1. Standard RSS <enclosure url="..." type="..."/>
        val enclosureTag = findFirstStartTag(itemXml, "enclosure")
        if (enclosureTag != null) {
            val url = parseAttributeFromTag(enclosureTag, "url")
            val type = parseAttributeFromTag(enclosureTag, "type")
            if (!url.isNullOrBlank()) return unescapeXml(url) to type
        }

        // 2. Media RSS <media:content url="..." type="..."/>
        val mediaTag = findFirstStartTag(itemXml, "media:content")
        if (mediaTag != null) {
            val url = parseAttributeFromTag(mediaTag, "url")
            val type = parseAttributeFromTag(mediaTag, "type")
            if (!url.isNullOrBlank()) return unescapeXml(url) to type
        }

        // 3. Atom <link rel="enclosure" href="..." type="..."/>
        val linkRegex = Regex("<link\\s+([^>]+?)/?>", RegexOption.IGNORE_CASE)
        for (match in linkRegex.findAll(itemXml)) {
            val attrs = match.groupValues[1]
            val rel = parseAttributeFromTag(attrs, "rel")
            if (rel.equals("enclosure", ignoreCase = true)) {
                val href = parseAttributeFromTag(attrs, "href")
                val type = parseAttributeFromTag(attrs, "type")
                if (!href.isNullOrBlank()) return unescapeXml(href) to type
            }
        }
        return null
    }

    private fun findFirstStartTag(xml: String, tagName: String): String? {
        val escaped = Regex.escape(tagName)
        val regex = Regex("<$escaped\\s+([^>]+?)/?>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.get(1)
    }

    private fun extractAttribute(xml: String, tagName: String, attrName: String): String? {
        val attrs = findFirstStartTag(xml, tagName) ?: return null
        return parseAttributeFromTag(attrs, attrName)?.let(::unescapeXml)
    }

    private fun parseAttributeFromTag(attrs: String, attrName: String): String? {
        val escaped = Regex.escape(attrName)
        val doubleQuoted = Regex("(?:^|\\s)$escaped\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        doubleQuoted.find(attrs)?.groupValues?.get(1)?.let { return it }
        val singleQuoted = Regex("(?:^|\\s)$escaped\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE)
        return singleQuoted.find(attrs)?.groupValues?.get(1)
    }

    private fun extractNestedTagText(xml: String, parentTag: String, childTag: String): String? {
        val escaped = Regex.escape(parentTag)
        val parentRegex = Regex("<$escaped(?:\\s[^>]*)?>([\\s\\S]*?)</$escaped>", RegexOption.IGNORE_CASE)
        val parentBody = parentRegex.find(xml)?.groupValues?.get(1) ?: return null
        return extractTagText(parentBody, childTag)
    }

    private fun extractTagText(xml: String, tagName: String): String? {
        val escaped = Regex.escape(tagName)
        val regex = Regex("<$escaped(?:\\s[^>]*)?>([\\s\\S]*?)</$escaped>", RegexOption.IGNORE_CASE)
        val raw = regex.find(xml)?.groupValues?.get(1) ?: return null
        return unwrapCdataAndDecode(raw).trim()
    }

    private fun unwrapCdataAndDecode(raw: String): String {
        val trimmed = raw.trim()
        val cdataRegex = Regex("<!\\[CDATA\\[([\\s\\S]*?)]]>")
        if (cdataRegex.containsMatchIn(trimmed)) {
            return cdataRegex.replace(trimmed) { it.groupValues[1] }
        }
        return unescapeXml(trimmed)
    }

    internal fun unescapeXml(input: String): String {
        if (!input.contains('&')) return input
        var out = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }
        out = Regex("&#(\\d+);").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }
        return out
    }

    private fun stripHtml(input: String): String {
        val noTags = HTML_TAG_REGEX.replace(input, " ")
        return WHITESPACE_REGEX.replace(unescapeXml(noTags), " ").trim()
    }

    internal fun inferAudioContainer(audioUrl: String, mimeType: String?): String {
        val cleanPath = audioUrl.substringBefore('?').substringBefore('#')
        val urlExt = cleanPath.substringAfterLast('/', "").substringAfterLast('.', "").lowercase()
        if (urlExt in setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "wav", "flac")) {
            return urlExt
        }
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            mime.contains("mp4") || mime.contains("m4a") -> "m4a"
            mime.contains("aac") -> "aac"
            mime.contains("opus") -> "opus"
            mime.contains("ogg") -> "ogg"
            mime.contains("wav") -> "wav"
            mime.contains("flac") -> "flac"
            else -> "mp3"
        }
    }
}
