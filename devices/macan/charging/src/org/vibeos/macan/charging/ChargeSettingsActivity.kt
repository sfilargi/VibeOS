/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.roundToInt

/**
 * "Charging settings" (stock `BatteryChargeActivity`; spec A.1b, A.4, C.2.4), injected into
 * Settings › Battery: Smart rapid charging (only if device power >= 80 W) and Bypass charging
 * with its threshold (20 / 40 / 60 / 80 %), usable only on an AC or USB charger.
 */
class ChargeSettingsActivity : ChargingPageActivity() {

    private var uiState by mutableStateOf(ChargeSettingsUiState())
    private var plugged = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val p = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val nowPlugged = p == BatteryManager.BATTERY_PLUGGED_AC || p == BatteryManager.BATTERY_PLUGGED_USB
            if (nowPlugged != plugged) {
                plugged = nowPlugged
                refresh()
            }
        }
    }

    override fun onCreatePage(savedInstanceState: Bundle?) {
        cancelRapidGuideIfNeeded(intent)
        uiState = ChargeSettingsUiState(
            title = getString(R.string.charge_settings),
            rapidTitle = getString(R.string.smart_charge_mode_title),
            rapidSummary = getString(R.string.smart_charge_mode_describe),
            bypassTitle = getString(R.string.bypass_charge_mode_title),
            bypassSummary = getString(R.string.bypass_charge_mode_summary),
            thresholdTitle = getString(R.string.bypass_charge_seekbar_info),
            footerText = getString(R.string.bypass_charge_mode_footer),
        )
        setContent {
            VibeTheme {
                ChargeSettingsScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleRapid = { on ->
                        uiState = uiState.copy(rapidOn = on)
                        charging().post { charging().rapid.setSwitch(on) }
                    },
                    onToggleBypass = { on ->
                        if (plugged) {
                            uiState = uiState.copy(bypassOn = on)
                            Keys.put(this, Keys.BYPASS_STATE, if (on) 1 else 0)
                        }
                    },
                    onBypassValueChange = { value ->
                        val snapped = snapThreshold(value)
                        if (snapped != uiState.thresholdValue) {
                            uiState = uiState.copy(
                                thresholdValue = snapped,
                                thresholdText = getString(R.string.percent, snapped),
                            )
                            Keys.put(this, Keys.BYPASS_VALUE, snapped)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cancelRapidGuideIfNeeded(intent)
    }

    override fun onResume() {
        val sticky = registerReceiver(
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_EXPORTED,
        )
        if (sticky != null) {
            val p = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            plugged = p == BatteryManager.BATTERY_PLUGGED_AC || p == BatteryManager.BATTERY_PLUGGED_USB
        }
        super.onResume()
    }

    override fun onPause() {
        unregisterReceiver(batteryReceiver)
        super.onPause()
    }

    override fun watched(): Array<String> = arrayOf(
        Keys.RAPID_SWITCH,
        Keys.BYPASS_STATE,
        Keys.BYPASS_VALUE,
    )

    override fun refresh() {
        val threshold = snapThreshold(Bypass.value(this))
        uiState = uiState.copy(
            rapidOn = SmartRapid.switchOn(this),
            bypassOn = Bypass.on(this),
            plugged = plugged,
            thresholdValue = threshold,
            thresholdText = getString(R.string.percent, threshold),
        )
        load({ charging().rapid.visible() }) { visible ->
            uiState = uiState.copy(showRapid = visible)
        }
    }

    private fun cancelRapidGuideIfNeeded(intent: Intent?) {
        if (ACTION_GUIDE_OPEN == intent?.action) {
            getSystemService(NotificationManager::class.java)?.cancel(Notifier.ID_RAPID_GUIDE)
        }
    }

    private fun snapThreshold(value: Int): Int =
        ((value / 20f).roundToInt() * 20).coerceIn(20, 80)

    companion object {
        /** The smart rapid guide's "Turn on": opens this page (stock `TransparentActivity e()`). */
        @JvmField
        val ACTION_GUIDE_OPEN: String = "org.vibeos.macan.charging.action.RAPID_GUIDE_OPEN"
    }
}
