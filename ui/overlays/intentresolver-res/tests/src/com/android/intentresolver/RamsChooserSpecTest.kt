/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.intentresolver

import com.android.intentresolver.RamsChooserSpec.RamsGlyph
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RamsChooserSpecTest {

    @Test
    fun mapsKnownVibeosAndAospPackagesToMonolineGlyphsAndOthersToMonogram() {
        assertEquals(RamsGlyph.Messages, RamsChooserSpec.resolveGlyph("org.vibeos.messages"))
        assertEquals(RamsGlyph.Mail, RamsChooserSpec.resolveGlyph("org.vibeos.mail"))
        assertEquals(RamsGlyph.Notes, RamsChooserSpec.resolveGlyph("org.vibeos.notes"))
        assertEquals(RamsGlyph.Files, RamsChooserSpec.resolveGlyph("org.vibeos.files"))
        assertEquals(RamsGlyph.Camera, RamsChooserSpec.resolveGlyph("org.vibeos.camera"))
        assertEquals(RamsGlyph.Camera, RamsChooserSpec.resolveGlyph("com.android.camera2"))
        assertEquals(
            RamsGlyph.Camera,
            RamsChooserSpec.resolveGlyph("com.example.devicecamera", setOf("com.example.devicecamera")),
        )
        assertEquals(RamsGlyph.Browser, RamsChooserSpec.resolveGlyph("org.vibeos.browser"))
        assertEquals(RamsGlyph.AppStore, RamsChooserSpec.resolveGlyph("org.fdroid.fdroid"))
        assertEquals(RamsGlyph.AppStore, RamsChooserSpec.resolveGlyph("org.vibeos.appstore"))
        assertEquals(RamsGlyph.Monogram, RamsChooserSpec.resolveGlyph("org.thoughtcrime.securesms"))
        assertEquals(RamsGlyph.Monogram, RamsChooserSpec.resolveGlyph(null))
    }

    @Test
    fun extractsUppercaseAlphanumericMonograms() {
        assertEquals('S', RamsChooserSpec.monogramChar("Signal"))
        assertEquals('K', RamsChooserSpec.monogramChar("  k-9 mail"))
        assertEquals('9', RamsChooserSpec.monogramChar("99 bottles"))
        assertEquals('?', RamsChooserSpec.monogramChar("   "))
        assertEquals('?', RamsChooserSpec.monogramChar(null))
    }

    @Test
    fun sortsTargetsStrictlyAlphabeticallyRegardlessOfUsage() {
        val items = listOf(
            Triple("Notes", "org.vibeos.notes", 0),
            Triple("browser", "org.vibeos.browser", 0),
            Triple("Mail", "org.vibeos.mail", 10),
            Triple("Mail", "org.vibeos.mail", 0),
            Triple("Messages", "org.vibeos.messages", 0),
        )
        val sorted = items.sortedWith { a, b ->
            RamsChooserSpec.compareAlphabetically(
                a.first, a.second, a.third,
                b.first, b.second, b.third,
                Locale.UK,
            )
        }
        assertEquals(
            listOf(
                Triple("browser", "org.vibeos.browser", 0),
                Triple("Mail", "org.vibeos.mail", 0),
                Triple("Mail", "org.vibeos.mail", 10),
                Triple("Messages", "org.vibeos.messages", 0),
                Triple("Notes", "org.vibeos.notes", 0),
            ),
            sorted,
        )
    }

    @Test
    fun ramsModeEliminatesDirectShareAndRankedSectionsEvenForSmallTargetLists() {
        // Only 2 targets (fewer than stock maxRanked = 5): RamsOS still puts all targets
        // strictly in alpha section with 0 service/caller/ranked items.
        val ramsSmall = RamsChooserSpec.computeCounts(
            ramsEnabled = true,
            sortedSize = 2,
            displaySize = 1,
            callerSize = 1,
            serviceSize = 4,
            maxRanked = 5,
        )
        assertEquals(0, ramsSmall.serviceCount)
        assertEquals(0, ramsSmall.callerCount)
        assertEquals(0, ramsSmall.rankedCount)
        assertEquals(2, ramsSmall.alphaCount)
        assertEquals(2, ramsSmall.unfilteredCount)
        assertTrue(ramsSmall.hasAlphaTargets)

        // Empty list stays empty.
        val ramsEmpty = RamsChooserSpec.computeCounts(
            ramsEnabled = true,
            sortedSize = 0,
            displaySize = 0,
            callerSize = 0,
            serviceSize = 4,
            maxRanked = 5,
        )
        assertEquals(0, ramsEmpty.alphaCount)
        assertEquals(0, ramsEmpty.unfilteredCount)
        assertFalse(ramsEmpty.hasAlphaTargets)

        // Stock mode remains completely unchanged when gate is false.
        val stock = RamsChooserSpec.computeCounts(
            ramsEnabled = false,
            sortedSize = 8,
            displaySize = 7,
            callerSize = 1,
            serviceSize = 3,
            maxRanked = 5,
        )
        assertEquals(3, stock.serviceCount)
        assertEquals(1, stock.callerCount)
        assertEquals(4, stock.rankedCount)
        assertEquals(8, stock.alphaCount)
        assertTrue(stock.hasAlphaTargets)
    }
}
