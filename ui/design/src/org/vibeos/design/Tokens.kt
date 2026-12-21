/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The workspace: one calm, matte surface, a neutral off-white like a Braun housing.
 * There is one palette, day and night. No tint: colour is kept for signals, so the
 * surface carries none.
 */
@Deprecated("Replaced by com.vibeos.ui.theme.VibeColors")
@Immutable
data class Palette(
    val paper: Color,
    val ink: Color,
    val quietInk: Color,
    val hairline: Color,
)

@Deprecated("Replaced by com.vibeos.ui.theme.VibeColors")
val LightPalette = Palette(
    paper = Color(VibeSpec.PAPER),
    ink = Color(VibeSpec.INK),
    quietInk = Color(VibeSpec.QUIET_INK),
    hairline = Color(VibeSpec.HAIRLINE),
)

/**
 * Strict chromatic discipline: monochrome paper surface with three functional signals
 * and four quiet Braun place tints (used on Home and All apps tiles only).
 *
 *  - [Orange]: on or ready (8dp socketed lamp, scale needle, Enter/equals when acting).
 *              Never used as text (2.24:1 on Paper).
 *  - [Green]:  starts or continues a call (Call, Answer, Emergency call, "On a call").
 *  - [Red]:    ends, removes, or warns (End call, Decline, Delete, Erase, Reset, Clear,
 *              wrong PIN, "Not private", low battery <= 10%).
 */
@Deprecated("Replaced by com.vibeos.ui.theme.VibeTheme / VibePalette / VibeAlpha")
object Vibe {
    val palette: Palette = LightPalette

    val Paper: Color get() = palette.paper
    val Ink: Color get() = palette.ink
    val QuietInk: Color get() = palette.quietInk

    /**
     * Darker neutral ink strictly for empty example text on [LightTone] input fields
     * (4.90:1 contrast). Use [QuietInk] everywhere on [Paper].
     */
    val FieldExampleInk: Color = Color(VibeSpec.FIELD_EXAMPLE_INK)

    val Hairline: Color get() = palette.hairline

    /** Flat neutral tones just off [Paper] (10% and 20% Oklab lerp toward [Ink]). */
    val LightTone: Color = Color(VibeSpec.LIGHT_TONE)
    val DarkTone: Color = Color(VibeSpec.DARK_TONE)

    /** Warm grey plate used only for the system keyboard tray. */
    val KeyboardTray: Color = Color(VibeSpec.KEYBOARD_TRAY)

    /** Functional signals. */
    val Orange: Color = Color(VibeSpec.ORANGE)

    /** Word or mark printed on [Orange]: always dark (6.64:1), never white. */
    val OnOrange: Color = Color(VibeSpec.ON_ORANGE)

    /** Braun leaf green: starts or continues a call. */
    val Green: Color = Color(VibeSpec.GREEN)

    /** Braun signal red: ends, removes, or warns (words on [Paper] and filled main bodies). */
    val Red: Color = Color(VibeSpec.RED)

    /**
     * Deeper signal red strictly for destructive words on [LightTone] side-act buttons
     * (Delete, Clear, Reset, Erase recent — 5.06:1 contrast). Keep [Red] everywhere else.
     */
    val RedWordOnTone: Color = Color(VibeSpec.RED_WORD_ON_TONE)

    /** Four Places tints (Home and All apps tiles only; inside an app the page stays [Paper]). */
    val PlaceCommunication: Color = Color(VibeSpec.PLACE_COMMUNICATION)
    val PlaceEntertainment: Color = Color(VibeSpec.PLACE_ENTERTAINMENT)
    val PlaceTools: Color = Color(VibeSpec.PLACE_TOOLS)
    val PlaceMachine: Color = Color(VibeSpec.PLACE_MACHINE)

    /** Mockup-only glass mask colour (screen corners and camera hole). */
    val Glass: Color = Color(VibeSpec.GLASS)
}

/**
 * The three human places and one machine for Home and All apps tiles.
 * Inside any app, the page stays [Vibe.Paper].
 */
@Deprecated("Replaced by VibeOS v5; Four Places tiles are retired")
@Immutable
enum class Place(
    val title: String,
    val body: Color,
    val mark: Color,
) {
    Communication("Communication", Vibe.PlaceCommunication, Vibe.Ink),
    Entertainment("Entertainment", Vibe.PlaceEntertainment, Vibe.Ink),
    Tools("Tools", Vibe.PlaceTools, Vibe.Ink),
    Machine("Machine", Vibe.PlaceMachine, Vibe.Ink),
}

/**
 * Haptic feedback constants (minSdk 35 always supports CONFIRM and REJECT).
 */
object Haptics {
    const val confirm: Int = HapticFeedbackConstants.CONFIRM
    const val reject: Int = HapticFeedbackConstants.REJECT
    const val click: Int = HapticFeedbackConstants.CONTEXT_CLICK
    const val tick: Int = HapticFeedbackConstants.CLOCK_TICK
}

/**
 * Motion: instant press (0ms), short ease-out release and transitions, never bouncing,
 * never 3D. Motion only explains where something came from or went.
 */
object Motion {
    val EaseOut = CubicBezierEasing(
        MotionSpec.EASE_OUT_X1,
        MotionSpec.EASE_OUT_Y1,
        MotionSpec.EASE_OUT_X2,
        MotionSpec.EASE_OUT_Y2,
    )

    const val PRESS: Int = MotionSpec.PRESS_MS
    const val RELEASE: Int = MotionSpec.RELEASE_MS
    const val STANDARD: Int = MotionSpec.STANDARD_MS
    const val EMPHASIZED: Int = MotionSpec.EMPHASIZED_MS

    fun <T> press(): FiniteAnimationSpec<T> = snap()
    fun <T> release(): FiniteAnimationSpec<T> = tween(RELEASE, easing = EaseOut)
    fun <T> standard(): FiniteAnimationSpec<T> = tween(STANDARD, easing = EaseOut)
    fun <T> emphasized(): FiniteAnimationSpec<T> = tween(EMPHASIZED, easing = EaseOut)
}
