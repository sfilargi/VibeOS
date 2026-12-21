/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.intentresolver

import com.android.intentresolver.VibeChooserSpec.VibeGlyph
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VibeChooserSpecTest {

    @Test
    fun mapsKnownVibeosAndAospPackagesToMonolineGlyphsAndOthersToMonogram() {
        assertEquals(VibeGlyph.Messages, VibeChooserSpec.resolveGlyph("org.vibeos.messages"))
        assertEquals(VibeGlyph.Mail, VibeChooserSpec.resolveGlyph("org.vibeos.mail"))
        assertEquals(VibeGlyph.Notes, VibeChooserSpec.resolveGlyph("org.vibeos.notes"))
        assertEquals(VibeGlyph.Files, VibeChooserSpec.resolveGlyph("org.vibeos.files"))
        assertEquals(VibeGlyph.Camera, VibeChooserSpec.resolveGlyph("org.vibeos.camera"))
        assertEquals(VibeGlyph.Camera, VibeChooserSpec.resolveGlyph("com.android.camera2"))
        assertEquals(
            VibeGlyph.Camera,
            VibeChooserSpec.resolveGlyph("com.example.devicecamera", setOf("com.example.devicecamera")),
        )
        assertEquals(VibeGlyph.Browser, VibeChooserSpec.resolveGlyph("org.vibeos.browser"))
        assertEquals(VibeGlyph.AppStore, VibeChooserSpec.resolveGlyph("org.fdroid.fdroid"))
        assertEquals(VibeGlyph.AppStore, VibeChooserSpec.resolveGlyph("org.vibeos.appstore"))
        assertEquals(VibeGlyph.Monogram, VibeChooserSpec.resolveGlyph("org.thoughtcrime.securesms"))
        assertEquals(VibeGlyph.Monogram, VibeChooserSpec.resolveGlyph(null))
    }

    @Test
    fun extractsUppercaseAlphanumericMonograms() {
        assertEquals('S', VibeChooserSpec.monogramChar("Signal"))
        assertEquals('K', VibeChooserSpec.monogramChar("  k-9 mail"))
        assertEquals('9', VibeChooserSpec.monogramChar("99 bottles"))
        assertEquals('?', VibeChooserSpec.monogramChar("   "))
        assertEquals('?', VibeChooserSpec.monogramChar(null))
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
            VibeChooserSpec.compareAlphabetically(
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
    fun vibeModeEliminatesDirectShareAndRankedSectionsEvenForSmallTargetLists() {
        // Only 2 targets (fewer than stock maxRanked = 5): VibeOS still puts all targets
        // strictly in alpha section with 0 service/caller/ranked items.
        val vibeSmall = VibeChooserSpec.computeCounts(
            vibeEnabled = true,
            sortedSize = 2,
            displaySize = 1,
            callerSize = 1,
            serviceSize = 4,
            maxRanked = 5,
        )
        assertEquals(0, vibeSmall.serviceCount)
        assertEquals(0, vibeSmall.callerCount)
        assertEquals(0, vibeSmall.rankedCount)
        assertEquals(2, vibeSmall.alphaCount)
        assertEquals(2, vibeSmall.unfilteredCount)
        assertTrue(vibeSmall.hasAlphaTargets)

        // Empty list stays empty.
        val vibeEmpty = VibeChooserSpec.computeCounts(
            vibeEnabled = true,
            sortedSize = 0,
            displaySize = 0,
            callerSize = 0,
            serviceSize = 4,
            maxRanked = 5,
        )
        assertEquals(0, vibeEmpty.alphaCount)
        assertEquals(0, vibeEmpty.unfilteredCount)
        assertFalse(vibeEmpty.hasAlphaTargets)

        // Stock mode remains completely unchanged when gate is false.
        val stock = VibeChooserSpec.computeCounts(
            vibeEnabled = false,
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
