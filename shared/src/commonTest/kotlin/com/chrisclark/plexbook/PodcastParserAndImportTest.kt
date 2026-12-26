package com.chrisclark.plexbook

import com.chrisclark.plexbook.data.parser.OpmlParser
import com.chrisclark.plexbook.data.parser.PodcastFeedParser
import com.chrisclark.plexbook.data.remote.PodcastAuthHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastParserAndImportTest {

    @Test
    fun parsesStandardRss2PodcastWithItunesTagsAndCdata() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title><![CDATA[The Tech & Science Show]]></title>
                <itunes:author>Jane Doe</itunes:author>
                <itunes:summary>&lt;p&gt;Weekly deep dives into &amp;amp; software.&lt;/p&gt;</itunes:summary>
                <itunes:image href="https://cdn.example.com/art.jpg" />
                <item>
                  <title>Older Episode</title>
                  <guid>ep-001</guid>
                  <pubDate>Mon, 01 Jan 2024 10:00:00 +0000</pubDate>
                  <itunes:duration>45:30</itunes:duration>
                  <enclosure url="https://cdn.example.com/ep1.mp3?token=abc" type="audio/mpeg" length="123456" />
                  <description><![CDATA[<p>First episode notes.</p>]]></description>
                </item>
                <item>
                  <title>Newest Episode &amp; Highlights</title>
                  <guid>ep-002</guid>
                  <pubDate>Wed, 10 Jan 2024 12:30:00 +0000</pubDate>
                  <itunes:duration>01:12:05</itunes:duration>
                  <enclosure url="https://cdn.example.com/ep2.m4a" type="audio/mp4" length="654321" />
                  <itunes:summary>Latest discussion.</itunes:summary>
                </item>
                <item>
                  <title>Text Only Announcement (No Audio)</title>
                  <guid>ep-no-audio</guid>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = PodcastFeedParser.parse(rss)
        assertEquals("The Tech & Science Show", parsed.title)
        assertEquals("Jane Doe", parsed.author)
        assertEquals("https://cdn.example.com/art.jpg", parsed.artworkUrl)
        // Non-audio items are skipped, remaining items sorted newest-first by pubDate
        assertEquals(2, parsed.episodes.size)

        val newest = parsed.episodes[0]
        assertEquals("ep-002", newest.guid)
        assertEquals("Newest Episode & Highlights", newest.title)
        assertEquals("https://cdn.example.com/ep2.m4a", newest.audioUrl)
        assertEquals("m4a", newest.container)
        assertEquals((1 * 3600 + 12 * 60 + 5) * 1000L, newest.durationMs)
        assertTrue(newest.publishedAtMs > parsed.episodes[1].publishedAtMs)

        val older = parsed.episodes[1]
        assertEquals("ep-001", older.guid)
        assertEquals("mp3", older.container)
        assertEquals((45 * 60 + 30) * 1000L, older.durationMs)
        assertEquals("First episode notes.", older.description)
    }

    @Test
    fun parsesItunesDurationFormats() {
        assertEquals(3600_000L, PodcastFeedParser.parseDurationMs("3600"))
        assertEquals(3661_000L, PodcastFeedParser.parseDurationMs("1:01:01"))
        assertEquals(754_000L, PodcastFeedParser.parseDurationMs("12:34"))
        assertEquals(0L, PodcastFeedParser.parseDurationMs(null))
        assertEquals(0L, PodcastFeedParser.parseDurationMs("invalid"))
    }

    @Test
    fun parsesNestedOpmlAndDeduplicatesFeeds() {
        val opml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <opml version="2.0">
              <head><title>My Subscriptions</title></head>
              <body>
                <outline text="Tech">
                  <outline type="rss" text="Show A &amp; Friends" xmlUrl="https://example.com/a.xml" />
                  <outline type="rss" title="Show B" xmlUrl='https://example.com/b.xml' />
                </outline>
                <outline type="rss" text="Duplicate A" xmlUrl="HTTPS://EXAMPLE.COM/A.XML" />
                <outline text="Empty Folder" />
              </body>
            </opml>
        """.trimIndent()

        val entries = OpmlParser.parse(opml)
        assertEquals(2, entries.size)
        assertEquals("https://example.com/a.xml", entries[0].feedUrl)
        assertEquals("Show A & Friends", entries[0].title)
        assertEquals("https://example.com/b.xml", entries[1].feedUrl)
        assertEquals("Show B", entries[1].title)
    }

    @Test
    fun parsesPlainUrlListFallbackInOpmlParser() {
        val text = """
            https://feeds.example.com/one.rss
            http://feeds.example.com/two.xml
            https://feeds.example.com/one.rss
        """.trimIndent()

        val entries = OpmlParser.parse(text)
        assertEquals(2, entries.size)
        assertEquals("https://feeds.example.com/one.rss", entries[0].feedUrl)
        assertEquals("http://feeds.example.com/two.xml", entries[1].feedUrl)
    }

    @Test
    fun buildsHttpBasicAuthHeaderAndNormalizesFeedUrls() {
        assertNull(PodcastAuthHeader.buildBasicHeader(null, null))
        assertNull(PodcastAuthHeader.buildBasicHeader("   ", ""))
        // Base64("alice:s3cr3t") == "YWxpY2U6czNjcjN0"
        assertEquals(
            "Basic YWxpY2U6czNjcjN0",
            PodcastAuthHeader.buildBasicHeader("alice", "s3cr3t")
        )
        assertEquals(
            "https://private.example.com/feed.xml",
            PodcastAuthHeader.normalizeFeedUrl("  private.example.com/feed.xml  ")
        )
        assertEquals(
            "http://local.server/rss",
            PodcastAuthHeader.normalizeFeedUrl("http://local.server/rss")
        )
    }
}
