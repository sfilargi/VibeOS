/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-JVM logic, AOSP 17 mapping tables, validation, formatting, and public intent routing
 * for all `v36-native-system` Settings pages (Battery, Storage, Sound, Display, Navigation,
 * Accessibility, Security/Privacy/Backup, Location, Multiple Users, Accounts/Credentials,
 * Languages/Regional/TTS, Virtual Keyboards, and Date & Time).
 *
 * Zero Android framework or Compose imports — compiled and tested directly on host JVM.
 */
object SystemSettingsLogic {

    // --- Battery Saver (AOSP BatterySaverScheduleSliderController / BatterySaverStickyPreferenceController) ---

    const val BATTERY_SAVER_MIN_TRIGGER = 20
    const val BATTERY_SAVER_MAX_TRIGGER = 75
    const val BATTERY_SAVER_STEP = 5
    const val BATTERY_SAVER_DEFAULT_STICKY_LEVEL = 90

    enum class BatterySaverScheduleMode(val label: String) {
        NONE("No schedule"),
        PERCENTAGE("Based on percentage"),
    }

    /** Clamps and snaps trigger level to AOSP 20..75% in 5% increments (`BatterySaverScheduleSliderController.java:45-120`). */
    fun clampBatterySaverTriggerLevel(rawPercent: Int): Int {
        val clamped = rawPercent.coerceIn(BATTERY_SAVER_MIN_TRIGGER, BATTERY_SAVER_MAX_TRIGGER)
        val steps = ((clamped - BATTERY_SAVER_MIN_TRIGGER).toFloat() / BATTERY_SAVER_STEP).roundToInt()
        return (BATTERY_SAVER_MIN_TRIGGER + steps * BATTERY_SAVER_STEP)
            .coerceIn(BATTERY_SAVER_MIN_TRIGGER, BATTERY_SAVER_MAX_TRIGGER)
    }

    fun batterySaverTriggerToSliderPercent(triggerLevel: Int): Int {
        val clamped = clampBatterySaverTriggerLevel(triggerLevel)
        val frac = (clamped - BATTERY_SAVER_MIN_TRIGGER).toFloat() /
            (BATTERY_SAVER_MAX_TRIGGER - BATTERY_SAVER_MIN_TRIGGER).toFloat()
        return (frac * 100f).roundToInt().coerceIn(0, 100)
    }

    fun sliderPercentToBatterySaverTrigger(sliderPercent: Int): Int {
        val p = sliderPercent.coerceIn(0, 100)
        val raw = BATTERY_SAVER_MIN_TRIGGER +
            (p / 100f) * (BATTERY_SAVER_MAX_TRIGGER - BATTERY_SAVER_MIN_TRIGGER)
        return clampBatterySaverTriggerLevel(raw.roundToInt())
    }

    fun formatBatterySaverScheduleSummary(
        mode: BatterySaverScheduleMode,
        triggerPercent: Int,
    ): String = when (mode) {
        BatterySaverScheduleMode.NONE -> "Off"
        BatterySaverScheduleMode.PERCENTAGE -> "Turns on at ${clampBatterySaverTriggerLevel(triggerPercent)}%"
    }

    /** Computes integer share percentages from mAh power values (`DataProcessor.java:1927-1985`). */
    fun computeBatterySharePercents(
        consumedPowerMah: List<Double>,
        totalConsumedMah: Double,
    ): List<Int> {
        val denom = if (totalConsumedMah > 0.0) totalConsumedMah else consumedPowerMah.sum()
        if (denom <= 0.0) return List(consumedPowerMah.size) { 0 }
        return consumedPowerMah.map { mah ->
            if (mah <= 0.0) 0 else ((mah / denom) * 100.0).roundToInt().coerceIn(1, 100)
        }
    }

    // --- Storage (AOSP StorageAsyncLoader / StorageItemPreferenceController) ---

    const val ONE_GIB_BYTES = 1_073_741_824L

    /** Formats storage sizes in decimal SI units matching Android `Formatter.formatFileSize`. */
    fun formatByteSize(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1_000_000_000L -> {
                val gb = b / 1_000_000_000.0
                if (gb >= 10.0) "${gb.roundToInt()} GB" else "%.1f GB".format(java.util.Locale.US, gb)
            }
            b >= 1_000_000L -> {
                val mb = b / 1_000_000.0
                if (mb >= 10.0) "${mb.roundToInt()} MB" else "%.1f MB".format(java.util.Locale.US, mb)
            }
            b >= 1_000L -> "${(b / 1_000.0).roundToInt()} KB"
            else -> "$b B"
        }
    }

    /**
     * AOSP `StorageItemPreferenceController.java:516-532`:
     * `temporaryFiles = max(1 GiB, usedBytes - attributedBytes)` (or 0 if usedBytes <= attributedBytes).
     */
    fun computeTemporaryFilesBytes(usedBytes: Long, attributedBytes: Long): Long {
        val diff = usedBytes - attributedBytes
        return if (diff <= 0L) 0L else max(ONE_GIB_BYTES, diff)
    }

    fun bytesToRoundedGb(bytes: Long): Int =
        (bytes.coerceAtLeast(0L) / 1_000_000_000.0).roundToInt()

    // --- Display: Night Light, Oplus Color Temp, Screen Timeout, System Navigation ---

    const val NIGHT_AUTO_DISABLED = 0
    const val NIGHT_AUTO_CUSTOM_TIME = 1
    const val NIGHT_AUTO_TWILIGHT = 2

    fun nightLightScheduleLabel(autoMode: Int): String = when (autoMode) {
        NIGHT_AUTO_CUSTOM_TIME -> "Turns on at custom time"
        NIGHT_AUTO_TWILIGHT -> "Turns on from sunset to sunrise"
        else -> "None"
    }

    /**
     * AOSP `NightDisplayIntensityPreferenceController.java:90-112`:
     * Higher intensity (warmer) = lower Kelvin temperature.
     */
    fun nightTempToIntensityPercent(tempKelvin: Int, minKelvin: Int, maxKelvin: Int): Int {
        if (maxKelvin <= minKelvin) return 50
        val clamped = tempKelvin.coerceIn(minKelvin, maxKelvin)
        val frac = (maxKelvin - clamped).toFloat() / (maxKelvin - minKelvin).toFloat()
        return (frac * 100f).roundToInt().coerceIn(0, 100)
    }

    fun intensityPercentToNightTemp(percent: Int, minKelvin: Int, maxKelvin: Int): Int {
        if (maxKelvin <= minKelvin) return minKelvin
        val p = percent.coerceIn(0, 100)
        return (maxKelvin - (p / 100f) * (maxKelvin - minKelvin))
            .roundToInt()
            .coerceIn(minKelvin, maxKelvin)
    }

    // Oplus Screen Color Temperature (`OplusScreenColorTemperatureFragment.java:56-248`)
    const val OPLUS_BALL_MODE_WARMER = 1
    const val OPLUS_BALL_MODE_DEFAULT = 2
    const val OPLUS_BALL_MODE_COOLER = 3
    const val OPLUS_BALL_MODE_CUSTOM = 4
    const val OPLUS_PRESET_COOLER_RGB = "944,984,1000,1,1"
    const val OPLUS_PRESET_DEFAULT_RGB = "1000,1000,1000,1,1"
    const val OPLUS_PRESET_WARMER_RGB = "1000,980,928,1,1"
    const val OPLUS_LEVEL_MAX = 0.34f
    const val OPLUS_LEVEL_DEFAULT = 0.17f
    const val OPLUS_LEVEL_EPSILON = 1e-3f

    fun oplusLevelToSliderPercent(level: Float): Int {
        val clamped = level.coerceIn(0f, OPLUS_LEVEL_MAX)
        return ((clamped / OPLUS_LEVEL_MAX) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun sliderPercentToOplusLevel(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        return ((p / 100f) * OPLUS_LEVEL_MAX).coerceIn(0f, OPLUS_LEVEL_MAX)
    }

    fun detectOplusPresetMode(displayLevel: Float, rgb: String?): Int {
        if (!displayLevel.isNaN() && abs(displayLevel - OPLUS_LEVEL_DEFAULT) > OPLUS_LEVEL_EPSILON) {
            return OPLUS_BALL_MODE_CUSTOM
        }
        val parts = rgb?.trim()?.split(',') ?: return OPLUS_BALL_MODE_DEFAULT
        if (parts.size < 3) return OPLUS_BALL_MODE_DEFAULT
        val r = parts[0].trim().toIntOrNull() ?: return OPLUS_BALL_MODE_DEFAULT
        val g = parts[1].trim().toIntOrNull() ?: return OPLUS_BALL_MODE_DEFAULT
        val b = parts[2].trim().toIntOrNull() ?: return OPLUS_BALL_MODE_DEFAULT
        return when {
            r == 944 && g == 984 && b == 1000 -> OPLUS_BALL_MODE_COOLER
            r == 1000 && g == 980 && b == 928 -> OPLUS_BALL_MODE_WARMER
            r == 1000 && g == 1000 && b == 1000 -> OPLUS_BALL_MODE_DEFAULT
            else -> OPLUS_BALL_MODE_CUSTOM
        }
    }

    // Screen timeout (`packages/apps/Settings/res/values/arrays.xml:22-48`)
    data class TimeoutOption(val millis: Long, val label: String)

    val SCREEN_TIMEOUT_OPTIONS: List<TimeoutOption> = listOf(
        TimeoutOption(15_000L, "15 seconds"),
        TimeoutOption(30_000L, "30 seconds"),
        TimeoutOption(60_000L, "1 minute"),
        TimeoutOption(120_000L, "2 minutes"),
        TimeoutOption(300_000L, "5 minutes"),
        TimeoutOption(600_000L, "10 minutes"),
        TimeoutOption(1_800_000L, "30 minutes"),
    )

    fun screenTimeoutLabelForMs(ms: Long): String {
        val exact = SCREEN_TIMEOUT_OPTIONS.firstOrNull { it.millis == ms }
        if (exact != null) return exact.label
        val nearest = SCREEN_TIMEOUT_OPTIONS.minByOrNull { abs(it.millis - ms) }
        return nearest?.label ?: "1 minute"
    }

    // System Navigation (`SystemNavigationGestureSettings.java:83-291`)
    const val NAV_MODE_THREE_BUTTON = 0
    const val NAV_MODE_TWO_BUTTON = 1
    const val NAV_MODE_GESTURAL = 2
    const val OVERLAY_NAV_GESTURAL = "com.android.internal.systemui.navbar.gestural"
    const val OVERLAY_NAV_THREE_BUTTON = "com.android.internal.systemui.navbar.threebutton"
    val BACK_SENSITIVITY_SCALES = listOf(0.75f, 1.0f, 1.25f, 1.5f)
    val BACK_SENSITIVITY_LABELS = listOf("Low", "Default", "High", "Higher")

    fun sensitivityScaleToIndex(scale: Float): Int =
        BACK_SENSITIVITY_SCALES.indices.minByOrNull { abs(BACK_SENSITIVITY_SCALES[it] - scale) } ?: 1

    const val POWER_LONG_PRESS_MENU = 1
    const val POWER_LONG_PRESS_ASSISTANT = 5

    // --- Accessibility (AOSP Catalyst controllers) ---

    const val DALTONIZER_GRAYSCALE = 0
    const val DALTONIZER_DEUTERANOMALY = 11
    const val DALTONIZER_PROTANOMALY = 12
    const val DALTONIZER_TRITANOMALY = 13

    data class IntChoice(val value: Int, val label: String, val subtitle: String? = null)

    val DALTONIZER_MODES: List<IntChoice> = listOf(
        IntChoice(DALTONIZER_DEUTERANOMALY, "Deuteranomaly", "Red-green"),
        IntChoice(DALTONIZER_PROTANOMALY, "Protanomaly", "Red-green"),
        IntChoice(DALTONIZER_TRITANOMALY, "Tritanomaly", "Blue-yellow"),
        IntChoice(DALTONIZER_GRAYSCALE, "Grayscale", "Remove all color"),
    )

    fun daltonizerModeLabel(mode: Int): String =
        DALTONIZER_MODES.firstOrNull { it.value == mode }?.label ?: "Deuteranomaly"

    const val MAGNIFICATION_MODE_FULLSCREEN = 1
    const val MAGNIFICATION_MODE_WINDOW = 2
    const val MAGNIFICATION_MODE_ALL = 3

    val MAGNIFICATION_MODES: List<IntChoice> = listOf(
        IntChoice(MAGNIFICATION_MODE_FULLSCREEN, "Magnify full screen"),
        IntChoice(MAGNIFICATION_MODE_WINDOW, "Magnify part of screen"),
        IntChoice(MAGNIFICATION_MODE_ALL, "Switch between full and partial screen"),
    )

    const val LONG_PRESS_SHORT_MS = 400
    const val LONG_PRESS_MEDIUM_MS = 1000
    const val LONG_PRESS_LONG_MS = 1500

    val LONG_PRESS_OPTIONS: List<IntChoice> = listOf(
        IntChoice(LONG_PRESS_SHORT_MS, "Short"),
        IntChoice(LONG_PRESS_MEDIUM_MS, "Medium"),
        IntChoice(LONG_PRESS_LONG_MS, "Long"),
    )

    val ACTION_TIMEOUT_OPTIONS: List<IntChoice> = listOf(
        IntChoice(0, "Default"),
        IntChoice(10_000, "10 seconds"),
        IntChoice(30_000, "30 seconds"),
        IntChoice(60_000, "1 minute"),
        IntChoice(120_000, "2 minutes"),
    )

    val AUTOCLICK_DELAY_OPTIONS: List<IntChoice> = listOf(
        IntChoice(200, "Short (0.2 seconds)"),
        IntChoice(600, "Medium (0.6 seconds)"),
        IntChoice(1000, "Long (1 second)"),
    )

    val CAPTION_FONT_SCALES: List<Pair<Float, String>> = listOf(
        0.5f to "Very small",
        0.75f to "Small",
        1.0f to "Normal",
        1.5f to "Large",
        2.0f to "Very large",
    )

    val CAPTION_PRESETS: List<IntChoice> = listOf(
        IntChoice(0, "White on black"),
        IntChoice(1, "Black on white"),
        IntChoice(2, "Yellow on black"),
        IntChoice(3, "Yellow on blue"),
    )

    const val A11Y_BUTTON_MODE_NAV_BAR = 0
    const val A11Y_BUTTON_MODE_FLOATING = 1
    const val A11Y_BUTTON_MODE_GESTURE = 2

    fun audioBalanceToSliderPercent(balance: Float): Int {
        val clamped = balance.coerceIn(-1f, 1f)
        return (((clamped + 1f) / 2f) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun sliderPercentToAudioBalance(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        // Snap near center (48..52) to exact 0.0f matching AOSP BalanceSeekBar.
        if (p in 48..52) return 0f
        return (((p / 100f) * 2f) - 1f).coerceIn(-1f, 1f)
    }

    fun formatAudioBalanceLabel(balance: Float): String = when {
        abs(balance) < 0.03f -> "Centered"
        balance < 0f -> "Left ${(-balance * 100f).roundToInt()}%"
        else -> "Right ${(balance * 100f).roundToInt()}%"
    }

    /** Updates colon-separated `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`. */
    fun toggleColonSeparatedComponent(
        rawList: String?,
        componentFlat: String,
        enabled: Boolean,
    ): String {
        val items = rawList.orEmpty()
            .split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        items.removeAll { it == componentFlat }
        if (enabled) {
            items.add(componentFlat)
        }
        return items.joinToString(":")
    }

    // --- Location ---

    fun formatRelativeLocationTime(lastAccessMs: Long, nowMs: Long): String {
        val diffMs = (nowMs - lastAccessMs).coerceAtLeast(0L)
        val mins = diffMs / 60_000L
        val hours = mins / 60L
        return when {
            mins < 1L -> "Just now"
            mins == 1L -> "1 min ago"
            mins < 60L -> "$mins min ago"
            hours == 1L -> "1 hr ago"
            hours < 24L -> "$hours hr ago"
            else -> "More than 24 hr ago"
        }
    }

    // --- Regional Preferences (AOSP RegionalPreferencesDataUtils.java:39-160) ---

    val TEMPERATURE_OPTIONS: List<Pair<String, String>> = listOf(
        "" to "Use default",
        "celsius" to "Celsius (°C)",
        "fahrenhe" to "Fahrenheit (°F)",
    )

    val FIRST_DAY_OPTIONS: List<Pair<String, String>> = listOf(
        "" to "Use default",
        "sun" to "Sunday",
        "mon" to "Monday",
        "tue" to "Tuesday",
        "wed" to "Wednesday",
        "thu" to "Thursday",
        "fri" to "Friday",
        "sat" to "Saturday",
    )

    val MEASUREMENT_OPTIONS: List<Pair<String, String>> = listOf(
        "" to "Use default",
        "metric" to "Metric",
        "ussystem" to "US",
        "uksystem" to "UK",
    )

    fun formatMeasurementSystem(code: String?): String = when (code?.lowercase()) {
        "metric" -> "Metric"
        "ussystem" -> "US"
        "uksystem" -> "UK"
        else -> "Use default"
    }

    /**
     * Rebuilds the BCP-47 Unicode extension tag stored in `Settings.System.LOCALE_PREFERENCES`,
     * e.g. `"und-u-mu-celsius-fw-mon"` (or `""` if all preferences are default).
     */
    fun buildRegionalPreferenceTag(
        temperatureCode: String?,
        firstDayCode: String?,
        measurementCode: String?,
    ): String {
        val parts = mutableListOf<String>()
        temperatureCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
            parts.add("mu-$it")
        }
        firstDayCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
            parts.add("fw-$it")
        }
        measurementCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
            parts.add("ms-$it")
        }
        return if (parts.isEmpty()) "" else "und-u-${parts.joinToString("-")}"
    }

    /** Reorders an item in a language list up or down by one step. */
    fun <T> moveListItem(list: List<T>, fromIndex: Int, toIndex: Int): List<T> {
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
            return list
        }
        val copy = list.toMutableList()
        val item = copy.removeAt(fromIndex)
        copy.add(toIndex, item)
        return copy
    }

    // --- Text-to-Speech (AOSP TextToSpeechSettings.java:70-120) ---

    const val TTS_MIN_RATE = 10
    const val TTS_MAX_RATE = 600
    const val TTS_DEFAULT_RATE = 100
    const val TTS_MIN_PITCH = 25
    const val TTS_MAX_PITCH = 400
    const val TTS_DEFAULT_PITCH = 100

    fun ttsRateToSliderPercent(rate: Int): Int {
        val clamped = rate.coerceIn(TTS_MIN_RATE, TTS_MAX_RATE)
        return if (clamped <= TTS_DEFAULT_RATE) {
            (((clamped - TTS_MIN_RATE).toFloat() / (TTS_DEFAULT_RATE - TTS_MIN_RATE)) * 50f)
                .roundToInt()
                .coerceIn(0, 50)
        } else {
            (50f + ((clamped - TTS_DEFAULT_RATE).toFloat() / (TTS_MAX_RATE - TTS_DEFAULT_RATE)) * 50f)
                .roundToInt()
                .coerceIn(50, 100)
        }
    }

    fun sliderPercentToTtsRate(percent: Int): Int {
        val p = percent.coerceIn(0, 100)
        return if (p <= 50) {
            (TTS_MIN_RATE + (p / 50f) * (TTS_DEFAULT_RATE - TTS_MIN_RATE)).roundToInt()
        } else {
            (TTS_DEFAULT_RATE + ((p - 50) / 50f) * (TTS_MAX_RATE - TTS_DEFAULT_RATE)).roundToInt()
        }.coerceIn(TTS_MIN_RATE, TTS_MAX_RATE)
    }

    fun ttsPitchToSliderPercent(pitch: Int): Int {
        val clamped = pitch.coerceIn(TTS_MIN_PITCH, TTS_MAX_PITCH)
        return if (clamped <= TTS_DEFAULT_PITCH) {
            (((clamped - TTS_MIN_PITCH).toFloat() / (TTS_DEFAULT_PITCH - TTS_MIN_PITCH)) * 50f)
                .roundToInt()
                .coerceIn(0, 50)
        } else {
            (50f + ((clamped - TTS_DEFAULT_PITCH).toFloat() / (TTS_MAX_PITCH - TTS_DEFAULT_PITCH)) * 50f)
                .roundToInt()
                .coerceIn(50, 100)
        }
    }

    fun sliderPercentToTtsPitch(percent: Int): Int {
        val p = percent.coerceIn(0, 100)
        return if (p <= 50) {
            (TTS_MIN_PITCH + (p / 50f) * (TTS_DEFAULT_PITCH - TTS_MIN_PITCH)).roundToInt()
        } else {
            (TTS_DEFAULT_PITCH + ((p - 50) / 50f) * (TTS_MAX_PITCH - TTS_DEFAULT_PITCH)).roundToInt()
        }.coerceIn(TTS_MIN_PITCH, TTS_MAX_PITCH)
    }

    // --- Virtual Keyboards (`Settings.Secure.ENABLED_INPUT_METHODS`) ---

    /**
     * Toggles [imeId] in colon-separated `Settings.Secure.ENABLED_INPUT_METHODS`
     * (preserving existing subtype hashes for all other entries, matching `InputMethodAndSubtypeUtil.java`).
     */
    fun updateEnabledInputMethods(rawEnabled: String?, imeId: String, enable: Boolean): String {
        val entries = rawEnabled.orEmpty()
            .split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        val hasEntry = entries.any { it.substringBefore(';') == imeId }
        if (enable) {
            if (!hasEntry) entries.add(imeId)
        } else {
            entries.removeAll { it.substringBefore(';') == imeId }
        }
        return entries.joinToString(":")
    }

    // --- Time Zone Picker ---

    fun formatGmtOffset(offsetMillis: Int): String {
        val totalMinutes = offsetMillis / 60_000
        val sign = if (totalMinutes >= 0) "+" else "−"
        val absMin = abs(totalMinutes)
        return "GMT%s%02d:%02d".format(java.util.Locale.US, sign, absMin / 60, absMin % 60)
    }

    fun matchesTimeZoneQuery(
        id: String,
        cityName: String,
        displayName: String,
        gmtOffsetText: String,
        query: String,
    ): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return q in cityName.lowercase() ||
            q in displayName.lowercase() ||
            q in id.lowercase() ||
            q in gmtOffsetText.lowercase()
    }

    // --- Public & Internal Intent Resolution (`v36-native-system`) ---

    sealed interface ResolvedSystemDestination {
        data object Battery : ResolvedSystemDestination
        data object BatteryUsage : ResolvedSystemDestination
        data object BatterySaver : ResolvedSystemDestination
        data object Storage : ResolvedSystemDestination
        data object Sound : ResolvedSystemDestination
        data object Display : ResolvedSystemDestination
        data object NightLight : ResolvedSystemDestination
        data object ScreenColorTemperature : ResolvedSystemDestination
        data object ScreenTimeout : ResolvedSystemDestination
        data object SystemNavigation : ResolvedSystemDestination
        data object Accessibility : ResolvedSystemDestination
        data object AccessibilityColorMotion : ResolvedSystemDestination
        data object AccessibilityColorCorrection : ResolvedSystemDestination
        data object AccessibilityColorInversion : ResolvedSystemDestination
        data object AccessibilityMagnification : ResolvedSystemDestination
        data object AccessibilityCaptions : ResolvedSystemDestination
        data object AccessibilityShortcuts : ResolvedSystemDestination
        data object MoreSecurityPrivacy : ResolvedSystemDestination
        data object PrivacyDashboard : ResolvedSystemDestination
        data object Backup : ResolvedSystemDestination
        data object Location : ResolvedSystemDestination
        data object LocationServices : ResolvedSystemDestination
        data object MultipleUsers : ResolvedSystemDestination
        data object PasswordsAccounts : ResolvedSystemDestination
        data object AddAccount : ResolvedSystemDestination
        data object CredentialProviders : ResolvedSystemDestination
        data object SystemLanguages : ResolvedSystemDestination
        data object RegionalPreferences : ResolvedSystemDestination
        data object TextToSpeech : ResolvedSystemDestination
        data object ManageKeyboards : ResolvedSystemDestination
        data object DateTime : ResolvedSystemDestination
    }

    fun resolveSystemIntent(action: String?): ResolvedSystemDestination? = when (action) {
        // Battery
        "android.intent.action.POWER_USAGE_SUMMARY",
        "com.android.settings.battery.action.POWER_USAGE_ADVANCED",
        SettingsActions.ACTION_BATTERY_USAGE -> ResolvedSystemDestination.BatteryUsage
        "android.settings.BATTERY_SAVER_SETTINGS",
        "com.android.settings.BATTERY_SAVER_SCHEDULE_SETTINGS",
        SettingsActions.ACTION_BATTERY_SAVER -> ResolvedSystemDestination.BatterySaver
        // Storage
        "android.settings.INTERNAL_STORAGE_SETTINGS",
        "android.settings.MEMORY_CARD_SETTINGS",
        SettingsActions.ACTION_STORAGE -> ResolvedSystemDestination.Storage
        // Sound
        "android.settings.SOUND_SETTINGS",
        "com.android.settings.SOUND_SETTINGS",
        "android.settings.ACTION_OTHER_SOUND_SETTINGS",
        SettingsActions.ACTION_SOUND -> ResolvedSystemDestination.Sound
        // Display & Navigation
        "android.settings.DISPLAY_SETTINGS",
        "com.android.settings.DISPLAY_SETTINGS",
        SettingsActions.ACTION_DISPLAY -> ResolvedSystemDestination.Display
        "android.settings.NIGHT_DISPLAY_SETTINGS",
        SettingsActions.ACTION_NIGHT_LIGHT -> ResolvedSystemDestination.NightLight
        OplusDisplayCctContract.ACTION_SCREEN_COLOR_TEMPERATURE ->
            ResolvedSystemDestination.ScreenColorTemperature
        "android.settings.SCREEN_TIMEOUT_SETTINGS",
        SettingsActions.ACTION_SCREEN_TIMEOUT -> ResolvedSystemDestination.ScreenTimeout
        "com.android.settings.NAVIGATION_MODE_SETTINGS",
        "com.android.settings.GESTURE_NAVIGATION_SETTINGS",
        "com.android.settings.BUTTON_NAVIGATION_SETTINGS",
        SettingsActions.ACTION_SYSTEM_NAVIGATION -> ResolvedSystemDestination.SystemNavigation
        // Accessibility
        "android.settings.ACCESSIBILITY_SETTINGS",
        SettingsActions.ACTION_ACCESSIBILITY -> ResolvedSystemDestination.Accessibility
        "android.settings.ACCESSIBILITY_COLOR_MOTION_SETTINGS" ->
            ResolvedSystemDestination.AccessibilityColorMotion
        "com.android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS" ->
            ResolvedSystemDestination.AccessibilityColorCorrection
        "android.settings.COLOR_INVERSION_SETTINGS" ->
            ResolvedSystemDestination.AccessibilityColorInversion
        "android.settings.MAGNIFICATION_SETTINGS" ->
            ResolvedSystemDestination.AccessibilityMagnification
        "android.settings.CAPTIONING_SETTINGS" ->
            ResolvedSystemDestination.AccessibilityCaptions
        "android.settings.ACCESSIBILITY_SHORTCUT_SETTINGS" ->
            ResolvedSystemDestination.AccessibilityShortcuts
        // Security, Privacy, Backup
        "android.settings.MORE_SECURITY_PRIVACY_SETTINGS",
        "android.settings.PRIVACY_ADVANCED_SETTINGS",
        SettingsActions.ACTION_MORE_SECURITY_PRIVACY -> ResolvedSystemDestination.MoreSecurityPrivacy
        "android.settings.PRIVACY_SETTINGS",
        SettingsActions.ACTION_PRIVACY -> ResolvedSystemDestination.PrivacyDashboard
        "com.android.settings.BACKUP_SETTINGS",
        SettingsActions.ACTION_BACKUP -> ResolvedSystemDestination.Backup
        // Location
        "android.settings.LOCATION_SOURCE_SETTINGS",
        SettingsActions.ACTION_LOCATION -> ResolvedSystemDestination.Location
        "android.settings.LOCATION_SCANNING_SETTINGS",
        "android.settings.WIFI_SCANNING_SETTINGS",
        SettingsActions.ACTION_LOCATION_SERVICES -> ResolvedSystemDestination.LocationServices
        // Multiple Users
        "android.settings.USER_SETTINGS",
        SettingsActions.ACTION_MULTIPLE_USERS -> ResolvedSystemDestination.MultipleUsers
        // Accounts & Credentials
        "android.settings.SYNC_SETTINGS",
        "android.settings.ACCOUNT_SYNC_SETTINGS",
        SettingsActions.ACTION_ACCOUNTS -> ResolvedSystemDestination.PasswordsAccounts
        "android.settings.ADD_ACCOUNT_SETTINGS",
        SettingsActions.ACTION_ADD_ACCOUNT -> ResolvedSystemDestination.AddAccount
        "android.settings.CREDENTIAL_PROVIDER",
        "android.settings.REQUEST_SET_AUTOFILL_SERVICE",
        SettingsActions.ACTION_CREDENTIAL_PROVIDERS -> ResolvedSystemDestination.CredentialProviders
        // Languages, Regional, TTS, Keyboards, Date & Time
        "android.settings.LOCALE_SETTINGS",
        SettingsActions.ACTION_LANGUAGES -> ResolvedSystemDestination.SystemLanguages
        "android.settings.REGIONAL_PREFERENCES_SETTINGS",
        "android.settings.TEMPERATURE_UNIT_SETTINGS",
        "android.settings.FIRST_DAY_OF_WEEK_SETTINGS",
        "android.settings.NUMBERING_SYSTEM_SETTINGS",
        "android.settings.MEASUREMENT_SYSTEM_SETTINGS",
        "android.settings.REGION_SETTINGS",
        SettingsActions.ACTION_REGIONAL_PREFERENCES -> ResolvedSystemDestination.RegionalPreferences
        "com.android.settings.TTS_SETTINGS",
        SettingsActions.ACTION_TTS -> ResolvedSystemDestination.TextToSpeech
        "android.settings.INPUT_METHOD_SETTINGS",
        SettingsActions.ACTION_MANAGE_KEYBOARDS -> ResolvedSystemDestination.ManageKeyboards
        "android.settings.DATE_SETTINGS",
        "android.intent.action.QUICK_CLOCK",
        SettingsActions.ACTION_DATE_TIME -> ResolvedSystemDestination.DateTime
        else -> null
    }
}
