/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * Pure-JVM logic, option tables, formatters, validation rules, and public intent routing for
 * Developer options, Wireless debugging, Emergency SOS, Reset options, USB preferences,
 * Device name, Build number 7-tap unlock, and Sandboxed Google Play (`v37-settings-all`).
 * Zero Android framework or Compose imports.
 *
 * AOSP 17 references:
 * - `packages/apps/Settings/src/com/android/settings/deviceinfo/BuildNumberPreferenceController.java`
 * - `packages/apps/Settings/src/com/android/settings/deviceinfo/DeviceNamePreferenceController.java`
 * - `packages/apps/Settings/res/values/arrays.xml` (animation scales, process limit, freezer)
 * - `packages/apps/Settings/src/com/android/settings/display/DensityPreference.java`
 * - `packages/apps/Settings/src/com/android/settings/emergency/EmergencyGesture*PreferenceController.java`
 * - `packages/apps/Settings/src/com/android/settings/connecteddevice/usb/UsbDetailsFunctionsController.java`
 * - `packages/apps/Settings/AndroidManifest.xml` (public intent filters)
 */
object DeveloperSettingsLogic {

    /** Internal VibeOS jump actions for the new v37 native pages. */
    const val ACTION_DEVELOPER_OPTIONS = "org.vibeos.settings.ACTION_DEVELOPER_OPTIONS"
    const val ACTION_WIRELESS_DEBUGGING = "org.vibeos.settings.ACTION_WIRELESS_DEBUGGING"
    const val ACTION_EMERGENCY_SOS = "org.vibeos.settings.ACTION_EMERGENCY_SOS"
    const val ACTION_RESET_OPTIONS = "org.vibeos.settings.ACTION_RESET_OPTIONS"
    const val ACTION_USB_PREFERENCES = "org.vibeos.settings.ACTION_USB_PREFERENCES"
    const val ACTION_SANDBOXED_GOOGLE_PLAY = "org.vibeos.settings.ACTION_SANDBOXED_GOOGLE_PLAY"

    /** AOSP public intent actions migrated to VibeOS Settings in v37. */
    const val PUBLIC_ACTION_SETTINGS = "android.settings.SETTINGS"
    const val PUBLIC_ACTION_DEVELOPMENT_SETTINGS = "android.settings.APPLICATION_DEVELOPMENT_SETTINGS"
    const val PUBLIC_ACTION_COM_DEVELOPMENT_SETTINGS = "com.android.settings.APPLICATION_DEVELOPMENT_SETTINGS"
    const val PUBLIC_ACTION_EMERGENCY_SETTINGS = "android.settings.EMERGENCY_SETTINGS"
    const val PUBLIC_ACTION_EMERGENCY_GESTURE_SETTINGS = "com.android.settings.action.EMERGENCY_GESTURE_SETTINGS"
    const val PUBLIC_ACTION_DEVICE_INFO_SETTINGS = "android.settings.DEVICE_INFO_SETTINGS"
    const val PUBLIC_ACTION_DEVICE_NAME = "android.settings.DEVICE_NAME"
    const val PUBLIC_ACTION_FACTORY_RESET = "com.android.settings.action.FACTORY_RESET"

    /** AOSP `BuildNumberPreferenceController.TAPS_TO_BE_A_DEVELOPER` (line 63). */
    const val TAPS_TO_BE_A_DEVELOPER = 7
    /** AOSP `BuildNumberPreferenceController.TAPS_TO_BE_A_DEVELOPER - 5` countdown reveal threshold. */
    const val TAPS_BEFORE_SHOWING_COUNTDOWN = 5

    /** AOSP `DensityPreference.java:83`: minimum allowed smallest width in dp. */
    const val MIN_SMALLEST_WIDTH_DP = 320
    const val MAX_SMALLEST_WIDTH_DP = 1000

    /** AOSP `WifiDeviceNameTextValidator.java`: 1..32 UTF-8 bytes. */
    const val MAX_DEVICE_NAME_BYTES = 32

    /** AOSP `AdbAuthorizationTimeoutPreferenceController`: 7 days default in ms. */
    const val DEFAULT_ADB_AUTH_TIMEOUT_MS = 604_800_000L

    /** AOSP `packages/apps/Settings/res/values/arrays.xml` animation scale choices. */
    val ANIMATION_SCALE_OPTIONS: List<Pair<Float, String>> = listOf(
        0.0f to "Animation off",
        0.5f to "Animation scale .5x",
        1.0f to "Animation scale 1x",
        1.5f to "Animation scale 1.5x",
        2.0f to "Animation scale 2x",
        5.0f to "Animation scale 5x",
        10.0f to "Animation scale 10x",
    )

    /** AOSP `packages/apps/Settings/res/values/arrays.xml` `app_process_limit_entries`/`values`. */
    val BACKGROUND_PROCESS_LIMIT_OPTIONS: List<Pair<Int, String>> = listOf(
        -1 to "Standard limit",
        0 to "No background processes",
        1 to "At most 1 process",
        2 to "At most 2 processes",
        3 to "At most 3 processes",
        4 to "At most 4 processes",
    )

    /** AOSP `packages/apps/Settings/res/values/arrays.xml` `cached_apps_freezer_entries`/`values`. */
    val CACHED_APPS_FREEZER_OPTIONS: List<Pair<String, String>> = listOf(
        "device_default" to "Device default",
        "enabled" to "Enabled",
        "disabled" to "Disabled",
    )

    /** AOSP `SettingsLib/res/values/arrays.xml:271-306` (`select_logd_size_*`). */
    val LOGGER_BUFFER_SIZE_OPTIONS: List<Pair<String, String>> = listOf(
        "32768" to "Off",
        "65536" to "64K per log buffer",
        "262144" to "256K per log buffer",
        "1048576" to "1M per log buffer",
        "4194304" to "4M per log buffer",
        "8388608" to "8M per log buffer",
    )

    /** AOSP `SettingsLib/res/values/arrays.xml:461-472` (`track_frame_time_*`). */
    val PROFILE_HWUI_OPTIONS: List<Pair<String, String>> = listOf(
        "false" to "Off",
        "visual_bars" to "On screen as bars",
        "true" to "In adb shell dumpsys gfxinfo",
    )

    /** AOSP `SettingsLib/res/values/arrays.xml:106-117` (`bt_hci_snoop_log_*`). */
    val BT_SNOOP_LOG_OPTIONS: List<Pair<String, String>> = listOf(
        "disabled" to "Disabled",
        "filtered" to "Enabled Filtered",
        "full" to "Enabled",
    )

    /** AOSP `SettingsLib/res/values/arrays.xml:150-163` (`bluetooth_avrcp_version_*`). */
    val BT_AVRCP_VERSION_OPTIONS: List<Pair<String, String>> = listOf(
        "avrcp15" to "AVRCP 1.5 (Default)",
        "avrcp13" to "AVRCP 1.3",
        "avrcp14" to "AVRCP 1.4",
        "avrcp16" to "AVRCP 1.6",
    )

    /** AOSP `SettingsLib/res/values/arrays.xml:166-177` (`bluetooth_map_version_*`). */
    val BT_MAP_VERSION_OPTIONS: List<Pair<String, String>> = listOf(
        "map14" to "MAP 1.4 (Default)",
        "map13" to "MAP 1.3",
        "map12" to "MAP 1.2",
    )

    fun loggerBufferSizeLabel(value: String): String =
        LOGGER_BUFFER_SIZE_OPTIONS.firstOrNull { it.first == value }?.second ?: "256K per log buffer"

    fun profileHwuiLabel(value: String): String =
        PROFILE_HWUI_OPTIONS.firstOrNull { it.first == value }?.second ?: "Off"

    fun btSnoopLogLabel(value: String): String =
        BT_SNOOP_LOG_OPTIONS.firstOrNull { it.first == value }?.second ?: "Disabled"

    fun btAvrcpVersionLabel(value: String): String =
        BT_AVRCP_VERSION_OPTIONS.firstOrNull { it.first == value }?.second ?: "AVRCP 1.6"

    fun btMapVersionLabel(value: String): String =
        BT_MAP_VERSION_OPTIONS.firstOrNull { it.first == value }?.second ?: "MAP 1.4 (Default)"

    fun btMaxConnectedAudioOptions(defaultCount: Int): List<Pair<String, String>> = listOf(
        "" to "Use System Default: $defaultCount",
        "1" to "1",
        "2" to "2",
        "3" to "3",
        "4" to "4",
        "5" to "5",
    )

    fun btMaxConnectedAudioLabel(value: String, defaultCount: Int): String =
        btMaxConnectedAudioOptions(defaultCount).firstOrNull { it.first == value }?.second
            ?: "Use System Default: $defaultCount"

    fun animationScaleLabel(scale: Float): String =
        ANIMATION_SCALE_OPTIONS.minByOrNull { kotlin.math.abs(it.first - scale) }?.second
            ?: "Animation scale ${scale}x"

    fun backgroundProcessLimitLabel(limit: Int): String =
        BACKGROUND_PROCESS_LIMIT_OPTIONS.firstOrNull { it.first == limit }?.second
            ?: "Standard limit"

    fun cachedAppsFreezerLabel(value: String): String =
        CACHED_APPS_FREEZER_OPTIONS.firstOrNull { it.first == value }?.second
            ?: "Device default"

    /**
     * Pure state machine for Build number 7-tap unlock matching
     * `packages/apps/Settings/src/com/android/settings/deviceinfo/BuildNumberPreferenceController.java:186-267`.
     */
    data class BuildNumberTapResult(
        val remainingTaps: Int,
        val message: String?,
        val shouldRequestUnlock: Boolean,
    )

    fun onBuildNumberTap(
        alreadyEnabled: Boolean,
        isAdminOrDemoUser: Boolean,
        debuggingDisallowed: Boolean,
        currentRemainingTaps: Int,
    ): BuildNumberTapResult {
        if (!isAdminOrDemoUser) {
            return BuildNumberTapResult(
                remainingTaps = currentRemainingTaps,
                message = "Developer options are not available for this user",
                shouldRequestUnlock = false,
            )
        }
        if (debuggingDisallowed) {
            return BuildNumberTapResult(
                remainingTaps = currentRemainingTaps,
                message = "Blocked by your admin",
                shouldRequestUnlock = false,
            )
        }
        if (alreadyEnabled) {
            return BuildNumberTapResult(
                remainingTaps = 0,
                message = "No need, you are already a developer.",
                shouldRequestUnlock = false,
            )
        }
        val next = (currentRemainingTaps - 1).coerceAtLeast(0)
        return when {
            next == 0 -> BuildNumberTapResult(
                remainingTaps = 1,
                message = null,
                shouldRequestUnlock = true,
            )
            next <= TAPS_BEFORE_SHOWING_COUNTDOWN -> BuildNumberTapResult(
                remainingTaps = next,
                message = if (next == 1) {
                    "You are now 1 step away from being a developer."
                } else {
                    "You are now $next steps away from being a developer."
                },
                shouldRequestUnlock = false,
            )
            else -> BuildNumberTapResult(
                remainingTaps = next,
                message = null,
                shouldRequestUnlock = false,
            )
        }
    }

    /**
     * Validates device name matching AOSP `DeviceNamePreferenceController.isTextValid`
     * (`WifiDeviceNameTextValidator.java`: 1..32 UTF-8 bytes, non-blank).
     */
    fun validateDeviceName(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "Device name can’t be empty"
        val bytes = trimmed.toByteArray(Charsets.UTF_8).size
        if (bytes > MAX_DEVICE_NAME_BYTES) return "Device name must be 32 bytes or fewer"
        return null
    }

    /**
     * Validates smallest width dp matching AOSP `DensityPreference.java:83` (`>= 320 dp`).
     */
    fun validateSmallestWidthDp(raw: String): Pair<Int?, String?> {
        val parsed = raw.trim().toIntOrNull()
            ?: return null to "Enter a whole number between $MIN_SMALLEST_WIDTH_DP and $MAX_SMALLEST_WIDTH_DP"
        if (parsed < MIN_SMALLEST_WIDTH_DP || parsed > MAX_SMALLEST_WIDTH_DP) {
            return null to "Smallest width must be between $MIN_SMALLEST_WIDTH_DP and $MAX_SMALLEST_WIDTH_DP dp"
        }
        return parsed to null
    }

    /**
     * Computes forced density DPI from physical smallest screen dimension (px) and requested
     * smallest width (dp), matching `packages/apps/Settings/src/com/android/settings/display/DensityPreference.java:84`.
     */
    fun densityDpiForSmallestWidth(minPhysicalPx: Int, smallestWidthDp: Int): Int {
        val clampedDp = smallestWidthDp.coerceAtLeast(MIN_SMALLEST_WIDTH_DP)
        return ((minPhysicalPx * 160L) / clampedDp).toInt().coerceAtLeast(120)
    }

    /**
     * Validates emergency SOS custom dial number (`EmergencyGestureNumberOverridePreference.java`).
     * Empty string clears the override back to the default local police number.
     */
    fun validateEmergencyNumberOverride(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val allowed = trimmed.all { it in '0'..'9' || it == '+' || it == '*' || it == '#' || it == '-' || it == ' ' }
        if (!allowed || trimmed.none { it in '0'..'9' }) {
            return "Enter a valid phone number"
        }
        return null
    }

    fun emergencySosSummary(gestureEnabled: Boolean, activeNumber: String): String =
        if (gestureEnabled) "Press power button 5 times · Call $activeNumber" else "Off"

    fun sandboxedPlaySummary(
        available: Boolean,
        gmsCoreEnabled: Boolean,
        batteryUnrestricted: Boolean,
        locationEnabled: Boolean,
    ): String = when {
        !available -> "Not installed"
        !gmsCoreEnabled -> "Play services disabled"
        !batteryUnrestricted || !locationEnabled -> "Needs attention"
        else -> "Play services and Play Store"
    }

    enum class ResolvedMoreDestination {
        Main,
        DeveloperOptions,
        WirelessDebugging,
        EmergencySos,
        ResetOptions,
        UsbPreferences,
        SandboxedGooglePlay,
        About,
    }

    /**
     * Maps newly migrated v37 public and internal actions to their destination.
     * Returns `null` for actions owned by other modules.
     */
    fun resolveDestinationForAction(action: String?): ResolvedMoreDestination? = when (action) {
        PUBLIC_ACTION_SETTINGS -> ResolvedMoreDestination.Main
        ACTION_DEVELOPER_OPTIONS,
        PUBLIC_ACTION_DEVELOPMENT_SETTINGS,
        PUBLIC_ACTION_COM_DEVELOPMENT_SETTINGS,
        -> ResolvedMoreDestination.DeveloperOptions
        ACTION_WIRELESS_DEBUGGING -> ResolvedMoreDestination.WirelessDebugging
        ACTION_EMERGENCY_SOS,
        PUBLIC_ACTION_EMERGENCY_SETTINGS,
        PUBLIC_ACTION_EMERGENCY_GESTURE_SETTINGS,
        -> ResolvedMoreDestination.EmergencySos
        ACTION_RESET_OPTIONS,
        PUBLIC_ACTION_FACTORY_RESET,
        -> ResolvedMoreDestination.ResetOptions
        ACTION_USB_PREFERENCES -> ResolvedMoreDestination.UsbPreferences
        ACTION_SANDBOXED_GOOGLE_PLAY -> ResolvedMoreDestination.SandboxedGooglePlay
        PUBLIC_ACTION_DEVICE_INFO_SETTINGS,
        PUBLIC_ACTION_DEVICE_NAME,
        -> ResolvedMoreDestination.About
        else -> null
    }
}
