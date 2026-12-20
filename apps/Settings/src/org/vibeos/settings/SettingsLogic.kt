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
    /** Direct jump actions matching P3.3 RamsControlsIntents. */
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
 * Shared Settings.Secure keys syncing RamsSettings -> RamsKeyboard across processes
 * (readable by RamsKeyboard without extra permissions and persisted per-user across
 * Direct Boot).
 */
object RamsKeyboardSettingsContract {
    /** Comma-separated enabled language codes ("en,el", "en", "el"). Always non-empty. */
    const val SECURE_LANGUAGES = "vibeos_keyboard_languages"

    /** Int 1/0 (default 1): word suggestions strip above keys. */
    const val SECURE_WORD_SUGGESTIONS = "vibeos_keyboard_word_suggestions"

    /** Int 1/0 (default 1): 1-hour clipboard history in RamsKeyboard. */
    const val SECURE_CLIPBOARD_HISTORY = "vibeos_keyboard_clipboard_history"

    const val LANG_EN = "en"
    const val LANG_EL = "el"
    const val DEFAULT_LANGUAGES = "en,el"

    const val IME_COMPONENT = "org.vibeos.keyboard/.RamsImeService"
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
 * Exact stock OxygenOS / VibeOS Settings keys verified verbatim in
 * `vendor/vibeos/devices/macan/{charging,touch,haptics,audio,nfc-se,esim-switch,fingerprint-power}/`.
 */
object MacanHardwareKeys {
    // VibeOSMacanCharging (Settings.System user 0; OTG is Settings.Global)
    const val PKG_CHARGING = "org.vibeos.macan.charging"
    const val ACT_CHARGE_SETTINGS = "org.vibeos.macan.charging.ChargeSettingsActivity"
    const val ACT_BATTERY_HEALTH = "org.vibeos.macan.charging.HealthActivity"
    const val SYS_LIMIT_SWITCH = "regular_charge_protection_switch_state"
    const val SYS_LIMIT_LEVEL = "regular_charge_protection_open_power_level"
    const val SYS_BYPASS_STATE = "bypass_charge_state"
    const val GLOBAL_OTG = "persist.sys.oplus.otg_support"
    const val DEFAULT_CHARGE_LIMIT_LEVEL = 80

    // VibeOSMacanTouch
    const val PKG_TOUCH = "org.vibeos.macan.touch"
    const val ACT_TOUCH_MODES = "org.vibeos.macan.touch.TouchModesActivity"
    const val ACT_SCREEN_OFF_GESTURES = "org.vibeos.macan.touch.ScreenOffGesturesActivity"
    const val SECURE_DOUBLE_TAP_TO_WAKE = "double_tap_to_wake"
    const val SECURE_GLOVE_MODE = "oplus_glove_mode"
    const val GLOBAL_RAINSTORM_SWITCH = "smart_touch_rainstorm_switch"
    const val SECURE_WAKE_UP_AROUSE = "oplus_customize_gesture_wake_up_arouse"

    // VibeOSMacanFingerprintPower
    const val PKG_FP = "org.vibeos.macan.fp"
    const val SECURE_VOLUME_KEY_CAMERA = "com.oplus.camera quick launch"

    // VibeOSMacanHaptics (HapticsPolicy)
    const val PKG_HAPTICS = "org.vibeos.macan.haptics"
    const val ACT_HAPTICS_SETTINGS = "org.vibeos.macan.haptics.HapticsSettingsActivity"
    const val SYS_HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled"
    const val SYS_TOUCH_STRENGTH = "touch_stepless_vibration_intensity"
    const val HAPTICS_TOUCH_MIN = 1200
    const val HAPTICS_STRENGTH_MAX = 2400
    const val HAPTICS_STRENGTH_STEP = 100
    const val HAPTICS_DEFAULT_TOUCH = 2000

    // VibeOSMacanAudio
    const val PKG_AUDIO = "org.vibeos.macan.audio"
    const val ACT_AUDIO_SETTINGS = "org.vibeos.macan.audio.AudioSettingsActivity"
    const val SYS_MULTI_SOUNDS_PLAY = "multi_sounds_play"
    const val GLOBAL_RING_BT_ONLY = "ring_not_duplicate_output"
    const val SYS_MUTE_ON_CALL = "vibeos_audio_mute_on_call"

    // VibeOSMacanNfcSe (MultiSeRouter)
    const val PKG_NFC_SE = "org.vibeos.macan.nfcse"
    const val ACT_NFC_SE_SETTINGS = "org.vibeos.macan.nfcse.NfcSeSettingsActivity"
    const val GLOBAL_NFC_MULTISE_LIST = "nfc_multise_list"
    const val GLOBAL_NFC_MULTISE_ACTIVE = "nfc_multise_active"
    const val GLOBAL_NFC_MULTISE_ACTIVE_BY_USER = "nfc_multise_active_by_user"
    const val SE_HCE = "HCE"
    const val SE_ESE = "Embedded SE"

    // VibeOSMacanEsimSwitch (EsimSwitchContract)
    const val PKG_ESIM_SWITCH = "org.vibeos.macan.esimswitch"
    const val ACT_ESIM_SWITCH = "org.vibeos.macan.esimswitch.EsimSwitchActivity"
    const val SYS_ESIM_SWITCH_STATUS = "esim_switch_status"
    const val GPIO_PSIM2 = 0
    const val GPIO_ESIM = 1

    // VibeOSMacanPlusKey (r19-pluskey)
    const val PKG_PLUS_KEY = "org.vibeos.macan.pluskey"
    const val ACT_PLUS_KEY_SETTINGS = "org.vibeos.macan.pluskey.PlusKeySettingsActivity"
    const val ACTION_PLUS_KEY_SETTINGS = "org.vibeos.macan.pluskey.ACTION_SETTINGS"
    const val SYS_PLUS_KEY_STATE = "oplus_action_button_switch_state"
    const val SYS_PLUS_KEY_CAMERA_MODE = "vibeos_action_button_camera_mode"

    fun plusKeySummary(actionRaw: String?, cameraModeRaw: String? = null): String = when (actionRaw?.trim()) {
        "ring_mode" -> "Sound and vibration"
        "no_disturb" -> "Do Not Disturb"
        "camera" -> when (cameraModeRaw?.trim()) {
            "selfie" -> "Camera · Selfie"
            "video" -> "Camera · Video"
            else -> "Camera · Photo"
        }
        "flash_light" -> "Flashlight"
        "screen_shot" -> "Screenshot"
        else -> "No action"
    }

    /** Maps touch haptics strength [1200..2400] (step 100) to 0..100 Scale percent. */
    fun touchStrengthToPercent(raw: Int): Int {
        val clamped = raw.coerceIn(HAPTICS_TOUCH_MIN, HAPTICS_STRENGTH_MAX)
        val frac = (clamped - HAPTICS_TOUCH_MIN).toFloat() /
            (HAPTICS_STRENGTH_MAX - HAPTICS_TOUCH_MIN).toFloat()
        return (frac * 100f).roundToInt().coerceIn(0, 100)
    }

    /** Maps 0..100 Scale percent to [1200..2400] snapped to 100-unit steps (HapticsPolicy). */
    fun percentToTouchStrength(percent: Int): Int {
        val p = percent.coerceIn(0, 100)
        val raw = HAPTICS_TOUCH_MIN +
            (p / 100f) * (HAPTICS_STRENGTH_MAX - HAPTICS_TOUCH_MIN)
        val snapped = HAPTICS_TOUCH_MIN +
            ((raw - HAPTICS_TOUCH_MIN) / HAPTICS_STRENGTH_STEP).roundToInt() * HAPTICS_STRENGTH_STEP
        return snapped.coerceIn(HAPTICS_TOUCH_MIN, HAPTICS_STRENGTH_MAX)
    }

    /** Parses comma-separated `nfc_multise_list`, always returning at least `["HCE"]`. */
    fun parseSeList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return listOf(SE_HCE)
        val out = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return if (out.isEmpty()) listOf(SE_HCE) else out
    }
}

/**
 * Exact Oplus display CCT / Adaptive tone contract matching AOSP Settings patch 0004
 * (`OplusAdaptiveTonePreferenceController`, `OplusScreenColorTemperaturePreferenceController`)
 * and patch 0005 (`Settings$OplusScreenColorTemperatureActivity`).
 */
object OplusDisplayCctContract {
    const val PROP_OPLUS_CCT = "ro.vibeos.display.oplus_cct"
    const val SYS_ADAPTIVE_TONE = "setting_enable_color_temperature_regulation"
    const val SYS_EYEPROTECT_RGB = "eyeprotect_rgb"
    const val SYS_DISPLAY_LEVEL = "oplus_customize_display_level"
    const val SECURE_NIGHT_DISPLAY_ACTIVATED = "night_display_activated"

    const val LEVEL_DEFAULT = 0.17f
    const val LEVEL_EPSILON = 1e-3f

    const val ACTION_SCREEN_COLOR_TEMPERATURE =
        "org.vibeos.settings.OPLUS_SCREEN_COLOR_TEMPERATURE_SETTINGS"
    const val ACTIVITY_SCREEN_COLOR_TEMPERATURE =
        "com.android.settings.Settings\$OplusScreenColorTemperatureActivity"
    const val PREF_KEY_SCREEN_COLOR_TEMPERATURE = "oplus_screen_color_temperature"

    fun adaptiveToneStateText(enabled: Boolean): String =
        if (enabled) "Adjusts warmth to the light around you" else "Set by hand"

    fun colorTemperatureSummary(
        nightLightOn: Boolean,
        adaptiveToneOn: Boolean,
        displayLevel: Float,
        eyeprotectRgb: String?,
    ): String {
        if (nightLightOn) return "Paused while Night Light is on"
        if (adaptiveToneOn) return "Paused while Adaptive tone is on"
        if (!displayLevel.isNaN() && kotlin.math.abs(displayLevel - LEVEL_DEFAULT) > LEVEL_EPSILON) {
            return "Custom"
        }
        if (eyeprotectRgb.isNullOrBlank()) return "Default"
        val parts = eyeprotectRgb.trim().split(',')
        if (parts.size < 3) return "Default"
        val r = parts[0].trim().toIntOrNull() ?: return "Default"
        val g = parts[1].trim().toIntOrNull() ?: return "Default"
        val b = parts[2].trim().toIntOrNull() ?: return "Default"
        return when {
            r == 1000 && g == 1000 && b == 1000 -> "Default"
            r == 944 && g == 984 && b == 1000 -> "Cooler"
            r == 1000 && g == 980 && b == 928 -> "Warmer"
            else -> "Custom"
        }
    }
}

/**
 * Explicit AOSP `com.android.settings` targets reached from RamsSettings so external
 * AOSP Settings pages (homepage, Passwords & passkeys, Screen color temperature) are
 * always reachable without looping back to RamsSettings.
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
 * - Gated on `ro.vibeos.ui.rams=true`
 * - Runs at most once per user (`Settings.Secure.vibeos_rams_settings_launcher_v1`)
 * - Disables `com.android.settings/.Settings` only when in `COMPONENT_ENABLED_STATE_DEFAULT`
 *   so a user's later manual re-enable is never overridden
 * - Never touches `SettingsHomepageActivity` (`android.settings.*` deep links) or `.FallbackHome`.
 */
object SettingsLauncherMigrationPolicy {
    const val PROP_RAMS_UI = "ro.vibeos.ui.rams"
    const val SECURE_MARKER_KEY = "vibeos_rams_settings_launcher_v1"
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
        ramsUiEnabled: Boolean,
        markerAlreadySet: Boolean,
        aospSettingsInstalled: Boolean,
        currentComponentState: Int,
    ): Action {
        if (!ramsUiEnabled || markerAlreadySet || !aospSettingsInstalled) {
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

    // Hybrid Log Gamma constants matching AOSP BrightnessUtils.java & P3.3 RamsControlsLogic.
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
