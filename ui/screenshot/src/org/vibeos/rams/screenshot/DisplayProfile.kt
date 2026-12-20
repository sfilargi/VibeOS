/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.screenshot

/**
 * Reference phone display profile for host Robolectric screenshot and storybook tests.
 *
 * Production UI never reads these constants; runtime screens read live AOSP
 * `WindowInsets.statusBarsIgnoringVisibility`, `WindowInsets.displayCutout`,
 * `android.view.RoundedCorner`, and `FingerprintManager` sensor properties.
 */
data class DisplayProfile(
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val cornerDp: Float = 0f,
    val holeWidthDp: Float = 0f,
    val holeHeightDp: Float = 0f,
    val holeClearanceDp: Float = 8f,
    val udfpsCenterXDp: Float = 0f,
    val udfpsCenterYDp: Float = 0f,
    val udfpsRadiusDp: Float = 0f,
) {
    /** Display density scale factor (`densityDpi / 160f`, e.g. `3.0f` at `480 dpi`). */
    val density: Float get() = densityDpi / 160f

    /** Logical viewport width in dp (`widthPx / density`). */
    val widthDp: Float get() = widthPx / density

    /** Logical viewport height in dp (`heightPx / density`). */
    val heightDp: Float get() = heightPx / density

    /** Vertical centre of the top display cutout band in dp (`holeHeightDp / 2f`). */
    val holeCentreDp: Float get() = holeHeightDp / 2f

    companion object {
        /**
         * OnePlus 15R (`macan`) test/screenshot reference profile:
         * `1272 x 2800 px` at `480 dpi` (`3.0x` density -> `424 x 933.33 dp`),
         * `45 dp` rounded corners, `25.33 x 47 dp` centred top cutout,
         * ultrasonic UDFPS at `[636, 2089, 98]` px.
         */
        val MACAN = DisplayProfile(
            name = "macan",
            widthPx = 1272,
            heightPx = 2800,
            densityDpi = 480,
            cornerDp = 45f,
            holeWidthDp = 25.33f,
            holeHeightDp = 47f,
            holeClearanceDp = 8f,
            udfpsCenterXDp = 212f,
            udfpsCenterYDp = 696.33f,
            udfpsRadiusDp = 32.67f,
        )

        /**
         * Google Pixel 11 Pro (`grizzly`) placeholder test/screenshot profile for Release 38.
         *
         * Placeholder geometry (`1280 x 2856 px` @ `480 dpi`, Pixel Pro 6.3" class); exact
         * corner radius, top cutout rect, and UDFPS sensor coordinates will be updated from
         * `grizzly`'s framework-res overlay during Release 38 bring-up.
         */
        val GRIZZLY = DisplayProfile(
            name = "grizzly",
            widthPx = 1280,
            heightPx = 2856,
            densityDpi = 480,
            cornerDp = 42f,
            holeWidthDp = 24f,
            holeHeightDp = 44f,
            holeClearanceDp = 8f,
            udfpsCenterXDp = 213.33f,
            udfpsCenterYDp = 700f,
            udfpsRadiusDp = 32f,
        )

        /** Default screenshot reference profile matching the v5 HTML mockup viewport. */
        val REFERENCE_PHONE: DisplayProfile = MACAN
    }
}
