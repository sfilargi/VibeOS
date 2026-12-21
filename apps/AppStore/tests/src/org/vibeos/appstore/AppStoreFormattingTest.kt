/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AppStoreFormattingTest {

    private val zone = ZoneId.of("UTC")

    private fun millis(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun sizeAndCountFormattingMatchesMockups() {
        assertEquals("0 MB", AppStoreFormatting.formatSizeMb(0L))
        assertEquals("< 1 MB", AppStoreFormatting.formatSizeMb(420_000L))
        assertEquals("4 MB", AppStoreFormatting.formatSizeMb(4_000_000L))
        assertEquals("96 MB", AppStoreFormatting.formatSizeMb(96_000_000L))
        assertEquals("7 apps, 380 MB", AppStoreFormatting.formatAppCountAndSize(7, 380_000_000L))
        assertEquals("1 app, 4 MB", AppStoreFormatting.formatAppCountAndSize(1, 4_000_000L))
        assertEquals("2 updates, 16 MB", AppStoreFormatting.formatUpdateCountAndSize(2, 16_000_000L))
        assertEquals("1 update, 4 MB", AppStoreFormatting.formatUpdateCountAndSize(1, 4_000_000L))
    }

    @Test
    fun deletedAndEraseCopyMatchesMockups() {
        val now = millis(13, 20, 15)
        val weather = DeletedAppRecord(
            packageName = "org.example.weather",
            name = "Weather",
            versionName = "2.4",
            versionCode = 24L,
            apkSizeBytes = 9_000_000L,
            dataSizeBytes = 5_000_000L,
            keptSummary = "Your places and settings",
            reachStates = linkedMapOf(ReachKind.Internet to true, ReachKind.Location to false),
            deletedAtMillis = millis(13, 19, 40),
        )
        val recipes = DeletedAppRecord(
            packageName = "org.example.recipes",
            name = "Recipes",
            versionName = "1.2",
            versionCode = 12L,
            apkSizeBytes = 20_000_000L,
            dataSizeBytes = 11_000_000L,
            keptSummary = "Your recipes",
            reachStates = emptyMap(),
            deletedAtMillis = millis(9, 10, 0),
        )

        assertEquals(
            "2 apps, 45 MB, kept until you erase them",
            AppStoreFormatting.formatDeletedPageRowState(listOf(weather, recipes)),
        )
        assertEquals(
            "Deleted today at 19:40, with what it kept",
            AppStoreFormatting.formatDeletedRowSubtitle(weather.deletedAtMillis, now, zone),
        )
        assertEquals(
            "Deleted 9 Dec, with what it kept",
            AppStoreFormatting.formatDeletedRowSubtitle(recipes.deletedAtMillis, now, zone),
        )
        assertEquals(
            "Both, 45 MB, with what they kept, for good",
            AppStoreFormatting.formatEraseRowState(listOf(weather, recipes)),
        )
        assertEquals(
            "Weather and Recipes are erased from this phone, with everything they kept, 45 MB. " +
                "It cannot be undone. Either can be installed again from the store, empty.",
            AppStoreFormatting.formatEraseStatement(listOf(weather, recipes)),
        )
        assertEquals(
            "Internet, on  ·  Location, off",
            AppStoreFormatting.formatReachSummary(weather.reachStates),
        )
        assertEquals(
            "No updates. The store last looked today at 03:00.",
            AppStoreFormatting.formatNoUpdatesLine(millis(13, 3, 0), now, zone),
        )
    }

    @Test
    fun jsonParserHandlesEscapesAndRejectsMalformedInput() {
        val parsed = JsonParser.parseObject(
            """{"a":"hello\n\u201cworld\u201d","n":42,"f":1.5,"b":true,"z":null,"arr":[1,2]}""",
        )
        assertEquals("hello\n\u201cworld\u201d", parsed["a"])
        assertEquals(42L, parsed["n"])
        assertEquals(1.5, parsed["f"])
        assertEquals(true, parsed["b"])
        assertEquals(null, parsed["z"])
        assertEquals(listOf(1L, 2L), parsed["arr"])

        for (bad in listOf("", "{", "{\"a\":}", "[1,2", "\"unterminated")) {
            try {
                JsonParser.parse(bad)
                fail("Expected JsonParseException for $bad")
            } catch (_: JsonParser.JsonParseException) {
                // expected
            }
        }
    }

    @Test
    fun sourceLineSignerMismatchAndPerRepoErrorFormatting() {
        assertEquals("From StavStore", AppStoreFormatting.formatSourceLine("StavStore"))
        assertEquals("From F-Droid", AppStoreFormatting.formatSourceLine("F-Droid"))

        assertEquals(
            "No update available. This copy has a different signing key from StavStore.",
            AppStoreFormatting.formatSignerMismatchNote(listOf("StavStore")),
        )
        assertEquals(
            "No update available. This copy has a different signing key from StavStore and F-Droid.",
            AppStoreFormatting.formatSignerMismatchNote(listOf("StavStore", "F-Droid")),
        )

        assertEquals(
            "StavStore not reachable. It needs the VPN.",
            AppStoreFormatting.formatRepoError(
                FDroidRepoConfig.STAVSTORE,
                java.io.IOException("Unable to resolve host"),
            ),
        )
        assertEquals(
            "F-Droid not reachable.",
            AppStoreFormatting.formatRepoError(
                FDroidRepoConfig.FDROID,
                java.io.IOException("Connection timed out"),
            ),
        )
        val sigErr = AppStoreFormatting.formatRepoError(
            FDroidRepoConfig.STAVSTORE,
            FDroidSignatureVerifier.VerificationException("JAR signer certificate mismatch"),
        )
        assertEquals(
            "StavStore could not be verified. JAR signer certificate mismatch",
            sigErr,
        )
    }
}
