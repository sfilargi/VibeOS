/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.dialogs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.design.ButtonSpec
import org.vibeos.design.GridSpec
import org.vibeos.design.VibeSpec

class VibeDialogsLogicTest {

    // --- Volume stream mapping ---

    @Test
    fun streamMappingUsesVibeVocabulary() {
        assertEquals("Media", VibeVolumeStream.fromAudioStream(3).label)
        assertEquals("Ringing", VibeVolumeStream.fromAudioStream(2).label)
        assertEquals("Ringing", VibeVolumeStream.fromAudioStream(5).label)
        assertEquals("Call", VibeVolumeStream.fromAudioStream(0).label)
        assertEquals("Call", VibeVolumeStream.fromAudioStream(6).label)
        assertEquals("Alarms", VibeVolumeStream.fromAudioStream(4).label)
        assertEquals("Accessibility", VibeVolumeStream.fromAudioStream(10).label)
        assertEquals("System", VibeVolumeStream.fromAudioStream(1).label)
        assertEquals("Media", VibeVolumeStream.fromAudioStream(99).label)
    }

    // --- Fine-grained multi-step volume (e.g. STREAM_MUSIC 0..160) ---

    @Test
    fun steplessMediaVolumePreservesFull160StepRange() {
        assertEquals(0, VibeVolumeLogic.indexToScale(0, minLevel = 0, maxLevel = 160))
        assertEquals(50, VibeVolumeLogic.indexToScale(80, minLevel = 0, maxLevel = 160))
        assertEquals(63, VibeVolumeLogic.indexToScale(100, minLevel = 0, maxLevel = 160))
        assertEquals(100, VibeVolumeLogic.indexToScale(160, minLevel = 0, maxLevel = 160))

        assertEquals(0, VibeVolumeLogic.scaleToIndex(0, minLevel = 0, maxLevel = 160))
        assertEquals(80, VibeVolumeLogic.scaleToIndex(50, minLevel = 0, maxLevel = 160))
        assertEquals(101, VibeVolumeLogic.scaleToIndex(63, minLevel = 0, maxLevel = 160))
        assertEquals(160, VibeVolumeLogic.scaleToIndex(100, minLevel = 0, maxLevel = 160))

        // Distinct 1% scale steps map to distinct stepless indices (never collapsed to 0..16).
        val distinctIndices = (0..100).map { VibeVolumeLogic.scaleToIndex(it, 0, 160) }.toSet()
        assertEquals(101, distinctIndices.size)
    }

    @Test
    fun nonZeroMinLevelStreamsMapCleanly() {
        // Call stream: min=1, max=7.
        assertEquals(0, VibeVolumeLogic.indexToScale(1, minLevel = 1, maxLevel = 7))
        assertEquals(50, VibeVolumeLogic.indexToScale(4, minLevel = 1, maxLevel = 7))
        assertEquals(100, VibeVolumeLogic.indexToScale(7, minLevel = 1, maxLevel = 7))

        assertEquals(1, VibeVolumeLogic.scaleToIndex(0, minLevel = 1, maxLevel = 7))
        assertEquals(4, VibeVolumeLogic.scaleToIndex(50, minLevel = 1, maxLevel = 7))
        assertEquals(7, VibeVolumeLogic.scaleToIndex(100, minLevel = 1, maxLevel = 7))

        // Muted always reports 0 on the scale.
        assertEquals(0, VibeVolumeLogic.indexToScale(100, minLevel = 0, maxLevel = 160, muted = true))
        // Degenerate min==max never divides by zero.
        assertEquals(0, VibeVolumeLogic.indexToScale(5, minLevel = 5, maxLevel = 5))
        assertEquals(5, VibeVolumeLogic.scaleToIndex(50, minLevel = 5, maxLevel = 5))
    }

    @Test
    fun volumeTimeoutAndCardGeometryMatchSpec() {
        assertEquals(3_000L, VibeVolumeLogic.timeoutMs(safetyWarningVisible = false))
        assertEquals(
            10_000L,
            VibeVolumeLogic.timeoutMs(safetyWarningVisible = false, accessibilityActive = true),
        )
        assertNull(VibeVolumeLogic.timeoutMs(safetyWarningVisible = true))
        assertNull(
            VibeVolumeLogic.timeoutMs(safetyWarningVisible = true, accessibilityActive = true),
        )

        // Outer + inner horizontal card inset equals Grid.Margin (24 dp) so slider and
        // two 183.5 dp safety buttons align exactly on the 24 dp screen grid.
        assertEquals(
            GridSpec.MARGIN_DP,
            VibeVolumeLogic.CARD_OUTER_HORIZONTAL_DP + VibeVolumeLogic.CARD_INNER_HORIZONTAL_DP,
            0.001f,
        )
        assertEquals(GridSpec.CORNER_DP, VibeVolumeLogic.CARD_CORNER_DP, 0.001f)
        assertEquals(VibeSpec.PAPER, VibeVolumeLogic.CARD_SURFACE_ARGB)
        assertEquals(VibeSpec.QUIET_INK, VibeVolumeLogic.CARD_BORDER_ARGB)
    }

    // --- Power menu slot map & single-main-button rule ---

    @Test
    fun powerMenuUnlockedWithLockAndEmergencyRespectsSingleMainAndSlotMap() {
        val layout = VibePowerMenuLogic.resolveLayout(
            VibePowerMenuState(showLockNow = true, showEmergencyCall = true),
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
        assertEquals(VibeSpec.RED, layout.footerLeft!!.colorArgb)
        assertFalse(layout.footerRight!!.isMain)
        assertFalse(layout.footerRight!!.colorArgb == VibeSpec.RED)

        // Verify resolved ButtonSpec colours: Power off filled red, others LightTone+Ink.
        val powerOffColors = ButtonSpec.resolve(
            colorArgb = layout.footerLeft!!.colorArgb,
            main = layout.footerLeft!!.isMain,
            enabled = true,
        )
        assertTrue(powerOffColors.filled)
        assertEquals(VibeSpec.RED, powerOffColors.bodyArgb)
        assertEquals(VibeSpec.PAPER, powerOffColors.wordArgb)

        val emergencyColors = ButtonSpec.resolve(
            colorArgb = layout.footerRight!!.colorArgb,
            main = layout.footerRight!!.isMain,
            enabled = true,
        )
        assertFalse(emergencyColors.filled)
        assertEquals(VibeSpec.LIGHT_TONE, emergencyColors.bodyArgb)
        assertEquals(VibeSpec.INK, emergencyColors.wordArgb)
    }

    @Test
    fun powerMenuLockedPlacesEmergencyInPairRowAndPowerOffAloneInFooter() {
        val layout = VibePowerMenuLogic.resolveLayout(
            VibePowerMenuState(showLockNow = false, showEmergencyCall = true),
        )
        assertEquals(PowerAction.RESTART, layout.pairLeft?.action)
        assertEquals(PowerAction.EMERGENCY_CALL, layout.pairRight?.action)
        assertEquals(PowerAction.POWER_OFF, layout.footerLeft?.action)
        assertNull(layout.footerRight)
        assertEquals(1, layout.filledMainCount)
    }

    @Test
    fun powerMenuWithoutLockOrEmergencyKeepsRestartAtPairLeftAndPowerOffAtFooterLeft() {
        val layout = VibePowerMenuLogic.resolveLayout(
            VibePowerMenuState(showLockNow = false, showEmergencyCall = false),
        )
        assertEquals(PowerAction.RESTART, layout.pairLeft?.action)
        assertNull(layout.pairRight)
        assertEquals(PowerAction.POWER_OFF, layout.footerLeft?.action)
        assertNull(layout.footerRight)
        assertEquals(1, layout.filledMainCount)
    }

    @Test
    fun powerMenuShutdownAndRestartHideButtonsAndShowHonestSentence() {
        val shutdown = VibePowerMenuLogic.resolveLayout(
            VibePowerMenuState(actionInProgress = PowerAction.POWER_OFF),
        )
        assertFalse(shutdown.showClose)
        assertTrue(shutdown.allSlots.isEmpty())
        assertEquals(0, shutdown.filledMainCount)
        assertNotNull(shutdown.statusMessage)
        assertEquals(VibePowerMenuLogic.SHUTTING_DOWN_MESSAGE, shutdown.statusMessage)

        val restart = VibePowerMenuLogic.resolveLayout(
            VibePowerMenuState(actionInProgress = PowerAction.RESTART),
        )
        assertFalse(restart.showClose)
        assertTrue(restart.allSlots.isEmpty())
        assertEquals(0, restart.filledMainCount)
        assertEquals(VibePowerMenuLogic.RESTARTING_MESSAGE, restart.statusMessage)
    }

    @Test
    fun powerMenuSecurityGuardsMirrorGlobalActionsPolicy() {
        assertTrue(
            VibePowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = true,
                keyguardShowing = false,
                userHasSecureLock = true,
            ),
        )
        assertFalse(
            VibePowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = true,
                keyguardShowing = true,
                userHasSecureLock = true,
            ),
        )
        assertFalse(
            VibePowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = true,
                keyguardShowing = false,
                userHasSecureLock = false,
            ),
        )
        assertFalse(
            VibePowerMenuLogic.shouldShowLockNow(
                deviceProvisioned = false,
                keyguardShowing = false,
                userHasSecureLock = true,
            ),
        )

        assertTrue(VibePowerMenuLogic.shouldShowEmergencyCall(hasTelephony = true))
        assertTrue(
            VibePowerMenuLogic.shouldShowEmergencyCall(
                hasTelephony = false,
                emergencyAffordanceNeeded = true,
            ),
        )
        assertFalse(
            VibePowerMenuLogic.shouldShowEmergencyCall(
                hasTelephony = false,
                emergencyAffordanceNeeded = false,
            ),
        )
    }
}
