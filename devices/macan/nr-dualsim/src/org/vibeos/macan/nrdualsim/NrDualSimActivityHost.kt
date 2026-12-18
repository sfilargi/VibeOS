/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.nrdualsim

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.IntConsumer

/** Compose state bridge updated by [NrDualSimSettingsActivity] on controller snapshots. */
internal class NrDualSimStateHolder {
    var state: NrDualSimUiState by mutableStateOf(NrDualSimUiState())
        private set

    fun update(next: NrDualSimUiState) {
        state = next
    }
}

/** Attaches [NrDualSimSettingsScreen] inside [VibeTheme] to [NrDualSimSettingsActivity]. */
internal object NrDualSimActivityHost {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        stateHolder: NrDualSimStateHolder,
        onBack: Runnable,
        onSelectNrMode: IntConsumer,
        onToggleSmart5g: Consumer<Boolean>,
        onToggleVoNr: BiConsumer<Int, Boolean>,
        onToggleSmartDds: Consumer<Boolean>,
        onToggleTempDds: Consumer<Boolean>,
    ) {
        activity.setContent {
            VibeTheme {
                NrDualSimSettingsScreen(
                    state = stateHolder.state,
                    onBack = { onBack.run() },
                    onSelectNrMode = { mode -> onSelectNrMode.accept(mode) },
                    onToggleSmart5g = { enabled -> onToggleSmart5g.accept(enabled) },
                    onToggleVoNr = { slot, enabled -> onToggleVoNr.accept(slot, enabled) },
                    onToggleSmartDds = { enabled -> onToggleSmartDds.accept(enabled) },
                    onToggleTempDds = { enabled -> onToggleTempDds.accept(enabled) },
                )
            }
        }
    }
}
