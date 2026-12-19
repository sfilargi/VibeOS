/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.annotation.SuppressLint
import android.accounts.AccountManager
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.display.DisplayManager
import android.hardware.fingerprint.FingerprintManager
import android.location.LocationManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Uri
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.LocaleList
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.SystemProperties
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import android.util.Log
import android.view.Display
import android.view.inputmethod.InputMethodManager
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Explicit intent builders for reaching AOSP `com.android.settings` and device companion
 * screens from RamsSettings. Every AOSP Settings intent explicitly pins `com.android.settings`
 * so it can never loop back to `org.vibeos.settings`.
 */
object SettingsIntents {
    fun moreSettingsIntent(): Intent = Intent(AospSettingsTargets.ACTION_AOSP_SETTINGS)
        .setComponent(
            ComponentName(
                AospSettingsTargets.PKG_AOSP_SETTINGS,
                AospSettingsTargets.ACT_HOMEPAGE,
            ),
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun moreSettingsFallbackIntent(): Intent = Intent(AospSettingsTargets.ACTION_AOSP_SETTINGS)
        .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun screenColorTemperatureIntent(): Intent =
        Intent(OplusDisplayCctContract.ACTION_SCREEN_COLOR_TEMPERATURE)
            .setComponent(
                ComponentName(
                    AospSettingsTargets.PKG_AOSP_SETTINGS,
                    OplusDisplayCctContract.ACTIVITY_SCREEN_COLOR_TEMPERATURE,
                ),
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun screenColorTemperatureFallbackIntent(): Intent =
        Intent(AospSettingsTargets.ACTION_DISPLAY_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .putExtra(
                AospSettingsTargets.EXTRA_FRAGMENT_ARG_KEY,
                OplusDisplayCctContract.PREF_KEY_SCREEN_COLOR_TEMPERATURE,
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun plusKeyIntent(): Intent = Intent(MacanHardwareKeys.ACTION_PLUS_KEY_SETTINGS)
        .setPackage(MacanHardwareKeys.PKG_PLUS_KEY)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun plusKeyFallbackIntent(): Intent = Intent()
        .setComponent(
            ComponentName(
                MacanHardwareKeys.PKG_PLUS_KEY,
                MacanHardwareKeys.ACT_PLUS_KEY_SETTINGS,
            ),
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun credentialProviderSettingsIntent(): Intent = Intent()
        .setComponent(
            ComponentName(
                AospSettingsTargets.PKG_AOSP_SETTINGS,
                AospSettingsTargets.ACT_ACCOUNT_DASHBOARD,
            ),
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun credentialProviderSettingsFallbackIntent(): Intent =
        Intent(AospSettingsTargets.ACTION_SYNC_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun wifiSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIFI_SETTINGS)
            .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Live Android platform controller backing [RamsSettings].
 *
 * Reads and writes real AOSP 17 system settings, hardware managers, RamsKeyboard
 * Settings.Secure sync keys, and OnePlus 15R (`macan`) companion hardware keys.
 */
class SettingsRepository(private val context: Context) {

    private val cr = context.contentResolver
    private val pm = context.packageManager

    private val displayManager: DisplayManager? =
        context.getSystemService(DisplayManager::class.java)
    private val audioManager: AudioManager? =
        context.getSystemService(AudioManager::class.java)
    private val notificationManager: NotificationManager? =
        context.getSystemService(NotificationManager::class.java)
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)
    private val wifiManager: WifiManager? =
        context.getSystemService(WifiManager::class.java)
    private val telephonyManager: TelephonyManager? =
        context.getSystemService(TelephonyManager::class.java)
    private val subscriptionManager: SubscriptionManager? =
        context.getSystemService(SubscriptionManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
    private val keyguardManager: KeyguardManager? =
        context.getSystemService(KeyguardManager::class.java)
    private val fingerprintManager: FingerprintManager? =
        context.getSystemService(FingerprintManager::class.java)
    private val inputMethodManager: InputMethodManager? =
        context.getSystemService(InputMethodManager::class.java)
    private val userManager: UserManager? =
        context.getSystemService(UserManager::class.java)
    private val locationManager: LocationManager? =
        context.getSystemService(LocationManager::class.java)
    private val powerManager: PowerManager? =
        context.getSystemService(PowerManager::class.java)
    private val accountManager: AccountManager? =
        context.getSystemService(AccountManager::class.java)

    private val discoveredBluetooth = LinkedHashMap<String, BluetoothDeviceEntry>()

    private fun currentUserId(): Int = try {
        ActivityManager.getCurrentUser()
    } catch (_: Throwable) {
        UserHandle.myUserId()
    }

    private fun isLinearBrightness(): Boolean =
        SystemProperties.getBoolean(SettingsLogic.PROP_BRIGHTNESS_LINEAR, false)

    private fun isOplusCctEnabled(): Boolean =
        SystemProperties.getBoolean(OplusDisplayCctContract.PROP_OPLUS_CCT, false)

    fun recordDiscoveredBluetoothDevice(device: BluetoothDevice) {
        val address = device.address ?: return
        @SuppressLint("MissingPermission")
        val name = try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        } ?: return
        @SuppressLint("MissingPermission")
        val bonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        if (!bonded) {
            discoveredBluetooth[address] = BluetoothDeviceEntry(
                address = address,
                name = name,
                paired = false,
                connected = false,
            )
        }
    }

    fun clearDiscoveredBluetooth() {
        discoveredBluetooth.clear()
    }

    fun readState(wifiScanning: Boolean = false, wifiError: String? = null): SettingsUiState {
        val userId = currentUserId()

        // Display
        val linear = isLinearBrightness()
        val brightnessFloat = try {
            displayManager?.getBrightness(Display.DEFAULT_DISPLAY)
                ?: Float.NaN.also { Log.e(TAG, "DisplayManager unavailable while reading brightness") }
        } catch (e: Throwable) {
            Log.e(TAG, "DisplayManager.getBrightness failed", e)
            Float.NaN
        }
        val brightnessPercent = if (!brightnessFloat.isNaN()) {
            SettingsLogic.brightnessFloatToPercent(brightnessFloat, linear = linear)
        } else {
            0
        }
        val autoBrightness = Settings.System.getIntForUser(
            cr,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            userId,
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        val hasOplusCct = isOplusCctEnabled()
        // Owner decision (r19-display-cct): Adaptive tone defaults ON (1) when unset.
        val adaptiveToneOn = Settings.System.getIntForUser(
            cr,
            OplusDisplayCctContract.SYS_ADAPTIVE_TONE,
            1,
            userId,
        ) == 1
        val nightLightOn = Settings.Secure.getIntForUser(
            cr,
            OplusDisplayCctContract.SECURE_NIGHT_DISPLAY_ACTIVATED,
            0,
            userId,
        ) == 1
        val displayLevel = Settings.System.getFloatForUser(
            cr,
            OplusDisplayCctContract.SYS_DISPLAY_LEVEL,
            OplusDisplayCctContract.LEVEL_DEFAULT,
            userId,
        )
        val eyeprotectRgb = Settings.System.getStringForUser(
            cr,
            OplusDisplayCctContract.SYS_EYEPROTECT_RGB,
            userId,
        )
        val colorTempSummary = OplusDisplayCctContract.colorTemperatureSummary(
            nightLightOn = nightLightOn,
            adaptiveToneOn = adaptiveToneOn,
            displayLevel = displayLevel,
            eyeprotectRgb = eyeprotectRgb,
        )
        val screenOffMs = Settings.System.getIntForUser(
            cr,
            Settings.System.SCREEN_OFF_TIMEOUT,
            60_000,
            userId,
        )
        val fontScale = Settings.System.getFloatForUser(
            cr,
            Settings.System.FONT_SCALE,
            1.0f,
            userId,
        )
        val autoRotateOn = Settings.System.getIntForUser(
            cr,
            Settings.System.ACCELEROMETER_ROTATION,
            0,
            userId,
        ) != 0
        val peakRefresh = Settings.System.getFloatForUser(
            cr,
            "peak_refresh_rate",
            120f,
            userId,
        )
        val smoothDisplayOn = peakRefresh > 65f
        // Pixel's "Tap to check phone": AOSP DOZE_TAP_SCREEN_GESTURE, default
        // config_dozeTapGestureEnabled as AmbientDisplayConfiguration.tapGestureEnabled reads it.
        val tapToCheckOn = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
            if (context.resources.getBoolean(
                    com.android.internal.R.bool.config_dozeTapGestureEnabled)) 1 else 0,
            userId,
        ) != 0
        val liftToCheckOn = Settings.Secure.getIntForUser(
            cr,
            "doze_pulse_on_pick_up",
            1,
            userId,
        ) != 0
        val boldTextOn = Settings.Secure.getIntForUser(
            cr,
            "font_weight_adjustment",
            0,
            userId,
        ) > 0
        val highContrastOn = Settings.Secure.getIntForUser(
            cr,
            "high_text_contrast_enabled",
            0,
            userId,
        ) != 0

        // Sound & Silence
        val ringPct = readStreamPercent(AudioManager.STREAM_RING)
        val mediaPct = readStreamPercent(AudioManager.STREAM_MUSIC)
        val callPct = readStreamPercent(AudioManager.STREAM_VOICE_CALL)
        val alarmPct = readStreamPercent(AudioManager.STREAM_ALARM)
        val vibrateOn = Settings.System.getIntForUser(
            cr,
            Settings.System.VIBRATE_WHEN_RINGING,
            1,
            userId,
        ) != 0
        val touchFeedbackOn = Settings.System.getIntForUser(
            cr,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
            userId,
        ) != 0
        val dialPadTonesOn = Settings.System.getIntForUser(
            cr,
            Settings.System.DTMF_TONE_WHEN_DIALING,
            1,
            userId,
        ) != 0
        val screenLockSoundOn = Settings.System.getIntForUser(
            cr,
            "lockscreen_sounds_enabled",
            0,
            userId,
        ) != 0
        val chargingSoundsOn = Settings.Secure.getIntForUser(
            cr,
            "charging_sounds_enabled",
            1,
            userId,
        ) != 0
        val keySoundsOn = Settings.System.getIntForUser(
            cr,
            Settings.System.SOUND_EFFECTS_ENABLED,
            0,
            userId,
        ) != 0
        val silenceOn = readSilenceOn()
        val flightModeOn = Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) != 0

        // Keyboard
        val (enOn, elOn) = RamsKeyboardSettingsContract.parseEnabledLanguages(
            Settings.Secure.getStringForUser(
                cr,
                RamsKeyboardSettingsContract.SECURE_LANGUAGES,
                userId,
            ),
        )
        val wordSuggestionsOn = Settings.Secure.getIntForUser(
            cr,
            RamsKeyboardSettingsContract.SECURE_WORD_SUGGESTIONS,
            1,
            userId,
        ) != 0
        val clipboardHistoryOn = Settings.Secure.getIntForUser(
            cr,
            RamsKeyboardSettingsContract.SECURE_CLIPBOARD_HISTORY,
            1,
            userId,
        ) != 0

        // Lock and PIN
        val lockAfterMs = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT,
            0,
            userId,
        )
        val deviceSecure = try {
            keyguardManager?.isDeviceSecure(userId) ?: false
        } catch (_: Throwable) {
            false
        }
        val (hasFp, fpCount) = readFingerprintInfo(userId)
        val credentialProviderSummary = readCredentialProviderSummary(userId)

        // About, Battery, Storage, Apps, Notifications, Security, Location, Passwords, System
        val about = readAboutState()
        val internet = readInternetState(wifiScanning = wifiScanning, wifiError = wifiError)
        val bluetooth = readBluetoothState()
        val hardware = readMacanHardwareState(userId)
        val apps = readAppsState()
        val notifications = readNotificationsState(userId, apps.recentApps)
        val battery = readBatteryState(userId)
        val storage = readStorageState()
        val security = readSecurityState(userId, deviceSecure, hasFp, fpCount, about.securityPatch)
        val location = readLocationState()
        val passwords = readPasswordsState(userId, credentialProviderSummary)
        val accessibility = readAccessibilityState(userId)
        val gestures = readGesturesState(userId, tapToCheckOn, liftToCheckOn)
        val languages = readLanguagesState()
        val dateTime = readDateTimeState(userId)
        val account = readAccountBannerState(passwords)

        return SettingsUiState(
            silenceOn = silenceOn,
            flightModeOn = flightModeOn,
            account = account,
            display = DisplayState(
                brightnessPercent = brightnessPercent,
                autoBrightness = autoBrightness,
                adaptiveToneOn = adaptiveToneOn,
                colorTemperatureSummary = colorTempSummary,
                screenOffChoice = SettingsLogic.screenOffChoiceForTimeoutMs(screenOffMs),
                textSizeChoice = SettingsLogic.textSizeChoiceForFontScale(fontScale),
                fontSizePercent = SettingsLogic.fontScaleToPercent(fontScale),
                displaySizePercent = 50,
                darkThemeOn = true,
                nightLightOn = nightLightOn,
                lockScreenSummary = if (notifications.sensitiveOnLockScreen) "Show all content" else "Hide sensitive content",
                tapToCheckOn = tapToCheckOn,
                liftToCheckOn = liftToCheckOn,
                autoRotateOn = autoRotateOn,
                smoothDisplayOn = smoothDisplayOn,
                boldTextOn = boldTextOn,
                highContrastTextOn = highContrastOn,
                outlineButtonsOn = true,
                showAutoBrightness = true,
                showOplusColorControls = hasOplusCct,
            ),
            sound = SoundState(
                ringingPercent = ringPct,
                mediaPercent = mediaPct,
                callPercent = callPct,
                alarmsPercent = alarmPct,
                vibrateOn = vibrateOn,
                touchFeedbackOn = touchFeedbackOn,
                dialPadTonesOn = dialPadTonesOn,
                screenLockSoundOn = screenLockSoundOn,
                chargingSoundsOn = chargingSoundsOn,
                keySoundsOn = keySoundsOn,
                phoneRingtoneName = readRingtoneTitle(RingtoneManager.TYPE_RINGTONE),
                notificationSoundName = readRingtoneTitle(RingtoneManager.TYPE_NOTIFICATION),
                alarmSoundName = readRingtoneTitle(RingtoneManager.TYPE_ALARM),
            ),
            keyboard = KeyboardUiState(
                englishOn = enOn,
                greekOn = elOn,
                wordSuggestionsOn = wordSuggestionsOn,
                clipboardHistoryOn = clipboardHistoryOn,
                soundOnKeypressOn = keySoundsOn,
                hapticOnKeypressOn = touchFeedbackOn,
                showClipboardHistoryRow = true,
            ),
            lock = LockState(
                lockAfterChoice = SettingsLogic.lockAfterChoiceForMs(lockAfterMs),
                pinSummary = if (deviceSecure) "PIN or lock set" else "Not set up",
                hasFingerprintHardware = hasFp,
                fingerprintEnrolledCount = fpCount,
                showFingerprintRow = hasFp,
                credentialProviderSummary = credentialProviderSummary,
                showPasswordsAndPasskeysRow = true,
            ),
            about = about,
            internet = internet,
            bluetooth = bluetooth,
            apps = apps,
            notifications = notifications,
            battery = battery,
            storage = storage,
            security = security,
            location = location,
            passwords = passwords,
            accessibility = accessibility,
            gestures = gestures,
            languages = languages,
            dateTime = dateTime,
            hardware = hardware,
            showHardwareRow = hardware.available,
            showMoreSettingsRow = true,
        )
    }

    // --- Display & Sound & System Toggles ---

    fun setBrightnessPercent(percent: Int): Boolean {
        val dm = displayManager
        if (dm == null) {
            Log.e(TAG, "DisplayManager unavailable; cannot set brightness")
            return false
        }
        val value = SettingsLogic.percentToBrightnessFloat(percent, linear = isLinearBrightness())
        return try {
            dm.setBrightness(Display.DEFAULT_DISPLAY, value)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "DisplayManager.setBrightness failed for percent=$percent (float=$value)", e)
            false
        }
    }

    fun setAutoBrightness(enabled: Boolean) {
        val mode = if (enabled) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
        Settings.System.putIntForUser(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, mode, currentUserId())
    }

    fun setAdaptiveTone(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            OplusDisplayCctContract.SYS_ADAPTIVE_TONE,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun launchScreenColorTemperature(): Boolean =
        startActivitySafe(SettingsIntents.screenColorTemperatureIntent()) ||
            startActivitySafe(SettingsIntents.screenColorTemperatureFallbackIntent())

    fun launchMoreSettings(): Boolean =
        startActivitySafe(SettingsIntents.moreSettingsIntent()) ||
            startActivitySafe(SettingsIntents.moreSettingsFallbackIntent())

    fun launchCredentialProviderSettings(): Boolean =
        startActivitySafe(SettingsIntents.credentialProviderSettingsIntent()) ||
            startActivitySafe(SettingsIntents.credentialProviderSettingsFallbackIntent())

    fun launchPlusKeySettings(): Boolean =
        startActivitySafe(SettingsIntents.plusKeyIntent()) ||
            startActivitySafe(SettingsIntents.plusKeyFallbackIntent())

    fun setScreenOffChoice(choiceIndex: Int) {
        val ms = SettingsLogic.SCREEN_OFF_MS.getOrElse(choiceIndex) { 60_000 }
        Settings.System.putIntForUser(cr, Settings.System.SCREEN_OFF_TIMEOUT, ms, currentUserId())
    }

    fun setTextSizeChoice(choiceIndex: Int) {
        val scale = SettingsLogic.TEXT_SIZE_SCALES.getOrElse(choiceIndex) { 1.0f }
        Settings.System.putFloatForUser(cr, Settings.System.FONT_SCALE, scale, currentUserId())
    }

    fun setStreamPercent(stream: Int, percent: Int) {
        val am = audioManager ?: return
        val minIdx = try {
            am.getStreamMinVolume(stream)
        } catch (_: Throwable) {
            0
        }
        val maxIdx = am.getStreamMaxVolume(stream)
        val idx = SettingsLogic.percentToVolumeIndex(percent, minIdx, maxIdx)
        am.setStreamVolume(stream, idx, 0)
    }

    fun setVibrateOn(enabled: Boolean) {
        val userId = currentUserId()
        Settings.System.putIntForUser(
            cr,
            Settings.System.VIBRATE_WHEN_RINGING,
            if (enabled) 1 else 0,
            userId,
        )
        Settings.System.putIntForUser(
            cr,
            "ring_vibration_intensity",
            if (enabled) 2 else 0,
            userId,
        )
    }

    fun setKeySoundsOn(enabled: Boolean) {
        val userId = currentUserId()
        val v = if (enabled) 1 else 0
        Settings.System.putIntForUser(cr, Settings.System.SOUND_EFFECTS_ENABLED, v, userId)
        Settings.System.putIntForUser(cr, Settings.System.DTMF_TONE_WHEN_DIALING, v, userId)
    }

    fun setSilenceOn(enabled: Boolean): Boolean {
        val nm = notificationManager
        if (nm == null) {
            Log.e(TAG, "NotificationManager unavailable; cannot set zen mode")
            return false
        }
        val zen = if (enabled) {
            Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS
        } else {
            Settings.Global.ZEN_MODE_OFF
        }
        return try {
            nm.setZenMode(zen, null, TAG, true)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "NotificationManager.setZenMode failed for enabled=$enabled (zen=$zen)", e)
            false
        }
    }

    fun setFlightModeOn(enabled: Boolean): Boolean {
        val cm = connectivityManager
        if (cm == null) {
            Log.e(TAG, "ConnectivityManager unavailable; cannot set airplane mode")
            return false
        }
        return try {
            cm.setAirplaneMode(enabled)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "ConnectivityManager.setAirplaneMode failed for enabled=$enabled", e)
            false
        }
    }

    // --- Keyboard ---

    fun setKeyboardLanguageEnabled(code: String, enabled: Boolean): Boolean {
        val userId = currentUserId()
        val (curEn, curEl) = RamsKeyboardSettingsContract.parseEnabledLanguages(
            Settings.Secure.getStringForUser(cr, RamsKeyboardSettingsContract.SECURE_LANGUAGES, userId),
        )
        val next = RamsKeyboardSettingsContract.toggleLanguage(curEn, curEl, code, enabled)
            ?: return false
        val encoded = RamsKeyboardSettingsContract.encodeEnabledLanguages(next.first, next.second)
        Settings.Secure.putStringForUser(
            cr,
            RamsKeyboardSettingsContract.SECURE_LANGUAGES,
            encoded,
            userId,
        )
        syncRamsKeyboardSubtypes(next.first, next.second, userId)
        return true
    }

    fun setWordSuggestionsOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            RamsKeyboardSettingsContract.SECURE_WORD_SUGGESTIONS,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setClipboardHistoryOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            RamsKeyboardSettingsContract.SECURE_CLIPBOARD_HISTORY,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    private fun syncRamsKeyboardSubtypes(english: Boolean, greek: Boolean, userId: Int) {
        val imm = inputMethodManager ?: return
        val ramsInfo = try {
            imm.inputMethodList.firstOrNull { it.packageName == RamsKeyboardSettingsContract.IME_PACKAGE }
        } catch (_: Throwable) {
            null
        } ?: return

        val wantedSubtypes = mutableListOf<Int>()
        for (i in 0 until ramsInfo.subtypeCount) {
            val subtype = ramsInfo.getSubtypeAt(i)
            val locale = subtype.locale.lowercase()
            if ((english && locale.startsWith("en")) || (greek && locale.startsWith("el"))) {
                wantedSubtypes.add(subtype.hashCode())
            }
        }
        if (wantedSubtypes.isEmpty()) return

        val existing = Settings.Secure.getStringForUser(
            cr,
            Settings.Secure.ENABLED_INPUT_METHODS,
            userId,
        ).orEmpty()
        val imeId = ramsInfo.id
        val newEntry = buildString {
            append(imeId)
            for (hash in wantedSubtypes) {
                append(';').append(hash)
            }
        }
        val entries = existing.split(':').filter { it.isNotBlank() }.toMutableList()
        val idx = entries.indexOfFirst { it.substringBefore(';') == imeId }
        if (idx >= 0) {
            entries[idx] = newEntry
        } else {
            entries.add(newEntry)
        }
        Settings.Secure.putStringForUser(
            cr,
            Settings.Secure.ENABLED_INPUT_METHODS,
            entries.joinToString(":"),
            userId,
        )
    }

    // --- Lock & PIN & Factory Reset ---

    fun setLockAfterChoice(choiceIndex: Int) {
        val ms = SettingsLogic.LOCK_AFTER_MS.getOrElse(choiceIndex) { 0 }
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT,
            ms,
            currentUserId(),
        )
    }

    fun launchChangePin(): Boolean {
        val intent = Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(intent) || startActivitySafe(
            Intent().setComponent(
                ComponentName("com.android.settings", "com.android.settings.password.ChooseLockGeneric"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun launchFingerprintEnroll(): Boolean {
        val intent = Intent(Settings.ACTION_BIOMETRIC_ENROLL)
            .putExtra(
                Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(intent) || startActivitySafe(
            Intent().setComponent(
                ComponentName(
                    "com.android.settings",
                    "com.android.settings.biometrics.fingerprint.FingerprintSettings",
                ),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun launchSystemUpdate(): Boolean = startActivitySafe(
        Intent("android.settings.SYSTEM_UPDATE_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchSystemLicenses(): Boolean = startActivitySafe(
        Intent("android.settings.LICENSE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun isAdminUser(): Boolean = try {
        userManager?.isAdminUser == true
    } catch (_: Throwable) {
        false
    }

    fun canErasePhone(): Boolean {
        val um = userManager ?: return false
        return try {
            um.isAdminUser && !um.hasUserRestriction(UserManager.DISALLOW_FACTORY_RESET)
        } catch (_: Throwable) {
            false
        }
    }

    fun isDeviceSecure(): Boolean = try {
        keyguardManager?.isDeviceSecure == true
    } catch (_: Throwable) {
        false
    }

    @Suppress("DEPRECATION")
    fun createConfirmEraseCredentialIntent(): Intent? {
        val km = keyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent(
            "Erase phone",
            "Confirm your screen lock to erase everything on this phone.",
        )
    }

    fun erasePhone(): Boolean {
        if (!canErasePhone()) {
            Log.w(TAG, "Refusing factory reset: non-admin user or DISALLOW_FACTORY_RESET active")
            return false
        }
        val intent = Intent(Intent.ACTION_FACTORY_RESET).apply {
            setPackage("android")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(Intent.EXTRA_REASON, "RamsSettings.ErasePhone")
            putExtra(Intent.EXTRA_WIPE_EXTERNAL_STORAGE, true)
            putExtra(Intent.EXTRA_WIPE_ESIMS, false)
        }
        context.sendBroadcast(intent)
        return true
    }

    // --- Internet & Wi-Fi ---

    @Suppress("DEPRECATION")
    fun setWifiEnabled(enabled: Boolean) {
        try {
            wifiManager?.isWifiEnabled = enabled
        } catch (e: Throwable) {
            Log.w(TAG, "WifiManager.setWifiEnabled failed", e)
        }
    }

    @Suppress("DEPRECATION")
    fun startWifiScan(): Boolean = try {
        wifiManager?.startScan() ?: false
    } catch (_: Throwable) {
        false
    }

    @Suppress("DEPRECATION")
    fun connectSavedWifi(networkId: Int, onResult: (Boolean) -> Unit) {
        val wm = wifiManager
        if (wm == null) {
            Log.e(TAG, "WifiManager unavailable; cannot connect saved networkId=$networkId")
            onResult(false)
            return
        }
        try {
            wm.connect(
                networkId,
                object : WifiManager.ActionListener {
                    override fun onSuccess() = onResult(true)
                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "WifiManager.connect(networkId=$networkId) failed: reason=$reason")
                        onResult(false)
                    }
                },
            )
        } catch (e: Throwable) {
            Log.e(TAG, "WifiManager.connect(networkId=$networkId) threw", e)
            onResult(false)
        }
    }

    fun launchWifiSettings(): Boolean = startActivitySafe(SettingsIntents.wifiSettingsIntent())

    @Suppress("DEPRECATION")
    fun connectWifi(
        ssid: String,
        password: String?,
        securityTypes: List<Int>,
        onResult: (Boolean) -> Unit,
    ) {
        val wm = wifiManager
        if (wm == null) {
            Log.e(TAG, "WifiManager unavailable; cannot connect to $ssid")
            onResult(false)
            return
        }
        val authKind = WifiSecuritySupport.classify(
            securityTypes = securityTypes,
            wpa3SaeSupported = runCatching { wm.isWpa3SaeSupported }.getOrDefault(true),
            enhancedOpenSupported = runCatching { wm.isEnhancedOpenSupported }.getOrDefault(true),
        )
        if (WifiSecuritySupport.isEnterprise(authKind)) {
            Log.w(TAG, "Enterprise (EAP) Wi-Fi network $ssid must be configured via AOSP Wi-Fi settings")
            onResult(false)
            return
        }
        val config = buildWifiConfiguration(ssid, password, authKind)
        if (config == null) {
            Log.w(TAG, "Invalid credentials for Wi-Fi network $ssid (authKind=$authKind)")
            onResult(false)
            return
        }
        try {
            wm.connect(
                config,
                object : WifiManager.ActionListener {
                    override fun onSuccess() = onResult(true)
                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "WifiManager.connect failed for $ssid (authKind=$authKind): reason=$reason")
                        onResult(false)
                    }
                },
            )
            // For OWE transition networks, also save an OPEN config matching StandardWifiEntry.
            if (authKind == WifiSecuritySupport.AuthKind.OWE_TRANSITION) {
                val openConfig = WifiConfiguration().apply {
                    SSID = WifiSecuritySupport.quoteWifiString(ssid)
                    setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
                }
                wm.save(openConfig, null)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "WifiManager.connect threw for $ssid (authKind=$authKind)", e)
            onResult(false)
        }
    }

    @Suppress("DEPRECATION")
    fun buildWifiConfiguration(
        ssid: String,
        password: String?,
        authKind: WifiSecuritySupport.AuthKind,
    ): WifiConfiguration? {
        if (WifiSecuritySupport.isEnterprise(authKind)) return null
        val pass = password.orEmpty()
        if (WifiSecuritySupport.requiresPassword(authKind) &&
            !WifiSecuritySupport.isPasswordValid(authKind, pass)
        ) {
            return null
        }
        val config = WifiConfiguration()
        config.SSID = WifiSecuritySupport.quoteWifiString(ssid)
        when (authKind) {
            WifiSecuritySupport.AuthKind.OPEN -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
            }
            WifiSecuritySupport.AuthKind.OWE,
            WifiSecuritySupport.AuthKind.OWE_TRANSITION -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_OWE)
            }
            WifiSecuritySupport.AuthKind.SAE -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                config.preSharedKey = WifiSecuritySupport.quoteWifiString(pass)
            }
            WifiSecuritySupport.AuthKind.PSK,
            WifiSecuritySupport.AuthKind.PSK_SAE_TRANSITION -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK)
                config.preSharedKey = if (WifiSecuritySupport.isPskHexKey(pass)) {
                    pass
                } else {
                    WifiSecuritySupport.quoteWifiString(pass)
                }
            }
            WifiSecuritySupport.AuthKind.WEP -> {
                config.setSecurityParams(WifiConfiguration.SECURITY_TYPE_WEP)
                config.wepKeys[0] = if (WifiSecuritySupport.isWepHexKey(pass)) {
                    pass
                } else {
                    WifiSecuritySupport.quoteWifiString(pass)
                }
                config.wepTxKeyIndex = 0
            }
            WifiSecuritySupport.AuthKind.ENTERPRISE -> return null
        }
        return config
    }

    @Suppress("DEPRECATION")
    private fun wifiConfigurationSecurityFamily(config: WifiConfiguration): String {
        val km = config.allowedKeyManagement
        if (km.get(WifiConfiguration.KeyMgmt.WPA_EAP) ||
            km.get(WifiConfiguration.KeyMgmt.IEEE8021X) ||
            km.get(WifiConfiguration.KeyMgmt.SUITE_B_192) ||
            km.get(WifiConfiguration.KeyMgmt.WPA_EAP_SHA256) ||
            km.get(WifiConfiguration.KeyMgmt.WAPI_CERT) ||
            km.get(WifiConfiguration.KeyMgmt.OSEN)
        ) {
            return WifiSecuritySupport.FAMILY_EAP
        }
        if (km.get(WifiConfiguration.KeyMgmt.SAE) ||
            km.get(WifiConfiguration.KeyMgmt.WPA_PSK) ||
            km.get(WifiConfiguration.KeyMgmt.WPA2_PSK) ||
            km.get(WifiConfiguration.KeyMgmt.WPA_PSK_SHA256) ||
            km.get(WifiConfiguration.KeyMgmt.WAPI_PSK)
        ) {
            return WifiSecuritySupport.FAMILY_PSK_SAE
        }
        if (config.wepKeys?.any { !it.isNullOrEmpty() } == true) {
            return WifiSecuritySupport.FAMILY_WEP
        }
        return WifiSecuritySupport.FAMILY_OPEN_OWE
    }

    @Suppress("DEPRECATION")
    fun forgetWifi(ssid: String) {
        val wm = wifiManager ?: return
        try {
            val quoted = "\"$ssid\""
            val match = wm.configuredNetworks?.firstOrNull { it.SSID == quoted || it.SSID == ssid }
            if (match != null) {
                wm.forget(match.networkId, null)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "WifiManager.forget failed for $ssid", e)
        }
    }

    fun setMobileDataEnabled(enabled: Boolean) {
        try {
            telephonyManager?.setDataEnabledForReason(
                TelephonyManager.DATA_ENABLED_REASON_USER,
                enabled,
            )
        } catch (e: Throwable) {
            Log.w(TAG, "TelephonyManager.setDataEnabledForReason failed", e)
        }
    }

    fun launchEsimManager(): Boolean = startActivitySafe(
        Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun launchMoreNetworkSettings(): Boolean = startActivitySafe(
        Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    // --- Bluetooth ---

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun setBluetoothEnabled(enabled: Boolean) {
        val adapter = bluetoothAdapter ?: return
        try {
            if (enabled) adapter.enable() else adapter.disable()
        } catch (e: Throwable) {
            Log.w(TAG, "Bluetooth toggle failed", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun startBluetoothDiscovery() {
        val adapter = bluetoothAdapter ?: return
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            discoveredBluetooth.clear()
            adapter.startDiscovery()
        } catch (e: Throwable) {
            Log.w(TAG, "Bluetooth discovery failed", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun pairBluetoothDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.getRemoteDevice(address).createBond()
        } catch (e: Throwable) {
            Log.w(TAG, "Bluetooth createBond failed for $address", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun forgetBluetoothDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        try {
            adapter.getRemoteDevice(address).removeBond()
        } catch (e: Throwable) {
            Log.w(TAG, "Bluetooth removeBond failed for $address", e)
        }
    }

    // --- OnePlus 15R (macan) Hardware ---

    fun setChargeLimitOn(enabled: Boolean) {
        if (!isAdminUser()) return
        Settings.System.putIntForUser(
            cr,
            MacanHardwareKeys.SYS_LIMIT_SWITCH,
            if (enabled) 1 else 0,
            UserHandle.USER_SYSTEM,
        )
        if (enabled) {
            val cur = Settings.System.getIntForUser(
                cr,
                MacanHardwareKeys.SYS_LIMIT_LEVEL,
                -1,
                UserHandle.USER_SYSTEM,
            )
            if (cur !in 50..100) {
                Settings.System.putIntForUser(
                    cr,
                    MacanHardwareKeys.SYS_LIMIT_LEVEL,
                    MacanHardwareKeys.DEFAULT_CHARGE_LIMIT_LEVEL,
                    UserHandle.USER_SYSTEM,
                )
            }
        }
    }

    fun setBypassChargingOn(enabled: Boolean) {
        if (!isAdminUser()) return
        Settings.System.putIntForUser(
            cr,
            MacanHardwareKeys.SYS_BYPASS_STATE,
            if (enabled) 1 else 0,
            UserHandle.USER_SYSTEM,
        )
    }

    fun setOtgOn(enabled: Boolean) {
        if (!isAdminUser()) return
        Settings.Global.putInt(cr, MacanHardwareKeys.GLOBAL_OTG, if (enabled) 1 else 0)
    }

    /** Pixel's "Tap to check phone" (AOSP TapScreenGesturePreferenceController). */
    fun setTapToCheckOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setDoubleTapWakeOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            MacanHardwareKeys.SECURE_DOUBLE_TAP_TO_WAKE,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setGloveModeOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            MacanHardwareKeys.SECURE_GLOVE_MODE,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setRainTouchOn(enabled: Boolean) {
        if (!isAdminUser()) return
        Settings.Global.putInt(
            cr,
            MacanHardwareKeys.GLOBAL_RAINSTORM_SWITCH,
            if (enabled) 1 else 0,
        )
    }

    fun setRaiseToWakeOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            MacanHardwareKeys.SECURE_WAKE_UP_AROUSE,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setVolumeKeyCameraOn(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            MacanHardwareKeys.SECURE_VOLUME_KEY_CAMERA,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setTouchHapticsOn(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            MacanHardwareKeys.SYS_HAPTIC_FEEDBACK_ENABLED,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setTouchStrengthPercent(percent: Int) {
        val raw = MacanHardwareKeys.percentToTouchStrength(percent)
        Settings.System.putIntForUser(
            cr,
            MacanHardwareKeys.SYS_TOUCH_STRENGTH,
            raw,
            currentUserId(),
        )
    }

    fun setMultiSoundsOn(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            MacanHardwareKeys.SYS_MULTI_SOUNDS_PLAY,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setRingBtOnlyOn(enabled: Boolean) {
        if (!isAdminUser()) return
        Settings.Global.putInt(
            cr,
            MacanHardwareKeys.GLOBAL_RING_BT_ONLY,
            if (enabled) 1 else 0,
        )
    }

    fun setMuteOnCallOn(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            MacanHardwareKeys.SYS_MUTE_ON_CALL,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setNfcActiveSe(se: String) {
        if (!isAdminUser()) return
        Settings.Global.putInt(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_ACTIVE_BY_USER, 1)
        Settings.Global.putString(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_ACTIVE, se)
    }

    fun launchComponent(pkg: String, cls: String): Boolean = startActivitySafe(
        Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    // --- Internal Readers ---

    private fun readStreamPercent(stream: Int): Int {
        val am = audioManager ?: return 0
        val minIdx = try {
            am.getStreamMinVolume(stream)
        } catch (_: Throwable) {
            0
        }
        val maxIdx = am.getStreamMaxVolume(stream)
        val curIdx = am.getStreamVolume(stream)
        return SettingsLogic.volumeIndexToPercent(curIdx, minIdx, maxIdx)
    }

    private fun readSilenceOn(): Boolean {
        val zen = Settings.Global.getInt(cr, "zen_mode", Settings.Global.ZEN_MODE_OFF)
        if (zen != Settings.Global.ZEN_MODE_OFF) return true
        val filter = try {
            notificationManager?.currentInterruptionFilter
                ?: NotificationManager.INTERRUPTION_FILTER_ALL
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read NotificationManager.currentInterruptionFilter", e)
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        return filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    @Suppress("DEPRECATION")
    private fun readFingerprintInfo(userId: Int): Pair<Boolean, Int> {
        val fm = fingerprintManager ?: return Pair(false, 0)
        return try {
            val hasHw = fm.isHardwareDetected
            val count = if (hasHw) fm.getEnrolledFingerprints(userId)?.size ?: 0 else 0
            Pair(hasHw, count)
        } catch (_: Throwable) {
            Pair(false, 0)
        }
    }

    @SuppressLint("MissingPermission")
    private fun readAboutState(): AboutState {
        val deviceName = Settings.Global.getString(cr, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "VibeOS"
        val modelName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "VibeOS"
        val osVersion = SettingsLogic.formatOsVersion(
            vibeosVersion = SystemProperties.get(SettingsLogic.PROP_VIBEOS_VERSION, ""),
            incremental = Build.VERSION.INCREMENTAL,
        )
        val androidVersion = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "17"
        val phoneNumber = readOwnPhoneNumber()
        val patch = Build.VERSION.SECURITY_PATCH?.takeIf { it.isNotBlank() }.orEmpty()
        val buildNumber = Build.DISPLAY?.takeIf { it.isNotBlank() }.orEmpty()
        val software = if (patch.isNotEmpty()) "VibeOS, $patch" else "VibeOS"

        var totalGb = 128
        val storage = try {
            val stat = StatFs(Environment.getDataDirectory().path)
            totalGb = (stat.totalBytes / 1_000_000_000.0).roundToInt().coerceAtLeast(1)
            SettingsLogic.formatStorage(stat.availableBytes, stat.totalBytes)
        } catch (_: Throwable) {
            "Unknown"
        }

        val batterySticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        val battery = if (batterySticky != null) {
            val level = batterySticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batterySticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else null
            val status = batterySticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            SettingsLogic.formatBattery(pct, charging)
        } else {
            "Unknown"
        }

        return AboutState(
            deviceName = deviceName,
            modelName = modelName,
            osVersion = osVersion,
            phoneNumber = phoneNumber,
            androidVersion = androidVersion,
            securityPatch = patch,
            buildNumber = buildNumber,
            ipAddress = readLocalIpv4(),
            wifiMacAddress = "Randomized",
            uptime = SettingsLogic.formatUptime(SystemClock.elapsedRealtime()),
            totalStorageGb = totalGb,
            emergencySummary = "Not set up",
            softwareVersion = software,
            aboutRowSummary = deviceName,
            storageSummary = storage,
            batterySummary = battery,
            showProductionRows = true,
            canErasePhone = canErasePhone(),
        )
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readOwnPhoneNumber(): String {
        val sm = subscriptionManager
        val tm = telephonyManager
        if (sm == null && tm == null) {
            Log.w(TAG, "Telephony services unavailable while reading own phone number")
            return "Unknown"
        }
        return try {
            val subs = sm?.activeSubscriptionInfoList.orEmpty()
            var hadError = false
            for (sub in subs) {
                val num = try {
                    sm?.getPhoneNumber(sub.subscriptionId)
                } catch (e: Throwable) {
                    Log.w(TAG, "SubscriptionManager.getPhoneNumber failed for subId=${sub.subscriptionId}", e)
                    hadError = true
                    null
                }
                if (!num.isNullOrBlank()) return num
            }
            val line1 = try {
                tm?.line1Number
            } catch (e: Throwable) {
                Log.w(TAG, "TelephonyManager.getLine1Number failed", e)
                hadError = true
                null
            }
            if (!line1.isNullOrBlank()) return line1
            if (hadError || sm == null) return "Unknown"
            if (subs.isNotEmpty()) return "Number not stored on SIM"
            "No SIM"
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read own phone number", e)
            "Unknown"
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readInternetState(wifiScanning: Boolean, wifiError: String?): InternetState {
        val wm = wifiManager
        val wifiEnabled = try {
            wm?.isWifiEnabled ?: false
        } catch (_: Throwable) {
            false
        }
        val connectedSsid = if (wifiEnabled) {
            try {
                wm?.connectionInfo?.ssid
                    ?.removeSurrounding("\"")
                    ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val savedBySsidAndFamily = LinkedHashMap<Pair<String, String>, Int>()
        val savedBySsid = LinkedHashMap<String, Int>()
        if (wifiEnabled) {
            try {
                for (cfg in wm?.configuredNetworks.orEmpty()) {
                    val ssid = cfg.SSID?.removeSurrounding("\"")?.takeIf { it.isNotBlank() } ?: continue
                    if (cfg.networkId < 0) continue
                    val family = wifiConfigurationSecurityFamily(cfg)
                    savedBySsidAndFamily.putIfAbsent(ssid to family, cfg.networkId)
                    savedBySsid.putIfAbsent(ssid, cfg.networkId)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to read configured Wi-Fi networks", e)
            }
        }

        val networks = if (wifiEnabled) {
            try {
                val typesBySsid = LinkedHashMap<String, LinkedHashSet<Int>>()
                val bestLevelBySsid = LinkedHashMap<String, Int>()
                for (sr in wm?.scanResults.orEmpty()) {
                    val ssid = sr.SSID?.takeIf { it.isNotBlank() } ?: continue
                    val types = typesBySsid.getOrPut(ssid) { LinkedHashSet() }
                    for (t in sr.securityTypes) {
                        types.add(t)
                    }
                    val prevLevel = bestLevelBySsid[ssid]
                    if (prevLevel == null || sr.level > prevLevel) {
                        bestLevelBySsid[ssid] = sr.level
                    }
                }
                val wpa3SaeSupported = runCatching { wm?.isWpa3SaeSupported == true }.getOrDefault(true)
                val enhancedOpenSupported =
                    runCatching { wm?.isEnhancedOpenSupported == true }.getOrDefault(true)
                val bestBySsid = LinkedHashMap<String, WifiNetworkEntry>()
                for ((ssid, typesSet) in typesBySsid) {
                    val typesList = typesSet.toList()
                    val authKind = WifiSecuritySupport.classify(
                        securityTypes = typesList,
                        wpa3SaeSupported = wpa3SaeSupported,
                        enhancedOpenSupported = enhancedOpenSupported,
                    )
                    val family = WifiSecuritySupport.securityFamily(authKind)
                    val savedId = savedBySsidAndFamily[ssid to family]
                    val secured = WifiSecuritySupport.requiresPassword(authKind) ||
                        WifiSecuritySupport.isEnterprise(authKind)
                    bestBySsid[ssid] = WifiNetworkEntry(
                        ssid = ssid,
                        secured = secured,
                        connected = ssid == connectedSsid,
                        saved = savedId != null,
                        levelDbm = bestLevelBySsid[ssid] ?: -100,
                        securityTypes = typesList,
                        savedNetworkId = savedId,
                    )
                }
                if (connectedSsid != null && connectedSsid !in bestBySsid) {
                    val connectedSavedId = savedBySsid[connectedSsid]
                    bestBySsid[connectedSsid] = WifiNetworkEntry(
                        ssid = connectedSsid,
                        secured = true,
                        connected = true,
                        saved = connectedSavedId != null,
                        levelDbm = 0,
                        savedNetworkId = connectedSavedId,
                    )
                }
                bestBySsid.values.sortedWith(
                    compareByDescending<WifiNetworkEntry> { it.connected }
                        .thenByDescending { it.saved }
                        .thenByDescending { it.levelDbm }
                        .thenBy { it.ssid.lowercase() },
                )
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to read Wi-Fi scan results", e)
                emptyList()
            }
        } else {
            emptyList()
        }

        val mobileDataEnabled = try {
            telephonyManager?.isDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER)
                ?: false
        } catch (_: Throwable) {
            false
        }
        val simSummary = readSimSummary()
        val hasEsimManager = canResolve(Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS))
        val hasEsimSwitch = isPackageInstalled(MacanHardwareKeys.PKG_ESIM_SWITCH)
        val esimSlotSummary = readEsimSlotSummary()

        val privateDnsMode = Settings.Global.getString(cr, "private_dns_mode")
        val privateDnsSpec = Settings.Global.getString(cr, "private_dns_specifier")
        val privateDnsSummary = SettingsLogic.privateDnsLabel(privateDnsMode, privateDnsSpec)

        return InternetState(
            wifiEnabled = wifiEnabled,
            connectedSsid = connectedSsid,
            wifiNetworks = networks,
            savedNetworkCount = savedBySsid.size,
            wifiScanning = wifiScanning,
            mobileDataEnabled = mobileDataEnabled,
            simSummary = simSummary,
            carrierDetail = simSummary,
            privateDnsSummary = privateDnsSummary,
            hasEsimManager = hasEsimManager,
            hasEsimSwitch = hasEsimSwitch,
            esimSlotSummary = esimSlotSummary,
            wifiError = wifiError,
        )
    }

    @SuppressLint("MissingPermission")
    private fun readSimSummary(): String {
        val sm = subscriptionManager
        if (sm == null) {
            Log.w(TAG, "SubscriptionManager unavailable while reading SIM summary")
            return "Unknown"
        }
        return try {
            val subs = sm.activeSubscriptionInfoList.orEmpty()
            if (subs.isEmpty()) {
                "No SIM"
            } else {
                subs.joinToString(" · ") { sub ->
                    val name = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                        ?: sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "SIM ${sub.simSlotIndex + 1}"
                    if (sub.isEmbedded) "$name (eSIM)" else name
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read SIM summary", e)
            "Unknown"
        }
    }

    private fun readEsimSlotSummary(): String {
        val status = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_ESIM_SWITCH_STATUS,
            MacanHardwareKeys.GPIO_ESIM,
            UserHandle.USER_SYSTEM,
        )
        return if (status == MacanHardwareKeys.GPIO_PSIM2) {
            "Physical SIM 2 active on slot 2"
        } else {
            "eSIM active on slot 2"
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBluetoothState(): BluetoothState {
        val adapter = bluetoothAdapter ?: return BluetoothState()
        val enabled = try {
            adapter.isEnabled
        } catch (_: Throwable) {
            false
        }
        if (!enabled) return BluetoothState(enabled = false)

        val paired = try {
            adapter.bondedDevices.orEmpty().map { dev ->
                val name = dev.name?.takeIf { it.isNotBlank() } ?: dev.address
                val connected = try {
                    dev.isConnected
                } catch (_: Throwable) {
                    false
                }
                BluetoothDeviceEntry(
                    address = dev.address,
                    name = name,
                    paired = true,
                    connected = connected,
                )
            }.sortedWith(
                compareByDescending<BluetoothDeviceEntry> { it.connected }
                    .thenBy { it.name.lowercase() },
            )
        } catch (_: Throwable) {
            emptyList()
        }
        val pairedAddresses = paired.map { it.address }.toSet()
        val available = discoveredBluetooth.values
            .filterNot { it.address in pairedAddresses }
            .sortedBy { it.name.lowercase() }
        val discovering = try {
            adapter.isDiscovering
        } catch (_: Throwable) {
            false
        }
        val nfcEnabled = try {
            NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
        } catch (_: Throwable) {
            false
        }
        return BluetoothState(
            enabled = true,
            discovering = discovering,
            pairedDevices = paired,
            availableDevices = available,
            nfcEnabled = nfcEnabled,
        )
    }

    private fun readMacanHardwareState(userId: Int): MacanHardwareState {
        if (!isAdminUser()) return MacanHardwareState(available = false)
        val hasCharging = isPackageInstalled(MacanHardwareKeys.PKG_CHARGING)
        val hasTouch = isPackageInstalled(MacanHardwareKeys.PKG_TOUCH)
        val hasFp = isPackageInstalled(MacanHardwareKeys.PKG_FP)
        val hasHaptics = isPackageInstalled(MacanHardwareKeys.PKG_HAPTICS)
        val hasAudio = isPackageInstalled(MacanHardwareKeys.PKG_AUDIO)
        val hasNfcSe = isPackageInstalled(MacanHardwareKeys.PKG_NFC_SE)
        val hasEsimSwitch = isPackageInstalled(MacanHardwareKeys.PKG_ESIM_SWITCH)
        val hasPlusKey = isPackageInstalled(MacanHardwareKeys.PKG_PLUS_KEY)
        val available = hasCharging || hasTouch || hasFp || hasHaptics ||
            hasAudio || hasNfcSe || hasEsimSwitch || hasPlusKey
        if (!available) return MacanHardwareState(available = false)

        val limitOn = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_LIMIT_SWITCH,
            1,
            UserHandle.USER_SYSTEM,
        ) == 1
        val limitLevel = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_LIMIT_LEVEL,
            MacanHardwareKeys.DEFAULT_CHARGE_LIMIT_LEVEL,
            UserHandle.USER_SYSTEM,
        ).coerceIn(50, 100)
        val bypassOn = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_BYPASS_STATE,
            0,
            UserHandle.USER_SYSTEM,
        ) == 1
        val otgOn = Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_OTG, 0) == 1

        val doubleTapOn = Settings.Secure.getIntForUser(
            cr,
            MacanHardwareKeys.SECURE_DOUBLE_TAP_TO_WAKE,
            1,
            userId,
        ) != 0
        val gloveOn = Settings.Secure.getIntForUser(
            cr,
            MacanHardwareKeys.SECURE_GLOVE_MODE,
            0,
            userId,
        ) != 0
        val rainOn = Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_RAINSTORM_SWITCH, 0) != 0
        val raiseOn = Settings.Secure.getIntForUser(
            cr,
            MacanHardwareKeys.SECURE_WAKE_UP_AROUSE,
            0,
            userId,
        ) != 0
        val volumeCamOn = Settings.Secure.getIntForUser(
            cr,
            MacanHardwareKeys.SECURE_VOLUME_KEY_CAMERA,
            0,
            userId,
        ) != 0

        val touchHapticsOn = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_HAPTIC_FEEDBACK_ENABLED,
            1,
            userId,
        ) != 0
        val touchStrengthRaw = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_TOUCH_STRENGTH,
            MacanHardwareKeys.HAPTICS_DEFAULT_TOUCH,
            userId,
        )

        val multiSoundsOn = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_MULTI_SOUNDS_PLAY,
            0,
            userId,
        ) != 0
        val ringBtOnlyOn = Settings.Global.getInt(
            cr,
            MacanHardwareKeys.GLOBAL_RING_BT_ONLY,
            0,
        ) != 0
        val muteOnCallOn = Settings.System.getIntForUser(
            cr,
            MacanHardwareKeys.SYS_MUTE_ON_CALL,
            1,
            userId,
        ) != 0

        val nfcList = MacanHardwareKeys.parseSeList(
            Settings.Global.getString(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_LIST),
        )
        val nfcActive = Settings.Global.getString(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_ACTIVE)
            ?.takeIf { it in nfcList } ?: nfcList.first()
        val plusKeyState = Settings.System.getStringForUser(
            cr,
            MacanHardwareKeys.SYS_PLUS_KEY_STATE,
            userId,
        )
        val plusKeyCameraMode = Settings.System.getStringForUser(
            cr,
            MacanHardwareKeys.SYS_PLUS_KEY_CAMERA_MODE,
            userId,
        )

        return MacanHardwareState(
            available = true,
            hasCharging = hasCharging,
            chargeLimitOn = limitOn,
            chargeLimitLevel = limitLevel,
            bypassChargingOn = bypassOn,
            otgOn = otgOn,
            hasTouch = hasTouch,
            doubleTapWakeOn = doubleTapOn,
            gloveModeOn = gloveOn,
            rainTouchOn = rainOn,
            raiseToWakeOn = raiseOn,
            hasFingerprintPower = hasFp,
            volumeKeyCameraOn = volumeCamOn,
            hasHaptics = hasHaptics,
            touchHapticsOn = touchHapticsOn,
            touchStrengthPercent = MacanHardwareKeys.touchStrengthToPercent(touchStrengthRaw),
            hasAudio = hasAudio,
            multiSoundsOn = multiSoundsOn,
            ringBtOnlyOn = ringBtOnlyOn,
            muteOnCallOn = muteOnCallOn,
            hasNfcSe = hasNfcSe,
            nfcSeOptions = nfcList,
            nfcActiveSe = nfcActive,
            hasEsimSwitch = hasEsimSwitch,
            esimSlotSummary = readEsimSlotSummary(),
            hasPlusKey = hasPlusKey,
            plusKeySummary = MacanHardwareKeys.plusKeySummary(plusKeyState, plusKeyCameraMode),
        )
    }

    private fun readCredentialProviderSummary(userId: Int): String {
        val primaryRaw = Settings.Secure.getStringForUser(
            cr,
            AospSettingsTargets.SECURE_CREDENTIAL_SERVICE_PRIMARY,
            userId,
        )
        val enabledRaw = Settings.Secure.getStringForUser(
            cr,
            AospSettingsTargets.SECURE_CREDENTIAL_SERVICE,
            userId,
        )
        val enabledPkgs = AospSettingsTargets.parseCredentialProviderPackages(enabledRaw)
        val primaryPkg = AospSettingsTargets.parsePrimaryCredentialProviderPackage(primaryRaw)
            ?: enabledPkgs.firstOrNull()
        val primaryLabel = primaryPkg?.let { resolveAppLabel(it) }
        val totalCount = (enabledPkgs + listOfNotNull(primaryPkg)).distinct().size
        return AospSettingsTargets.credentialProviderSummary(primaryLabel, totalCount)
    }

    // --- Additional v5 Settings Readers & Writers ---

    fun setNightLight(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            OplusDisplayCctContract.SECURE_NIGHT_DISPLAY_ACTIVATED,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setAutoRotate(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            Settings.System.ACCELEROMETER_ROTATION,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setSmoothDisplay(enabled: Boolean) {
        Settings.System.putFloatForUser(
            cr,
            "peak_refresh_rate",
            if (enabled) 120f else 60f,
            currentUserId(),
        )
    }

    fun setLiftToCheck(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "doze_pulse_on_pick_up",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setFontSizePercent(percent: Int) {
        val scale = SettingsLogic.percentToFontScale(percent)
        Settings.System.putFloatForUser(cr, Settings.System.FONT_SCALE, scale, currentUserId())
    }

    fun setBoldText(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "font_weight_adjustment",
            if (enabled) 300 else 0,
            currentUserId(),
        )
    }

    fun setHighContrastText(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "high_text_contrast_enabled",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun resetDisplayTextSettings() {
        val userId = currentUserId()
        Settings.System.putFloatForUser(cr, Settings.System.FONT_SCALE, 1.0f, userId)
        Settings.Secure.putIntForUser(cr, "font_weight_adjustment", 0, userId)
        Settings.Secure.putIntForUser(cr, "high_text_contrast_enabled", 0, userId)
    }

    fun setDialPadTones(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            Settings.System.DTMF_TONE_WHEN_DIALING,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setScreenLockSound(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            "lockscreen_sounds_enabled",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setChargingSounds(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "charging_sounds_enabled",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setSensitiveNotifications(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "lock_screen_allow_private_notifications",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setAllowNotificationSnoozing(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "show_notification_snooze",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setNotificationDot(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "notification_badging",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setHideSilentNotifications(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "notification_show_silent_icons",
            if (enabled) 0 else 1,
            currentUserId(),
        )
    }

    fun setFlashNotifications(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            "screen_flash_notification",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setBatterySaver(enabled: Boolean) {
        val pmSvc = powerManager
        if (pmSvc != null) {
            try {
                pmSvc.setPowerSaveModeEnabled(enabled)
                return
            } catch (e: Throwable) {
                Log.w(TAG, "PowerManager.setPowerSaveModeEnabled failed", e)
            }
        }
        launchAospAction(Settings.ACTION_BATTERY_SAVER_SETTINGS)
    }

    fun setAdaptiveBattery(enabled: Boolean) {
        Settings.Global.putInt(cr, "adaptive_battery_management_enabled", if (enabled) 1 else 0)
    }

    fun setBatteryPercentage(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            "status_bar_show_battery_percent",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setShowClipboardAccess(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "clipboard_show_access_notifications",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setShowPasswords(enabled: Boolean) {
        Settings.System.putIntForUser(
            cr,
            Settings.System.TEXT_SHOW_PASSWORD,
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setLocationEnabled(enabled: Boolean) {
        val lm = locationManager
        if (lm != null) {
            try {
                lm.setLocationEnabledForUser(enabled, UserHandle.of(currentUserId()))
                return
            } catch (e: Throwable) {
                Log.w(TAG, "LocationManager.setLocationEnabledForUser failed", e)
            }
        }
        launchAospAction(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    }

    fun setAutoSync(enabled: Boolean) {
        try {
            ContentResolver.setMasterSyncAutomatically(enabled)
        } catch (e: Throwable) {
            Log.w(TAG, "ContentResolver.setMasterSyncAutomatically failed", e)
        }
    }

    fun setRemoveAnimations(enabled: Boolean) {
        val scale = if (enabled) 0f else 1f
        Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale)
        Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale)
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    fun setPowerEndsCall(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.INCALL_POWER_BUTTON_BEHAVIOR,
            if (enabled) 2 else 1,
            currentUserId(),
        )
    }

    fun setOneHandedMode(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "one_handed_mode_enabled",
            if (enabled) 1 else 0,
            currentUserId(),
        )
    }

    fun setQuickCamera(enabled: Boolean) {
        Settings.Secure.putIntForUser(
            cr,
            "camera_double_tap_power_gesture_disabled",
            if (enabled) 0 else 1,
            currentUserId(),
        )
    }

    fun setAutoTime(enabled: Boolean) {
        Settings.Global.putInt(cr, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
    }

    fun setAutoTimeZone(enabled: Boolean) {
        Settings.Global.putInt(cr, Settings.Global.AUTO_TIME_ZONE, if (enabled) 1 else 0)
    }

    fun setUse24Hour(enabled: Boolean) {
        Settings.System.putStringForUser(
            cr,
            Settings.System.TIME_12_24,
            if (enabled) "24" else "12",
            currentUserId(),
        )
    }

    fun setNfcEnabled(enabled: Boolean) {
        val adapter = try {
            NfcAdapter.getDefaultAdapter(context)
        } catch (_: Throwable) {
            null
        }
        if (adapter != null) {
            try {
                if (enabled) adapter.enable() else adapter.disable()
                return
            } catch (e: Throwable) {
                Log.w(TAG, "NfcAdapter toggle failed", e)
            }
        }
        launchAospAction(Settings.ACTION_NFC_SETTINGS)
    }

    fun launchAospAction(action: String): Boolean =
        startActivitySafe(
            Intent(action)
                .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) || startActivitySafe(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    fun launchAppDetails(packageName: String): Boolean =
        startActivitySafe(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

    fun launchAppNotificationSettings(packageName: String): Boolean =
        startActivitySafe(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .setPackage(AospSettingsTargets.PKG_AOSP_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

    private fun readRingtoneTitle(type: Int): String = try {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, type)
        if (uri == null) {
            "None"
        } else {
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: "Default"
        }
    } catch (_: Throwable) {
        "Default"
    }

    private fun readAppsState(): AppsState {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(launcherIntent, 0)
        } catch (_: Throwable) {
            emptyList()
        }
        val entries = resolved
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                AppEntry(packageName = pkg, label = label, subtitle = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
        return AppsState(
            recentApps = entries.take(4),
            totalInstalledCount = entries.size,
            defaultAppsSummary = "Phone, messages, browser",
            screenTimeSummary = "Not tracked",
            unusedAppsSummary = "Manage unused apps",
            specialAccessSummary = "Manage special app access",
        )
    }

    private fun readNotificationsState(userId: Int, apps: List<AppEntry>): NotificationsState {
        val sensitive = Settings.Secure.getIntForUser(
            cr,
            "lock_screen_allow_private_notifications",
            1,
            userId,
        ) != 0
        val snooze = Settings.Secure.getIntForUser(cr, "show_notification_snooze", 1, userId) != 0
        val dot = Settings.Secure.getIntForUser(cr, "notification_badging", 1, userId) != 0
        val hideSilent = Settings.Secure.getIntForUser(cr, "notification_show_silent_icons", 1, userId) == 0
        val flash = Settings.System.getIntForUser(cr, "screen_flash_notification", 0, userId) != 0
        val bubbles = Settings.Secure.getIntForUser(cr, "notification_bubbles", 1, userId) != 0
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val allApps = try {
            pm.queryIntentActivities(launcherIntent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    AppEntry(packageName = pkg, label = label, subtitle = pkg, notificationsEnabled = true)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        } catch (_: Throwable) {
            apps
        }
        return NotificationsState(
            appNotificationCountSummary = if (allApps.isNotEmpty()) {
                "Manage notifications for ${allApps.size} apps"
            } else {
                "Manage app notifications"
            },
            bubblesSummary = if (bubbles) "On" else "Off",
            lockScreenSummary = if (sensitive) "Show all" else "Hide sensitive",
            sensitiveOnLockScreen = sensitive,
            allowSnoozing = snooze,
            notificationDot = dot,
            hideSilentInStatusBar = hideSilent,
            flashNotifications = flash,
            appList = allApps,
        )
    }

    private fun readBatteryState(userId: Int): BatteryState {
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val saver = try {
            powerManager?.isPowerSaveMode == true
        } catch (_: Throwable) {
            false
        }
        val adaptive = Settings.Global.getInt(cr, "adaptive_battery_management_enabled", 1) != 0
        val showPct = Settings.System.getIntForUser(cr, "status_bar_show_battery_percent", 1, userId) != 0
        val caption = when {
            status == BatteryManager.BATTERY_STATUS_FULL -> "Fully charged"
            charging -> "Charging"
            else -> "Not charging"
        }
        return BatteryState(
            percent = pct,
            charging = charging,
            caption = caption,
            usageSummary = "Open detailed battery usage",
            usageCaption = caption,
            batterySaverOn = saver,
            adaptiveBatteryOn = adaptive,
            showPercentageInStatusBar = showPct,
            adaptiveChargingOn = true,
            usageEntries = emptyList(),
        )
    }

    private fun readStorageState(): StorageState {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes
            val freeBytes = stat.availableBytes
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val totalGb = (totalBytes / 1_000_000_000.0).roundToInt().coerceAtLeast(1)
            val freeGb = (freeBytes / 1_000_000_000.0).roundToInt().coerceIn(0, totalGb)
            val usedGb = (totalGb - freeGb).coerceAtLeast(0)
            val usedPct = SettingsLogic.storageUsedPercent(freeBytes, totalBytes)
            val cats = if (usedGb > 0) {
                listOf(StorageCategoryEntry("Used", usedGb, 1.0f))
            } else {
                emptyList()
            }
            StorageState(
                usedGb = usedGb,
                totalGb = totalGb,
                freeGb = freeGb,
                usedPercent = usedPct,
                categories = cats,
                trashSummary = "Manage in Files",
                storageManagerOn = false,
            )
        } catch (_: Throwable) {
            StorageState()
        }
    }

    private fun readSecurityState(
        userId: Int,
        deviceSecure: Boolean,
        hasFp: Boolean,
        fpCount: Int,
        securityPatch: String,
    ): SecurityState {
        val showClipboard = Settings.Secure.getIntForUser(
            cr,
            "clipboard_show_access_notifications",
            1,
            userId,
        ) != 0
        val showPasswords = Settings.System.getIntForUser(
            cr,
            Settings.System.TEXT_SHOW_PASSWORD,
            0,
            userId,
        ) != 0
        val unlockSummary = when {
            deviceSecure && hasFp && fpCount > 0 -> "PIN and fingerprint"
            deviceSecure -> "PIN or screen lock set"
            else -> "Not set up"
        }
        return SecurityState(
            summaryTitle = if (deviceSecure) "Protected" else "Unprotected",
            summaryCaption = if (securityPatch.isNotEmpty()) {
                "Security update: $securityPatch"
            } else {
                "Device unlock & privacy controls"
            },
            deviceUnlockSummary = unlockSummary,
            findMyDeviceSummary = "Not configured",
            appSecuritySummary = "Manage security settings",
            systemUpdatesSummary = securityPatch.ifEmpty { "Check for updates" },
            cameraAccessOn = true,
            micAccessOn = true,
            showClipboardAccessOn = showClipboard,
            showPasswordsOn = showPasswords,
        )
    }

    private fun readLocationState(): LocationState {
        val enabled = try {
            locationManager?.isLocationEnabled == true
        } catch (_: Throwable) {
            false
        }
        return LocationState(
            enabled = enabled,
            recentSummary = if (enabled) "On" else "Off",
            recentApps = emptyList(),
            permissionsSummary = "Manage app location permissions",
            servicesSummary = "Wi-Fi and Bluetooth scanning",
        )
    }

    @SuppressLint("MissingPermission")
    private fun readPasswordsState(userId: Int, credSummary: String): PasswordsState {
        val autofillRaw = Settings.Secure.getStringForUser(cr, "autofill_service", userId)
        val autofillPkg = autofillRaw?.substringBefore('/')?.takeIf { it.isNotBlank() }
        val autofillLabel = autofillPkg?.let { resolveAppLabel(it) } ?: "None"
        val accounts = try {
            accountManager?.accounts.orEmpty().map { acc -> acc.type to acc.name }
        } catch (_: Throwable) {
            emptyList()
        }
        val autoSync = try {
            ContentResolver.getMasterSyncAutomatically()
        } catch (_: Throwable) {
            true
        }
        return PasswordsState(
            passwordManagerSummary = credSummary,
            autofillServiceName = autofillLabel,
            accounts = accounts,
            autoSyncOn = autoSync,
        )
    }

    private fun readAccessibilityState(userId: Int): AccessibilityState {
        val animScale = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val powerEnds = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.INCALL_POWER_BUTTON_BEHAVIOR,
            1,
            userId,
        ) == 2
        val mono = Settings.System.getIntForUser(cr, "master_mono", 0, userId) != 0
        return AccessibilityState(
            removeAnimationsOn = animScale == 0f,
            powerEndsCallOn = powerEnds,
            audioAdjustmentSummary = if (mono) "Mono on" else "Mono off",
        )
    }

    private fun readGesturesState(
        userId: Int,
        tapToCheckOn: Boolean,
        liftToCheckOn: Boolean,
    ): GesturesState {
        val quickCamera = Settings.Secure.getIntForUser(
            cr,
            "camera_double_tap_power_gesture_disabled",
            0,
            userId,
        ) == 0
        val oneHanded = Settings.Secure.getIntForUser(cr, "one_handed_mode_enabled", 0, userId) != 0
        val navMode = Settings.Secure.getIntForUser(cr, "navigation_mode", 2, userId)
        return GesturesState(
            flipToSilenceOn = false,
            liftToCheckOn = liftToCheckOn,
            tapToCheckOn = tapToCheckOn,
            quickCameraOn = quickCamera,
            oneHandedModeOn = oneHanded,
            quickTapOn = false,
            navigationModeLabel = SettingsLogic.navigationModeLabel(navMode),
            powerButtonHoldLabel = "Power menu",
        )
    }

    private fun readLanguagesState(): LanguagesState {
        val list = LocaleList.getDefault()
        val entries = mutableListOf<LanguageEntry>()
        for (i in 0 until list.size()) {
            val loc = list.get(i)
            val name = loc.getDisplayLanguage(loc).replaceFirstChar { it.titlecase(loc) }
            val region = loc.getDisplayCountry(loc)
            entries.add(LanguageEntry(name = name, region = region))
        }
        if (entries.isEmpty()) {
            entries.add(LanguageEntry("English", "United States"))
        }
        return LanguagesState(systemLanguages = entries)
    }

    private fun readDateTimeState(userId: Int): DateTimeState {
        val autoTime = Settings.Global.getInt(cr, Settings.Global.AUTO_TIME, 1) != 0
        val autoTz = Settings.Global.getInt(cr, Settings.Global.AUTO_TIME_ZONE, 1) != 0
        val timeFmt = Settings.System.getStringForUser(cr, Settings.System.TIME_12_24, userId)
        val use24 = timeFmt == "24"
        val localeDefault = timeFmt.isNullOrBlank()
        val tz = TimeZone.getDefault()
        val offsetMin = tz.rawOffset / 60_000
        val sign = if (offsetMin >= 0) "+" else "−"
        val absMin = kotlin.math.abs(offsetMin)
        val offsetStr = "GMT%s%02d:%02d".format(sign, absMin / 60, absMin % 60)
        val displayName = try {
            ZoneId.systemDefault().getDisplayName(TextStyle.FULL, Locale.getDefault())
        } catch (_: Throwable) {
            tz.displayName
        }
        val city = tz.id.substringAfterLast('/').replace('_', ' ')
        return DateTimeState(
            autoTimeOn = autoTime,
            autoTimeZoneOn = autoTz,
            timeZoneSubtitle = "$offsetStr $displayName",
            timeZoneCity = city,
            localeDefaultOn = localeDefault,
            use24HourOn = use24,
        )
    }

    private fun readAccountBannerState(passwords: PasswordsState): AccountBannerState {
        val first = passwords.accounts.firstOrNull()
        return if (first != null) {
            val initial = first.second.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            AccountBannerState(
                initial = initial,
                title = first.second,
                subtitle = first.first,
            )
        } else {
            val userName = try {
                userManager?.userName?.takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                null
            } ?: "This device"
            AccountBannerState(
                initial = userName.firstOrNull()?.uppercaseChar()?.toString() ?: "V",
                title = userName,
                subtitle = "No account configured",
            )
        }
    }

    private fun readLocalIpv4(): String = try {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        var found: String? = null
        while (ifaces != null && ifaces.hasMoreElements() && found == null) {
            val nif = ifaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    found = addr.hostAddress
                    break
                }
            }
        }
        found ?: "Unavailable"
    } catch (_: Throwable) {
        "Unavailable"
    }

    private fun resolveAppLabel(pkg: String): String? = try {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: Throwable) {
        null
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        pm.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun canResolve(intent: Intent): Boolean =
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null

    private fun startActivitySafe(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No activity for intent $intent", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "Permission denied starting $intent", e)
        false
    }

    companion object {
        private const val TAG = "RamsSettingsRepo"
    }
}
