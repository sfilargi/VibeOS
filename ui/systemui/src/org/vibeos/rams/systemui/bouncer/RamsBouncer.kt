/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.content.Context
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeTrack
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/** Digit on a v5 PIN / SIM key: 28 sp, Light (300), line-height 1 (`Pin.dc.html:33`). */
internal val VibePinKeyDigitStyle = vibeTextStyle(28.sp, FontWeight.Light, 1.em)

/**
 * Production VibeOS v5 bouncer root (`Overlays.Bouncer` replacement in SystemUI Flexiglass).
 *
 * Routes strictly to the active authentication challenge from `AuthenticationInteractor` /
 * `SimBouncerInteractor`:
 *  - [BouncerAuthMethod.Pin] -> [RamsPinBouncer] (mockup `Pin`)
 *  - [BouncerAuthMethod.Password] -> [RamsPasswordBouncer]
 *  - [BouncerAuthMethod.Pattern] -> [RamsPatternBouncer]
 *  - [BouncerAuthMethod.Sim] -> [RamsSimBouncer]
 *
 * Guarantees:
 *  - Full-bleed `#000000` VibeOS v5 surface with `#F4ECDB` cream controls and `#F26B1F` accents.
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

    // Every pointer down on the bouncer is reported before any control consumes it, so the
    // falsing collector skips the gesture (AOSP: PinBouncer digit/backspace/enter
    // onPointerDown and PatternBouncer onDragStart -> BouncerInteractor.onDown ->
    // FalsingInteractor.avoidGesture). Without it each key press counted as an unclassified
    // lock-screen gesture, the false belief passed 0.9 and SceneContainerStartable hid the
    // bouncer ("Falsing detected").
    val inputModifier = modifier.pointerInput(bridge) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            bridge.onPointerDown()
        }
    }

    when (state.authMethod) {
        BouncerAuthMethod.Pin -> RamsPinBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = inputModifier,
        )

        BouncerAuthMethod.Password -> RamsPasswordBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = inputModifier,
        )

        BouncerAuthMethod.Pattern -> RamsPatternBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = inputModifier,
        )

        BouncerAuthMethod.Sim -> RamsSimBouncer(
            state = state,
            bridge = bridge,
            statusInputs = statusInputs,
            showStatusLine = showStatusLine,
            idleTimeoutMs = idleTimeoutMs,
            modifier = inputModifier,
        )

        BouncerAuthMethod.None -> {
            LaunchedEffect(Unit) {
                bridge.onDismissToLock()
            }
            VibeTheme {
                VibeScreen(
                    modifier = modifier.semantics { testTag = RamsBouncerTags.ROOT },
                ) {}
            }
        }
    }
}

/**
 * Convenience factory for `BouncerOverlay` when hosting [RamsBouncer] in a [ComposeView].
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
 * Shared edge-to-edge `#000000` v5 bouncer frame hosting [content] directly in a full-size
 * [VibeScreen] so mockup coordinates (`top = 40.dp` back button, `top = 250.dp` PIN dots,
 * `top = 328.dp` keypad, `bottom = 48.dp` emergency groove) match `Pin.dc.html` 1:1.
 * When [showStatusLine] is true, overlays a transparent [RamsStatusLine] in the top cutout band.
 */
@Composable
fun RamsBouncerFrame(
    statusInputs: RamsStatusLineInputs,
    showStatusLine: Boolean,
    applyImePadding: Boolean = false,
    onReturnToCall: (() -> Unit)? = null,
    onHardwareKey: ((KeyEventType, Int) -> Boolean)? = null,
    requestKeyFocus: Boolean = onHardwareKey != null && !applyImePadding,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    // Request Compose focus on non-IME bouncers (PIN, SIM) so physical keyboards and
    // `adb shell input text` / `input keyevent` deliver key events to `onPreviewKeyEvent`,
    // matching AOSP's PinInputDisplay.kt:168-179 / PinBouncer.kt:136-140,660-668.
    val keyFocusRequester = remember { FocusRequester() }
    var hasKeyFocus by remember { mutableStateOf(false) }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused

    if (requestKeyFocus) {
        LaunchedEffect(Unit) {
            runCatching { keyFocusRequester.requestFocus() }
        }
        LaunchedEffect(isWindowFocused, hasKeyFocus) {
            if (isWindowFocused && !hasKeyFocus) {
                runCatching { keyFocusRequester.requestFocus() }
            }
        }
    }

    val keyModifier = if (onHardwareKey != null) {
        Modifier
            .onPreviewKeyEvent { event ->
                onHardwareKey(event.type, event.nativeKeyEvent.keyCode)
            }
            .then(
                if (requestKeyFocus) {
                    Modifier
                        .focusRequester(keyFocusRequester)
                        .onFocusChanged { hasKeyFocus = it.hasFocus }
                        .focusable()
                } else {
                    Modifier
                },
            )
    } else {
        Modifier
    }

    VibeTheme {
        VibeScreen(
            modifier = modifier
                .then(if (applyImePadding) Modifier.imePadding() else Modifier)
                .then(keyModifier)
                .semantics { testTag = RamsBouncerTags.ROOT },
        ) {
            content()
            if (showStatusLine) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .semantics { testTag = RamsBouncerTags.STATUS_LINE },
                ) {
                    RamsStatusLine(
                        inputs = statusInputs.copy(showTime = true),
                        backgroundColor = Color.Transparent,
                        onOpenControls = null,
                        onPullDownControls = null,
                        onReturnToCall = onReturnToCall,
                    )
                }
            }
        }
    }
}

/**
 * Centred `14 dp` cream PIN dots (`20 dp` apart), matching `Pin.dc.html:25-29`.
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
            .height(14.dp)
            .semantics {
                testTag = RamsBouncerTags.PIN_DOTS
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) {
            Box(
                Modifier
                    .size(14.dp)
                    .background(VibeTheme.colors.content, CircleShape),
            )
        }
    }
}

/**
 * Single centred `15 sp` status/error readout: orange accent (`VibeTheme.colors.accent`) for
 * errors, lockout countdown, and wipe warnings; muted cream (`VibeAlpha.Muted`) for StrongAuth
 * boot/lockdown prompts.
 */
@Composable
internal fun RamsBouncerMessage(
    message: BouncerDisplayMessage?,
    modifier: Modifier = Modifier,
) {
    val text = message?.text.orEmpty()
    if (text.isEmpty()) return
    val isAlert = message?.tone == BouncerMessageTone.Alert
    VibeText(
        text = text,
        style = VibeTheme.type.bodySmall,
        color = if (isAlert) VibeTheme.colors.accent else VibeTheme.colors.content,
        alpha = if (isAlert) 1f else VibeAlpha.Muted,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VibeTheme.dimens.pageMargin)
            .semantics {
                testTag = RamsBouncerTags.MESSAGE
                liveRegion = LiveRegionMode.Polite
            },
    )
}

/**
 * `72 dp` outlined round key matching `Pin.dc.html:33`. While pressed it takes the quiet
 * cream tint (`VibeAlpha.Tint`). Disabled keys dim cleanly during hardware lockout.
 */
@Composable
internal fun VibePinKeyButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(72.dp)
            .alpha(if (enabled) 1f else VibeAlpha.Muted)
            .clip(CircleShape)
            .then(
                if (pressed && enabled) Modifier.background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Tint))
                else Modifier,
            )
            .vibeOutline(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * Full-width bottom emergency swipe groove (`left 24, right 24, bottom 48`, `92 dp` tall),
 * matching `Pin.dc.html:40-45` ("Swipe right to make an emergency call"). Switches to
 * "Swipe right to return to call" when a call is ongoing, or omits when [actionButton] is None.
 */
@Composable
internal fun BoxScope.VibeBouncerEmergencyTrack(
    actionButton: BouncerActionButtonState,
    onEmergencyCall: () -> Unit,
    onReturnToCall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (actionButton == BouncerActionButtonState.None) return
    val d = VibeTheme.dimens
    val scope = rememberCoroutineScope()
    val knobState = rememberSwipeKnobState()
    val isReturnToCall = actionButton == BouncerActionButtonState.ReturnToCall

    BoxWithConstraints(
        modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(start = d.pageMargin, end = d.pageMargin, bottom = d.floatingBottom),
    ) {
        SwipeTrack(
            direction = SwipeDirection.Right,
            length = maxWidth,
            goalIcon = if (isReturnToCall) VibeIcons.Phone else VibeIcons.Siren,
            contentDescription = if (isReturnToCall) {
                "Swipe right to return to call"
            } else {
                "Swipe right to make an emergency call"
            },
            state = knobState,
            modifier = Modifier.semantics {
                testTag = if (isReturnToCall) {
                    RamsBouncerTags.RETURN_TO_CALL_BUTTON
                } else {
                    RamsBouncerTags.EMERGENCY_BUTTON
                }
            },
            onComplete = {
                if (isReturnToCall) onReturnToCall() else onEmergencyCall()
                scope.launch { knobState.reset() }
            },
        )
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
