/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.systemui.statusbar.RamsStatusLine
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

/** Semantics test tags for [RamsBouncer] and its four authentication surfaces. */
object RamsBouncerTags {
    const val ROOT = "rams_bouncer_root"
    const val STATUS_LINE = "rams_bouncer_status_line"
    const val PIN_DOTS = "rams_bouncer_pin_dots"
    const val MESSAGE = "rams_bouncer_message"
    const val PASSWORD_FIELD = "rams_bouncer_password_field"
    const val PATTERN_GRID = "rams_bouncer_pattern_grid"
    const val EMERGENCY_BUTTON = "rams_bouncer_emergency"
    const val RETURN_TO_CALL_BUTTON = "rams_bouncer_return_to_call"
    const val SUBMIT_BUTTON = "rams_bouncer_submit"
    const val DISABLE_ESIM_BUTTON = "rams_bouncer_disable_esim"
    const val SIM_CONTEXT_LABEL = "rams_bouncer_sim_context"
}

/**
 * Production RamsOS bouncer root (`Overlays.Bouncer` replacement in SystemUI Flexiglass).
 *
 * Routes strictly to the active authentication challenge from `AuthenticationInteractor` /
 * `SimBouncerInteractor`:
 *  - [BouncerAuthMethod.Pin] → [RamsPinBouncer]
 *  - [BouncerAuthMethod.Password] → [RamsPasswordBouncer]
 *  - [BouncerAuthMethod.Pattern] → [RamsPatternBouncer]
 *  - [BouncerAuthMethod.Sim] → [RamsSimBouncer]
 *
 * Guarantees:
 *  - Full-bleed `Rams.Paper` (`#F2F2F0`) surface with zero dark mode, blur, or Material widgets.
 *  - `RamsStatusLine(showTime = true)` in the top band flanking the display cutout.
 *  - Hardware/framework lockout deadline enforcement via monotonic `elapsedRealtimeMs()`.
 *  - 20-second touch-inactivity timeout clearing buffered credentials and returning to Lock.
 *  - Input buffer clearing and `bridge.onUiDestroyed()` cleanup on disposal.
 */
@Composable
fun RamsBouncer(
    bridge: RamsBouncerBridge,
    statusInputs: RamsStatusLineInputs = RamsStatusLineInputs(showTime = true),
    modifier: Modifier = Modifier,
    showStatusLine: Boolean = true,
    idleTimeoutMs: Long = RamsBouncerLogic.IDLE_TIMEOUT_MS,
) {
    val state by bridge.state.collectAsStateWithLifecycle()

    DisposableEffect(bridge) {
        onDispose {
            bridge.onUiDestroyed()
        }
    }

    when (state.authMethod) {
        BouncerAuthMethod.Pin -> RamsPinBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = modifier,
        )

        BouncerAuthMethod.Password -> RamsPasswordBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = modifier,
        )

        BouncerAuthMethod.Pattern -> RamsPatternBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = modifier,
        )

        BouncerAuthMethod.Sim -> RamsSimBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = modifier,
        )

        BouncerAuthMethod.None -> {
            LaunchedEffect(Unit) {
                bridge.onDismissToLock()
            }
            Box(
                modifier
                    .fillMaxSize()
                    .background(Rams.Paper)
                    .semantics { testTag = RamsBouncerTags.ROOT },
            )
        }
    }
}

/**
 * Convenience factory for P3.7 `BouncerOverlay` when hosting [RamsBouncer] in a [ComposeView]
 * (Flexiglass Compose overlays can invoke [RamsBouncer] directly).
 */
object RamsBouncerViewFactory {
    fun create(
        context: Context,
        bridge: RamsBouncerBridge,
        statusInputs: RamsStatusLineInputs = RamsStatusLineInputs(showTime = true),
        showStatusLine: Boolean = true,
        rootModifier: Modifier = Modifier,
    ): ComposeView = ComposeView(context).apply {
        setContent {
            RamsBouncer(
                bridge = bridge,
                statusInputs = statusInputs,
                showStatusLine = showStatusLine,
                modifier = rootModifier,
            )
        }
    }
}

/**
 * Shared edge-to-edge `Rams.Paper` bouncer frame with `RamsStatusLine(showTime = true)` in the
 * top band (`Grid.Top`), `24 dp` margins, bottom clearance (`Grid.Bottom`), optional IME inset
 * handling for [RamsPasswordBouncer], and hardware key interception.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RamsBouncerFrame(
    statusInputs: RamsStatusLineInputs,
    showStatusLine: Boolean,
    applyImePadding: Boolean = false,
    onReturnToCall: (() -> Unit)? = null,
    onHardwareKey: ((KeyEventType, Int) -> Boolean)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val statusTopDp = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(density).toDp() }
    val navBottomDp = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(density).toDp() }
    val cutoutLeftDp = with(density) { cutout.getLeft(density, layoutDirection).toDp() }
    val cutoutRightDp = with(density) { cutout.getRight(density, layoutDirection).toDp() }

    val topBandHeight = max(Grid.Top, statusTopDp)
    val startPadding = max(Grid.Margin, cutoutLeftDp)
    val endPadding = max(Grid.Margin, cutoutRightDp)
    val bottomClearance = max(Grid.Bottom, navBottomDp)

    val keyModifier = if (onHardwareKey != null) {
        Modifier.onPreviewKeyEvent { event ->
            onHardwareKey(event.type, event.nativeKeyEvent.keyCode)
        }
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Rams.Paper)
            .then(if (applyImePadding) Modifier.imePadding() else Modifier)
            .padding(start = startPadding, end = endPadding)
            .then(keyModifier)
            .semantics { testTag = RamsBouncerTags.ROOT },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topBandHeight)
                .semantics { testTag = RamsBouncerTags.STATUS_LINE },
        ) {
            if (showStatusLine) {
                RamsStatusLine(
                    inputs = statusInputs.copy(showTime = true),
                    horizontalMargin = 0.dp,
                    onOpenControls = null,
                    onPullDownControls = null,
                    onReturnToCall = onReturnToCall,
                )
            }
        }
        content()
        if (bottomClearance > 0.dp) {
            Spacer(Modifier.height(bottomClearance))
        }
    }
}

/**
 * Centred `16 dp` `Rams.Ink` PIN dot row (`8 dp` spacing), matching `PinMockup` (`Screens.kt:89`).
 * Digits themselves are never rendered or exposed via accessibility text.
 */
@Composable
internal fun RamsPinDots(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val spoken = if (count == 1) "1 digit entered" else "$count digits entered"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 16.dp)
            .semantics {
                testTag = RamsBouncerTags.PIN_DOTS
                contentDescription = spoken
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) {
            Box(
                Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Rams.Ink),
            )
        }
    }
}

/**
 * Single centred `15 sp` status/error readout: `Rams.Red` for errors, lockout countdown, and
 * wipe warnings; `Rams.QuietInk` for StrongAuth boot/lockdown prompts.
 */
@Composable
internal fun RamsBouncerMessage(
    message: BouncerDisplayMessage?,
    modifier: Modifier = Modifier,
) {
    val text = message?.text.orEmpty()
    val color = when (message?.tone) {
        BouncerMessageTone.Alert -> Rams.Red
        BouncerMessageTone.Quiet, null -> Rams.QuietInk
    }
    Label(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                testTag = RamsBouncerTags.MESSAGE
                liveRegion = LiveRegionMode.Polite
            },
        size = 15.sp,
        color = color,
        align = TextAlign.Center,
    )
}

/**
 * Standard RamsOS bouncer footer matching `PinMockup` (`colour-code.png`):
 *  - Left: filled Braun leaf-green `Emergency call` (or `Return to call`) bound to
 *    `BouncerActionButtonInteractor`, or omitted when [actionButton] is [BouncerActionButtonState.None].
 *  - Right: optional `183.5 dp` [ForwardButton] (idle outline until ready, active `LightTone`/`Ink`
 *    once ready).
 */
@Composable
internal fun RamsBouncerFooter(
    actionButton: BouncerActionButtonState,
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    rightLabel: String? = null,
    rightArrow: String? = null,
    canSubmit: Boolean = false,
    onSubmit: () -> Unit = {},
) {
    Footer {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Grid.KeyGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                when (actionButton) {
                    BouncerActionButtonState.EmergencyCall -> HairlineButton(
                        text = "Emergency call",
                        onClick = onEmergencyCall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = RamsBouncerTags.EMERGENCY_BUTTON },
                        color = Rams.Green,
                        main = true,
                    )

                    BouncerActionButtonState.ReturnToCall -> HairlineButton(
                        text = "Return to call",
                        onClick = onReturnToCall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = RamsBouncerTags.RETURN_TO_CALL_BUTTON },
                        color = Rams.Green,
                        main = true,
                    )

                    BouncerActionButtonState.None -> Unit
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (rightLabel != null) {
                    ForwardButton(
                        text = rightLabel,
                        arrow = rightArrow,
                        onClick = onSubmit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = RamsBouncerTags.SUBMIT_BUTTON },
                        color = if (canSubmit) Rams.Ink else Rams.QuietInk,
                        enabled = canSubmit,
                    )
                }
            }
        }
    }
}

/**
 * Tracks live remaining lockout seconds against monotonic [elapsedRealtimeMs] while
 * [lockoutEndElapsedMs] is in the future, re-enabling bouncer input the moment it expires.
 */
@Composable
internal fun rememberLockoutRemainingSeconds(
    lockoutEndElapsedMs: Long?,
    elapsedRealtimeMs: () -> Long,
): Int {
    var remaining by remember(lockoutEndElapsedMs) {
        mutableIntStateOf(
            RamsBouncerLogic.remainingLockoutSeconds(lockoutEndElapsedMs, elapsedRealtimeMs()),
        )
    }

    LaunchedEffect(lockoutEndElapsedMs) {
        if (lockoutEndElapsedMs == null || lockoutEndElapsedMs <= 0L) {
            remaining = 0
            return@LaunchedEffect
        }
        while (true) {
            val now = elapsedRealtimeMs()
            val secs = RamsBouncerLogic.remainingLockoutSeconds(lockoutEndElapsedMs, now)
            remaining = secs
            if (secs <= 0) break
            val remMs = RamsBouncerLogic.remainingLockoutMs(lockoutEndElapsedMs, now)
            val stepMs = ((remMs - 1L) % 1000L + 1L).coerceIn(50L, 1000L)
            delay(stepMs)
        }
    }
    return remaining
}

/**
 * Drives the 20-second touch-inactivity timeout: whenever [timeoutMs] elapses since
 * [lastInteractionElapsedMs] while [!paused], invokes [onTimeout] to clear buffered input
 * and return to `Scenes.Lockscreen`.
 */
@Composable
internal fun RamsBouncerIdleEffect(
    lastInteractionElapsedMs: Long,
    elapsedRealtimeMs: () -> Long,
    paused: Boolean,
    timeoutMs: Long = RamsBouncerLogic.IDLE_TIMEOUT_MS,
    onTimeout: () -> Unit,
) {
    if (timeoutMs <= 0L) return
    LaunchedEffect(lastInteractionElapsedMs, paused, timeoutMs) {
        if (paused) return@LaunchedEffect
        while (true) {
            val now = elapsedRealtimeMs()
            val rem = RamsBouncerLogic.remainingIdleMs(
                lastInteractionElapsedMs = lastInteractionElapsedMs,
                nowElapsedMs = now,
                timeoutMs = timeoutMs,
            )
            if (rem <= 0L) {
                onTimeout()
                break
            }
            delay(rem)
        }
    }
}

/** Convenience helper storing a monotonic interaction timestamp resettable from callbacks. */
internal class IdleInteractionTracker(
    private val elapsedRealtimeMs: () -> Long,
) {
    var lastInteractionElapsedMs by mutableLongStateOf(elapsedRealtimeMs())
        private set

    fun recordInteraction() {
        lastInteractionElapsedMs = elapsedRealtimeMs()
    }
}

@Composable
internal fun rememberIdleTracker(elapsedRealtimeMs: () -> Long): IdleInteractionTracker =
    remember(elapsedRealtimeMs) { IdleInteractionTracker(elapsedRealtimeMs) }

/** Helper state container holding transient error text shown after local validation failures. */
internal class TransientBouncerFeedback {
    var showFailureMessage by mutableStateOf(false)
    var transientError by mutableStateOf<String?>(null)

    fun clear() {
        showFailureMessage = false
        transientError = null
    }
}

@Composable
internal fun rememberTransientFeedback(): TransientBouncerFeedback =
    remember { TransientBouncerFeedback() }
