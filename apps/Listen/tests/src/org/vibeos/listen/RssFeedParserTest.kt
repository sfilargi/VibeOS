/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class RssFeedParserTest {

    @Test
    fun parsesRss20WithItunesEnclosuresAndDurations() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title>City Archive</title>
                <itunes:image href="https://cityarchive.example/cover.jpg" />
                <item>
                  <title>The buried river</title>
                  <guid>ep-042</guid>
                  <pubDate>Sat, 12 Dec 2026 18:00:00 +0000</pubDate>
                  <itunes:duration>58:00</itunes:duration>
                  <enclosure url="https://cityarchive.example/ep42.mp3" length="42000000" type="audio/mpeg" />
                </item>
                <item>
                  <title>Winter canals</title>
                  <guid>ep-041</guid>
                  <pubDate>Wed, 09 Dec 2026 09:30:00 GMT</pubDate>
                  <itunes:duration>1:02:15</itunes:duration>
                  <enclosure url="https://cityarchive.example/ep41.m4a" length="51000000" type="audio/mp4" />
                </item>
                <item>
                  <title>Text only announcement</title>
                  <guid>post-99</guid>
                </item>
                <item>
                  <title>Video bonus</title>
                  <guid>vid-1</guid>
                  <enclosure url="https://cityarchive.example/bonus.mp4" type="video/mp4" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val feed = RssFeedParser.parse(xml, fallbackNowMillis = 1000L)
        assertEquals("City Archive", feed.title)
        assertEquals("https://cityarchive.example/cover.jpg", feed.imageUrl)
        assertEquals(2, feed.episodes.size)

        val ep1 = feed.episodes[0]
        assertEquals("ep-042", ep1.guid)
        assertEquals("The buried river", ep1.title)
        assertEquals("https://cityarchive.example/ep42.mp3", ep1.audioUrl)
        assertEquals(3480, ep1.durationSeconds)
        assertEquals(Instant.parse("2026-12-12T18:00:00Z").toEpochMilli(), ep1.publishedAtMillis)

        val ep2 = feed.episodes[1]
        assertEquals("ep-041", ep2.guid)
        assertEquals(3735, ep2.durationSeconds)
        assertEquals(Instant.parse("2026-12-09T09:30:00Z").toEpochMilli(), ep2.publishedAtMillis)
    }

    @Test
    fun parsesAtomFeedWithEnclosureLinks() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Slow Radio Notes</title>
              <logo>https://slowradio.example/logo.png</logo>
              <entry>
                <id>urn:slowradio:snow</id>
                <title>The sound of snow</title>
                <published>2026-12-13T06:00:00Z</published>
                <link rel="alternate" href="https://slowradio.example/snow" type="text/html" />
                <link rel="enclosure" href="https://slowradio.example/snow.ogg" type="audio/ogg" />
              </entry>
            </feed>
        """.trimIndent()

        val feed = RssFeedParser.parse(xml, fallbackNowMillis = 1000L)
        assertEquals("Slow Radio Notes", feed.title)
        assertEquals("https://slowradio.example/logo.png", feed.imageUrl)
        assertEquals(1, feed.episodes.size)
        assertEquals("urn:slowradio:snow", feed.episodes[0].guid)
        assertEquals("The sound of snow", feed.episodes[0].title)
        assertEquals("https://slowradio.example/snow.ogg", feed.episodes[0].audioUrl)
        assertEquals(Instant.parse("2026-12-13T06:00:00Z").toEpochMilli(), feed.episodes[0].publishedAtMillis)
    }

    @Test
    fun parsesItunesDurationFormats() {
        assertEquals(3480, RssFeedParser.parseDurationSeconds("3480"))
        assertEquals(347, RssFeedParser.parseDurationSeconds("5:47"))
        assertEquals(3735, RssFeedParser.parseDurationSeconds("1:02:15"))
        assertEquals(124, RssFeedParser.parseDurationSeconds("123.6"))
        assertEquals(347, RssFeedParser.parseDurationSeconds("5:47.4"))
        assertEquals(0, RssFeedParser.parseDurationSeconds("1:abc:3"))
        assertEquals(0, RssFeedParser.parseDurationSeconds("1:2:3:4"))
        assertEquals(0, RssFeedParser.parseDurationSeconds(""))
        assertEquals(0, RssFeedParser.parseDurationSeconds("invalid"))
    }

    @Test
    fun parsesRss10RdfAndSkipsNonHttpEnclosureSchemes() {
        val rdf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                     xmlns="http://purl.org/rss/1.0/">
              <channel>
                <title>RDF Radio</title>
              </channel>
              <item>
                <title>Safe episode</title>
                <enclosure url="https://radio.example/ep1.mp3" type="audio/mpeg" />
              </item>
              <item>
                <title>File scheme attack</title>
                <enclosure url="file:///etc/passwd" type="audio/mpeg" />
              </item>
              <item>
                <title>FTP scheme</title>
                <enclosure url="ftp://radio.example/ep2.mp3" type="audio/mpeg" />
              </item>
            </rdf:RDF>
        """.trimIndent()

        val feed = RssFeedParser.parse(rdf, fallbackNowMillis = 1000L)
        assertEquals("RDF Radio", feed.title)
        assertEquals(1, feed.episodes.size)
        assertEquals("Safe episode", feed.episodes[0].title)
        assertEquals("https://radio.example/ep1.mp3", feed.episodes[0].audioUrl)
    }

    @Test
    fun normalizesFeedUrlsAndRejectsUnsafeSchemes() {
        assertEquals(
            "https://cityarchive.example/feed",
            RssFeedParser.normalizeFeedUrl("cityarchive.example/feed"),
        )
        assertEquals(
            "http://local.example/rss.xml",
            RssFeedParser.normalizeFeedUrl("  http://local.example/rss.xml  "),
        )
        assertNull(RssFeedParser.normalizeFeedUrl(""))
        assertNull(RssFeedParser.normalizeFeedUrl("   "))
        assertNull(RssFeedParser.normalizeFeedUrl("file:///etc/passwd"))
        assertNull(RssFeedParser.normalizeFeedUrl("javascript:alert(1)"))
        assertNull(RssFeedParser.normalizeFeedUrl("not a url"))
    }

    @Test
    fun rejectsDoctypeXxePayloads() {
        val xxe = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <rss version="2.0"><channel><title>&xxe;</title></channel></rss>
        """.trimIndent()
        try {
            RssFeedParser.parse(xxe)
            fail("Expected DOCTYPE/XXE feed to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("parse"))
        }
    }
}
