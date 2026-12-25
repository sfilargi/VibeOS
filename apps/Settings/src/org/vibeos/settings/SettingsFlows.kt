/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn

private const val FLOW_TAG = "SettingsFlows"

/**
 * AOSP SettingsLib Spa-style ContentObserver [Flow] observing a specific [Uri] with
 * `notifyForDescendants = false` so unrelated setting writes never wake this consumer.
 *
 * Modeled on:
 * `frameworks/base/packages/SettingsLib/SpaPrivileged/src/com/android/settingslib/spaprivileged/database/ContentChangeFlow.kt:26-44`
 */
fun Context.contentChangeFlow(
    uri: Uri,
    sendInitial: Boolean = false,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<Uri> = settingsUrisChangeFlow(
    uris = listOf(uri),
    sendInitial = sendInitial,
    dispatcher = dispatcher,
)

/**
 * Observes a bounded set of exact Settings [Uri]s (`notifyForDescendants = false`) and emits
 * the changed [Uri] on each notification, conflating bursts.
 *
 * Modeled on AOSP SettingsLib Spa `ContentChangeFlow.kt:26-44` and `SettingsGlobalChangeFlow.kt:22-24`.
 */
fun Context.settingsUrisChangeFlow(
    uris: Collection<Uri>,
    sendInitial: Boolean = false,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<Uri> = callbackFlow {
    val distinctUris = uris.distinct()
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            trySend(uri ?: distinctUris.firstOrNull() ?: Uri.EMPTY)
        }
    }
    for (uri in distinctUris) {
        try {
            contentResolver.registerContentObserver(uri, false, observer)
        } catch (e: Throwable) {
            Log.e(FLOW_TAG, "registerContentObserver failed for $uri", e)
        }
    }
    if (sendInitial) {
        trySend(distinctUris.firstOrNull() ?: Uri.EMPTY)
    }
    awaitClose {
        try {
            contentResolver.unregisterContentObserver(observer)
        } catch (e: Throwable) {
            Log.w(FLOW_TAG, "unregisterContentObserver failed", e)
        }
    }
}.catch { e -> Log.e(FLOW_TAG, "Error in settingsUrisChangeFlow", e) }
    .conflate()
    .flowOn(dispatcher)

/**
 * Modeled on `frameworks/base/packages/SettingsLib/SpaPrivileged/src/com/android/settingslib/spaprivileged/settingsprovider/SettingsGlobalChangeFlow.kt:22-24`.
 */
fun Context.settingsGlobalChangeFlow(
    name: String,
    sendInitial: Boolean = false,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<Uri> = contentChangeFlow(Settings.Global.getUriFor(name), sendInitial, dispatcher)

fun Context.settingsSecureChangeFlow(
    name: String,
    sendInitial: Boolean = false,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<Uri> = contentChangeFlow(Settings.Secure.getUriFor(name), sendInitial, dispatcher)

fun Context.settingsSystemChangeFlow(
    name: String,
    sendInitial: Boolean = false,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<Uri> = contentChangeFlow(Settings.System.getUriFor(name), sendInitial, dispatcher)

/**
 * AOSP SettingsLib Spa-style [BroadcastReceiver] [Flow].
 *
 * Modeled on:
 * `frameworks/base/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/flow/BroadcastReceiverFlow.kt:37-61`
 *
 * When [ignoreInitialSticky] is true, immediate sticky broadcast replays delivered synchronously
 * during `registerReceiver()` (`isInitialStickyBroadcast == true`) are skipped so registering
 * receivers on `onStart()` never triggers redundant full reloads.
 */
fun Context.broadcastReceiverFlow(
    intentFilter: IntentFilter,
    flags: Int = Context.RECEIVER_NOT_EXPORTED,
    ignoreInitialSticky: Boolean = true,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): Flow<Intent> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (ignoreInitialSticky && isInitialStickyBroadcast) {
                return
            }
            trySend(intent)
        }
    }
    registerReceiver(receiver, intentFilter, flags)
    awaitClose {
        try {
            unregisterReceiver(receiver)
        } catch (e: Throwable) {
            Log.w(FLOW_TAG, "unregisterReceiver failed", e)
        }
    }
}.catch { e -> Log.e(FLOW_TAG, "Error in broadcastReceiverFlow", e) }
    .conflate()
    .flowOn(dispatcher)

/**
 * Battery broadcast value snapshot matching AOSP
 * `packages/apps/Settings/src/com/android/settings/fuelgauge/BatteryBroadcastReceiver.java:118-160`:
 * compares level/scale/status so duplicate sticky or unchanged battery ticks do not reload state.
 */
data class BatteryBroadcastSnapshot(
    val level: Int,
    val scale: Int,
    val status: Int,
) {
    val percent: Int?
        get() = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else null

    val charging: Boolean
        get() = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

    companion object {
        fun fromIntent(intent: Intent): BatteryBroadcastSnapshot = BatteryBroadcastSnapshot(
            level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
        )
    }
}

/**
 * Per-screen data loading domains so each route loads and observes only the state it renders.
 *
 * Top-level category routes use their own domain (`STORAGE`, `BATTERY`, `SOUND`, ...),
 * while nested detail pages backed directly by `*BackendRepository` use `*_DETAIL` domains
 * so opening a detail page never re-runs its parent overview loader.
 */
enum class SettingsDomain {
    MAIN_SUMMARY,
    QUICK_SETTINGS,
    NETWORK,
    NETWORK_DETAIL,
    BLUETOOTH,
    CONNECTED_DETAIL,
    APPS,
    APPS_DETAIL,
    NOTIFICATIONS,
    NOTIFICATIONS_DETAIL,
    DND,
    DND_DETAIL,
    BATTERY,
    BATTERY_DETAIL,
    STORAGE,
    STORAGE_DETAIL,
    SOUND,
    DISPLAY,
    DISPLAY_DETAIL,
    WALLPAPER,
    ACCESSIBILITY,
    ACCESSIBILITY_DETAIL,
    SECURITY,
    LOCK,
    SECURITY_DETAIL,
    CREDENTIAL_DETAIL,
    LOCATION,
    LOCATION_DETAIL,
    SAFETY,
    SAFETY_DETAIL,
    PASSWORDS,
    PASSWORDS_DETAIL,
    WELLBEING,
    SYSTEM,
    SYSTEM_DETAIL,
    DEVELOPER_DETAIL,
    LANGUAGES,
    LANGUAGES_DETAIL,
    KEYBOARD,
    KEYBOARD_DETAIL,
    GESTURES,
    GESTURES_DETAIL,
    DATE_TIME,
    DATE_TIME_DETAIL,
    ABOUT,
    HARDWARE,
    SEARCH,
}

/** Sub-slices of [SettingsDomain.MAIN_SUMMARY] so targeted observers only refresh the changed row. */
enum class MainSummarySlice {
    NETWORK,
    BLUETOOTH,
    APPS,
    BATTERY,
    STORAGE,
    SOUND,
    DISPLAY,
    SECURITY,
    LOCATION,
    PASSWORDS_ACCOUNT,
    ABOUT,
    HARDWARE,
}

data class DomainSettingKeys(
    val system: Set<String> = emptySet(),
    val secure: Set<String> = emptySet(),
    val global: Set<String> = emptySet(),
) {
    fun toUris(): List<Uri> = buildList {
        system.forEach { add(Settings.System.getUriFor(it)) }
        secure.forEach { add(Settings.Secure.getUriFor(it)) }
        global.forEach { add(Settings.Global.getUriFor(it)) }
    }
}

/**
 * Pure routing & observer-scoping policy mapping each [SettingsRoute] to:
 * - its minimal [SettingsDomain]
 * - the exact `Settings.System`/`Secure`/`Global` keys it observes
 * - the exact broadcast actions & system callbacks it requires
 */
object SettingsLoadingPolicy {

    fun domainForRoute(route: SettingsRoute): SettingsDomain? = when (route) {
        SettingsRoute.Main -> SettingsDomain.MAIN_SUMMARY
        SettingsRoute.QuickSettings -> SettingsDomain.QUICK_SETTINGS
        SettingsRoute.Network,
        SettingsRoute.Internet,
        is SettingsRoute.WifiConnect,
        -> SettingsDomain.NETWORK
        is SettingsRoute.WifiAddEdit,
        SettingsRoute.WifiSavedNetworks,
        is SettingsRoute.WifiDetails,
        SettingsRoute.WifiPreferences,
        SettingsRoute.HotspotTethering,
        SettingsRoute.WifiHotspot,
        SettingsRoute.VpnList,
        is SettingsRoute.VpnProfileEdit,
        is SettingsRoute.VpnAppDetail,
        SettingsRoute.PrivateDns,
        SettingsRoute.DataSaver,
        SettingsRoute.UnrestrictedData,
        SettingsRoute.MobileSims,
        is SettingsRoute.MobileNetworkDetail,
        is SettingsRoute.ApnList,
        is SettingsRoute.ApnEdit,
        -> SettingsDomain.NETWORK_DETAIL
        SettingsRoute.Bluetooth -> SettingsDomain.BLUETOOTH
        SettingsRoute.Cast,
        SettingsRoute.Printing,
        is SettingsRoute.PrintServiceDetail,
        SettingsRoute.Nfc,
        -> SettingsDomain.CONNECTED_DETAIL
        SettingsRoute.Apps -> SettingsDomain.APPS
        SettingsRoute.AllApps,
        is SettingsRoute.AppInfo,
        is SettingsRoute.AppStorage,
        is SettingsRoute.AppDataUsage,
        is SettingsRoute.AppBattery,
        is SettingsRoute.AppOpenByDefault,
        is SettingsRoute.AppLanguage,
        SettingsRoute.UnusedApps,
        SettingsRoute.SpecialAccess,
        is SettingsRoute.SpecialAccessList,
        is SettingsRoute.SpecialAccessDetail,
        -> SettingsDomain.APPS_DETAIL
        SettingsRoute.Notifications,
        SettingsRoute.AppNotifications,
        -> SettingsDomain.NOTIFICATIONS
        is SettingsRoute.AppNotificationDetail,
        is SettingsRoute.ChannelNotificationDetail,
        SettingsRoute.NotificationHistory,
        SettingsRoute.Conversations,
        SettingsRoute.Bubbles,
        is SettingsRoute.AppBubblesDetail,
        SettingsRoute.LockScreenNotifications,
        -> SettingsDomain.NOTIFICATIONS_DETAIL
        SettingsRoute.DND -> SettingsDomain.DND
        SettingsRoute.DndPeople,
        SettingsRoute.DndApps,
        is SettingsRoute.DndAppChannels,
        SettingsRoute.DndAlarms,
        SettingsRoute.DndSchedules,
        is SettingsRoute.DndScheduleDetail,
        SettingsRoute.DndDuration,
        SettingsRoute.DndDisplayOptions,
        -> SettingsDomain.DND_DETAIL
        SettingsRoute.Battery,
        SettingsRoute.BatteryUsage,
        -> SettingsDomain.BATTERY
        SettingsRoute.BatterySaver -> SettingsDomain.BATTERY_DETAIL
        SettingsRoute.Storage -> SettingsDomain.STORAGE
        SettingsRoute.StorageTrash -> SettingsDomain.STORAGE_DETAIL
        SettingsRoute.Sound,
        SettingsRoute.SoundThemePicker,
        -> SettingsDomain.SOUND
        SettingsRoute.Display,
        SettingsRoute.DisplayText,
        -> SettingsDomain.DISPLAY
        SettingsRoute.NightLight,
        SettingsRoute.ScreenTimeout,
        -> SettingsDomain.DISPLAY_DETAIL
        SettingsRoute.Wallpaper -> SettingsDomain.WALLPAPER
        SettingsRoute.Accessibility -> SettingsDomain.ACCESSIBILITY
        SettingsRoute.AccessibilityColorMotion,
        SettingsRoute.AccessibilityColorCorrection,
        SettingsRoute.AccessibilityColorInversion,
        SettingsRoute.AccessibilityMagnification,
        SettingsRoute.AccessibilityTiming,
        SettingsRoute.AccessibilityCaptions,
        SettingsRoute.AccessibilityAudio,
        SettingsRoute.AccessibilityShortcuts,
        is SettingsRoute.AccessibilityServiceDetail,
        -> SettingsDomain.ACCESSIBILITY_DETAIL
        SettingsRoute.Security -> SettingsDomain.SECURITY
        SettingsRoute.Lock -> SettingsDomain.LOCK
        is SettingsRoute.MoreSecurityPrivacy,
        is SettingsRoute.TrustedCredentials,
        SettingsRoute.DeviceAdmins,
        SettingsRoute.AppPinning,
        SettingsRoute.TrustAgents,
        SettingsRoute.PrivacyDashboard,
        SettingsRoute.Backup,
        -> SettingsDomain.SECURITY_DETAIL
        is SettingsRoute.ConfirmCredential,
        is SettingsRoute.ScreenLock,
        is SettingsRoute.ChoosePinPassword,
        is SettingsRoute.ChoosePattern,
        SettingsRoute.FingerprintSettings,
        is SettingsRoute.FingerprintEnroll,
        -> SettingsDomain.CREDENTIAL_DETAIL
        SettingsRoute.Location -> SettingsDomain.LOCATION
        SettingsRoute.LocationRecentAccess,
        SettingsRoute.LocationServices,
        -> SettingsDomain.LOCATION_DETAIL
        SettingsRoute.Safety -> SettingsDomain.SAFETY
        SettingsRoute.EmergencySos -> SettingsDomain.SAFETY_DETAIL
        SettingsRoute.Passwords -> SettingsDomain.PASSWORDS
        SettingsRoute.CredentialProviders,
        SettingsRoute.AddAccount,
        is SettingsRoute.AccountDetail,
        -> SettingsDomain.PASSWORDS_DETAIL
        SettingsRoute.Wellbeing -> SettingsDomain.WELLBEING
        SettingsRoute.System -> SettingsDomain.SYSTEM
        SettingsRoute.MultipleUsers,
        is SettingsRoute.UserDetail,
        -> SettingsDomain.SYSTEM_DETAIL
        SettingsRoute.DeveloperOptions,
        SettingsRoute.WirelessDebugging,
        SettingsRoute.ResetOptions,
        SettingsRoute.UsbPreferences,
        -> SettingsDomain.DEVELOPER_DETAIL
        SettingsRoute.Languages -> SettingsDomain.LANGUAGES
        SettingsRoute.SystemLanguages,
        SettingsRoute.AddLanguage,
        SettingsRoute.AppLanguagesList,
        SettingsRoute.RegionalPreferences,
        SettingsRoute.VoiceInput,
        SettingsRoute.TextToSpeech,
        -> SettingsDomain.LANGUAGES_DETAIL
        SettingsRoute.Keyboard -> SettingsDomain.KEYBOARD
        SettingsRoute.ManageKeyboards -> SettingsDomain.KEYBOARD_DETAIL
        SettingsRoute.Gestures -> SettingsDomain.GESTURES
        SettingsRoute.SystemNavigation,
        SettingsRoute.PowerButtonHold,
        -> SettingsDomain.GESTURES_DETAIL
        SettingsRoute.DateTime -> SettingsDomain.DATE_TIME
        SettingsRoute.DateTimeManual,
        SettingsRoute.TimeZonePicker,
        -> SettingsDomain.DATE_TIME_DETAIL
        SettingsRoute.About -> SettingsDomain.ABOUT
        SettingsRoute.Hardware -> SettingsDomain.HARDWARE
        SettingsRoute.Search -> SettingsDomain.SEARCH
        SettingsRoute.Erase,
        SettingsRoute.Licences,
        -> null
    }

    /** Exact Settings provider keys observed while on [domain]. */
    fun settingKeysForDomain(domain: SettingsDomain?): DomainSettingKeys = when (domain) {
        SettingsDomain.MAIN_SUMMARY -> DomainSettingKeys(
            system = setOf(
                Settings.System.SCREEN_OFF_TIMEOUT,
                Settings.System.VIBRATE_WHEN_RINGING,
            ),
            secure = setOf(
                AospSettingsTargets.SECURE_CREDENTIAL_SERVICE,
                AospSettingsTargets.SECURE_CREDENTIAL_SERVICE_PRIMARY,
                Settings.Secure.LOCATION_MODE,
            ),
            global = setOf(
                Settings.Global.AIRPLANE_MODE_ON,
                Settings.Global.DEVICE_NAME,
                "mobile_data",
            ),
        )
        SettingsDomain.QUICK_SETTINGS -> DomainSettingKeys(
            system = setOf(Settings.System.SCREEN_BRIGHTNESS),
            global = setOf(Settings.Global.AIRPLANE_MODE_ON, "zen_mode"),
        )
        SettingsDomain.NETWORK, SettingsDomain.NETWORK_DETAIL -> DomainSettingKeys(
            global = setOf(
                Settings.Global.AIRPLANE_MODE_ON,
                "private_dns_mode",
                "private_dns_specifier",
                "wifi_networks_available_notification_on",
                "wifi_wakeup_enabled",
                "mobile_data",
            ),
        )
        SettingsDomain.BLUETOOTH, SettingsDomain.CONNECTED_DETAIL -> DomainSettingKeys(
            secure = setOf(
                "nearby_sharing_component",
                Settings.Secure.DISABLED_PRINT_SERVICES,
            ),
            global = setOf("wifi_display_on"),
        )
        SettingsDomain.NOTIFICATIONS, SettingsDomain.NOTIFICATIONS_DETAIL -> DomainSettingKeys(
            system = setOf("screen_flash_notification"),
            secure = setOf(
                "lock_screen_show_notifications",
                "lock_screen_allow_private_notifications",
                "lock_screen_show_silent_notifications",
                "lock_screen_show_only_unseen_notifications",
                "show_notification_snooze",
                "notification_badging",
                "notification_show_silent_icons",
                "notification_bubbles",
                "notification_history_enabled",
                "zen_duration",
            ),
            global = setOf("zen_mode"),
        )
        SettingsDomain.DND, SettingsDomain.DND_DETAIL -> DomainSettingKeys(
            secure = setOf("zen_duration"),
            global = setOf("zen_mode"),
        )
        SettingsDomain.BATTERY, SettingsDomain.BATTERY_DETAIL -> DomainSettingKeys(
            system = setOf("status_bar_show_battery_percent"),
            global = setOf(
                Settings.Global.LOW_POWER_MODE,
                "low_power_trigger_level",
                "low_power_sticky_auto_disable_enabled",
                "adaptive_battery_management_enabled",
            ),
        )
        SettingsDomain.STORAGE, SettingsDomain.STORAGE_DETAIL -> DomainSettingKeys(
            secure = setOf(Settings.Secure.AUTOMATIC_STORAGE_MANAGER_ENABLED),
        )
        SettingsDomain.SOUND -> DomainSettingKeys(
            system = setOf(
                Settings.System.VIBRATE_WHEN_RINGING,
                "ring_vibration_intensity",
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                AospHapticsContract.SYS_HAPTIC_FEEDBACK_INTENSITY,
                Settings.System.DTMF_TONE_WHEN_DIALING,
                "lockscreen_sounds_enabled",
                Settings.System.SOUND_EFFECTS_ENABLED,
                Settings.System.RINGTONE,
                Settings.System.NOTIFICATION_SOUND,
                Settings.System.ALARM_ALERT,
            ),
            secure = setOf("charging_sounds_enabled"),
            global = setOf("zen_mode"),
        )
        SettingsDomain.DISPLAY, SettingsDomain.DISPLAY_DETAIL -> DomainSettingKeys(
            system = setOf(
                Settings.System.SCREEN_BRIGHTNESS,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_OFF_TIMEOUT,
                Settings.System.FONT_SCALE,
                Settings.System.ACCELEROMETER_ROTATION,
                "peak_refresh_rate",
            ),
            secure = setOf(
                AospDisplayColorContract.SECURE_DISPLAY_WHITE_BALANCE_ENABLED,
                AospDisplayColorContract.SECURE_NIGHT_DISPLAY_ACTIVATED,
                "night_display_auto_mode",
                "night_display_color_temperature",
                "night_display_custom_start_time",
                "night_display_custom_end_time",
                Settings.Secure.DOUBLE_TAP_TO_WAKE,
                Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
                "doze_pulse_on_pick_up",
                "font_weight_adjustment",
                "high_text_contrast_enabled",
                "ui_night_mode",
                "lock_screen_allow_private_notifications",
            ),
        )
        SettingsDomain.ACCESSIBILITY, SettingsDomain.ACCESSIBILITY_DETAIL -> DomainSettingKeys(
            system = setOf(
                "master_mono",
                "master_balance",
                "screen_flash_notification",
                "camera_flash_notification",
            ),
            secure = setOf(
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                Settings.Secure.INCALL_POWER_BUTTON_BEHAVIOR,
                "accessibility_display_daltonizer_enabled",
                "accessibility_display_daltonizer",
                "accessibility_display_inversion_enabled",
                "accessibility_display_magnification_enabled",
                "accessibility_captioning_enabled",
                "long_press_timeout",
                "accessibility_interactive_ui_timeout_ms",
                "accessibility_autoclick_enabled",
                "accessibility_button_targets",
            ),
            global = setOf(
                Settings.Global.ANIMATOR_DURATION_SCALE,
                Settings.Global.WINDOW_ANIMATION_SCALE,
                Settings.Global.TRANSITION_ANIMATION_SCALE,
            ),
        )
        SettingsDomain.SECURITY,
        SettingsDomain.LOCK,
        SettingsDomain.SECURITY_DETAIL,
        SettingsDomain.CREDENTIAL_DETAIL,
        -> DomainSettingKeys(
            system = setOf(Settings.System.TEXT_SHOW_PASSWORD),
            secure = setOf(
                Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT,
                "clipboard_show_access_notifications",
                "fingerprint_keyguard_enabled",
                "fingerprint_app_enabled",
                "screen_off_udfps_enabled",
                "lock_to_app_enabled",
                AospSettingsTargets.SECURE_CREDENTIAL_SERVICE,
                AospSettingsTargets.SECURE_CREDENTIAL_SERVICE_PRIMARY,
                "backup_enabled",
            ),
        )
        SettingsDomain.LOCATION, SettingsDomain.LOCATION_DETAIL -> DomainSettingKeys(
            secure = setOf(
                Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_SHOW_SYSTEM_OPS,
            ),
            global = setOf("wifi_scan_always_enabled", "ble_scan_always_enabled"),
        )
        SettingsDomain.SAFETY, SettingsDomain.SAFETY_DETAIL -> DomainSettingKeys(
            secure = setOf(
                "emergency_gesture_enabled",
                "emergency_gesture_sound_enabled",
                "emergency_number_override",
            ),
        )
        SettingsDomain.PASSWORDS, SettingsDomain.PASSWORDS_DETAIL -> DomainSettingKeys(
            secure = setOf(
                AospSettingsTargets.SECURE_CREDENTIAL_SERVICE,
                AospSettingsTargets.SECURE_CREDENTIAL_SERVICE_PRIMARY,
                "autofill_service",
            ),
        )
        SettingsDomain.WELLBEING -> DomainSettingKeys(
            global = setOf("zen_mode"),
        )
        SettingsDomain.SYSTEM, SettingsDomain.SYSTEM_DETAIL, SettingsDomain.DEVELOPER_DETAIL -> DomainSettingKeys(
            secure = setOf(
                VibeKeyboardSettingsContract.SECURE_LANGUAGES,
                "backup_enabled",
            ),
            global = setOf(
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                Settings.Global.ADB_ENABLED,
                "adb_wifi_enabled",
                Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
                "ota_disable_automatic_update",
                "wifi_scan_throttle_enabled",
                "tether_offload_disabled",
                Settings.Global.WINDOW_ANIMATION_SCALE,
                Settings.Global.TRANSITION_ANIMATION_SCALE,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                "cached_apps_freezer",
            ),
        )
        SettingsDomain.LANGUAGES, SettingsDomain.LANGUAGES_DETAIL -> DomainSettingKeys(
            system = setOf(Settings.System.LOCALE_PREFERENCES),
            secure = setOf(
                Settings.Secure.VOICE_RECOGNITION_SERVICE,
                Settings.Secure.TTS_DEFAULT_SYNTH,
                Settings.Secure.TTS_DEFAULT_RATE,
            ),
        )
        SettingsDomain.KEYBOARD, SettingsDomain.KEYBOARD_DETAIL -> DomainSettingKeys(
            system = setOf(
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                Settings.System.SOUND_EFFECTS_ENABLED,
            ),
            secure = setOf(
                VibeKeyboardSettingsContract.SECURE_LANGUAGES,
                VibeKeyboardSettingsContract.SECURE_WORD_SUGGESTIONS,
                VibeKeyboardSettingsContract.SECURE_CLIPBOARD_HISTORY,
                Settings.Secure.ENABLED_INPUT_METHODS,
                Settings.Secure.DEFAULT_INPUT_METHOD,
            ),
        )
        SettingsDomain.GESTURES, SettingsDomain.GESTURES_DETAIL -> DomainSettingKeys(
            secure = setOf(
                Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
                "doze_pulse_on_pick_up",
                "camera_double_tap_power_gesture_disabled",
                "one_handed_mode_enabled",
                "navigation_mode",
                "back_gesture_inset_scale_left",
                "back_gesture_inset_scale_right",
            ),
            global = setOf(Settings.Global.POWER_BUTTON_LONG_PRESS),
        )
        SettingsDomain.DATE_TIME, SettingsDomain.DATE_TIME_DETAIL -> DomainSettingKeys(
            system = setOf(Settings.System.TIME_12_24),
            global = setOf(Settings.Global.AUTO_TIME, Settings.Global.AUTO_TIME_ZONE),
        )
        SettingsDomain.ABOUT -> DomainSettingKeys(
            global = setOf(
                Settings.Global.DEVICE_NAME,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            ),
        )
        SettingsDomain.SEARCH -> DomainSettingKeys(
            global = setOf(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
        )
        SettingsDomain.APPS,
        SettingsDomain.APPS_DETAIL,
        SettingsDomain.WALLPAPER,
        SettingsDomain.HARDWARE,
        null,
        -> DomainSettingKeys()
    }

    /** Maps a changed setting [Uri] while on [SettingsRoute.Main] to the exact [MainSummarySlice]. */
    fun mainSliceForSettingUri(uri: Uri?): MainSummarySlice? {
        val key = uri?.lastPathSegment ?: return null
        return when (key) {
            Settings.System.SCREEN_OFF_TIMEOUT -> MainSummarySlice.DISPLAY
            Settings.System.VIBRATE_WHEN_RINGING -> MainSummarySlice.SOUND
            AospSettingsTargets.SECURE_CREDENTIAL_SERVICE,
            AospSettingsTargets.SECURE_CREDENTIAL_SERVICE_PRIMARY,
            -> MainSummarySlice.PASSWORDS_ACCOUNT
            Settings.Secure.LOCATION_MODE -> MainSummarySlice.LOCATION
            Settings.Global.AIRPLANE_MODE_ON,
            "mobile_data",
            -> MainSummarySlice.NETWORK
            Settings.Global.DEVICE_NAME -> MainSummarySlice.ABOUT
            else -> null
        }
    }

    /** Broadcast actions relevant only to [domain]. */
    @Suppress("DEPRECATION")
    fun broadcastActionsForDomain(domain: SettingsDomain?): Set<String> = when (domain) {
        SettingsDomain.MAIN_SUMMARY -> setOf(
            Intent.ACTION_AIRPLANE_MODE_CHANGED,
            Intent.ACTION_BATTERY_CHANGED,
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
            WifiManager.WIFI_STATE_CHANGED_ACTION,
            WifiManager.NETWORK_STATE_CHANGED_ACTION,
            BluetoothAdapter.ACTION_STATE_CHANGED,
            BluetoothDevice.ACTION_BOND_STATE_CHANGED,
            AudioManager.VOLUME_CHANGED_ACTION,
            LocationManager.MODE_CHANGED_ACTION,
        )
        SettingsDomain.QUICK_SETTINGS -> setOf(
            Intent.ACTION_AIRPLANE_MODE_CHANGED,
            Intent.ACTION_BATTERY_CHANGED,
            WifiManager.WIFI_STATE_CHANGED_ACTION,
            WifiManager.NETWORK_STATE_CHANGED_ACTION,
            BluetoothAdapter.ACTION_STATE_CHANGED,
            AudioManager.VOLUME_CHANGED_ACTION,
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
        )
        SettingsDomain.NETWORK, SettingsDomain.NETWORK_DETAIL -> setOf(
            Intent.ACTION_AIRPLANE_MODE_CHANGED,
            WifiManager.WIFI_STATE_CHANGED_ACTION,
            WifiManager.WIFI_AP_STATE_CHANGED_ACTION,
            WifiManager.NETWORK_STATE_CHANGED_ACTION,
            WifiManager.SCAN_RESULTS_AVAILABLE_ACTION,
        )
        SettingsDomain.BLUETOOTH, SettingsDomain.CONNECTED_DETAIL -> setOf(
            BluetoothAdapter.ACTION_STATE_CHANGED,
            BluetoothAdapter.ACTION_DISCOVERY_STARTED,
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED,
            BluetoothDevice.ACTION_FOUND,
            BluetoothDevice.ACTION_BOND_STATE_CHANGED,
            NfcAdapter.ACTION_ADAPTER_STATE_CHANGED,
            DisplayManager.ACTION_WIFI_DISPLAY_STATUS_CHANGED,
            UsbManager.ACTION_USB_STATE,
        )
        SettingsDomain.BATTERY, SettingsDomain.BATTERY_DETAIL -> setOf(
            Intent.ACTION_BATTERY_CHANGED,
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
        )
        SettingsDomain.SOUND -> setOf(
            AudioManager.VOLUME_CHANGED_ACTION,
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
        )
        SettingsDomain.NOTIFICATIONS,
        SettingsDomain.NOTIFICATIONS_DETAIL,
        SettingsDomain.DND,
        SettingsDomain.DND_DETAIL,
        SettingsDomain.WELLBEING,
        -> setOf(
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
            NotificationManager.ACTION_NOTIFICATION_POLICY_CHANGED,
        )
        SettingsDomain.LOCATION, SettingsDomain.LOCATION_DETAIL -> setOf(
            LocationManager.MODE_CHANGED_ACTION,
        )
        SettingsDomain.LANGUAGES, SettingsDomain.LANGUAGES_DETAIL -> setOf(
            Intent.ACTION_LOCALE_CHANGED,
        )
        SettingsDomain.DATE_TIME, SettingsDomain.DATE_TIME_DETAIL -> setOf(
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
        SettingsDomain.ABOUT -> setOf(
            Intent.ACTION_BATTERY_CHANGED,
        )
        SettingsDomain.DEVELOPER_DETAIL -> setOf(
            UsbManager.ACTION_USB_STATE,
        )
        else -> emptySet()
    }

    fun needsPackageReceiver(domain: SettingsDomain?): Boolean = when (domain) {
        SettingsDomain.MAIN_SUMMARY,
        SettingsDomain.APPS,
        SettingsDomain.APPS_DETAIL,
        SettingsDomain.NOTIFICATIONS,
        SettingsDomain.NOTIFICATIONS_DETAIL,
        SettingsDomain.HARDWARE,
        SettingsDomain.SEARCH,
        SettingsDomain.ACCESSIBILITY,
        SettingsDomain.ACCESSIBILITY_DETAIL,
        SettingsDomain.PASSWORDS,
        SettingsDomain.PASSWORDS_DETAIL,
        SettingsDomain.DEVELOPER_DETAIL,
        -> true
        else -> false
    }

    fun needsTetheringObserver(route: SettingsRoute): Boolean = when (route) {
        SettingsRoute.Network,
        SettingsRoute.HotspotTethering,
        SettingsRoute.WifiHotspot,
        -> true
        else -> false
    }

    fun needsAdbWirelessReceiver(route: SettingsRoute): Boolean = when (route) {
        SettingsRoute.DeveloperOptions,
        SettingsRoute.WirelessDebugging,
        -> true
        else -> false
    }
}
