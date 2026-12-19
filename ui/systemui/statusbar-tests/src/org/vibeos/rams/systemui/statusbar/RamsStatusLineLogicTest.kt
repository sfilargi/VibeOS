/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.statusbar

import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.rams.design.RamsSpec

/**
 * Pure-JVM host unit tests for [RamsStatusLineLogic] covering all 6 conditions in
 * `guidelines/components/StatusLine/README.md`, `1.3x` font-scale truncation rules,
 * Lockscreen/Home visibility suppression, call-duration formatting, and macan cutout
 * exclusion math.
 */
class RamsStatusLineLogicTest {

    private val sunday13Dec = LocalDateTime.of(2026, 12, 13, 20, 10)
    private val sundayDate = LocalDate.of(2026, 12, 13)

    // --- All 6 StatusLine/README.md condition table cases ---

    @Test
    fun condition1_normal_showsTimeAndDateAndSilentRight() {
        val inputs = RamsStatusLineLogic.buildInputs(
            now = sunday13Dec,
            isLockscreenVisible = false,
            isHomeFaceVisible = false,
            flightMode = false,
            online = true,
            batteryPercent = 84,
            charging = false,
            ongoingCall = OngoingCallState.None,
            locale = Locale.ENGLISH,
        )
        assertTrue(inputs.showTime)
        assertEquals("20:10", inputs.timeText)
        assertEquals(listOf("Sun 13 Dec", "13 Dec", "13"), inputs.dateCandidates)

        val conn = RamsStatusLineLogic.connectionNotice(inputs.flightMode, inputs.online)
        val right = RamsStatusLineLogic.rightNotice(
            inputs.batteryPercent,
            inputs.charging,
            inputs.ongoingCall,
        )
        assertNull(conn)
        assertNull(right)

        val left = RamsStatusLineLogic.resolveLeftSlot(
            showTime = inputs.showTime,
            timeText = inputs.timeText,
            dateCandidates = inputs.dateCandidates,
            connection = conn,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = ::approxWidthAt1x,
        )
        assertEquals("20:10", left.timeText)
        assertEquals("Sun 13 Dec", left.secondaryText)
        assertEquals(RamsSpec.QUIET_INK, left.secondaryColorArgb)
        assertFalse(left.secondaryIsNotice)
    }

    @Test
    fun condition2_flightMode_replacesDateAndWinsOverOffline() {
        val conn = RamsStatusLineLogic.connectionNotice(flightMode = true, online = false)
        assertNotNull(conn)
        assertEquals("Flight mode", conn!!.text)
        assertEquals(RamsSpec.INK, conn.colorArgb)
        assertFalse(conn.mediumWeight)

        val left = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            connection = conn,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = ::approxWidthAt1x,
        )
        assertEquals("20:10", left.timeText)
        assertEquals("Flight mode", left.secondaryText)
        assertEquals(RamsSpec.INK, left.secondaryColorArgb)
        assertTrue(left.secondaryIsNotice)
    }

    @Test
    fun condition3_noConnection_replacesDateWhenOfflineAndNotFlightMode() {
        val conn = RamsStatusLineLogic.connectionNotice(flightMode = false, online = false)
        assertNotNull(conn)
        assertEquals("No connection", conn!!.text)
        assertEquals(RamsSpec.INK, conn.colorArgb)

        val left = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            connection = conn,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = ::approxWidthAt1x,
        )
        assertEquals("20:10", left.timeText)
        assertEquals("No connection", left.secondaryText)
        assertEquals(RamsSpec.INK, left.secondaryColorArgb)
        assertTrue(left.secondaryIsNotice)
    }

    @Test
    fun condition4_lowBattery11To20NotCharging_showsQuietInkRightNotice() {
        val b18 = RamsStatusLineLogic.rightNotice(18, charging = false, OngoingCallState.None)
        assertNotNull(b18)
        assertEquals("Battery 18%", b18!!.text)
        assertEquals(RamsSpec.QUIET_INK, b18.colorArgb)
        assertFalse(b18.mediumWeight)
        assertFalse(b18.isCall)

        // Exact boundary 20% vs 21% and 11% vs 10%.
        assertEquals(
            RamsSpec.QUIET_INK,
            RamsStatusLineLogic.rightNotice(20, charging = false, OngoingCallState.None)?.colorArgb,
        )
        assertNull(RamsStatusLineLogic.rightNotice(21, charging = false, OngoingCallState.None))
        assertEquals(
            RamsSpec.QUIET_INK,
            RamsStatusLineLogic.rightNotice(11, charging = false, OngoingCallState.None)?.colorArgb,
        )

        // Suppressed while charging and when battery reading is unknown (-1).
        assertNull(RamsStatusLineLogic.rightNotice(18, charging = true, OngoingCallState.None))
        assertNull(RamsStatusLineLogic.rightNotice(-1, charging = false, OngoingCallState.None))
    }

    @Test
    fun condition5_criticalBattery10OrLessNotCharging_showsRedRightNotice() {
        val b7 = RamsStatusLineLogic.rightNotice(7, charging = false, OngoingCallState.None)
        assertNotNull(b7)
        assertEquals("Battery 7%", b7!!.text)
        assertEquals(RamsSpec.RED, b7.colorArgb)
        assertFalse(b7.mediumWeight)
        assertFalse(b7.isCall)

        assertEquals(
            RamsSpec.RED,
            RamsStatusLineLogic.rightNotice(10, charging = false, OngoingCallState.None)?.colorArgb,
        )
        assertEquals(
            RamsSpec.RED,
            RamsStatusLineLogic.rightNotice(0, charging = false, OngoingCallState.None)?.colorArgb,
        )
        // Charging suppresses even <= 10%.
        assertNull(RamsStatusLineLogic.rightNotice(7, charging = true, OngoingCallState.None))
    }

    @Test
    fun condition6_ongoingCall_showsGreenMediumNoticeAndTakesPriorityOverBattery() {
        val call = RamsStatusLineLogic.rightNotice(
            batteryPercent = 7,
            charging = false,
            ongoingCall = OngoingCallState.Backgrounded(elapsedSeconds = 6 * 60 + 2L),
        )
        assertNotNull(call)
        assertEquals("On a call  06:02", call!!.text)
        assertEquals(RamsSpec.GREEN, call.colorArgb)
        assertTrue(call.mediumWeight)
        assertTrue(call.isCall)

        // Over 1 hour formats H:MM:SS.
        val longCall = RamsStatusLineLogic.rightNotice(
            batteryPercent = 80,
            charging = false,
            ongoingCall = OngoingCallState.Backgrounded(elapsedSeconds = 3600L + 6 * 60 + 2L),
        )
        assertEquals("On a call  1:06:02", longCall?.text)

        // Unknown connect time shows honest label without inventing "00:00" (Rule 7).
        val unknownStart = RamsStatusLineLogic.rightNotice(
            batteryPercent = 80,
            charging = false,
            ongoingCall = OngoingCallState.Backgrounded(elapsedSeconds = null),
        )
        assertEquals("On a call", unknownStart?.text)
        assertEquals(RamsSpec.GREEN, unknownStart?.colorArgb)
        assertTrue(unknownStart!!.isCall)
    }

    // --- 1.3x font-scale truncation & notice priority rules ---

    @Test
    fun largeFontScale_shortensDateFromFullToDayMonthToDayToNone() {
        val candidates = RamsStatusLineLogic.formatDateCandidates(sundayDate, Locale.ENGLISH)
        assertEquals(listOf("Sun 13 Dec", "13 Dec", "13"), candidates)

        // Simulate 1.3x scaled widths (roughly 34 px per char at 480 dpi * 1.3).
        val measure13x: (String, Boolean) -> Int = { text, _ -> text.length * 34 }
        // time "20:10" = 170 px, gap = 30 px -> time + gap = 200 px.
        // "Sun 13 Dec" = 340 px (needs 540), "13 Dec" = 204 px (needs 404), "13" = 68 px (needs 268).

        val atMacan502 = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = candidates,
            connection = null,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = measure13x,
        )
        assertEquals("20:10", atMacan502.timeText)
        assertEquals("13 Dec", atMacan502.secondaryText)

        val narrower350 = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = candidates,
            connection = null,
            maxWidthPx = 350,
            spacingPx = 30,
            measureWidthPx = measure13x,
        )
        assertEquals("20:10", narrower350.timeText)
        assertEquals("13", narrower350.secondaryText)

        val veryNarrow240 = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = candidates,
            connection = null,
            maxWidthPx = 240,
            spacingPx = 30,
            measureWidthPx = measure13x,
        )
        assertEquals("20:10", veryNarrow240.timeText)
        assertNull(veryNarrow240.secondaryText)
    }

    @Test
    fun largeFontScale_connectionNoticeKeepsFullWordsAndTimeGivesWay() {
        val measure13x: (String, Boolean) -> Int = { text, _ -> text.length * 34 }
        // "20:10" = 170 px, gap = 30 px, "No connection" = 442 px -> total 642 > 502 px.
        val conn = RamsStatusLineLogic.connectionNotice(flightMode = false, online = false)
        val slot = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            connection = conn,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = measure13x,
        )
        assertNull("Time must give way so notice keeps its full words", slot.timeText)
        assertEquals("No connection", slot.secondaryText)
        assertEquals(RamsSpec.INK, slot.secondaryColorArgb)
        assertTrue(slot.secondaryIsNotice)

        // Same for "Flight mode" = 374 px -> total 574 > 502 px.
        val flight = RamsStatusLineLogic.connectionNotice(flightMode = true, online = false)
        val flightSlot = RamsStatusLineLogic.resolveLeftSlot(
            showTime = true,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            connection = flight,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = measure13x,
        )
        assertNull(flightSlot.timeText)
        assertEquals("Flight mode", flightSlot.secondaryText)
    }

    // --- Lockscreen & Home visibility ---

    @Test
    fun lockscreenAndHomeOmitTimeAndDateWhilePreservingNotices() {
        assertFalse(RamsStatusLineLogic.shouldShowTime(isLockscreenVisible = true, isHomeFaceVisible = false))
        assertFalse(RamsStatusLineLogic.shouldShowTime(isLockscreenVisible = false, isHomeFaceVisible = true))
        assertFalse(RamsStatusLineLogic.shouldShowTime(isLockscreenVisible = true, isHomeFaceVisible = true))
        assertTrue(RamsStatusLineLogic.shouldShowTime(isLockscreenVisible = false, isHomeFaceVisible = false))

        // Normal Home/Lock state -> completely empty left slot.
        val emptyHome = RamsStatusLineLogic.resolveLeftSlot(
            showTime = false,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            connection = null,
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = ::approxWidthAt1x,
        )
        assertTrue(emptyHome.isEmpty)

        // Home with flight mode -> shows "Flight mode" only, still omits clock/date.
        val flightHome = RamsStatusLineLogic.resolveLeftSlot(
            showTime = false,
            timeText = "20:10",
            dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
            connection = RamsStatusLineLogic.connectionNotice(flightMode = true, online = false),
            maxWidthPx = 502,
            spacingPx = 30,
            measureWidthPx = ::approxWidthAt1x,
        )
        assertNull(flightHome.timeText)
        assertEquals("Flight mode", flightHome.secondaryText)
    }

    // --- Ongoing call bridge resolution ---

    @Test
    fun resolveOngoingCallState_respectsExternalVisibilityAndTelecomFallback() {
        // Call UI foregrounded -> hidden in status line.
        assertEquals(
            OngoingCallState.None,
            RamsStatusLineLogic.resolveOngoingCallState(
                externalInCall = true,
                externalStartTimeMs = 1_000_000L,
                externalCallUiVisible = true,
                telecomInCall = true,
                telecomStartTimeMs = 1_000_000L,
                nowEpochMs = 1_362_000L,
            ),
        )

        // Call backgrounded -> elapsed seconds computed from startTimeMs.
        assertEquals(
            OngoingCallState.Backgrounded(elapsedSeconds = 362L),
            RamsStatusLineLogic.resolveOngoingCallState(
                externalInCall = true,
                externalStartTimeMs = 1_000_000L,
                externalCallUiVisible = false,
                telecomInCall = true,
                telecomStartTimeMs = null,
                nowEpochMs = 1_362_000L,
            ),
        )

        // External bridge absent -> falls back to TelecomManager.isInCall.
        assertEquals(
            OngoingCallState.Backgrounded(elapsedSeconds = 45L),
            RamsStatusLineLogic.resolveOngoingCallState(
                externalInCall = null,
                externalStartTimeMs = 0L,
                externalCallUiVisible = false,
                telecomInCall = true,
                telecomStartTimeMs = 2_000_000L,
                nowEpochMs = 2_045_000L,
            ),
        )
    }

    // --- Cutout split geometry ---

    @Test
    fun cutoutSplit_macanCentredCutoutLeaves8dpClearanceEachSide() {
        // OnePlus 15R macan: 1272 px wide, 24 dp = 72 px margins, 8 dp = 24 px clearance,
        // cutout boundingRectTop = [598..674] (76 px wide).
        val split = RamsStatusLineLogic.computeCutoutSplitPx(
            totalWidthPx = 1272,
            marginPx = 72,
            clearancePx = 24,
            cutoutLeftPx = 598,
            cutoutRightPx = 674,
            fallbackCutoutWidthPx = 76,
        )
        assertEquals(502, split.leftWidthPx)
        assertEquals(124, split.gapWidthPx) // 76 + 2 * 24
        assertEquals(502, split.rightWidthPx)
        assertEquals(1272 - 144, split.leftWidthPx + split.gapWidthPx + split.rightWidthPx)
    }

    @Test
    fun cutoutSplit_missingCutoutUsesCentredFallbackAndAsymmetricCutoutPreservesClearance() {
        val fallback = RamsStatusLineLogic.computeCutoutSplitPx(
            totalWidthPx = 1272,
            marginPx = 72,
            clearancePx = 24,
            cutoutLeftPx = 0,
            cutoutRightPx = 0,
            fallbackCutoutWidthPx = 76,
        )
        assertEquals(502, fallback.leftWidthPx)
        assertEquals(124, fallback.gapWidthPx)
        assertEquals(502, fallback.rightWidthPx)

        val asymmetric = RamsStatusLineLogic.computeCutoutSplitPx(
            totalWidthPx = 1272,
            marginPx = 72,
            clearancePx = 24,
            cutoutLeftPx = 400,
            cutoutRightPx = 480,
            fallbackCutoutWidthPx = 76,
        )
        assertEquals(400 - 24 - 72, asymmetric.leftWidthPx)
        assertEquals(80 + 48, asymmetric.gapWidthPx)
        assertEquals((1272 - 72) - (480 + 24), asymmetric.rightWidthPx)
    }

    @Test
    fun formatDateCandidates_defaultsToLocaleGetDefault() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMAN)
            val candidates = RamsStatusLineLogic.formatDateCandidates(sundayDate)
            val expected = RamsStatusLineLogic.formatDateCandidates(sundayDate, Locale.GERMAN)
            assertEquals(expected, candidates)
        } finally {
            Locale.setDefault(original)
        }
    }

    // --- Top-edge 50% left/right Dual Shade split (LTR and RTL) ---

    @Test
    fun topEdgeSplit_matchesOxygenOsHalfWidthAndMirrorsInRtl() {
        // OnePlus 15R macan width = 1272 px -> midpoint = 636 px.
        assertEquals(
            TopEdgeShadeTarget.Notifications,
            RamsStatusLineLogic.resolveTopEdgeTarget(xPx = 0f, totalWidthPx = 1272, isRtl = false),
        )
        assertEquals(
            TopEdgeShadeTarget.Notifications,
            RamsStatusLineLogic.resolveTopEdgeTarget(xPx = 635.9f, totalWidthPx = 1272, isRtl = false),
        )
        assertEquals(
            TopEdgeShadeTarget.Controls,
            RamsStatusLineLogic.resolveTopEdgeTarget(xPx = 636f, totalWidthPx = 1272, isRtl = false),
        )
        assertEquals(
            TopEdgeShadeTarget.Controls,
            RamsStatusLineLogic.resolveTopEdgeTarget(xPx = 1271f, totalWidthPx = 1272, isRtl = false),
        )

        // RTL mirrors Control center to the left half and Notifications to the right half.
        assertEquals(
            TopEdgeShadeTarget.Controls,
            RamsStatusLineLogic.resolveTopEdgeTarget(xPx = 200f, totalWidthPx = 1272, isRtl = true),
        )
        assertEquals(
            TopEdgeShadeTarget.Notifications,
            RamsStatusLineLogic.resolveTopEdgeTarget(xPx = 900f, totalWidthPx = 1272, isRtl = true),
        )
    }

    private fun approxWidthAt1x(text: String, mediumWeight: Boolean): Int =
        text.length * if (mediumWeight) 24 else 22
}
