/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlMailSanitizerTest {

    @Test
    fun stripsScriptsStylesAndExtractsRemoteImagesWithoutFetching() {
        val html = """
            <html>
              <head>
                <title>Ignored title</title>
                <style>
                  body { background-image: url('https://cdn.example/bg.png'); color: red; }
                </style>
                <script>alert("xss");</script>
              </head>
              <body>
                <!-- tracking comment -->
                <p>Monday 14 December<br>King&#39;s Cross 07:42 to Cambridge 08:31</p>
                <img src="https://rail.example/pixel.gif?id=42&amp;u=1" width="1" height="1" />
                <img src="cid:inline-logo@rail.example" />
                <img src="data:image/png;base64,AAAA" />
                <p>Coach C, seat 42 &mdash; &pound;28.50</p>
                <ol>
                  <li>Print the sheet</li>
                  <li>Bring keys</li>
                </ol>
                <iframe src="https://evil.example/frame">hidden</iframe>
              </body>
            </html>
        """.trimIndent()

        val result = HtmlMailSanitizer.sanitize(html)

        assertTrue(result.hasRemoteImages)
        assertEquals(
            listOf("https://cdn.example/bg.png", "https://rail.example/pixel.gif?id=42&u=1"),
            result.remoteImageUrls,
        )
        assertFalse(result.plainText.contains("alert"))
        assertFalse(result.plainText.contains("Ignored title"))
        assertFalse(result.plainText.contains("evil.example"))
        assertTrue(result.plainText.contains("Monday 14 December\nKing's Cross 07:42 to Cambridge 08:31"))
        assertTrue(result.plainText.contains("Coach C, seat 42 — £28.50"))
        assertTrue(result.plainText.contains("1. Print the sheet"))
        assertTrue(result.plainText.contains("2. Bring keys"))
    }

    @Test
    fun ignoresInlineCidAndDataImagesWhenCheckingRemoteTracking() {
        val html = "<p>Hello</p><img src=\"cid:logo1\"><img src=\"data:image/gif;base64,R0lGOD\">"
        val result = HtmlMailSanitizer.sanitize(html)
        assertFalse(result.hasRemoteImages)
        assertEquals("Hello", result.plainText)
    }

    @Test
    fun extractsSourceSrcsetVideoPosterAndInlineStylesOnAllTags() {
        val html = """
            <html><body>
              <picture>
                <source src="https://cdn.example/source-src.webp" />
                <source srcset="https://cdn.example/w_400,h_300/pic.jpg 1x, https://cdn.example/pic-2x.jpg 2x" />
                <img srcset="https://cdn.example/small.png 480w, https://cdn.example/large.png 800w" />
              </picture>
              <video poster="https://cdn.example/video-poster.jpg"></video>
              <p style="background-image: url('https://track.example/p.gif')">Para</p>
              <span style="background: url(https://track.example/span.gif)">Span</span>
              <table><tr style="background-image: url(https://track.example/tr.gif)">
                <th style="background-image: url(https://track.example/th.gif)">Head</th>
              </tr></table>
              <a href="https://safe.example/link" style="background-image: url(https://track.example/a.gif)">Link</a>
              <section style="background: url(https://track.example/sec.gif)">Sec</section>
            </body></html>
        """.trimIndent()

        val urls = HtmlMailSanitizer.extractRemoteImageUrls(html)

        assertEquals(
            listOf(
                "https://cdn.example/source-src.webp",
                "https://cdn.example/w_400,h_300/pic.jpg",
                "https://cdn.example/pic-2x.jpg",
                "https://cdn.example/small.png",
                "https://cdn.example/large.png",
                "https://cdn.example/video-poster.jpg",
                "https://track.example/p.gif",
                "https://track.example/span.gif",
                "https://track.example/tr.gif",
                "https://track.example/th.gif",
                "https://track.example/a.gif",
                "https://track.example/sec.gif",
            ),
            urls,
        )
    }
}
