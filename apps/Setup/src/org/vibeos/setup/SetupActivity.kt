/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.hardware.biometrics.BiometricManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/**
 * Direct-Boot-aware first-boot provisioning wizard replacing AOSP Provision.
 *
 * On an OTA upgrade where the device is already provisioned (DEVICE_PROVISIONED=1 and
 * USER_SETUP_COMPLETE=1), SetupActivity immediately disables itself and hands off to
 * HOME (RamsLauncher) without flashing any setup UI.
 */
class SetupActivity : ComponentActivity() {

    private var uiState by mutableStateOf(SetupUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (SetupProvisioner.isAlreadyProvisioned(contentResolver)) {
            Log.i(TAG, "Device already provisioned; disabling RamsSetup and starting HOME")
            SetupProvisioner.disableSetupComponent(this, SetupActivity::class.java)
            SetupProvisioner.disableSetupComponent(this, SetupOtaCleanupReceiver::class.java)
            startActivity(SetupProvisioner.buildHomeIntent())
            finish()
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBack()
                }
            },
        )

        uiState = buildInitialState()

        setContent {
            VibeTheme {
                SetupScreenContent(
                    state = uiState,
                    onBack = ::navigateBack,
                    onSelectLanguage = ::selectLanguage,
                    onOpenEuicc = ::openEuicc,
                    onToggleWifi = ::toggleWifi,
                    onOpenWifiSettings = ::openWifiSettings,
                    onToggleAutoTime = ::setAutoTime,
                    onToggleAutoTimeZone = ::setAutoTimeZone,
                    onOpenTimeZonePicker = ::openTimeZonePicker,
                    onTimeZoneQueryChange = { q -> uiState = uiState.copy(timeZoneQuery = q) },
                    onSelectTimeZone = ::selectTimeZone,
                    onOpenPinEnroll = ::openPinEnroll,
                    onOpenFingerprintEnroll = ::openFingerprintEnroll,
                    onNext = ::navigateNext,
                    onSkip = ::navigateNext,
                    onFinish = ::finishProvisioning,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSystemState()
    }

    private fun buildInitialState(): SetupUiState {
        val currentLocale = resources.configuration.locales.get(0) ?: Locale.getDefault()
        val language = SetupLanguage.fromLocale(currentLocale)
        val zoneId = TimeZone.getDefault().id
        val now = Instant.now()
        return SetupUiState(
            step = SetupStep.LANGUAGE,
            language = language,
            timeZoneId = zoneId,
            timeZoneSummary = SetupTimeZones.formatSummary(zoneId, now),
            formattedDateTime = SetupTimeZones.formatDateTime(
                now,
                runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.of("UTC") },
            ),
            timeZones = SetupTimeZones.availableOptions(now),
        )
    }

    private fun refreshSystemState() {
        val now = Instant.now()
        val zoneId = TimeZone.getDefault().id
        val zone = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.of("UTC") }

        val autoTime = Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME, 1) == 1
        val autoTimeZone =
            Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME_ZONE, 1) == 1

        val wifiManager = getSystemService(WifiManager::class.java)
        val wifiEnabled = try {
            wifiManager?.isWifiEnabled == true
        } catch (err: Throwable) {
            Log.w(TAG, "Failed to read WifiManager.isWifiEnabled", err)
            false
        }
        val wifiSummary = if (!wifiEnabled) {
            "Off"
        } else {
            @Suppress("DEPRECATION")
            val rawSsid = try {
                wifiManager?.connectionInfo?.ssid
            } catch (err: Throwable) {
                Log.w(TAG, "Failed to read WifiManager.connectionInfo", err)
                null
            }
            val cleaned = rawSsid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
            if (cleaned != null) "Connected to $cleaned" else "On, not connected"
        }

        val simSummary = readSimSummary()
        val esimAvailable = SetupProvisioner.buildEuiccIntent(packageManager) != null

        val keyguard = getSystemService(KeyguardManager::class.java)
        val hasScreenLock = try {
            keyguard?.isDeviceSecure == true
        } catch (err: Throwable) {
            Log.w(TAG, "Failed to read KeyguardManager.isDeviceSecure", err)
            false
        }

        val biometricManager = getSystemService(BiometricManager::class.java)
        val bioResult = try {
            biometricManager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } catch (err: Throwable) {
            Log.w(TAG, "Failed to query BiometricManager.canAuthenticate", err)
            null
        }
        val canEnrollFingerprint = bioResult != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE &&
            bioResult != BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
        val hasFingerprint = bioResult == BiometricManager.BIOMETRIC_SUCCESS

        uiState = uiState.copy(
            simSummary = simSummary,
            esimAvailable = esimAvailable,
            wifiEnabled = wifiEnabled,
            wifiSummary = wifiSummary,
            autoTime = autoTime,
            autoTimeZone = autoTimeZone,
            timeZoneId = zoneId,
            timeZoneSummary = SetupTimeZones.formatSummary(zoneId, now),
            formattedDateTime = SetupTimeZones.formatDateTime(now, zone),
            hasScreenLock = hasScreenLock,
            hasFingerprint = hasFingerprint,
            canEnrollFingerprint = canEnrollFingerprint,
        )
    }

    private fun readSimSummary(): String {
        val tm = getSystemService(TelephonyManager::class.java)
        if (tm == null) {
            Log.w(TAG, "TelephonyManager unavailable while reading SIM status")
            return "Unknown"
        }
        return try {
            when (tm.simState) {
                TelephonyManager.SIM_STATE_READY -> {
                    val name = tm.simOperatorName?.takeIf { it.isNotBlank() }
                    name ?: "Ready"
                }
                TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN required"
                TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK required"
                TelephonyManager.SIM_STATE_ABSENT -> "No SIM inserted"
                else -> "SIM detected"
            }
        } catch (err: Throwable) {
            Log.w(TAG, "Failed to read TelephonyManager.simState", err)
            "Unknown"
        }
    }

    private fun selectLanguage(language: SetupLanguage) {
        val result = SetupProvisioner.applyLanguageAndKeyboard(this, language)
        if (result.isFailure) {
            val actualLocale = resources.configuration.locales.get(0) ?: Locale.getDefault()
            uiState = uiState.copy(
                language = SetupLanguage.fromLocale(actualLocale),
                errorMessage = "Could not apply language settings.",
            )
        } else {
            uiState = uiState.copy(
                language = language,
                errorMessage = null,
            )
        }
    }

    private fun openEuicc() {
        val intent = SetupProvisioner.buildEuiccIntent(packageManager) ?: return
        launchSafely(intent)
    }

    private fun toggleWifi(enabled: Boolean) {
        val wifiManager = getSystemService(WifiManager::class.java)
        if (wifiManager == null) {
            Log.e(TAG, "WifiManager unavailable; cannot toggle Wi-Fi to $enabled")
            uiState = uiState.copy(errorMessage = "Could not change Wi-Fi state.")
            refreshSystemState()
            return
        }
        @Suppress("DEPRECATION")
        val ok = try {
            wifiManager.setWifiEnabled(enabled)
        } catch (err: Throwable) {
            Log.e(TAG, "WifiManager.setWifiEnabled($enabled) threw", err)
            false
        }
        if (!ok) {
            Log.e(TAG, "WifiManager.setWifiEnabled($enabled) returned false")
            uiState = uiState.copy(errorMessage = "Could not change Wi-Fi state.")
        } else {
            uiState = uiState.copy(errorMessage = null)
        }
        refreshSystemState()
    }

    private fun openWifiSettings() {
        launchSafely(SetupProvisioner.buildWifiSettingsIntent())
    }

    private fun setAutoTime(enabled: Boolean) {
        val ok = try {
            Settings.Global.putInt(contentResolver, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
        } catch (err: Throwable) {
            Log.e(TAG, "Failed to write AUTO_TIME=$enabled", err)
            false
        }
        uiState = uiState.copy(
            errorMessage = if (ok) null else "Could not update automatic time.",
        )
        refreshSystemState()
    }

    private fun setAutoTimeZone(enabled: Boolean) {
        val ok = try {
            Settings.Global.putInt(
                contentResolver,
                Settings.Global.AUTO_TIME_ZONE,
                if (enabled) 1 else 0,
            )
        } catch (err: Throwable) {
            Log.e(TAG, "Failed to write AUTO_TIME_ZONE=$enabled", err)
            false
        }
        uiState = uiState.copy(
            errorMessage = if (ok) null else "Could not update automatic time zone.",
        )
        refreshSystemState()
    }

    private fun openTimeZonePicker() {
        uiState = uiState.copy(
            step = SetupStep.TIME_ZONE_PICKER,
            timeZoneQuery = "",
            errorMessage = null,
        )
    }

    private fun selectTimeZone(option: TimeZoneOption) {
        val ok = try {
            val autoOffOk = Settings.Global.putInt(contentResolver, Settings.Global.AUTO_TIME_ZONE, 0)
            val alarmManager = getSystemService(AlarmManager::class.java)
                ?: throw IllegalStateException("AlarmManager unavailable")
            alarmManager.setTimeZone(option.id)
            autoOffOk
        } catch (err: Throwable) {
            Log.e(TAG, "Failed to set time zone ${option.id}", err)
            false
        }
        if (!ok) {
            uiState = uiState.copy(
                step = SetupStep.DATE_TIME,
                timeZoneQuery = "",
                errorMessage = "Could not set time zone.",
            )
            refreshSystemState()
            return
        }
        uiState = uiState.copy(
            step = SetupStep.DATE_TIME,
            timeZoneQuery = "",
            errorMessage = null,
        )
        refreshSystemState()
    }

    private fun openPinEnroll() {
        launchSafely(SetupProvisioner.buildSetPinIntent(packageManager))
    }

    private fun openFingerprintEnroll() {
        launchSafely(SetupProvisioner.buildFingerprintEnrollIntent(packageManager))
    }

    private fun navigateNext() {
        val next = when (uiState.step) {
            SetupStep.LANGUAGE -> {
                val imeResult = SetupProvisioner.ensureRamsKeyboardDefault(this, uiState.language)
                if (imeResult.isFailure) {
                    uiState = uiState.copy(errorMessage = "Could not configure keyboard settings.")
                    return
                }
                SetupStep.NETWORK
            }
            SetupStep.NETWORK -> SetupStep.DATE_TIME
            SetupStep.DATE_TIME -> SetupStep.LOCK
            SetupStep.TIME_ZONE_PICKER -> SetupStep.DATE_TIME
            SetupStep.LOCK -> {
                finishProvisioning()
                return
            }
        }
        uiState = uiState.copy(step = next, errorMessage = null)
        refreshSystemState()
    }

    private fun navigateBack() {
        val prev = when (uiState.step) {
            SetupStep.LANGUAGE -> return
            SetupStep.NETWORK -> SetupStep.LANGUAGE
            SetupStep.DATE_TIME -> SetupStep.NETWORK
            SetupStep.TIME_ZONE_PICKER -> SetupStep.DATE_TIME
            SetupStep.LOCK -> SetupStep.DATE_TIME
        }
        uiState = uiState.copy(step = prev, errorMessage = null)
    }

    private fun finishProvisioning() {
        val result = SetupProvisioner.completeSetup(
            context = this,
            activityClass = SetupActivity::class.java,
            launchHome = { homeIntent -> startActivity(homeIntent) },
        )
        if (result.isFailure) {
            uiState = uiState.copy(errorMessage = "Could not finish setup. Please try again.")
            return
        }
        finish()
    }

    private fun launchSafely(intent: Intent) {
        try {
            startActivity(intent)
            uiState = uiState.copy(errorMessage = null)
        } catch (err: Throwable) {
            Log.e(TAG, "Unable to launch ${intent.action}", err)
            uiState = uiState.copy(errorMessage = "Could not open the requested screen.")
        }
    }

    companion object {
        private const val TAG = "RamsSetup"
    }
}
