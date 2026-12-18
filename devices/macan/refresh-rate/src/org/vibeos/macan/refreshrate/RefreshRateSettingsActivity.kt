/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.refreshrate

import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/**
 * Stock OxygenOS "Screen refresh rate" page injected into Settings > Display,
 * rendered in the VibeOS v5 design system (`RamsDesignSystem`).
 *
 * Exposes stock's three options on `Settings.Secure.oplus_customize_screen_refresh_rate`
 * (default `0` = Auto select):
 * - `0`: Auto select (per-app 90/120/144/165/60 Hz from stock config)
 * - `2`: Standard (max 60 Hz)
 * - `3`: High (up to 120 Hz UI, 144/165 Hz supported games, reveals per-app overrides)
 */
class RefreshRateSettingsActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uiState: RefreshRateSettingsUiState by mutableStateOf(RefreshRateSettingsUiState())

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshState()
        setContent {
            VibeTheme {
                RefreshRateSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onSelectMode = ::selectMode,
                    onOpenSupportedApps = {
                        startActivity(Intent(this, AppRefreshRateActivity::class.java))
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE),
            false,
            settingsObserver,
        )
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(RefreshRatePolicyHelper.SETTING_SYS_FORCE_60HZ),
            false,
            settingsObserver,
        )
        contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.LOW_POWER_MODE),
            false,
            settingsObserver,
        )
        refreshState()
    }

    override fun onPause() {
        super.onPause()
        contentResolver.unregisterContentObserver(settingsObserver)
    }

    private fun selectMode(mode: RefreshRateMode) {
        val rawMode = when (mode) {
            RefreshRateMode.AUTO -> RefreshRatePolicyHelper.MODE_AUTO
            RefreshRateMode.STANDARD -> RefreshRatePolicyHelper.MODE_STANDARD
            RefreshRateMode.HIGH -> RefreshRatePolicyHelper.MODE_HIGH
        }
        Settings.Secure.putInt(
            contentResolver,
            RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE,
            rawMode,
        )
        RefreshRateSummaryProvider.notifySummaryChanged(this)
        refreshState()
    }

    private fun refreshState() {
        val rawMode = RefreshRatePolicyHelper.sanitizeMode(
            Settings.Secure.getInt(
                contentResolver,
                RefreshRatePolicyHelper.SETTING_SCREEN_REFRESH_RATE,
                RefreshRatePolicyHelper.MODE_AUTO,
            ),
        )
        val forced60 = Settings.Secure.getInt(
            contentResolver,
            RefreshRatePolicyHelper.SETTING_SYS_FORCE_60HZ,
            0,
        ) != 0 || Settings.Global.getInt(
            contentResolver,
            Settings.Global.LOW_POWER_MODE,
            0,
        ) != 0

        val mode = when (rawMode) {
            RefreshRatePolicyHelper.MODE_STANDARD -> RefreshRateMode.STANDARD
            RefreshRatePolicyHelper.MODE_HIGH -> RefreshRateMode.HIGH
            else -> RefreshRateMode.AUTO
        }

        val footerRes = when {
            forced60 -> R.string.refresh_rate_forced_60_notice
            mode == RefreshRateMode.HIGH -> R.string.high_refresh_rate_page_tip
            else -> R.string.refresh_rate_adfr_detail
        }

        uiState = RefreshRateSettingsUiState(
            title = getString(R.string.screen_refresh_rate),
            mode = mode,
            forced60 = forced60,
            autoTitle = getString(R.string.screen_refresh_rate_auto_switch),
            autoSummary = getString(R.string.screen_refresh_rate_auto_summary),
            standardTitle = getString(R.string.standard_refresh_rate_title),
            standardSummary = getString(R.string.standard_refresh_rate_summary),
            highTitle = getString(R.string.high_refresh_rate_title),
            highSummary = getString(R.string.high_refresh_rate_summary),
            supportedAppsTitle = getString(R.string.high_refresh_rate_supported_apps_title),
            footerText = getString(footerRes),
        )
    }
}
