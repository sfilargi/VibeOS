/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import kotlin.math.roundToInt
import org.vibeos.rams.design.GridSpec
import org.vibeos.rams.design.RamsSpec

/**
 * Audio streams presented by the RamsOS hardware volume sheet.
 *
 * Uses the settled RamsOS vocabulary ("Media" in Controls, Settings, and Volume alike;
 * "Ringing", "Call", "Alarms"). Stream type constants match `android.media.AudioManager.STREAM_*`
 * so this file stays pure-JVM for host unit testing.
 */
enum class RamsVolumeStream(
    val streamType: Int,
    val label: String,
) {
    CALL(streamType = 0, label = "Call"),
    SYSTEM(streamType = 1, label = "System"),
    RINGING(streamType = 2, label = "Ringing"),
    MEDIA(streamType = 3, label = "Media"),
    ALARMS(streamType = 4, label = "Alarms"),
    ACCESSIBILITY(streamType = 10, label = "Accessibility"),
    ;

    companion object {
        private const val STREAM_NOTIFICATION = 5
        private const val STREAM_BLUETOOTH_SCO = 6

        fun fromAudioStream(streamType: Int): RamsVolumeStream = when (streamType) {
            CALL.streamType, STREAM_BLUETOOTH_SCO -> CALL
            RINGING.streamType, STREAM_NOTIFICATION -> RINGING
            MEDIA.streamType -> MEDIA
            ALARMS.streamType -> ALARMS
            ACCESSIBILITY.streamType -> ACCESSIBILITY
            SYSTEM.streamType -> SYSTEM
            else -> MEDIA
        }
    }
}

/**
 * Immutable state rendered by the RamsOS Volume sheet.
 *
 * [level], [minLevel], and [maxLevel] carry raw Android `AudioManager` stream indices
 * directly (e.g. `0..160` on OnePlus 15R `macan` with stepless volume patch `0007`,
 * `1..7` for voice calls, `0..16` for ringing, `1..16` for alarms) so stepless resolution
 * is preserved end-to-end.
 */
data class RamsVolumeState(
    val stream: RamsVolumeStream = RamsVolumeStream.MEDIA,
    val level: Int = 50,
    val minLevel: Int = 0,
    val maxLevel: Int = 100,
    val muted: Boolean = false,
    val safetyWarningVisible: Boolean = false,
    val interactionGeneration: Long = 0L,
)

/**
 * Pure-JVM logic and geometry specification for the RamsOS Volume sheet.
 */
object RamsVolumeLogic {
    /** Default auto-dismiss inactivity timeout (3 seconds untouched). */
    const val DEFAULT_TIMEOUT_MS: Long = 3_000L

    /** Extended inactivity timeout when an accessibility service is active. */
    const val ACCESSIBILITY_TIMEOUT_MS: Long = 10_000L

    /** Card visual tokens: Paper surface, 10 dp corners, 1 px QuietInk border, zero shadow. */
    const val CARD_SURFACE_ARGB: Long = RamsSpec.PAPER
    const val CARD_BORDER_ARGB: Long = RamsSpec.QUIET_INK
    const val CARD_CORNER_DP: Float = GridSpec.CORNER_DP

    /**
     * Outer + inner horizontal card inset = 12 + 12 = 24 dp (`GridSpec.MARGIN_DP`),
     * so the CalibratedSlider and the two 183.5 dp safety-warning buttons align exactly
     * on the 24 dp screen margin with zero overflow.
     */
    const val CARD_OUTER_HORIZONTAL_DP: Float = 12f
    const val CARD_INNER_HORIZONTAL_DP: Float = 12f
    const val CARD_INNER_VERTICAL_DP: Float = 18f

    /** Hearing-safety confirmation copy (British English, plain sentence, two equal answers). */
    const val SAFETY_WARNING_MESSAGE: String =
        "Listening at high volume for a long time can damage your hearing. Raise the volume?"
    const val SAFETY_CANCEL_LABEL: String = "Cancel"
    const val SAFETY_CONFIRM_LABEL: String = "Raise"

    /**
     * Maps a raw `AudioManager` stream index `[minLevel, maxLevel]` onto the `0..100`
     * `CalibratedSlider` scale without losing stepless (`0..160`) resolution.
     */
    fun indexToScale(
        level: Int,
        minLevel: Int,
        maxLevel: Int,
        muted: Boolean = false,
    ): Int {
        if (muted || maxLevel <= minLevel) return 0
        val clamped = level.coerceIn(minLevel, maxLevel)
        val fraction = (clamped - minLevel).toDouble() / (maxLevel - minLevel).toDouble()
        return (fraction * 100.0).roundToInt().coerceIn(0, 100)
    }

    /**
     * Maps a `0..100` `CalibratedSlider` position back to a raw `AudioManager` stream index
     * within `[minLevel, maxLevel]`, preserving stepless `0..160` granularity on `macan`.
     */
    fun scaleToIndex(
        scaleValue: Int,
        minLevel: Int,
        maxLevel: Int,
    ): Int {
        if (maxLevel <= minLevel) return minLevel
        val clamped = scaleValue.coerceIn(0, 100)
        val span = (maxLevel - minLevel).toDouble()
        val offset = ((clamped.toDouble() / 100.0) * span).roundToInt()
        return (minLevel + offset).coerceIn(minLevel, maxLevel)
    }

    /**
     * Returns the inactivity timeout in milliseconds, or `null` when auto-dismiss must pause
     * (while the hearing-safety confirmation awaits an explicit user decision).
     */
    fun timeoutMs(
        safetyWarningVisible: Boolean,
        accessibilityActive: Boolean = false,
    ): Long? {
        if (safetyWarningVisible) return null
        return if (accessibilityActive) ACCESSIBILITY_TIMEOUT_MS else DEFAULT_TIMEOUT_MS
    }
}
