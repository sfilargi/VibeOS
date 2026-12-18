/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.text.NumberFormat

/**
 * "Battery information" (stock `BatteryHealthSecretCodeActivity`; spec A.7): the eco-design
 * page opened by `*#*#588#*#*`, only when `getChgConfig(8)` is `"1"`. Not exported.
 */
class BatteryInfoActivity : ChargingPageActivity() {

    private var uiState by mutableStateOf(BatteryInfoUiState())

    override fun onCreatePage(savedInstanceState: Bundle?) {
        uiState = BatteryInfoUiState(
            title = getString(R.string.battery_health_secret_code_title),
            capacityTitle = getString(R.string.battery_health_secret_code_info_maximum_battery_capacity),
            manufacturedTitle = getString(R.string.battery_health_secret_code_info_battery_manufacture_date),
            firstUseTitle = getString(R.string.battery_health_secret_code_info_battery_first_use_date),
            cyclesTitle = getString(R.string.battery_health_secret_code_info_battery_cycle_times),
        )
        setContent {
            VibeTheme {
                BatteryInfoScreen(
                    state = uiState,
                    onBack = { finish() },
                )
            }
        }
    }

    override fun watched(): Array<String> = emptyArray()

    private class Info(
        val soh: Int,
        val manu: String?,
        val first: String?,
        val cycles: String?,
    )

    override fun refresh() {
        load({
            val hal = charging().hal
            Info(
                soh = hal.getUIsohValue(),
                manu = hal.getChgConfig(ChgConfig.GET_BATT_MANU_DATE),
                first = hal.getChgConfig(ChgConfig.GET_BATT_FIRST_USAGE_DATE),
                cycles = hal.getChgConfig(ChgConfig.GET_BATT_UI_CC),
            )
        }) { info ->
            val fail = getString(R.string.battery_health_secret_code_info_obtain_fail)
            val capacity = if (info.soh > 0) {
                NumberFormat.getPercentInstance().format(info.soh / 100.0)
            } else {
                fail
            }
            val manu = HealthDisplay.info(info.soh, info.manu) ?: fail
            val firstRaw = HealthDisplay.firstUse(info.soh, info.first)
            val firstIsNote = firstRaw != null && firstRaw.isEmpty()
            val firstValue = when {
                firstRaw == null -> fail
                firstRaw.isEmpty() -> getString(R.string.battery_health_secret_code_info_battery_first_use_date_no_data)
                else -> firstRaw
            }
            val cycles = HealthDisplay.info(info.soh, info.cycles) ?: fail
            uiState = uiState.copy(
                capacityValue = capacity,
                manufacturedValue = manu,
                firstUseValue = firstValue,
                firstUseIsNote = firstIsNote,
                cyclesValue = cycles,
            )
        }
    }
}
