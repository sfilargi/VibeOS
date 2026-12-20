/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Active default network transport in plain RamsOS words. */
enum class ControlsConnection {
    Wifi,
    MobileData,
    Cable,
    Other,
    None,
    ;

    /** Short connection word shown in DeviceFacts and the Internet row, or null when offline. */
    fun label(): String? = when (this) {
        Wifi -> "Wi-Fi"
        MobileData -> "Mobile data"
        Cable -> "Cable"
        Other -> "Connected"
        None -> null
    }
}

/** Reason why the rear torch is temporarily unavailable. */
enum class TorchUnavailableReason {
    None,
    CameraInUse,
}

/**
 * Pure immutable snapshot rendered by `RamsControlsContent` and `RamsControlsSheet`.
 *
 * `showAutoBrightness` defaults to `true` per owner requirement (Phase 3 Controls includes an
 * Auto-brightness switch); golden screenshot comparison against the pre-decision `ControlsMockup`
 * can set it to `false` to verify exact grid, scale, and row parity.
 */
data class RamsControlsState(
    val batteryPercent: Int = 100,
    val charging: Boolean = false,
    val flightMode: Boolean = false,
    val connection: ControlsConnection = ControlsConnection.Wifi,
    val brightnessPercent: Int = 50,
    val brightnessEditable: Boolean = true,
    val autoBrightness: Boolean = false,
    val showAutoBrightness: Boolean = true,
    val mediaPercent: Int = 50,
    val silenced: Boolean = false,
    val hasTorch: Boolean = true,
    val torchOn: Boolean = false,
    val torchUnavailableReason: TorchUnavailableReason = TorchUnavailableReason.None,
    val bluetoothSubtitle: String = "Devices and pairing",
    val wifiEnabled: Boolean = false,
    val wifiSsid: String? = null,
    val mobileDataEnabled: Boolean = false,
    val carrierLabel: String = "",
    val bluetoothEnabled: Boolean = false,
    val bluetoothConnectedName: String? = null,
    val autoRotate: Boolean = false,
    val batterySaver: Boolean = false,
    val locationEnabled: Boolean = false,
    val nightLight: Boolean = false,
    val hotspotEnabled: Boolean = false,
    val usedTileIds: List<String> = emptyList(),
)

/**
 * Pure-JVM formatting, curve conversion, and hardware policy math for `RamsControlsSheet`.
 *
 * Keeps zero Android imports so `./vos test` executes the real production logic directly on the
 * host JVM alongside Robolectric tests.
 */
object RamsControlsLogic {
    /** SystemUI / SettingsLib gamma slider space bounds (`BrightnessUtils.GAMMA_SPACE_*`). */
    const val GAMMA_SPACE_MIN: Int = 0
    const val GAMMA_SPACE_MAX: Int = 65535

    /** Base Android Camera2 torch strength level (`FlashlightRepository.BASE_TORCH_LEVEL`). */
    const val BASE_TORCH_LEVEL: Int = 1

    /** Optional system property selecting a linear brightness slider curve (`BrightnessUtils`). */
    const val PROP_LINEAR_BRIGHTNESS: String = "ro.vibeos.display.brightness_slider_linear"

    /** Settings.Secure key persisting the user's preferred torch strength level (`FlashlightRepository`). */
    const val SETTING_FLASHLIGHT_STRENGTH_LEVEL: String = "flashlight_strength_level"

    // Hybrid Log Gamma constants matching com.android.settingslib.display.BrightnessUtils.
    private const val HLG_R = 0.5f
    private const val HLG_A = 0.17883277f
    private const val HLG_B = 0.28466892f
    private const val HLG_C = 0.55991073f

    /**
     * One quiet line of device facts beneath the Controls header, e.g.:
     * `"Battery 100%, charging  ·  Wi-Fi"`.
     *
     * Never invents a battery percentage if [batteryPercent] is negative (not yet received).
     */
    fun deviceFactsText(
        batteryPercent: Int,
        charging: Boolean,
        flightMode: Boolean,
        connection: ControlsConnection,
    ): String {
        val networkLabel = connection.label()
        val connectionText = when {
            flightMode && networkLabel == null -> "Flight mode"
            networkLabel != null -> networkLabel
            else -> "No connection"
        }
        if (batteryPercent < 0) return connectionText
        val clampedBattery = batteryPercent.coerceIn(0, 100)
        val batteryText = "Battery $clampedBattery%" + if (charging) ", charging" else ""
        return "$batteryText  ·  $connectionText"
    }

    /** Honest state line under the `Auto-brightness` switch. */
    fun autoBrightnessStateText(enabled: Boolean): String =
        if (enabled) "Adjusts to the light around you" else "Set by hand"

    /** Honest state line under the `Silence` switch. */
    fun silenceStateText(silenced: Boolean): String =
        if (silenced) "Only people and alarms may interrupt" else "Everything may interrupt"

    /** Honest state line under the `Torch` switch. */
    fun torchStateText(
        torchOn: Boolean,
        unavailableReason: TorchUnavailableReason,
    ): String = when (unavailableReason) {
        TorchUnavailableReason.CameraInUse -> "Unavailable, camera is in use"
        TorchUnavailableReason.None -> if (torchOn) "On" else "Off"
    }

    /** True only when the device has a rear torch and the camera HAL reports it available. */
    fun isTorchToggleEnabled(
        hasTorch: Boolean,
        unavailableReason: TorchUnavailableReason,
    ): Boolean = hasTorch && unavailableReason == TorchUnavailableReason.None

    /** Honest state line under the `Internet` page row. */
    fun internetStateText(connection: ControlsConnection): String =
        connection.label() ?: "Not connected"

    /** Honest state line under the `Flight mode` switch. */
    fun flightModeStateText(flightMode: Boolean): String =
        if (flightMode) "All radios off" else "Calls and messages arrive"

    /**
     * Converts a hardware linear brightness float in `[minLinear, maxLinear]` to a `0..100`
     * `LevelSlider` percentage, matching `BrightnessUtils.convertLinearToGammaFloat`:
     * - When [useLinearSlider] is `true`, maps linearly in the brightness float so panels whose
     *   composer already applies perceptual mapping agree 1:1 with `DisplayManagerService`.
     * - When `false`, applies AOSP's HLG curve.
     */
    fun brightnessLinearToPercent(
        linearValue: Float,
        minLinear: Float,
        maxLinear: Float,
        useLinearSlider: Boolean,
    ): Int {
        if (!linearValue.isFinite() || !minLinear.isFinite() || !maxLinear.isFinite()) return 0
        if (maxLinear <= minLinear) return 0
        val norm = ((linearValue - minLinear) / (maxLinear - minLinear)).coerceIn(0f, 1f)
        val sliderUnit = if (useLinearSlider) {
            norm
        } else {
            val scaled = norm * 12f
            if (scaled <= 1f) {
                sqrt(scaled) * HLG_R
            } else {
                HLG_A * ln(scaled - HLG_B) + HLG_C
            }.coerceIn(0f, 1f)
        }
        return (sliderUnit * 100f).roundToInt().coerceIn(0, 100)
    }

    /**
     * Converts a `0..100` `LevelSlider` percentage to a hardware linear brightness float in
     * `[minLinear, maxLinear]`, matching `BrightnessUtils.convertGammaToLinearFloat`.
     */
    fun brightnessPercentToLinear(
        percent: Int,
        minLinear: Float,
        maxLinear: Float,
        useLinearSlider: Boolean,
    ): Float {
        if (!minLinear.isFinite() || !maxLinear.isFinite()) return 0f
        if (maxLinear <= minLinear) return minLinear
        val unit = percent.coerceIn(0, 100) / 100f
        val linearUnit = if (useLinearSlider) {
            unit
        } else {
            val hlg = if (unit <= HLG_R) {
                val ratio = unit / HLG_R
                ratio * ratio
            } else {
                exp((unit - HLG_C) / HLG_A) + HLG_B
            }
            (hlg / 12f).coerceIn(0f, 1f)
        }
        return (minLinear + (maxLinear - minLinear) * linearUnit).coerceIn(minLinear, maxLinear)
    }

    /** Maps SystemUI `GammaBrightness` (`0..65535`) linearly to a `0..100` scale value. */
    fun gammaToPercent(
        gammaValue: Int,
        minGamma: Int = GAMMA_SPACE_MIN,
        maxGamma: Int = GAMMA_SPACE_MAX,
    ): Int {
        if (maxGamma <= minGamma) return 0
        val clamped = gammaValue.coerceIn(minGamma, maxGamma)
        return (((clamped - minGamma) * 100f) / (maxGamma - minGamma)).roundToInt().coerceIn(0, 100)
    }

    /** Maps a `0..100` scale value linearly to SystemUI `GammaBrightness` (`0..65535`). */
    fun percentToGamma(
        percent: Int,
        minGamma: Int = GAMMA_SPACE_MIN,
        maxGamma: Int = GAMMA_SPACE_MAX,
    ): Int {
        if (maxGamma <= minGamma) return minGamma
        val clamped = percent.coerceIn(0, 100)
        return (minGamma + ((maxGamma - minGamma) * clamped) / 100f)
            .roundToInt()
            .coerceIn(minGamma, maxGamma)
    }

    /**
     * Converts a native `AudioManager.STREAM_MUSIC` index across any device `[minIndex, maxIndex]`
     * range to a `0..100` `LevelSlider` percentage.
     */
    fun volumeIndexToPercent(index: Int, minIndex: Int, maxIndex: Int): Int {
        if (maxIndex <= minIndex) return 0
        val clamped = index.coerceIn(minIndex, maxIndex)
        return (((clamped - minIndex) * 100f) / (maxIndex - minIndex)).roundToInt().coerceIn(0, 100)
    }

    /**
     * Converts a `0..100` `LevelSlider` percentage to a native `AudioManager.STREAM_MUSIC`
     * index across `[minIndex, maxIndex]`.
     */
    fun percentToVolumeIndex(percent: Int, minIndex: Int, maxIndex: Int): Int {
        if (maxIndex <= minIndex) return minIndex
        val clamped = percent.coerceIn(0, 100)
        return (minIndex + ((maxIndex - minIndex) * clamped) / 100f)
            .roundToInt()
            .coerceIn(minIndex, maxIndex)
    }

    /**
     * Resolves the Camera2 torch strength level to apply when enabling a multi-level flash
     * (`FLASH_INFO_STRENGTH_MAXIMUM_LEVEL > 1`), matching `FlashlightRepository`:
     * - Returns `null` when the camera HAL is binary (`maxLevel <= 1`).
     * - Otherwise restores [savedLevel] if within `1..maxLevel`, or falls back to [defaultLevel]
     *   clamped to `1..maxLevel`.
     */
    fun resolveTorchStrengthLevel(
        savedLevel: Int,
        defaultLevel: Int?,
        maxLevel: Int?,
    ): Int? {
        if (maxLevel == null || maxLevel <= BASE_TORCH_LEVEL) return null
        val fallback = (defaultLevel ?: BASE_TORCH_LEVEL).coerceIn(BASE_TORCH_LEVEL, maxLevel)
        return if (savedLevel in BASE_TORCH_LEVEL..maxLevel) savedLevel else fallback
    }
}
