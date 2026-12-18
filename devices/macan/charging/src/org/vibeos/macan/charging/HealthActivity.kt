/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.text.NumberFormat
import java.util.Calendar

/**
 * "Battery health" (stock `BatteryHealthActivity`; spec A.7, C.2.4), injected into
 * Settings › Battery: maximum capacity with stock's warnings mapped to VibeOS v5 inks,
 * Battery Booster, Smart charging (fixed schedule + v5 "Charged by" picker), Custom charging
 * limit (80–100 % in 5 % steps), and Resume charging at 95 % (on eco-design units).
 */
class HealthActivity : ChargingPageActivity() {

    private var uiState by mutableStateOf(BatteryHealthUiState())
    private var pickingReadyBy by mutableStateOf(false)
    private var readyByBuffer by mutableStateOf(ChargingTimeBuffer.fromMinuteOfDay(SmartSchedule.DEFAULT_MINUTE))

    override fun onCreatePage(savedInstanceState: Bundle?) {
        uiState = BatteryHealthUiState(
            title = getString(R.string.battery_health_title),
            capacityTitle = getString(R.string.battery_health_max_capacity),
            capacityDescription = getString(R.string.battery_health_describe_content_new),
            boosterTitle = getString(R.string.charge_health_optimization),
            boosterSummary = getString(R.string.charge_health_optimization_details),
            smartTitle = getString(R.string.smart_charge_protection_title),
            smartSummary = getString(R.string.smart_charge_protection_content_vibeos),
            readyByTitle = getString(R.string.smart_charge_ready_by_title),
            limitTitle = getString(R.string.regular_charge_protection_title),
            limitSliderTitle = getString(R.string.regular_charge_protection_level_description),
            limitDescription = getString(R.string.regular_charge_protection_content),
            resumeTitle = getString(R.string.resume_charge_function_title),
            resumeSummary = getString(R.string.resume_charge_function_content),
        )
        setContent {
            VibeTheme {
                BackHandler(enabled = pickingReadyBy) {
                    pickingReadyBy = false
                }
                if (pickingReadyBy) {
                    ChargedByTimePickerScreen(
                        title = getString(R.string.smart_charge_ready_by_title),
                        buffer = readyByBuffer,
                        previewText = formatMinute(readyByBuffer.minuteOfDay),
                        onDigit = { digit -> readyByBuffer = readyByBuffer.append(digit) },
                        onErase = { readyByBuffer = readyByBuffer.erase() },
                        onSave = {
                            if (readyByBuffer.isValid) {
                                val minute = readyByBuffer.minuteOfDay
                                charging().post { charging().protection.setReadyBy(minute) }
                                uiState = uiState.copy(readyByText = formatMinute(minute))
                                pickingReadyBy = false
                            }
                        },
                        onBack = { pickingReadyBy = false },
                    )
                } else {
                    BatteryHealthScreen(
                        state = uiState,
                        onBack = { finish() },
                        onToggleSmart = { on ->
                            uiState = uiState.copy(
                                smartOn = on,
                                limitOn = if (on) false else uiState.limitOn,
                            )
                            charging().post { charging().protection.setSmartSwitch(on) }
                        },
                        onPickReadyBy = {
                            readyByBuffer = ChargingTimeBuffer.fromMinuteOfDay(Protection.readyBy(this))
                            pickingReadyBy = true
                        },
                        onToggleLimit = { on ->
                            uiState = uiState.copy(
                                limitOn = on,
                                smartOn = if (on) false else uiState.smartOn,
                            )
                            charging().post { charging().protection.setLimitSwitch(on) }
                        },
                        onLimitLevelChange = { level ->
                            val clamped = ChargeLimit.pickerLevel(level)
                            if (clamped != uiState.limitLevel) {
                                uiState = uiState.copy(
                                    limitLevel = clamped,
                                    limitLevelText = getString(R.string.percent, clamped),
                                )
                                charging().post { charging().protection.setLimitLevel(clamped) }
                            }
                        },
                        onToggleResume = { on ->
                            uiState = uiState.copy(resumeOn = on)
                            charging().post { charging().protection.setResume(on) }
                        },
                    )
                }
            }
        }
    }

    override fun watched(): Array<String> = arrayOf(
        Keys.SMART_PROTECT_SWITCH,
        Keys.SMART_READY_BY,
        Keys.LIMIT_SWITCH,
        Keys.LIMIT_LEVEL,
        Keys.RESUME_SWITCH,
    )

    override fun refresh() {
        val smartOn = Keys.smartProtectOn(this)
        val minute = Protection.readyBy(this)
        val limitOn = Keys.limitOn(this)
        val stored = Keys.limitLevel(this)
        val fix = ChargeLimit.pickerWriteBack(stored)
        if (fix != ChargeLimit.MISSING) {
            charging().post { charging().protection.setLimitLevel(fix) }
        }
        val level = ChargeLimit.pickerLevel(stored)
        val resumeOn = Keys.get(this, Keys.RESUME_SWITCH, 1) == 1

        uiState = uiState.copy(
            smartOn = smartOn,
            readyByText = formatMinute(minute),
            limitOn = limitOn,
            limitLevel = level,
            limitLevelText = getString(R.string.percent, level),
            resumeOn = resumeOn,
        )

        // eco is set by Protection.start() on the handler thread: read it there, which
        // queues behind start-up if the app has only just started.
        charging().post {
            val eco = charging().protection.eco()
            mainHandler.post {
                if (!isFinishing && !isDestroyed) {
                    uiState = uiState.copy(showResume = eco)
                }
            }
        }
        load({ charging().hal.getUIsohValue() }, ::showCapacity)
    }

    private fun formatMinute(minute: Int): String {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, minute / 60)
        c.set(Calendar.MINUTE, minute % 60)
        return DateFormat.getTimeFormat(this).format(c.time)
    }

    /** Stock `BatteryHealthDataPreference.o()` and `BatteryHealthWarningPreference.r()`. */
    private fun showCapacity(soh: Int) {
        val pct = NumberFormat.getPercentInstance()
        val (text, percent, tone) = when (HealthDisplay.value(soh)) {
            HealthDisplay.Value.PERCENT ->
                Triple(pct.format(soh / 100.0), soh.coerceIn(0, 100), CapacityTone.NORMAL)
            HealthDisplay.Value.PERCENT_LOW ->
                Triple(pct.format(soh / 100.0), soh.coerceIn(0, 100), CapacityTone.ACCENT)
            HealthDisplay.Value.CALCULATING ->
                Triple(getString(R.string.battery_health_calculate), null, CapacityTone.MUTED)
            HealthDisplay.Value.NOT_OBTAINED ->
                Triple(getString(R.string.battery_health_obtain_fail), null, CapacityTone.ACCENT)
        }
        val warningRes = when (HealthDisplay.warning(soh)) {
            HealthDisplay.Warning.LOW -> R.string.battery_health_value_too_low_old
            HealthDisplay.Warning.UNKNOWN -> R.string.battery_health_obtain_unknown_content_old
            HealthDisplay.Warning.ABNORMAL -> R.string.battery_health_obtain_abnormal_content_old
            HealthDisplay.Warning.THIRD_PARTY -> R.string.battery_health_obtain_fail_content_old
            HealthDisplay.Warning.CALCULATING -> R.string.battery_health_calculate_content
            HealthDisplay.Warning.NONE -> 0
        }
        uiState = uiState.copy(
            capacityText = text,
            capacityPercent = percent,
            capacityTone = tone,
            warningText = if (warningRes != 0) getString(warningRes) else null,
        )
    }
}
