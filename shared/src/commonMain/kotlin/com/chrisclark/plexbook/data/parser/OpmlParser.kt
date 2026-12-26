package com.chrisclark.plexbook.data.parser

data class OpmlFeedEntry(
    val feedUrl: String,
    val title: String? = null
)

/**
 * Pure-Kotlin OPML 1.0/2.0 podcast subscription list parser.
 * Also falls back to parsing newline-separated RSS URLs when plain text is pasted.
 */
object OpmlParser {

    private val OUTLINE_TAG_REGEX = Regex("<outline\\s+([^>]+?)/?>", RegexOption.IGNORE_CASE)
    private val URL_LINE_REGEX = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)

    fun parse(content: String): List<OpmlFeedEntry> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()

        val results = mutableListOf<OpmlFeedEntry>()
        val seenUrls = mutableSetOf<String>()

        // 1. Standard OPML <outline xmlUrl="..." text="..." title="..."/>
        for (match in OUTLINE_TAG_REGEX.findAll(trimmed)) {
            val attrs = match.groupValues[1]
            val rawUrl = parseAttribute(attrs, "xmlUrl")
                ?: parseAttribute(attrs, "url")
                ?: continue
            val url = PodcastFeedParser.unescapeXml(rawUrl).trim()
            if (!isHttpUrl(url)) continue
            val key = url.lowercase()
            if (!seenUrls.add(key)) continue

            val title = (parseAttribute(attrs, "title") ?: parseAttribute(attrs, "text"))
                ?.let { PodcastFeedParser.unescapeXml(it).trim() }
                ?.takeIf { it.isNotBlank() }

            results.add(OpmlFeedEntry(feedUrl = url, title = title))
        }

        if (results.isNotEmpty()) {
            return results
        }

        // 2. Plain text fallback: one or more RSS feed URLs separated by newlines or whitespace
        for (match in URL_LINE_REGEX.findAll(trimmed)) {
            val url = match.value.trim().trimEnd(',', ';')
            val key = url.lowercase()
            if (seenUrls.add(key)) {
                results.add(OpmlFeedEntry(feedUrl = url, title = null))
            }
        }
        return results
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    private fun parseAttribute(attrs: String, attrName: String): String? {
        val escaped = Regex.escape(attrName)
        val doubleQuoted = Regex("(?:^|\\s)$escaped\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        doubleQuoted.find(attrs)?.groupValues?.get(1)?.let { return it }
        val singleQuoted = Regex("(?:^|\\s)$escaped\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE)
        return singleQuoted.find(attrs)?.groupValues?.get(1)
    }
}
