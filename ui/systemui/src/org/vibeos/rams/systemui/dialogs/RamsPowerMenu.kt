/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.ComposeViewOwner
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.StatusLineState

/** Semantics test tags for [RamsPowerMenu]. */
object RamsPowerMenuTags {
    const val ROOT = "rams_power_menu_root"
    const val STATUS_MESSAGE = "rams_power_menu_status_message"
    const val RESTART = "rams_power_menu_restart"
    const val LOCK_NOW = "rams_power_menu_lock_now"
    const val EMERGENCY_CALL = "rams_power_menu_emergency_call"
    const val POWER_OFF = "rams_power_menu_power_off"

    fun tagFor(action: PowerAction): String = when (action) {
        PowerAction.RESTART -> RESTART
        PowerAction.LOCK_NOW -> LOCK_NOW
        PowerAction.EMERGENCY_CALL -> EMERGENCY_CALL
        PowerAction.POWER_OFF -> POWER_OFF
    }
}

/**
 * Full-screen RamsOS Power menu (`GlobalActions` replacement).
 *
 * Uses the fixed RamsOS slot map on a full-bleed [Rams.Paper] surface:
 *  - [Header] `"Power"` at the 85 dp text column with [CloseKey] at right (hidden while
 *    shutting down / restarting).
 *  - [PairRow] above the footer holding equal 183.5 x 48 dp buttons (`Restart` at left;
 *    `Lock now` or `Emergency call` at right when applicable).
 *  - [Footer] holding the screen's single filled `main = true` button (`Power off`, filled
 *    [Rams.Red] with [Rams.Paper] text) at Footer left, and optional standard `Emergency call`
 *    (`LightTone` body, `Ink` text) at Footer right when `Lock now` occupies `PairRow` right.
 */
@Composable
fun RamsPowerMenu(
    state: RamsPowerMenuState,
    onPowerOff: () -> Unit,
    onRestart: () -> Unit,
    onLockNow: () -> Unit,
    onEmergencyCall: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    status: StatusLineState? = null,
) {
    val layout = RamsPowerMenuLogic.resolveLayout(state)

    fun dispatch(action: PowerAction) {
        when (action) {
            PowerAction.POWER_OFF -> onPowerOff()
            PowerAction.RESTART -> onRestart()
            PowerAction.LOCK_NOW -> onLockNow()
            PowerAction.EMERGENCY_CALL -> onEmergencyCall()
        }
    }

    RamsScreen(
        modifier = modifier.semantics { testTag = RamsPowerMenuTags.ROOT },
        status = status,
    ) {
        Header(
            title = layout.title,
            back = null,
            close = layout.showClose,
            onClose = onClose,
        )

        if (layout.statusMessage != null) {
            Spacer(Modifier.height(24.dp))
            Label(
                text = layout.statusMessage,
                size = 17.sp,
                color = Rams.QuietInk,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        testTag = RamsPowerMenuTags.STATUS_MESSAGE
                        liveRegion = LiveRegionMode.Polite
                    },
            )
        }

        Spacer(Modifier.weight(1f))

        if (layout.pairLeft != null || layout.pairRight != null) {
            PairRow(
                left = {
                    val slot = layout.pairLeft
                    if (slot != null) {
                        PowerMenuSlotButton(slot = slot, onClick = { dispatch(slot.action) })
                    } else {
                        Spacer(Modifier.width(Grid.Button))
                    }
                },
                right = {
                    val slot = layout.pairRight
                    if (slot != null) {
                        PowerMenuSlotButton(slot = slot, onClick = { dispatch(slot.action) })
                    } else {
                        Spacer(Modifier.width(Grid.Button))
                    }
                },
            )
        }

        if (layout.footerLeft != null || layout.footerRight != null) {
            Footer {
                val left = layout.footerLeft
                if (left != null) {
                    PowerMenuSlotButton(slot = left, onClick = { dispatch(left.action) })
                }
                Spacer(Modifier.weight(1f))
                val right = layout.footerRight
                if (right != null) {
                    PowerMenuSlotButton(slot = right, onClick = { dispatch(right.action) })
                }
            }
        }
    }
}

@Composable
private fun PowerMenuSlotButton(
    slot: PowerSlotSpec,
    onClick: () -> Unit,
) {
    HairlineButton(
        text = slot.action.label,
        onClick = onClick,
        modifier = Modifier
            .width(Grid.Button)
            .semantics { testTag = RamsPowerMenuTags.tagFor(slot.action) },
        color = Color(slot.colorArgb),
        main = slot.isMain,
    )
}

/**
 * View factory for P3.7 `SystemUI` `GlobalActions` integration.
 *
 * Mounts [RamsPowerMenu] inside a [ComposeView] backed by [ComposeViewOwner] when
 * `R.bool.config_vibeosRamsUiEnabled` is true, so `GlobalActionsComponent` /
 * `GlobalActionsDialogLite` can host the full-screen RamsOS Power menu and shutdown UI
 * without pulling `SystemUI-core` into `RamsSystemUILib`.
 */
object RamsPowerMenuViewFactory {

    data class Handle(
        val view: ComposeView,
        val owner: ComposeViewOwner,
    ) {
        fun onShow() = owner.onResume()
        fun onHide() = owner.onStop()
        fun onDestroy() = owner.onDestroy()
    }

    fun create(
        context: Context,
        stateFlow: StateFlow<RamsPowerMenuState>,
        onPowerOff: () -> Unit,
        onRestart: () -> Unit,
        onLockNow: () -> Unit,
        onEmergencyCall: () -> Unit,
        onClose: () -> Unit,
        statusFlow: StateFlow<StatusLineState?>? = null,
    ): Handle {
        val owner = ComposeViewOwner().apply { onCreate() }
        val view = owner.createComposeView(
            context = context,
            strategy = ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        ) {
            val state by stateFlow.collectAsStateWithLifecycle()
            val status = if (statusFlow != null) {
                statusFlow.collectAsStateWithLifecycle().value
            } else {
                null
            }
            RamsPowerMenu(
                state = state,
                onPowerOff = onPowerOff,
                onRestart = onRestart,
                onLockNow = onLockNow,
                onEmergencyCall = onEmergencyCall,
                onClose = onClose,
                status = status,
            )
        }
        return Handle(view = view, owner = owner)
    }
}
