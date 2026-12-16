/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.rams.design.ButtonSpec
import org.vibeos.rams.design.GridSpec
import org.vibeos.rams.design.RamsSpec

class RamsDialogsLogicTest {

    // --- Volume stream mapping ---

    @Test
    fun streamMappingUsesRamsVocabulary() {
        assertEquals("Media", RamsVolumeStream.fromAudioStream(3).label)
        assertEquals("Ringing", RamsVolumeStream.fromAudioStream(2).label)
        assertEquals("Ringing", RamsVolumeStream.fromAudioStream(5).label)
        assertEquals("Call", RamsVolumeStream.fromAudioStream(0).label)
        assertEquals("Call", RamsVolumeStream.fromAudioStream(6).label)
        assertEquals("Alarms", RamsVolumeStream.fromAudioStream(4).label)
        assertEquals("Accessibility", RamsVolumeStream.fromAudioStream(10).label)
        assertEquals("System", RamsVolumeStream.fromAudioStream(1).label)
        assertEquals("Media", RamsVolumeStream.fromAudioStream(99).label)
    }

    // --- Stepless volume (macan patch 0007: STREAM_MUSIC 0..160) ---

    @Test
    fun steplessMediaVolumePreservesFull160StepRange() {
        assertEquals(0, RamsVolumeLogic.indexToScale(0, minLevel = 0, maxLevel = 160))
        assertEquals(50, RamsVolumeLogic.indexToScale(80, minLevel = 0, maxLevel = 160))
        assertEquals(63, RamsVolumeLogic.indexToScale(100, minLevel = 0, maxLevel = 160))
        assertEquals(100, RamsVolumeLogic.indexToScale(160, minLevel = 0, maxLevel = 160))

        assertEquals(0, RamsVolumeLogic.scaleToIndex(0, minLevel = 0, maxLevel = 160))
        assertEquals(80, RamsVolumeLogic.scaleToIndex(50, minLevel = 0, maxLevel = 160))
        assertEquals(101, RamsVolumeLogic.scaleToIndex(63, minLevel = 0, maxLevel = 160))
        assertEquals(160, RamsVolumeLogic.scaleToIndex(100, minLevel = 0, maxLevel = 160))

        // Distinct 1% scale steps map to distinct stepless indices (never collapsed to 0..16).
        val distinctIndices = (0..100).map { RamsVolumeLogic.scaleToIndex(it, 0, 160) }.toSet()
        assertEquals(101, distinctIndices.size)
    }

    @Test
    fun nonZeroMinLevelStreamsMapCleanly() {
        // Call stream on macan: min=1, max=7.
        assertEquals(0, RamsVolumeLogic.indexToScale(1, minLevel = 1, maxLevel = 7))
        assertEquals(50, RamsVolumeLogic.indexToScale(4, minLevel = 1, maxLevel = 7))
        assertEquals(100, RamsVolumeLogic.indexToScale(7, minLevel = 1, maxLevel = 7))

        assertEquals(1, RamsVolumeLogic.scaleToIndex(0, minLevel = 1, maxLevel = 7))
        assertEquals(4, RamsVolumeLogic.scaleToIndex(50, minLevel = 1, maxLevel = 7))
        assertEquals(7, RamsVolumeLogic.scaleToIndex(100, minLevel = 1, maxLevel = 7))

        // Muted always reports 0 on the scale.
        assertEquals(0, RamsVolumeLogic.indexToScale(100, minLevel = 0, maxLevel = 160, muted = true))
        // Degenerate min==max never divides by zero.
        assertEquals(0, RamsVolumeLogic.indexToScale(5, minLevel = 5, maxLevel = 5))
        assertEquals(5, RamsVolumeLogic.scaleToIndex(50, minLevel = 5, maxLevel = 5))
    }

    @Test
    fun volumeTimeoutAndCardGeometryMatchSpec() {
        assertEquals(3_000L, RamsVolumeLogic.timeoutMs(safetyWarningVisible = false))
        assertEquals(
            10_000L,
            RamsVolumeLogic.timeoutMs(safetyWarningVisible = false, accessibilityActive = true),
        )
        assertNull(RamsVolumeLogic.timeoutMs(safetyWarningVisible = true))
        assertNull(
            RamsVolumeLogic.timeoutMs(safetyWarningVisible = true, accessibilityActive = true),
        )

        // Outer + inner horizontal card inset equals Grid.Margin (24 dp) so slider and
        // two 183.5 dp safety buttons align exactly on the 24 dp screen grid.
        assertEquals(
            GridSpec.MARGIN_DP,
            RamsVolumeLogic.CARD_OUTER_HORIZONTAL_DP + RamsVolumeLogic.CARD_INNER_HORIZONTAL_DP,
            0.001f,
        )
        assertEquals(GridSpec.CORNER_DP, RamsVolumeLogic.CARD_CORNER_DP, 0.001f)
        assertEquals(RamsSpec.PAPER, RamsVolumeLogic.CARD_SURFACE_ARGB)
        assertEquals(RamsSpec.QUIET_INK, RamsVolumeLogic.CARD_BORDER_ARGB)
    }

    // --- Power menu slot map & single-main-button rule ---

    @Test
    fun powerMenuUnlockedWithLockAndEmergencyRespectsSingleMainAndSlotMap() {
        val layout = RamsPowerMenuLogic.resolveLayout(
            RamsPowerMenuState(showLockNow = true, showEmergencyCall = true),
        )
        assertEquals("Power", layout.title)
        assertTrue(layout.showClose)
        assertNull(layout.statusMessage)
        assertEquals(PowerAction.RESTART, layout.pairLeft?.action)
        assertEquals(PowerAction.LOCK_NOW, layout.pairRight?.action)
        assertEquals(PowerAction.POWER_OFF, layout.footerLeft?.action)
        assertEquals(PowerAction.EMERGENCY_CALL, layout.footerRight?.action)

        // Single filled main button rule: Power off is the ONLY main=true button.
        assertEquals(1, layout.filledMainCount)
        assertTrue(layout.footerLeft!!.isMain)
        assertEquals(RamsSpec.RED, layout.footerLeft!!.colorArgb)
        assertFalse(layout.footerRight!!.isMain)
        assertFalse(layout.footerRight!!.colorArgb == RamsSpec.RED)

        // Verify resolved ButtonSpec colours: Power off filled red, others LightTone+Ink.
        val powerOffColors = ButtonSpec.resolve(
            colorArgb = layout.footerLeft!!.colorArgb,
            main = layout.footerLeft!!.isMain,
            enabled = true,
        )
        assertTrue(powerOffColors.filled)
        assertEquals(RamsSpec.RED, powerOffColors.bodyArgb)
        assertEquals(RamsSpec.PAPER, powerOffColors.wordArgb)

        val emergencyColors = ButtonSpec.resolve(
            colorArgb = layout.footerRight!!.colorArgb,
            main = layout.footerRight!!.isMain,
            enabled = true,
        )
        assertFalse(emergencyColors.filled)
        assertEquals(RamsSpec.LIGHT_TONE, emergencyColors.bodyArgb)
        assertEquals(RamsSpec.INK, emergencyColors.wordArgb)
    }

    @Test
    fun powerMenuLockedPlacesEmergencyInPairRowAndPowerOffAloneInFooter() {
        val layout = RamsPowerMenuLogic.resolveLayout(
            RamsPowerMenuState(showLockNow = false, showEmergencyCall = true),
        )
        assertEquals(PowerAction.RESTART, layout.pairLeft?.action)
        assertEquals(PowerAction.EMERGENCY_CALL, layout.pairRight?.action)
        assertEquals(PowerAction.POWER_OFF, layout.footerLeft?.action)
        assertNull(layout.footerRight)
        assertEquals(1, layout.filledMainCount)
    }

    @Test
    fun powerMenuWithoutLockOrEmergencyKeepsRestartAtPairLeftAndPowerOffAtFooterLeft() {
        val layout = RamsPowerMenuLogic.resolveLayout(
            RamsPowerMenuState(showLockNow = false, showEmergencyCall = false),
        )
        assertEquals(PowerAction.RESTART, layout.pairLeft?.action)
        assertNull(layout.pairRight)
        assertEquals(PowerAction.POWER_OFF, layout.footerLeft?.action)
        assertNull(layout.footerRight)
        assertEquals(1, layout.filledMainCount)
    }

    @Test
    fun powerMenuShutdownAndRestartHideButtonsAndShowHonestSentence() {
        val shutdown = RamsPowerMenuLogic.resolveLayout(
            RamsPowerMenuState(actionInProgress = PowerAction.POWER_OFF),
        )
        assertFalse(shutdown.showClose)
        assertTrue(shutdown.allSlots.isEmpty())
        assertEquals(0, shutdown.filledMainCount)
        assertNotNull(shutdown.statusMessage)
        assertEquals(RamsPowerMenuLogic.SHUTTING_DOWN_MESSAGE, shutdown.statusMessage)

        val restart = RamsPowerMenuLogic.resolveLayout(
            RamsPowerMenuState(actionInProgress = PowerAction.RESTART),
        )
        assertFalse(restart.showClose)
        assertTrue(restart.allSlots.isEmpty())
        assertEquals(0, restart.filledMainCount)
        assertEquals(RamsPowerMenuLogic.RESTARTING_MESSAGE, restart.statusMessage)
    }

    @Test
    fun powerMenuSecurityGuardsMirrorGlobalActionsPolicy() {
        assertTrue(
            RamsPowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = true,
                keyguardShowing = false,
                userHasSecureLock = true,
            ),
        )
        assertFalse(
            RamsPowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = true,
                keyguardShowing = true,
                userHasSecureLock = true,
            ),
        )
        assertFalse(
            RamsPowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = true,
                keyguardShowing = false,
                userHasSecureLock = false,
            ),
        )
        assertFalse(
            RamsPowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = false,
                keyguardShowing = false,
                userHasSecureLock = true,
            ),
        )

        assertTrue(RamsPowerMenuLogic.shouldShowEmergencyCall(hasTelephony = true))
        assertTrue(
            RamsPowerMenuLogic.shouldShowEmergencyCall(
                hasTelephony = false,
                emergencyAffordanceNeeded = true,
            ),
        )
        assertFalse(
            RamsPowerMenuLogic.shouldShowEmergencyCall(
                hasTelephony = false,
                emergencyAffordanceNeeded = false,
            ),
        )
    }
}
