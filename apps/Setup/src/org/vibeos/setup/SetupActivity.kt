/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import org.vibeos.rams.design.RamsScreen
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

        val forceShow = intent?.getBooleanExtra(SetupProvisioner.EXTRA_FORCE_SHOW, false) == true
        if (!forceShow && SetupProvisioner.isAlreadyProvisioned(contentResolver)) {
            Log.i(TAG, "Device already provisioned; disabling RamsSetup and starting HOME")
            SetupProvisioner.disableSetupComponent(this, SetupActivity::class.java)
            startActivity(SetupProvisioner.buildHomeIntent())
            finish()
            return
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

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
            RamsScreen(status = null) {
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
        val wifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
        val wifiSummary = if (!wifiEnabled) {
            "Off"
        } else {
            @Suppress("DEPRECATION")
            val rawSsid = runCatching { wifiManager?.connectionInfo?.ssid }.getOrNull()
            val cleaned = rawSsid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
            if (cleaned != null) "Connected to $cleaned" else "On, not connected"
        }

        val simSummary = readSimSummary()
        val esimAvailable = SetupProvisioner.buildEuiccIntent(packageManager) != null

        val keyguard = getSystemService(KeyguardManager::class.java)
        val hasScreenLock = runCatching { keyguard?.isDeviceSecure == true }.getOrDefault(false)

        val biometricManager = getSystemService(BiometricManager::class.java)
        val bioResult = runCatching {
            biometricManager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        }.getOrNull()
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
        val tm = getSystemService(TelephonyManager::class.java) ?: return "No SIM inserted"
        return runCatching {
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
        }.getOrDefault("No SIM inserted")
    }

    private fun selectLanguage(language: SetupLanguage) {
        uiState = uiState.copy(language = language)
        SetupProvisioner.applyLanguageAndKeyboard(this, language)
    }

    private fun openEuicc() {
        val intent = SetupProvisioner.buildEuiccIntent(packageManager) ?: return
        launchSafely(intent)
    }

    private fun toggleWifi(enabled: Boolean) {
        val wifiManager = getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION")
        runCatching { wifiManager?.setWifiEnabled(enabled) }
        uiState = uiState.copy(
            wifiEnabled = enabled,
            wifiSummary = if (enabled) "On, not connected" else "Off",
        )
    }

    private fun openWifiSettings() {
        launchSafely(SetupProvisioner.buildWifiSettingsIntent())
    }

    private fun setAutoTime(enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(contentResolver, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
        }
        uiState = uiState.copy(autoTime = enabled)
    }

    private fun setAutoTimeZone(enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(
                contentResolver,
                Settings.Global.AUTO_TIME_ZONE,
                if (enabled) 1 else 0,
            )
        }
        uiState = uiState.copy(autoTimeZone = enabled)
    }

    private fun openTimeZonePicker() {
        uiState = uiState.copy(
            step = SetupStep.TIME_ZONE_PICKER,
            timeZoneQuery = "",
        )
    }

    private fun selectTimeZone(option: TimeZoneOption) {
        runCatching {
            Settings.Global.putInt(contentResolver, Settings.Global.AUTO_TIME_ZONE, 0)
            getSystemService(AlarmManager::class.java)?.setTimeZone(option.id)
        }
        val now = Instant.now()
        val zone = runCatching { ZoneId.of(option.id) }.getOrElse { ZoneId.of("UTC") }
        uiState = uiState.copy(
            step = SetupStep.DATE_TIME,
            autoTimeZone = false,
            timeZoneId = option.id,
            timeZoneSummary = SetupTimeZones.formatSummary(option.id, now),
            formattedDateTime = SetupTimeZones.formatDateTime(now, zone),
            timeZoneQuery = "",
        )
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
                SetupProvisioner.ensureRamsKeyboardDefault(this, uiState.language)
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
        uiState = uiState.copy(step = next)
    }

    private fun navigateBack() {
        val prev = when (uiState.step) {
            SetupStep.LANGUAGE -> return
            SetupStep.NETWORK -> SetupStep.LANGUAGE
            SetupStep.DATE_TIME -> SetupStep.NETWORK
            SetupStep.TIME_ZONE_PICKER -> SetupStep.DATE_TIME
            SetupStep.LOCK -> SetupStep.DATE_TIME
        }
        uiState = uiState.copy(step = prev)
    }

    private fun finishProvisioning() {
        SetupProvisioner.completeSetup(
            context = this,
            activityClass = SetupActivity::class.java,
            launchHome = { homeIntent -> startActivity(homeIntent) },
        )
        finish()
    }

    private fun launchSafely(intent: Intent) {
        runCatching {
            startActivity(intent)
        }.onFailure { err ->
            Log.w(TAG, "Unable to launch ${intent.action}: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "RamsSetup"
    }
}
