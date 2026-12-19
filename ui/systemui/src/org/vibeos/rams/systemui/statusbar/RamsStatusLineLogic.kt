/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.statusbar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.vibeos.rams.design.DeviceSpec
import org.vibeos.rams.design.GridSpec
import org.vibeos.rams.design.RamsSpec

/**
 * State of an active call shown on the right half of [RamsStatusLine].
 *
 * Per DESIGN-RULES.md ("A call continues elsewhere"), the green status notice
 * appears only when an ongoing call is backgrounded (the call screen has been closed).
 */
sealed interface OngoingCallState {
    /** No backgrounded call is active. */
    data object None : OngoingCallState

    /**
     * An ongoing call is active while the user is looking elsewhere.
     *
     * Supply either [formattedDuration] (e.g. `"06:02"` for previews/tests) or
     * [elapsedSeconds] (live ticker). When both are null (e.g. outgoing call before
     * connect time is known), `"On a call"` is shown without inventing a fake timer.
     */
    data class Backgrounded(
        val elapsedSeconds: Long? = null,
        val formattedDuration: String? = null,
    ) : OngoingCallState
}

/**
 * Complete input snapshot for [RamsStatusLine].
 *
 * Pure JVM (no Android or Compose imports) so host unit tests exercise the exact
 * notice priority, visibility, call duration, cutout-splitting, and large-font
 * truncation rules used in production.
 */
data class RamsStatusLineInputs(
    val showTime: Boolean = true,
    val timeText: String = "",
    val dateCandidates: List<String> = emptyList(),
    val flightMode: Boolean = false,
    val online: Boolean = true,
    val batteryPercent: Int = 100,
    val charging: Boolean = true,
    val ongoingCall: OngoingCallState = OngoingCallState.None,
)

/** A resolved status notice with exact RamsOS colour and weight tokens. */
data class StatusNotice(
    val text: String,
    val colorArgb: Long,
    val mediumWeight: Boolean = false,
    val isCall: Boolean = false,
)

/** Resolved left-half contents after applying notice priority and width fitting. */
data class ResolvedLeftSlot(
    val timeText: String?,
    val secondaryText: String?,
    val secondaryColorArgb: Long,
    val secondaryIsNotice: Boolean,
) {
    val isEmpty: Boolean
        get() = timeText.isNullOrEmpty() && secondaryText.isNullOrEmpty()
}

/** Horizontal pixel allocation flanking the top display cutout. */
data class CutoutSplitPx(
    val leftWidthPx: Int,
    val gapWidthPx: Int,
    val rightWidthPx: Int,
)

/**
 * Target shade overlay for a top-edge pull-down or status-line tap, matching stock
 * OnePlus OxygenOS (`OplusPanelViewPagerController.java:1572-1583`,
 * `OplusSeparateNotificationAndQSExImpl.java:147-154`): exact 50% horizontal split,
 * mirrored in RTL.
 */
enum class TopEdgeShadeTarget {
    Notifications,
    Controls,
}

/**
 * Pure-JVM decision logic for [RamsStatusLine] implementing every rule from
 * `guidelines/components/StatusLine/README.md`, `DESIGN-RULES.md`, and `Phone.kt`.
 */
object RamsStatusLineLogic {
    const val BATTERY_LOW_THRESHOLD: Int = 20
    const val BATTERY_CRITICAL_THRESHOLD: Int = 10
    const val TIME_DATE_GAP_DP: Float = 10f
    const val HORIZONTAL_MARGIN_DP: Float = GridSpec.MARGIN_DP
    const val HOLE_CLEARANCE_DP: Float = DeviceSpec.HOLE_CLEARANCE_DP
    const val STATUS_BAR_HEIGHT_DP: Float = DeviceSpec.HOLE_HEIGHT_DP
    const val TOP_BAND_DP: Float = GridSpec.TOP_DP
    const val SPLIT_RATIO: Float = 0.5f

    /**
     * Resolves whether a touch at [xPx] across [totalWidthPx] targets the Notifications shade
     * (start/left half in LTR) or Control center (end/right half in LTR).
     *
     * Matches OxygenOS `OplusPanelViewPagerController.isRightArea(x)` (`x >= width * 0.5f`) and
     * `OplusSeparateNotificationAndQSExImpl.isInputOnQsArea(x)` (RTL mirrors QS to the left half).
     */
    fun resolveTopEdgeTarget(
        xPx: Float,
        totalWidthPx: Int,
        isRtl: Boolean = false,
    ): TopEdgeShadeTarget {
        if (totalWidthPx <= 0) return TopEdgeShadeTarget.Notifications
        val isRightHalf = xPx >= totalWidthPx * SPLIT_RATIO
        val isQsArea = if (isRtl) !isRightHalf else isRightHalf
        return if (isQsArea) TopEdgeShadeTarget.Controls else TopEdgeShadeTarget.Notifications
    }

    /**
     * Time and date are omitted on Lockscreen and when RamsLauncher's Home face is visible
     * because the 88 sp clock face already shows both (DESIGN-RULES.md, StatusLine/README.md).
     */
    fun shouldShowTime(isLockscreenVisible: Boolean, isHomeFaceVisible: Boolean): Boolean =
        !isLockscreenVisible && !isHomeFaceVisible

    /** Formats wall-clock time as 24-hour `HH:mm`. */
    fun formatTime(now: LocalDateTime): String =
        String.format(Locale.ROOT, "%02d:%02d", now.hour, now.minute)

    /**
     * Produces date candidates ordered longest-first (`"Sun 13 Dec"`, `"13 Dec"`, `"13"`)
     * so large font scales shorten cleanly without ellipsis truncation.
     */
    fun formatDateCandidates(
        date: LocalDate,
        locale: Locale = Locale.getDefault(),
    ): List<String> = listOf(
        date.format(DateTimeFormatter.ofPattern("EEE d MMM", locale)),
        date.format(DateTimeFormatter.ofPattern("d MMM", locale)),
        date.format(DateTimeFormatter.ofPattern("d", locale)),
    )

    /** Formats elapsed call seconds as `MM:SS` (or `H:MM:SS` once >= 1 hour). */
    fun formatCallDuration(elapsedSeconds: Long): String {
        val clamped = elapsedSeconds.coerceAtLeast(0L)
        val hours = clamped / 3600L
        val minutes = (clamped % 3600L) / 60L
        val seconds = clamped % 60L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Left-half connection notice. Flight mode takes priority over offline because
     * enabling flight mode disables all radios.
     */
    fun connectionNotice(flightMode: Boolean, online: Boolean): StatusNotice? = when {
        flightMode -> StatusNotice(
            text = "Flight mode",
            colorArgb = RamsSpec.INK,
            mediumWeight = false,
            isCall = false,
        )
        !online -> StatusNotice(
            text = "No connection",
            colorArgb = RamsSpec.INK,
            mediumWeight = false,
            isCall = false,
        )
        else -> null
    }

    /**
     * Right-half status notice.
     *
     * Priority:
     * 1. Ongoing backgrounded call (`"On a call  06:02"` in [RamsSpec.GREEN], Medium).
     * 2. Low battery <= 20% and not charging (`"Battery 18%"` in [RamsSpec.QUIET_INK],
     *    or `"Battery 7%"` in [RamsSpec.RED] at <= 10%).
     * 3. Silent (`null`) when all is well or charging.
     */
    fun rightNotice(
        batteryPercent: Int,
        charging: Boolean,
        ongoingCall: OngoingCallState,
    ): StatusNotice? = when {
        ongoingCall is OngoingCallState.Backgrounded -> {
            val duration = ongoingCall.formattedDuration?.takeIf { it.isNotBlank() }
                ?: ongoingCall.elapsedSeconds?.takeIf { it >= 0L }?.let(::formatCallDuration)
            val label = if (duration != null) "On a call  $duration" else "On a call"
            StatusNotice(
                text = label,
                colorArgb = RamsSpec.GREEN,
                mediumWeight = true,
                isCall = true,
            )
        }
        !charging && batteryPercent in 0..BATTERY_LOW_THRESHOLD -> StatusNotice(
            text = "Battery $batteryPercent%",
            colorArgb = if (batteryPercent <= BATTERY_CRITICAL_THRESHOLD) {
                RamsSpec.RED
            } else {
                RamsSpec.QUIET_INK
            },
            mediumWeight = false,
            isCall = false,
        )
        else -> null
    }

    /**
     * Resolves what fits in the left half next to the camera punch-hole.
     *
     * Rules (`StatusLine/README.md`):
     * - A connection notice replaces the date. If both time and notice do not fit
     *   (for example at `font_scale = 1.3`), the notice keeps its full words and
     *   the time gives way.
     * - Otherwise, when [showTime] is true, the date picks the longest candidate
     *   in [dateCandidates] (`"Sun 13 Dec"` -> `"13 Dec"` -> `"13"`) that fits
     *   without cutting off; if none fits, only the time is shown.
     * - When [showTime] is false (Home / Lockscreen), time and date are omitted
     *   while a connection notice still appears.
     */
    fun resolveLeftSlot(
        showTime: Boolean,
        timeText: String,
        dateCandidates: List<String>,
        connection: StatusNotice?,
        maxWidthPx: Int,
        spacingPx: Int,
        measureWidthPx: (text: String, mediumWeight: Boolean) -> Int,
    ): ResolvedLeftSlot {
        val availablePx = maxWidthPx.coerceAtLeast(0)
        val hasTime = showTime && timeText.isNotEmpty()

        if (connection != null) {
            if (hasTime) {
                val timeWidth = measureWidthPx(timeText, true)
                val noticeWidth = measureWidthPx(connection.text, false)
                if (timeWidth + spacingPx + noticeWidth <= availablePx) {
                    return ResolvedLeftSlot(
                        timeText = timeText,
                        secondaryText = connection.text,
                        secondaryColorArgb = connection.colorArgb,
                        secondaryIsNotice = true,
                    )
                }
            }
            return ResolvedLeftSlot(
                timeText = null,
                secondaryText = connection.text,
                secondaryColorArgb = connection.colorArgb,
                secondaryIsNotice = true,
            )
        }

        if (!hasTime) {
            return ResolvedLeftSlot(
                timeText = null,
                secondaryText = null,
                secondaryColorArgb = RamsSpec.QUIET_INK,
                secondaryIsNotice = false,
            )
        }

        val timeWidth = measureWidthPx(timeText, true)
        val remainingPx = (availablePx - timeWidth - spacingPx).coerceAtLeast(0)
        val fittingDate = dateCandidates.firstOrNull { candidate ->
            candidate.isNotEmpty() && measureWidthPx(candidate, false) <= remainingPx
        }
        return ResolvedLeftSlot(
            timeText = timeText,
            secondaryText = fittingDate,
            secondaryColorArgb = RamsSpec.QUIET_INK,
            secondaryIsNotice = false,
        )
    }

    /**
     * Computes left-half width, cutout exclusion gap, and right-half width inside
     * the horizontal content bounds `[marginPx, totalWidthPx - marginPx]`.
     *
     * Guarantees nothing is drawn inside `[cutoutLeftPx - clearancePx, cutoutRightPx + clearancePx]`.
     * When no cutout bounds are reported (`cutoutRightPx <= cutoutLeftPx`), centres
     * [fallbackCutoutWidthPx] with [clearancePx] on both sides (matching macan geometry).
     */
    fun computeCutoutSplitPx(
        totalWidthPx: Int,
        marginPx: Int,
        clearancePx: Int,
        cutoutLeftPx: Int,
        cutoutRightPx: Int,
        fallbackCutoutWidthPx: Int,
    ): CutoutSplitPx {
        val contentWidth = (totalWidthPx - 2 * marginPx).coerceAtLeast(0)
        if (contentWidth == 0) return CutoutSplitPx(0, 0, 0)

        val contentStart = marginPx
        val contentEnd = totalWidthPx - marginPx

        if (cutoutRightPx > cutoutLeftPx) {
            val exclStart = (cutoutLeftPx - clearancePx).coerceIn(contentStart, contentEnd)
            val exclEnd = (cutoutRightPx + clearancePx).coerceIn(exclStart, contentEnd)
            val leftWidth = (exclStart - contentStart).coerceAtLeast(0)
            val rightWidth = (contentEnd - exclEnd).coerceAtLeast(0)
            val gapWidth = (exclEnd - exclStart).coerceAtLeast(0)
            return CutoutSplitPx(
                leftWidthPx = leftWidth,
                gapWidthPx = gapWidth,
                rightWidthPx = rightWidth,
            )
        }

        val gapWidth = (fallbackCutoutWidthPx + 2 * clearancePx).coerceIn(0, contentWidth)
        val leftWidth = (contentWidth - gapWidth) / 2
        val rightWidth = (contentWidth - gapWidth - leftWidth).coerceAtLeast(0)
        return CutoutSplitPx(
            leftWidthPx = leftWidth,
            gapWidthPx = gapWidth,
            rightWidthPx = rightWidth,
        )
    }

    /**
     * Builds an [OngoingCallState] from either SystemUI's external bridge snapshot
     * (from `OngoingCallInteractor`) or the standalone `TelecomManager` fallback.
     */
    fun resolveOngoingCallState(
        externalInCall: Boolean?,
        externalStartTimeMs: Long,
        externalCallUiVisible: Boolean,
        telecomInCall: Boolean,
        telecomStartTimeMs: Long?,
        nowEpochMs: Long,
    ): OngoingCallState {
        if (externalInCall != null) {
            if (!externalInCall || externalCallUiVisible) return OngoingCallState.None
            val elapsed = if (externalStartTimeMs > 0L) {
                ((nowEpochMs - externalStartTimeMs) / 1000L).coerceAtLeast(0L)
            } else {
                null
            }
            return OngoingCallState.Backgrounded(elapsedSeconds = elapsed)
        }
        if (!telecomInCall) return OngoingCallState.None
        val elapsed = telecomStartTimeMs?.takeIf { it > 0L }?.let { start ->
            ((nowEpochMs - start) / 1000L).coerceAtLeast(0L)
        }
        return OngoingCallState.Backgrounded(elapsedSeconds = elapsed)
    }

    /**
     * Convenience builder combining live system values and resolved visibility into
     * [RamsStatusLineInputs].
     */
    fun buildInputs(
        now: LocalDateTime,
        isLockscreenVisible: Boolean,
        isHomeFaceVisible: Boolean,
        flightMode: Boolean,
        online: Boolean,
        batteryPercent: Int,
        charging: Boolean,
        ongoingCall: OngoingCallState,
        locale: Locale = Locale.getDefault(),
    ): RamsStatusLineInputs = RamsStatusLineInputs(
        showTime = shouldShowTime(
            isLockscreenVisible = isLockscreenVisible,
            isHomeFaceVisible = isHomeFaceVisible,
        ),
        timeText = formatTime(now),
        dateCandidates = formatDateCandidates(now.toLocalDate(), locale),
        flightMode = flightMode,
        online = online,
        batteryPercent = batteryPercent,
        charging = charging,
        ongoingCall = ongoingCall,
    )
}
