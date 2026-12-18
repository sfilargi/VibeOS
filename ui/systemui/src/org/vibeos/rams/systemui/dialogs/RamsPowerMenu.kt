/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeKnob
import com.vibeos.ui.components.SwipeKnobState
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.vibeos.rams.design.ComposeViewOwner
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

private data class PowerGrooveSpec(
    val action: PowerAction,
    val label: String,
    val icon: ImageVector,
    val status: String,
    val top: Dp,
)

private val PowerKnob = 80.dp
private val PowerKnobInset = 4.5.dp

/**
 * Full-screen VibeOS v5 Power menu (`GlobalActions` replacement, mockup `PanelPower`).
 *
 * Ports `PanelPowerScreen.kt` (`PanelPower.dc.html`) directly onto real `GlobalActions` hooks:
 *  - `ScreenHeader("Power", nav = HeaderNav.close(onClose))` (close hidden during system shutdown)
 *  - Three `92 dp` swipe-right-to-confirm grooves (`Power off` at `150 dp`, `Restart` at `310 dp`,
 *    and `Emergency` at `470 dp` when telephony/emergency affordance is available)
 *  - `ListRow` for `Lockdown` (when `state.showLockNow` is true) and optional `Find My Device`
 *    (only when `state.showFindMyDevice` is true; off by default in live builds — no Google services)
 *  - Calm spinner-free status sentence (`Powering off…`, `Restarting…`, `Calling emergency services…`)
 *    when confirmed or during `showShutdownUi`, plus `"Swipe a button all the way right to confirm"`
 *    when idle.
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
    @Suppress("UNUSED_PARAMETER") status: StatusLineState? = null,
    onFindMyDevice: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var localDone by remember { mutableStateOf<PowerAction?>(null) }
    val activeAction = state.actionInProgress ?: localDone
    val isSystemShutdown = state.actionInProgress != null

    val grooves = buildList {
        add(PowerGrooveSpec(PowerAction.POWER_OFF, "Power off", VibeIcons.Power, "Powering off…", 150.dp))
        add(PowerGrooveSpec(PowerAction.RESTART, "Restart", VibeIcons.Refresh, "Restarting…", 310.dp))
        if (state.showEmergencyCall) {
            add(
                PowerGrooveSpec(
                    PowerAction.EMERGENCY_CALL,
                    "Emergency",
                    VibeIcons.Siren,
                    "Calling emergency services…",
                    470.dp,
                ),
            )
        }
    }
    val powerOffKnob = rememberSwipeKnobState()
    val restartKnob = rememberSwipeKnobState()
    val emergencyKnob = rememberSwipeKnobState()
    fun knobFor(action: PowerAction): SwipeKnobState = when (action) {
        PowerAction.POWER_OFF -> powerOffKnob
        PowerAction.RESTART -> restartKnob
        PowerAction.EMERGENCY_CALL -> emergencyKnob
        PowerAction.LOCK_NOW -> powerOffKnob
    }

    VibeTheme {
        val margin = VibeTheme.dimens.pageMargin

        VibeScreen(
            modifier = modifier.semantics { testTag = RamsPowerMenuTags.ROOT },
        ) {
            grooves.forEach { spec ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spec.top, start = margin, end = margin),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VibeText(spec.label, VibeTheme.type.label)
                    PowerGroove(
                        label = spec.label,
                        icon = spec.icon,
                        state = knobFor(spec.action),
                        enabled = activeAction == null,
                        tag = RamsPowerMenuTags.tagFor(spec.action),
                        onComplete = {
                            if (activeAction == null) {
                                localDone = spec.action
                                when (spec.action) {
                                    PowerAction.POWER_OFF -> onPowerOff()
                                    PowerAction.RESTART -> onRestart()
                                    PowerAction.EMERGENCY_CALL -> {
                                        onEmergencyCall()
                                        localDone = null
                                        scope.launch { emergencyKnob.reset() }
                                    }
                                    PowerAction.LOCK_NOW -> Unit
                                }
                            }
                        },
                    )
                }
            }

            if (state.showLockNow || state.showFindMyDevice) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 640.dp, start = margin, end = margin),
                ) {
                    if (state.showLockNow) {
                        ListRow(
                            title = "Lockdown",
                            subtitle = "Turn off fingerprint unlock and notifications on the lock screen",
                            leading = { IconBadge(VibeIcons.Lock) },
                            onClick = if (activeAction == null) onLockNow else null,
                            modifier = Modifier.semantics { testTag = RamsPowerMenuTags.LOCK_NOW },
                        )
                    }
                    if (state.showFindMyDevice) {
                        ListRow(
                            title = "Find My Device",
                            subtitle = state.findMyDeviceStatus,
                            leading = { IconBadge(VibeIcons.MapPin) },
                            onClick = onFindMyDevice ?: {},
                        )
                    }
                }
            }

            if (activeAction != null) {
                val statusText = when (activeAction) {
                    PowerAction.POWER_OFF -> "Powering off…"
                    PowerAction.RESTART -> "Restarting…"
                    PowerAction.EMERGENCY_CALL -> "Calling emergency services…"
                    PowerAction.LOCK_NOW -> "Locking…"
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 48.dp)
                        .semantics {
                            testTag = RamsPowerMenuTags.STATUS_MESSAGE
                            liveRegion = LiveRegionMode.Polite
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VibeText(statusText, VibeTheme.type.label)
                    if (!isSystemShutdown) {
                        PillButton(
                            text = "Cancel",
                            onClick = {
                                localDone = null
                                scope.launch {
                                    powerOffKnob.reset()
                                    restartKnob.reset()
                                    emergencyKnob.reset()
                                }
                            },
                        )
                    }
                }
            } else {
                VibeText(
                    text = "Swipe a button all the way right to confirm",
                    style = VibeTheme.type.meta,
                    alpha = VibeAlpha.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 60.dp),
                )
            }

            Box(Modifier.align(Alignment.TopStart)) {
                ScreenHeader(
                    title = RamsPowerMenuLogic.TITLE,
                    nav = if (!isSystemShutdown) HeaderNav.close(onClose) else null,
                )
            }
        }
    }
}

/**
 * Full-width `92 dp` swipe-right groove (`PanelPower.dc.html:27`): `80 dp` knob on left,
 * `26 dp` goal icon on right.
 */
@Composable
private fun PowerGroove(
    label: String,
    icon: ImageVector,
    state: SwipeKnobState,
    enabled: Boolean,
    tag: String,
    onComplete: () -> Unit,
) {
    val inset = VibeTheme.dimens.outline + PowerKnobInset
    val thickness = PowerKnob + inset * 2
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val length = maxWidth
        Box(
            modifier = Modifier
                .size(width = length, height = thickness)
                .vibeOutline(RoundedCornerShape(thickness / 2))
                .padding(inset),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(PowerKnob),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(icon, 26.dp)
            }
            SwipeKnob(
                state = state,
                direction = SwipeDirection.Right,
                forwardTravel = length - inset * 2 - PowerKnob,
                contentDescription = "Swipe right to $label",
                size = PowerKnob,
                enabled = enabled,
                onForward = onComplete,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .semantics { testTag = tag },
            )
        }
    }
}

/**
 * View factory for `SystemUI` `GlobalActions` integration (`RamsGlobalActionsHost`).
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
