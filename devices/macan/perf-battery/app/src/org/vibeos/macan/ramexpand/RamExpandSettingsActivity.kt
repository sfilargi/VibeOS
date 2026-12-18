/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.ramexpand

import android.app.ActivityManager
import android.os.Bundle
import android.os.PowerManager
import android.os.UserHandle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme

/**
 * Settings > About phone > RAM activity reproducing stock `RamExpandFragment` in the VibeOS v5
 * design system: toggle (`persist.sys.oplus.nandswap`), discrete 4/8/12 GB ruler slider
 * (`persist.sys.oplus.nandswap.lvl`), storage check (`storage.min` GiB), reboot tip footnote,
 * and 3-button reboot prompt overlay on exit when pending changes exist.
 */
class RamExpandSettingsActivity : ComponentActivity() {

    private var uiState: RamExpandUiState by mutableStateOf(RamExpandUiState())
    private var pendingChanges: Boolean by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            finish()
            return
        }
        refreshState()
        setContent {
            BackHandler(enabled = uiState.rebootDialog != null) {
                dismissRebootDialog()
            }
            BackHandler(enabled = uiState.rebootDialog == null && pendingChanges) {
                showRebootDialog()
            }
            VibeTheme {
                RamExpandScreen(
                    state = uiState,
                    onBack = ::handleExitRequested,
                    onToggleExpand = ::handleToggleExpand,
                    onLevelChange = ::handleLevelChange,
                    onRestartNow = ::handleRestartNow,
                    onNotNow = ::handleNotNow,
                    onDiscardChanges = ::handleDiscardChanges,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            return
        }
        refreshState()
    }

    private fun refreshState() {
        val supported = RamExpandProps.isSupportRamExpand()
        val dataDirectoryEnough = RamExpandProps.isDataDirectoryEnough()
        val checked = RamExpandProps.isRamExpandChecked()
        val options = RamExpandProps.getExpandOptions()
        val selectedLevel = RamExpandProps.getExpandLvl()
        val userSetIneffective = supported && dataDirectoryEnough && RamExpandProps.isUserSetIneffective()

        val optionLabels = options.map { gb -> getString(R.string.ram_expand_size_gb, gb) }
        val footerText = when {
            !supported -> null
            !dataDirectoryEnough -> getString(R.string.oplus_ram_expand_disable_new)
            userSetIneffective -> getString(R.string.oplus_ram_expand_reboot_to_enable_new)
            else -> null
        }

        pendingChanges = userSetIneffective
        uiState = uiState.copy(
            title = getString(R.string.device_info_show_RAM),
            supported = supported,
            dataDirectoryEnough = dataDirectoryEnough,
            checked = checked,
            switchTitle = getString(R.string.ram_expand_title),
            switchSummary = getString(R.string.oplus_ram_expand_tip_new_again),
            sizeTitle = getString(R.string.ram_expand_size),
            optionLabels = optionLabels,
            selectedLevel = selectedLevel,
            footerText = footerText,
            rebootDialog = if (userSetIneffective) uiState.rebootDialog else null,
        )
    }

    private fun handleToggleExpand(checked: Boolean) {
        RamExpandProps.setRamExpandChecked(checked)
        RamExpandSummaryProvider.notifySummaryChanged(this)
        refreshState()
    }

    private fun handleLevelChange(level: Int) {
        RamExpandProps.setExpandLvl(level)
        RamExpandSummaryProvider.notifySummaryChanged(this)
        refreshState()
    }

    private fun handleExitRequested() {
        if (uiState.dataDirectoryEnough && RamExpandProps.isUserSetIneffective()) {
            showRebootDialog()
        } else {
            finish()
        }
    }

    private fun showRebootDialog() {
        if (isFinishing || isDestroyed) return
        uiState = uiState.copy(
            rebootDialog = RamExpandRebootDialogState(
                message = getString(R.string.oplus_ram_expand_dialog_message),
                restartLabel = getString(R.string.oplus_ram_expand_dialog_reboot_new),
                notNowLabel = getString(R.string.oplus_ram_expand_dialog_after_new),
                discardLabel = getString(R.string.oplus_ram_expand_dialog_cancel_new),
            ),
        )
    }

    private fun dismissRebootDialog() {
        if (uiState.rebootDialog != null) {
            uiState = uiState.copy(rebootDialog = null)
        }
    }

    private fun handleRestartNow() {
        dismissRebootDialog()
        if (ActivityManager.isUserAMonkey()) {
            RamExpandProps.cancelUserSet()
            finish()
            return
        }
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null) {
            pm.reboot(null)
        } else {
            RamExpandProps.cancelUserSet()
            finish()
        }
    }

    private fun handleNotNow() {
        dismissRebootDialog()
        Toast.makeText(
            applicationContext,
            R.string.oplus_ram_expand_toast_mesage,
            Toast.LENGTH_SHORT,
        ).show()
        finish()
    }

    private fun handleDiscardChanges() {
        dismissRebootDialog()
        RamExpandProps.cancelUserSet()
        RamExpandSummaryProvider.notifySummaryChanged(this)
        finish()
    }
}
