/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-JVM settings logic, curve math, copy formatters, hardware key tables, and
 * one-time OTA migration policy shared between [SettingsRepository], [SettingsScreens],
 * and host JUnit tests. Zero Android framework or Compose imports.
 */
object SettingsActions {
    /** Direct jump actions matching P3.3 VibeControlsIntents. */
    const val ACTION_INTERNET = "org.vibeos.settings.ACTION_INTERNET"
    const val ACTION_BLUETOOTH = "org.vibeos.settings.ACTION_BLUETOOTH"
    const val ACTION_HARDWARE = "org.vibeos.settings.ACTION_HARDWARE"
    /** The home screen's Battery shortcut. */
    const val ACTION_BATTERY = "org.vibeos.settings.ACTION_BATTERY"

    /** The shade's Manage button: the Notifications page, as AOSP opens ACTION_NOTIFICATION_SETTINGS. */
    const val ACTION_NOTIFICATIONS = "org.vibeos.settings.ACTION_NOTIFICATIONS"

    /** SystemUI notification long-press gear / Settings entry -> per-app notifications page. */
    const val ACTION_APP_NOTIFICATIONS = "org.vibeos.settings.ACTION_APP_NOTIFICATIONS"

    /** SystemUI / internal jump -> Conversations settings page. */
    const val ACTION_CONVERSATIONS = "org.vibeos.settings.ACTION_CONVERSATIONS"

    /** Internal jump -> Notification history page. */
    const val ACTION_NOTIFICATION_HISTORY = "org.vibeos.settings.ACTION_NOTIFICATION_HISTORY"

    /** Internal jump -> Bubbles settings page. */
    const val ACTION_BUBBLES = "org.vibeos.settings.ACTION_BUBBLES"

    /** Internal jump -> Notifications on lock screen page. */
    const val ACTION_LOCK_SCREEN_NOTIFICATIONS = "org.vibeos.settings.ACTION_LOCK_SCREEN_NOTIFICATIONS"

    /** Internal jump -> Do Not Disturb and its v5 Modes sub-pages. */
    const val ACTION_DND = "org.vibeos.settings.ACTION_DND"
    const val ACTION_DND_PEOPLE = "org.vibeos.settings.ACTION_DND_PEOPLE"
    const val ACTION_DND_APPS = "org.vibeos.settings.ACTION_DND_APPS"
    const val ACTION_DND_ALARMS = "org.vibeos.settings.ACTION_DND_ALARMS"
    const val ACTION_DND_SCHEDULES = "org.vibeos.settings.ACTION_DND_SCHEDULES"
    const val ACTION_DND_DURATION = "org.vibeos.settings.ACTION_DND_DURATION"
    const val ACTION_DND_DISPLAY = "org.vibeos.settings.ACTION_DND_DISPLAY"

    /** Native v5 Apps sub-pages (`v36-native-apps`, Launcher App info & internal jumps). */
    const val ACTION_APP_INFO = "org.vibeos.settings.ACTION_APP_INFO"
    const val ACTION_ALL_APPS = "org.vibeos.settings.ACTION_ALL_APPS"
    const val ACTION_UNUSED_APPS = "org.vibeos.settings.ACTION_UNUSED_APPS"
    const val ACTION_SPECIAL_APP_ACCESS = "org.vibeos.settings.ACTION_SPECIAL_APP_ACCESS"
    const val EXTRA_SPECIAL_ACCESS_KEY = "org.vibeos.settings.EXTRA_SPECIAL_ACCESS_KEY"

    /** Native v5 Security / Screen lock / Fingerprint sub-pages (`v36-native-security`). */
    const val ACTION_SECURITY = "org.vibeos.settings.ACTION_SECURITY"
    const val ACTION_SCREEN_LOCK = "org.vibeos.settings.ACTION_SCREEN_LOCK"
    const val ACTION_FINGERPRINT = "org.vibeos.settings.ACTION_FINGERPRINT"

    /** Native v5 Network / Wi-Fi / Tethering / VPN / DNS / Data Saver / Mobile / Cast / Print / NFC (`v36-native-network`). */
    const val ACTION_NETWORK = "org.vibeos.settings.ACTION_NETWORK"
    const val ACTION_WIFI_SAVED = "org.vibeos.settings.ACTION_WIFI_SAVED"
    const val ACTION_WIFI_PREFERENCES = "org.vibeos.settings.ACTION_WIFI_PREFERENCES"
    const val ACTION_HOTSPOT = "org.vibeos.settings.ACTION_HOTSPOT"
    const val ACTION_VPN = "org.vibeos.settings.ACTION_VPN"
    const val ACTION_PRIVATE_DNS = "org.vibeos.settings.ACTION_PRIVATE_DNS"
    const val ACTION_DATA_SAVER = "org.vibeos.settings.ACTION_DATA_SAVER"
    const val ACTION_SIMS = "org.vibeos.settings.ACTION_SIMS"
    const val ACTION_CAST = "org.vibeos.settings.ACTION_CAST"
    const val ACTION_PRINTING = "org.vibeos.settings.ACTION_PRINTING"
    const val ACTION_NFC = "org.vibeos.settings.ACTION_NFC"

    /** Native v5 System / Device / Accessibility / Privacy / Location / Users / Accounts / Languages / TTS / Keyboards / Date & Time (`v36-native-system`). */
    const val ACTION_BATTERY_USAGE = "org.vibeos.settings.ACTION_BATTERY_USAGE"
    const val ACTION_BATTERY_SAVER = "org.vibeos.settings.ACTION_BATTERY_SAVER"
    const val ACTION_STORAGE = "org.vibeos.settings.ACTION_STORAGE"
    const val ACTION_SOUND = "org.vibeos.settings.ACTION_SOUND"
    const val ACTION_DISPLAY = "org.vibeos.settings.ACTION_DISPLAY"
    const val ACTION_NIGHT_LIGHT = "org.vibeos.settings.ACTION_NIGHT_LIGHT"
    const val ACTION_SCREEN_TIMEOUT = "org.vibeos.settings.ACTION_SCREEN_TIMEOUT"
    const val ACTION_SYSTEM_NAVIGATION = "org.vibeos.settings.ACTION_SYSTEM_NAVIGATION"
    const val ACTION_ACCESSIBILITY = "org.vibeos.settings.ACTION_ACCESSIBILITY"
    const val ACTION_MORE_SECURITY_PRIVACY = "org.vibeos.settings.ACTION_MORE_SECURITY_PRIVACY"
    const val ACTION_PRIVACY = "org.vibeos.settings.ACTION_PRIVACY"
    const val ACTION_BACKUP = "org.vibeos.settings.ACTION_BACKUP"
    const val ACTION_LOCATION = "org.vibeos.settings.ACTION_LOCATION"
    const val ACTION_LOCATION_SERVICES = "org.vibeos.settings.ACTION_LOCATION_SERVICES"
    const val ACTION_MULTIPLE_USERS = "org.vibeos.settings.ACTION_MULTIPLE_USERS"
    const val ACTION_ACCOUNTS = "org.vibeos.settings.ACTION_ACCOUNTS"
    const val ACTION_ADD_ACCOUNT = "org.vibeos.settings.ACTION_ADD_ACCOUNT"
    const val ACTION_CREDENTIAL_PROVIDERS = "org.vibeos.settings.ACTION_CREDENTIAL_PROVIDERS"
    const val ACTION_LANGUAGES = "org.vibeos.settings.ACTION_LANGUAGES"
    const val ACTION_REGIONAL_PREFERENCES = "org.vibeos.settings.ACTION_REGIONAL_PREFERENCES"
    const val ACTION_TTS = "org.vibeos.settings.ACTION_TTS"
    const val ACTION_MANAGE_KEYBOARDS = "org.vibeos.settings.ACTION_MANAGE_KEYBOARDS"
    const val ACTION_DATE_TIME = "org.vibeos.settings.ACTION_DATE_TIME"
}

/**
 * Outcome of any settings write or system launch action.
 * Never swallows failures: [Failed.message] carries the concise user-visible reason with cause.
 */
sealed class SettingsActionResult {
    data object Ok : SettingsActionResult()
    data class Failed(val message: String, val cause: Throwable? = null) : SettingsActionResult()

    val isOk: Boolean get() = this is Ok

    companion object {
        fun failed(action: String, cause: Throwable? = null, detail: String? = null): Failed {
            val reason = detail?.trim()?.takeIf { it.isNotEmpty() }
                ?: cause?.message?.trim()?.takeIf { it.isNotEmpty() }
                ?: cause?.javaClass?.simpleName
            val text = if (reason != null) "$action: $reason" else action
            return Failed(message = text, cause = cause)
        }
    }
}

/**
 * Shared Settings.Secure keys syncing VibeSettings -> VibeKeyboard across processes
 * (readable by VibeKeyboard without extra permissions and persisted per-user across
 * Direct Boot).
 */
object VibeKeyboardSettingsContract {
    /** Comma-separated enabled language codes ("en,el", "en", "el"). Always non-empty. */
    const val SECURE_LANGUAGES = "vibeos_keyboard_languages"

    /** Int 1/0 (default 1): word suggestions strip above keys. */
    const val SECURE_WORD_SUGGESTIONS = "vibeos_keyboard_word_suggestions"

    /** Int 1/0 (default 1): 1-hour clipboard history in VibeKeyboard. */
    const val SECURE_CLIPBOARD_HISTORY = "vibeos_keyboard_clipboard_history"

    const val LANG_EN = "en"
    const val LANG_EL = "el"
    const val DEFAULT_LANGUAGES = "en,el"

    const val IME_COMPONENT = "org.vibeos.keyboard/.VibeImeService"
    const val IME_PACKAGE = "org.vibeos.keyboard"

    /** Parses enabled languages, always returning at least English if blank/invalid. */
    fun parseEnabledLanguages(raw: String?): Pair<Boolean, Boolean> {
        if (raw.isNullOrBlank()) return Pair(true, true)
        val tokens = raw.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val en = LANG_EN in tokens
        val el = LANG_EL in tokens
        if (!en && !el) return Pair(true, false)
        return Pair(en, el)
    }

    /** Encodes enabled languages, refusing to disable the last remaining language. */
    fun encodeEnabledLanguages(english: Boolean, greek: Boolean): String = when {
        english && greek -> "en,el"
        english -> "en"
        greek -> "el"
        else -> "en"
    }

    /**
     * Toggles [target] while guaranteeing at least one language stays enabled.
     * Returns null if toggling off the sole enabled language.
     */
    fun toggleLanguage(
        english: Boolean,
        greek: Boolean,
        target: String,
        enable: Boolean,
    ): Pair<Boolean, Boolean>? {
        val nextEn = if (target == LANG_EN) enable else english
        val nextEl = if (target == LANG_EL) enable else greek
        if (!nextEn && !nextEl) return null
        return Pair(nextEn, nextEl)
    }

    fun summary(english: Boolean, greek: Boolean): String = when {
        english && greek -> "English and Ελληνικά"
        greek -> "Ελληνικά"
        else -> "English"
    }
}

/**
 * Standard device-provided hardware settings discovery contract, modeled on AOSP SettingsLib
 * `TileUtils` (`frameworks/base/packages/SettingsLib/Tile/src/com/android/settingslib/drawer/TileUtils.java`).
 *
 * Device layers (under `vendor/vibeos/devices/<device>/`) expose hardware-specific pages by
 * declaring an activity with an `<intent-filter>` for [ACTION_DEVICE_HARDWARE_SETTINGS] and
 * optional `<meta-data>` entries ([META_TITLE], [META_SUMMARY], [META_CATEGORY], [META_ORDER]).
 * Shared Settings discovers only system-partition activities (`PackageManager.MATCH_SYSTEM_ONLY`)
 * and renders whatever the device provides; devices with none show no Hardware category.
 */
data class DeviceSettingsEntry(
    val packageName: String,
    val className: String,
    val title: String,
    val summary: String? = null,
    val category: String = DeviceHardwareSettingsContract.CATEGORY_HARDWARE,
    val order: Int = DeviceHardwareSettingsContract.DEFAULT_ORDER,
)

object DeviceHardwareSettingsContract {
    const val ACTION_DEVICE_HARDWARE_SETTINGS = "org.vibeos.settings.action.DEVICE_HARDWARE_SETTINGS"
    const val META_TITLE = "org.vibeos.settings.title"
    const val META_SUMMARY = "org.vibeos.settings.summary"
    const val META_CATEGORY = "org.vibeos.settings.category"
    const val META_ORDER = "org.vibeos.settings.order"

    const val CATEGORY_HARDWARE = "hardware"
    const val CATEGORY_DISPLAY = "display"
    const val CATEGORY_NETWORK = "network"
    const val CATEGORY_NFC = "nfc"
    const val CATEGORY_SOUND = "sound"

    const val DEFAULT_ORDER = 100

    /** Deterministic ordering matching AOSP SettingsLib TileUtils (order asc, title asc, component asc). */
    fun sortEntries(entries: List<DeviceSettingsEntry>): List<DeviceSettingsEntry> =
        entries
            .distinctBy { it.packageName to it.className }
            .sortedWith(
                compareBy<DeviceSettingsEntry> { it.order }
                    .thenBy { it.title.lowercase() }
                    .thenBy { it.packageName }
                    .thenBy { it.className },
            )

    fun entriesForCategory(
        entries: List<DeviceSettingsEntry>,
        category: String,
    ): List<DeviceSettingsEntry> =
        sortEntries(entries.filter { it.category.equals(category, ignoreCase = true) })

    /** Compact summary for the root Hardware row when one or more device pages are installed. */
    fun hardwareSummary(entries: List<DeviceSettingsEntry>): String {
        val sorted = sortEntries(entries)
        if (sorted.isEmpty()) return ""
        return sorted.take(3).joinToString(", ") { it.title }
    }
}

/**
 * Standard AOSP Display Color Mode & Display White Balance helpers.
 * References:
 *  - `frameworks/base/core/java/android/hardware/display/ColorDisplayManager.java:256-357`
 *  - `packages/apps/Settings/src/com/android/settings/display/ColorModePreferenceFragment.java`
 */
object AospDisplayColorContract {
    const val SECURE_NIGHT_DISPLAY_ACTIVATED = "night_display_activated"
    const val SECURE_DISPLAY_WHITE_BALANCE_ENABLED = "display_white_balance_enabled"

    // Standard ColorDisplayManager constants
    const val COLOR_MODE_NATURAL = 0
    const val COLOR_MODE_BOOSTED = 1
    const val COLOR_MODE_SATURATED = 2
    const val COLOR_MODE_AUTOMATIC = 3

    fun adaptiveToneStateText(enabled: Boolean): String =
        if (enabled) "Adjusts warmth to the light around you" else "Off"

    fun colorModeLabel(mode: Int): String = when (mode) {
        COLOR_MODE_NATURAL -> "Natural"
        COLOR_MODE_BOOSTED -> "Boosted"
        COLOR_MODE_SATURATED -> "Saturated"
        COLOR_MODE_AUTOMATIC -> "Adaptive"
        else -> "Color mode $mode"
    }

    /** Returns the next color mode in [availableModes] after [currentMode]. */
    fun nextColorMode(availableModes: List<Int>, currentMode: Int): Int? {
        if (availableModes.isEmpty()) return null
        val idx = availableModes.indexOf(currentMode)
        return if (idx < 0) availableModes.first() else availableModes[(idx + 1) % availableModes.size]
    }
}

/**
 * Standard AOSP Haptics intensity helpers.
 * References:
 *  - `frameworks/base/core/java/android/os/Vibrator.java:148-174` (`VIBRATION_INTENSITY_*`)
 *  - `frameworks/base/core/java/android/provider/Settings.java` (`HAPTIC_FEEDBACK_INTENSITY`)
 */
object AospHapticsContract {
    const val SYS_HAPTIC_FEEDBACK_INTENSITY = "haptic_feedback_intensity"
    const val INTENSITY_OFF = 0
    const val INTENSITY_LOW = 1
    const val INTENSITY_MEDIUM = 2
    const val INTENSITY_HIGH = 3

    fun intensityLabel(level: Int): String = when (level.coerceIn(INTENSITY_OFF, INTENSITY_HIGH)) {
        INTENSITY_OFF -> "Off"
        INTENSITY_LOW -> "Low"
        INTENSITY_MEDIUM -> "Medium"
        else -> "High"
    }

    fun intensityToPercent(level: Int): Int = when (level.coerceIn(INTENSITY_OFF, INTENSITY_HIGH)) {
        INTENSITY_OFF -> 0
        INTENSITY_LOW -> 33
        INTENSITY_MEDIUM -> 67
        else -> 100
    }

    fun percentToIntensity(percent: Int): Int = when (val p = percent.coerceIn(0, 100)) {
        0 -> INTENSITY_OFF
        in 1..49 -> INTENSITY_LOW
        in 50..82 -> INTENSITY_MEDIUM
        else -> INTENSITY_HIGH
    }
}

/**
 * Explicit AOSP `com.android.settings` targets reached from VibeSettings so external
 * AOSP Settings pages (homepage, Passwords & passkeys) are always reachable without
 * looping back to VibeSettings.
 */
object AospSettingsTargets {
    const val PKG_AOSP_SETTINGS = "com.android.settings"
    const val ACT_HOMEPAGE = "com.android.settings.homepage.SettingsHomepageActivity"
    const val ACT_FALLBACK_HOME = "com.android.settings.FallbackHome"
    const val ACT_ACCOUNT_DASHBOARD = "com.android.settings.Settings\$AccountDashboardActivity"

    const val ACTION_AOSP_SETTINGS = "android.settings.SETTINGS"
    const val ACTION_DISPLAY_SETTINGS = "android.settings.DISPLAY_SETTINGS"
    const val ACTION_SYNC_SETTINGS = "android.settings.SYNC_SETTINGS"
    const val EXTRA_FRAGMENT_ARG_KEY = ":settings:fragment_args_key"

    const val SECURE_CREDENTIAL_SERVICE_PRIMARY = "credential_service_primary"
    const val SECURE_CREDENTIAL_SERVICE = "credential_service"

    fun parseCredentialProviderPackages(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(':')
            .mapNotNull { entry ->
                val pkg = entry.trim().substringBefore('/').trim()
                pkg.takeIf { it.isNotEmpty() }
            }
            .distinct()
    }

    fun parsePrimaryCredentialProviderPackage(raw: String?): String? =
        parseCredentialProviderPackages(raw).firstOrNull()

    fun credentialProviderSummary(primaryLabel: String?, enabledCount: Int): String = when {
        !primaryLabel.isNullOrBlank() && enabledCount > 1 ->
            "$primaryLabel and ${enabledCount - 1} more"
        !primaryLabel.isNullOrBlank() -> primaryLabel
        enabledCount == 1 -> "1 service enabled"
        enabledCount > 1 -> "$enabledCount services enabled"
        else -> "Manage passkey and password services"
    }
}

/**
 * Pure-JVM decision logic for the gated one-time per-user migration hiding AOSP
 * `com.android.settings/.Settings` (the `CATEGORY_LAUNCHER` activity-alias only),
 * matching `r18-home-upgrade` (patch 0049):
 * - Gated on `ro.vibeos.ui.vibe=true`
 * - Runs at most once per user (`Settings.Secure.vibeos_vibe_settings_launcher_v1`)
 * - Disables `com.android.settings/.Settings` only when in `COMPONENT_ENABLED_STATE_DEFAULT`
 *   so a user's later manual re-enable is never overridden
 * - Never touches `SettingsHomepageActivity` (`android.settings.*` deep links) or `.FallbackHome`.
 */
object SettingsLauncherMigrationPolicy {
    const val PROP_VIBE_UI = "ro.vibeos.ui.vibe"
    const val SECURE_MARKER_KEY = "vibeos_vibe_settings_launcher_v1"
    // Legacy r36 Settings.Secure marker migrated once to SECURE_MARKER_KEY and deleted.
    const val LEGACY_SECURE_MARKER_KEY = "vibeos_rams_settings_launcher_v1"
    const val AOSP_SETTINGS_PACKAGE = "com.android.settings"
    const val AOSP_SETTINGS_LAUNCHER_ALIAS = "com.android.settings.Settings"

    /** Matches PackageManager.COMPONENT_ENABLED_STATE_* constants. */
    const val STATE_DEFAULT = 0
    const val STATE_ENABLED = 1
    const val STATE_DISABLED = 2

    enum class Action {
        /** Gate off, marker already recorded, or target package absent: do nothing. */
        SKIP,
        /** Disable `com.android.settings/.Settings` and record marker on success. */
        DISABLE_AND_MARK,
        /** Component already explicitly enabled or disabled by user/profile: keep state and mark. */
        MARK_ONLY,
    }

    fun decide(
        vibeUiEnabled: Boolean,
        markerAlreadySet: Boolean,
        aospSettingsInstalled: Boolean,
        currentComponentState: Int,
    ): Action {
        if (!vibeUiEnabled || markerAlreadySet || !aospSettingsInstalled) {
            return Action.SKIP
        }
        return if (currentComponentState == STATE_DEFAULT) {
            Action.DISABLE_AND_MARK
        } else {
            Action.MARK_ONLY
        }
    }
}

object SettingsLogic {
    const val PROP_BRIGHTNESS_LINEAR = "ro.vibeos.display.brightness_slider_linear"
    const val PROP_VIBEOS_VERSION = "ro.vibeos.version"

    // Hybrid Log Gamma constants matching AOSP BrightnessUtils.java & P3.3 VibeControlsLogic.
    private const val HLG_R = 0.5f
    private const val HLG_A = 0.17883277f
    private const val HLG_B = 0.28466892f
    private const val HLG_C = 0.55991073f
    private const val HLG_SCALE = 12f

    // Screen off timeout choices (SettingsDisplayMockup: "30 s", "1 min", "5 min", "Never")
    val SCREEN_OFF_LABELS: List<String> = listOf("30 s", "1 min", "5 min", "Never")
    val SCREEN_OFF_MS: List<Int> = listOf(30_000, 60_000, 300_000, Int.MAX_VALUE)

    // Text size choices (SettingsDisplayMockup: "Standard", "Large", "Largest")
    val TEXT_SIZE_LABELS: List<String> = listOf("Standard", "Large", "Largest")
    val TEXT_SIZE_SCALES: List<Float> = listOf(1.0f, 1.15f, 1.30f)

    // Lock-after-screen-off choices (SettingsLockMockup: "At once", "1 min", "5 min")
    val LOCK_AFTER_LABELS: List<String> = listOf("At once", "1 min", "5 min")
    val LOCK_AFTER_MS: List<Int> = listOf(0, 60_000, 300_000)

    fun brightnessFloatToPercent(
        value: Float,
        min: Float = 0f,
        max: Float = 1f,
        linear: Boolean = true,
    ): Int {
        if (value.isNaN() || max <= min) return 0
        val clamped = value.coerceIn(min, max)
        val norm = ((clamped - min) / (max - min)).coerceIn(0f, 1f)
        val sliderFraction = if (linear) {
            norm
        } else {
            val scaled = norm * HLG_SCALE
            if (scaled <= 1f) {
                HLG_R * kotlin.math.sqrt(scaled)
            } else {
                HLG_A * ln(scaled - HLG_B) + HLG_C
            }
        }
        return (sliderFraction * 100f).roundToInt().coerceIn(0, 100)
    }

    fun percentToBrightnessFloat(
        percent: Int,
        min: Float = 0f,
        max: Float = 1f,
        linear: Boolean = true,
    ): Float {
        if (max <= min) return min
        val sliderFraction = (percent.coerceIn(0, 100) / 100f).coerceIn(0f, 1f)
        val norm = if (linear) {
            sliderFraction
        } else {
            val scaled = if (sliderFraction <= HLG_R) {
                (sliderFraction / HLG_R).pow(2)
            } else {
                exp((sliderFraction - HLG_C) / HLG_A) + HLG_B
            }
            (scaled / HLG_SCALE).coerceIn(0f, 1f)
        }
        return (min + norm * (max - min)).coerceIn(min, max)
    }

    fun volumeIndexToPercent(index: Int, minIndex: Int, maxIndex: Int): Int {
        if (maxIndex <= minIndex) return 0
        val clamped = index.coerceIn(minIndex, maxIndex)
        return (((clamped - minIndex).toFloat() / (maxIndex - minIndex).toFloat()) * 100f)
            .roundToInt()
            .coerceIn(0, 100)
    }

    fun percentToVolumeIndex(percent: Int, minIndex: Int, maxIndex: Int): Int {
        if (maxIndex <= minIndex) return minIndex
        val p = percent.coerceIn(0, 100)
        return (minIndex + (p / 100f) * (maxIndex - minIndex))
            .roundToInt()
            .coerceIn(minIndex, maxIndex)
    }

    fun screenOffChoiceForTimeoutMs(timeoutMs: Int): Int = when {
        timeoutMs >= 1_800_000 -> 3 // Never (or >= 30 min)
        timeoutMs <= 45_000 -> 0
        timeoutMs <= 180_000 -> 1
        else -> 2
    }

    fun screenOffSummary(choiceIndex: Int): String = when (choiceIndex) {
        0 -> "Screen off after 30 seconds"
        1 -> "Screen off after 1 minute"
        2 -> "Screen off after 5 minutes"
        3 -> "Screen never turns off"
        else -> "Screen off after 1 minute"
    }

    fun textSizeChoiceForFontScale(scale: Float): Int = when {
        scale >= 1.22f -> 2
        scale >= 1.08f -> 1
        else -> 0
    }

    fun lockAfterChoiceForMs(ms: Int): Int = when {
        ms <= 5_000 -> 0
        ms <= 180_000 -> 1
        else -> 2
    }

    fun lockAfterSummary(choiceIndex: Int): String = when (choiceIndex) {
        0 -> "PIN asked at once"
        1 -> "PIN asked after 1 minute"
        2 -> "PIN asked after 5 minutes"
        else -> "PIN asked at once"
    }

    fun soundSummary(ringingPercent: Int, vibrateOn: Boolean): String = when {
        ringingPercent > 0 && vibrateOn -> "Calls ring and vibrate"
        ringingPercent > 0 -> "Calls ring"
        vibrateOn -> "Calls vibrate only"
        else -> "Calls are silent"
    }

    fun autoBrightnessStateText(enabled: Boolean): String =
        if (enabled) "Adjusts to the light around you" else "Set by hand"

    fun silenceStateText(enabled: Boolean): String =
        if (enabled) "Only people and alarms may interrupt" else "Everything may interrupt"

    fun flightModeStateText(enabled: Boolean): String =
        if (enabled) "All radios off" else "Calls and messages arrive"

    fun vibrateStateText(enabled: Boolean): String =
        if (enabled) "The phone vibrates when a call comes in" else "Calls do not vibrate"

    fun keySoundsStateText(enabled: Boolean): String =
        if (enabled) "Keys make a sound" else "Keys make no sound"

    fun wordSuggestionsStateText(enabled: Boolean): String =
        if (enabled) "Offered above the keys, used only if tapped" else "No words offered above the keys"

    fun clipboardHistoryStateText(enabled: Boolean): String =
        if (enabled) "Recent clips kept for an hour" else "No clip is kept after the next copy"

    fun internetSummary(
        flightMode: Boolean,
        wifiOn: Boolean,
        wifiSsid: String?,
        mobileDataOn: Boolean,
    ): String = when {
        flightMode && !wifiOn -> "Flight mode"
        wifiOn && !wifiSsid.isNullOrBlank() -> "Wi-Fi · $wifiSsid"
        wifiOn -> "Wi-Fi"
        mobileDataOn -> "Mobile data"
        else -> "Off"
    }

    fun bluetoothSummary(enabled: Boolean, connectedCount: Int, pairedCount: Int): String = when {
        !enabled -> "Off"
        connectedCount == 1 -> "1 device connected"
        connectedCount > 1 -> "$connectedCount devices connected"
        pairedCount > 0 -> "Devices and pairing"
        else -> "Devices and pairing"
    }

    fun fingerprintSummary(hasHardware: Boolean, enrolledCount: Int): String = when {
        !hasHardware -> "Not available"
        enrolledCount == 0 -> "Not set up"
        enrolledCount == 1 -> "1 fingerprint"
        else -> "$enrolledCount fingerprints"
    }

    fun formatStorage(freeBytes: Long, totalBytes: Long): String {
        if (totalBytes <= 0L) return "Unknown"
        val gb = 1_000_000_000.0
        val freeGb = (freeBytes.coerceAtLeast(0L) / gb).roundToInt()
        val totalGb = (totalBytes / gb).roundToInt()
        return "$freeGb GB free of $totalGb GB"
    }

    fun formatBattery(percent: Int?, charging: Boolean): String {
        if (percent == null || percent !in 0..100) return "Unknown"
        return if (charging) "$percent%, charging" else "$percent%"
    }

    fun wifiSignalStrengthLabel(levelDbm: Int): String = when {
        levelDbm >= -55 -> "Excellent"
        levelDbm >= -67 -> "Good"
        levelDbm >= -78 -> "Fair"
        else -> "Weak"
    }

    fun screenTimeoutShortLabel(choiceIndex: Int): String = when (choiceIndex) {
        0 -> "30 seconds"
        1 -> "1 minute"
        2 -> "5 minutes"
        3 -> "Never"
        else -> "1 minute"
    }

    fun fontScaleToPercent(scale: Float): Int {
        val clamped = scale.coerceIn(0.85f, 1.30f)
        return (((clamped - 0.85f) / (1.30f - 0.85f)) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun percentToFontScale(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        val raw = 0.85f + (p / 100f) * (1.30f - 0.85f)
        return ((raw * 20f).roundToInt() / 20f).coerceIn(0.85f, 1.30f)
    }

    fun formatUptime(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1_000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return "%02d:%02d:%02d".format(hours, mins, secs)
    }

    fun storageUsedPercent(freeBytes: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return 0
        val used = (totalBytes - freeBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        return ((used.toDouble() / totalBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    }

    fun privateDnsLabel(mode: String?, specifier: String?): String = when (mode?.lowercase()) {
        "off" -> "Off"
        "hostname" -> specifier?.takeIf { it.isNotBlank() } ?: "Private DNS"
        else -> "Automatic"
    }

    fun navigationModeLabel(mode: Int): String = when (mode) {
        2 -> "Gestures"
        1 -> "2-button"
        else -> "3-button"
    }

    /**
     * Formats the real VibeOS release and incremental build for Settings › About phone › OS version.
     * Reads `ro.vibeos.version` and `ro.build.version.incremental` (never hard-coded mockup values).
     */
    fun formatOsVersion(vibeosVersion: String?, incremental: String?): String {
        val v = vibeosVersion?.trim().orEmpty()
        val inc = incremental?.trim().orEmpty()
        return when {
            v.isNotEmpty() && inc.isNotEmpty() && v != inc -> "$v · $inc"
            v.isNotEmpty() -> v
            inc.isNotEmpty() -> inc
            else -> "Unknown"
        }
    }

    /**
     * Formats hotspot & tethering summary matching AOSP `TetherPreferenceController.getSummaryResId`
     * (`packages/apps/Settings/src/com/android/settings/network/TetherPreferenceController.kt:99-108`).
     */
    fun formatHotspotSummary(hotspotOn: Boolean, otherTetheringOn: Boolean): String = when {
        hotspotOn && otherTetheringOn -> "Hotspot on, tethering"
        hotspotOn -> "Hotspot on"
        otherTetheringOn -> "Tethering"
        else -> "Off"
    }

    /**
     * Formats printing summary matching AOSP `PrintSettingPreferenceController.updateState`
     * (`packages/apps/Settings/src/com/android/settings/print/PrintSettingPreferenceController.java:162-186`).
     */
    fun formatPrintingSummary(activeJobCount: Int, enabledServiceCount: Int): String = when {
        activeJobCount == 1 -> "1 print job"
        activeJobCount > 1 -> "$activeJobCount print jobs"
        enabledServiceCount <= 0 -> "Off"
        enabledServiceCount == 1 -> "1 print service on"
        else -> "$enabledServiceCount print services on"
    }

    /**
     * Formats Bluetooth device subtitle with optional battery level (`0..100`).
     */
    fun formatBluetoothDeviceSubtitle(connected: Boolean, batteryPercent: Int): String = when {
        !connected -> "Not connected"
        batteryPercent in 0..100 -> "Connected · $batteryPercent% battery"
        else -> "Connected"
    }

    /**
     * Formats AOSP 17 regional temperature unit matching `RegionalPreferencesDataUtils.java:93-102`
     * (`packages/apps/Settings/src/com/android/settings/regionalpreferences/RegionalPreferencesDataUtils.java`).
     */
    fun formatTemperatureUnit(unitCode: String?): String = when (unitCode?.lowercase()) {
        "celsius" -> "Celsius (°C)"
        "fahrenhe" -> "Fahrenheit (°F)"
        "kelvin" -> "Kelvin (K)"
        else -> "Use default"
    }

    /**
     * Formats AOSP 17 regional first day of week matching `RegionalPreferencesDataUtils.java:104-125`.
     */
    fun formatFirstDayOfWeek(dayCode: String?): String = when (dayCode?.lowercase()) {
        "sun" -> "Sunday"
        "mon" -> "Monday"
        "tue" -> "Tuesday"
        "wed" -> "Wednesday"
        "thu" -> "Thursday"
        "fri" -> "Friday"
        "sat" -> "Saturday"
        else -> "Use default"
    }

    /**
     * Formats power button long-press behavior matching AOSP `PowerMenuPreferenceController.java:31-37`
     * and `PowerMenuSettingsUtils.java:30-124` (`Settings.Global.POWER_BUTTON_LONG_PRESS`).
     */
    fun formatPowerButtonLongPress(value: Int): String = when (value) {
        5 -> "Digital assistant"
        else -> "Power menu"
    }

    /**
     * Formats screen time duration (ms) for Digital wellbeing and Apps › Screen time.
     */
    fun formatScreenTimeDuration(durationMs: Long): String {
        val totalMinutes = (durationMs.coerceAtLeast(0L) / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "$hours h $mins min"
            hours > 0 -> "$hours h"
            else -> "$mins min"
        }
    }

    /**
     * Formats the Digital wellbeing caption from today's unlock count (`UsageEvents.Event.KEYGUARD_HIDDEN`).
     */
    fun formatScreenTimeCaption(unlockCount: Int): String = when {
        unlockCount == 1 -> "Screen time today · 1 unlock"
        unlockCount > 1 -> "Screen time today · $unlockCount unlocks"
        else -> "Screen time today"
    }

    /**
     * Scales daily foreground durations (ms, null for future days) into WellbeingChart bar heights (dp).
     * Non-future days scale proportionally into [minBarDp..maxBarDp] relative to the week's maximum.
     */
    fun scaleWellbeingBarHeights(
        dailyDurationMs: List<Long?>,
        minBarDp: Int = 8,
        maxBarDp: Int = 96,
    ): List<Int?> {
        val maxMs = dailyDurationMs.filterNotNull().maxOrNull() ?: 0L
        return dailyDurationMs.map { ms ->
            when {
                ms == null -> null
                ms <= 0L || maxMs <= 0L -> minBarDp
                else -> (minBarDp + ((ms.toDouble() / maxMs.toDouble()) * (maxBarDp - minBarDp)))
                    .roundToInt()
                    .coerceIn(minBarDp, maxBarDp)
            }
        }
    }

    /**
     * Maps AOSP TTS speech rate (`Settings.Secure.TTS_DEFAULT_RATE`, default 100 = 1.0x) to summary text.
     */
    fun formatTtsSummary(engineLabel: String?, ratePercent: Int): String {
        val rate = (ratePercent.coerceIn(10, 600) / 100.0)
        val rateText = "Rate %.1f".format(java.util.Locale.US, rate)
        val eng = engineLabel?.trim().orEmpty()
        return if (eng.isNotEmpty()) "$eng · $rateText" else rateText
    }

    /**
     * Formats Dark theme subtitle matching AOSP `DarkModePreference.java:70-79`.
     */
    fun formatDarkThemeSubtitle(darkThemeOn: Boolean, powerSaveMode: Boolean): String = when {
        powerSaveMode && darkThemeOn -> "Temporarily turned on due to Battery Saver"
        powerSaveMode -> "Temporarily disabled due to Battery Saver"
        darkThemeOn -> "On · third-party apps use dark theme"
        else -> "Off · third-party apps use light theme"
    }

    /**
     * Formats System update summary from VibeOS version properties (`UpdaterActivity.kt:70-75`).
     */
    fun formatSystemUpdateSummary(vibeosVersion: String?, incremental: String?): String {
        val version = formatOsVersion(vibeosVersion, incremental)
        return if (version == "Unknown") "System update" else "VibeOS $version"
    }
}

/**
 * Pure-JVM Wi-Fi security classification and credential validation matching AOSP
 * `WifiConfiguration.SECURITY_TYPE_*` / `WifiInfo.SECURITY_TYPE_*` and `StandardWifiEntry`.
 */
object WifiSecuritySupport {
    const val TYPE_OPEN = 0
    const val TYPE_WEP = 1
    const val TYPE_PSK = 2
    const val TYPE_EAP = 3
    const val TYPE_SAE = 4
    const val TYPE_EAP_WPA3_ENTERPRISE_192_BIT = 5
    const val TYPE_OWE = 6
    const val TYPE_WAPI_PSK = 7
    const val TYPE_WAPI_CERT = 8
    const val TYPE_EAP_WPA3_ENTERPRISE = 9
    const val TYPE_OSEN = 10
    const val TYPE_PASSPOINT_R1_R2 = 11
    const val TYPE_PASSPOINT_R3 = 12

    enum class AuthKind {
        OPEN,
        OWE,
        OWE_TRANSITION,
        PSK,
        SAE,
        PSK_SAE_TRANSITION,
        WEP,
        ENTERPRISE,
    }

    const val FAMILY_OPEN_OWE = "OPEN_OWE"
    const val FAMILY_PSK_SAE = "PSK_SAE"
    const val FAMILY_WEP = "WEP"
    const val FAMILY_EAP = "EAP"

    private val ENTERPRISE_TYPES = setOf(
        TYPE_EAP,
        TYPE_EAP_WPA3_ENTERPRISE,
        TYPE_EAP_WPA3_ENTERPRISE_192_BIT,
        TYPE_WAPI_CERT,
        TYPE_OSEN,
        TYPE_PASSPOINT_R1_R2,
        TYPE_PASSPOINT_R3,
    )

    fun classify(
        securityTypes: Collection<Int>,
        wpa3SaeSupported: Boolean = true,
        enhancedOpenSupported: Boolean = true,
    ): AuthKind {
        if (securityTypes.any { it in ENTERPRISE_TYPES }) {
            return AuthKind.ENTERPRISE
        }
        val hasSae = TYPE_SAE in securityTypes
        val hasPsk = TYPE_PSK in securityTypes || TYPE_WAPI_PSK in securityTypes
        if (hasPsk && hasSae) {
            return if (wpa3SaeSupported) AuthKind.PSK_SAE_TRANSITION else AuthKind.PSK
        }
        if (hasSae) return AuthKind.SAE
        if (hasPsk) return AuthKind.PSK
        if (TYPE_WEP in securityTypes) return AuthKind.WEP
        val hasOwe = TYPE_OWE in securityTypes
        val hasOpen = TYPE_OPEN in securityTypes
        if (hasOwe && hasOpen) {
            return if (enhancedOpenSupported) AuthKind.OWE_TRANSITION else AuthKind.OPEN
        }
        if (hasOwe) return AuthKind.OWE
        return AuthKind.OPEN
    }

    /**
     * Maps [AuthKind] to the primary `WifiConfiguration.SECURITY_TYPE_*` passed to
     * `WifiConfiguration.setSecurityParams(int)`.
     *
     * Note:
     * - For [AuthKind.PSK_SAE_TRANSITION], returns [TYPE_PSK]: AOSP `WifiConfigManager`
     *   auto-adds `SECURITY_TYPE_SAE` via `addUpgradableSecurityTypeIfNecessary`, enabling
     *   WPA3-SAE on SAE BSSIDs while preserving WPA2-PSK roaming on transition ESSIDs.
     * - For [AuthKind.OWE_TRANSITION], returns [TYPE_OWE] (callers also save an OPEN config
     *   matching `StandardWifiEntry.connect`).
     */
    fun primarySecurityType(authKind: AuthKind): Int = when (authKind) {
        AuthKind.OPEN -> TYPE_OPEN
        AuthKind.OWE, AuthKind.OWE_TRANSITION -> TYPE_OWE
        AuthKind.PSK, AuthKind.PSK_SAE_TRANSITION -> TYPE_PSK
        AuthKind.SAE -> TYPE_SAE
        AuthKind.WEP -> TYPE_WEP
        AuthKind.ENTERPRISE -> TYPE_EAP
    }

    fun requiresPassword(authKind: AuthKind): Boolean = when (authKind) {
        AuthKind.PSK, AuthKind.SAE, AuthKind.PSK_SAE_TRANSITION, AuthKind.WEP -> true
        AuthKind.OPEN, AuthKind.OWE, AuthKind.OWE_TRANSITION, AuthKind.ENTERPRISE -> false
    }

    fun isEnterprise(authKind: AuthKind): Boolean = authKind == AuthKind.ENTERPRISE

    fun securityFamily(authKind: AuthKind): String = when (authKind) {
        AuthKind.OPEN, AuthKind.OWE, AuthKind.OWE_TRANSITION -> FAMILY_OPEN_OWE
        AuthKind.PSK, AuthKind.SAE, AuthKind.PSK_SAE_TRANSITION -> FAMILY_PSK_SAE
        AuthKind.WEP -> FAMILY_WEP
        AuthKind.ENTERPRISE -> FAMILY_EAP
    }

    fun securityFamily(securityTypes: Collection<Int>): String =
        securityFamily(classify(securityTypes))

    fun isHex(value: String): Boolean =
        value.isNotEmpty() && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    fun isWepHexKey(password: String): Boolean =
        (password.length == 10 || password.length == 26 || password.length == 58) && isHex(password)

    fun isPskHexKey(password: String): Boolean = password.length == 64 && isHex(password)

    fun isPasswordValid(authKind: AuthKind, password: String): Boolean = when (authKind) {
        AuthKind.OPEN, AuthKind.OWE, AuthKind.OWE_TRANSITION -> true
        AuthKind.ENTERPRISE -> false
        AuthKind.WEP ->
            password.length == 5 || password.length == 13 || isWepHexKey(password)
        AuthKind.SAE -> password.length in 1..63
        AuthKind.PSK, AuthKind.PSK_SAE_TRANSITION ->
            password.length in 8..63 || isPskHexKey(password)
    }

    fun quoteWifiString(raw: String): String = "\"${raw.replace("\\", "\\\\").replace("\"", "\\\"")}\""
}
