/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.SwitchRow

/**
 * Incoming call screen (`phone-incoming` and `phone-incoming-unknown`).
 *
 * No Back, no Close: the call is answered or declined, never left hanging.
 * Every line stays at the exact same vertical coordinates as [PhoneCallContent] so nothing
 * jumps when answered. Decline (red) stays at footer left; Answer (green) stays at footer right
 * and never swap positions.
 */
@Composable
fun ColumnScope.PhoneIncomingContent(
    call: ActiveCallUiState,
    onSilence: () -> Unit,
    onDecline: () -> Unit,
    onAnswer: () -> Unit,
) {
    Header(null, close = false)
    Name(call.displayTitle, tabular = call.isTitleTabular)
    Spacer(Modifier.height(16.dp))
    Label(
        text = call.subtitleLine,
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = call.isSubtitleTabular,
        maxLines = 1,
        ellipsis = true,
    )
    Spacer(Modifier.height(40.dp))
    Label(InCallFormatting.formatPhaseLabel(call.phase), size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    PairRow(
        left = {
            if (call.ringerSilenced) {
                HairlineButton(
                    text = "Silenced",
                    onClick = {},
                    modifier = Modifier.width(Grid.Button),
                    color = Rams.QuietInk,
                    enabled = false,
                )
            } else {
                HairlineButton(
                    text = "Silence",
                    onClick = onSilence,
                    modifier = Modifier.width(Grid.Button),
                )
            }
        },
        right = {},
    )
    Footer {
        HairlineButton(
            text = "Decline",
            onClick = onDecline,
            modifier = Modifier.width(Grid.Button),
            color = Rams.Red,
            main = true,
        )
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = "Answer",
            onClick = onAnswer,
            modifier = Modifier.width(Grid.Button),
            color = Rams.Green,
            main = true,
        )
    }
}

/**
 * Active / dialing / holding call screen (`phone-call`).
 *
 * Pressing Close finishes [InCallActivity] without ending the call; `RamsStatusLine` then shows
 * `"On a call  MM:SS"` in green on every screen and returns here when touched.
 */
@Composable
fun ColumnScope.PhoneCallContent(
    call: ActiveCallUiState,
    elapsedText: String,
    onToggleMute: (Boolean) -> Unit,
    onToggleSpeaker: (Boolean) -> Unit,
    onOpenKeypad: () -> Unit,
    onEndCall: () -> Unit,
    onClose: () -> Unit,
    onAnswerWaiting: () -> Unit = {},
    onDeclineWaiting: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onEndHeldCall: () -> Unit = {},
) {
    val timerColor = if (call.connectTimeMillis > 0L || call.phase == ActiveCallPhase.ACTIVE) {
        Rams.Ink
    } else {
        Rams.QuietInk
    }
    val hasSecondaryCall = call.waitingCall != null || call.heldCall != null

    Header(null, close = true, onClose = onClose)
    Name(call.displayTitle, tabular = call.isTitleTabular)
    Spacer(Modifier.height(16.dp))
    Label(
        text = call.subtitleLine,
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = call.isSubtitleTabular,
        maxLines = 1,
        ellipsis = true,
    )
    Spacer(Modifier.height(if (hasSecondaryCall) 24.dp else 40.dp))
    Label(InCallFormatting.formatPhaseLabel(call.phase), size = 15.sp, color = Rams.QuietInk)
    // Shift -4 dp left so the figure 0's ink meets the margin, matching Face and PhoneCallMockup.
    Label(
        text = elapsedText,
        modifier = Modifier.offset(x = (-4).dp),
        size = 88.sp,
        weight = FontWeight.Light,
        color = timerColor,
        tabular = true,
        maxLines = 1,
    )
    Spacer(Modifier.height(if (hasSecondaryCall) 16.dp else 24.dp))
    Hairline()
    SwitchRow(
        title = "Mute",
        state = InCallFormatting.formatMuteSubtitle(call.isMuted),
        on = call.isMuted,
        onToggle = onToggleMute,
    )
    Hairline()
    SwitchRow(
        title = "Speaker",
        state = InCallFormatting.formatSpeakerSubtitle(call.audioRoute, call.bluetoothDeviceName),
        on = call.isSpeakerOn,
        onToggle = onToggleSpeaker,
    )
    Hairline()
    PageRow(
        title = "Keypad",
        state = "Send tones to a menu",
        onClick = onOpenKeypad,
    )
    Hairline()
    Spacer(Modifier.weight(1f))
    val waiting = call.waitingCall
    val held = call.heldCall
    if (waiting != null) {
        Label(
            text = "Incoming call",
            size = 13.sp,
            color = Rams.QuietInk,
        )
        Label(
            text = waiting.displayTitle,
            size = 17.sp,
            tabular = waiting.isTitleTabular,
            maxLines = 1,
            ellipsis = true,
        )
        Spacer(Modifier.height(8.dp))
        PairRow(
            left = {
                HairlineButton(
                    text = "Decline",
                    onClick = onDeclineWaiting,
                    modifier = Modifier.width(Grid.Button),
                    color = Rams.Red,
                    main = false,
                )
            },
            right = {
                HairlineButton(
                    text = "Answer",
                    onClick = onAnswerWaiting,
                    modifier = Modifier.width(Grid.Button),
                    color = Rams.Green,
                    main = true,
                )
            },
        )
    } else if (held != null) {
        Label(
            text = "On hold  \u00B7  ${held.displayTitle}",
            size = 15.sp,
            color = Rams.QuietInk,
            tabular = held.isTitleTabular,
            maxLines = 1,
            ellipsis = true,
        )
        Spacer(Modifier.height(8.dp))
        PairRow(
            left = {
                HairlineButton(
                    text = "Swap",
                    onClick = onSwapCalls,
                    modifier = Modifier.width(Grid.Button),
                )
            },
            right = {
                HairlineButton(
                    text = "End held",
                    onClick = onEndHeldCall,
                    modifier = Modifier.width(Grid.Button),
                    color = Rams.Red,
                    main = false,
                )
            },
        )
    }
    Footer {
        HairlineButton(
            text = "End call",
            onClick = onEndCall,
            color = Rams.Red,
            main = true,
        )
        if (call.phase == ActiveCallPhase.HOLDING && held == null && waiting == null) {
            Spacer(Modifier.weight(1f))
            HairlineButton(
                text = "Resume",
                onClick = onSwapCalls,
                modifier = Modifier.width(Grid.Button),
            )
        }
    }
}

/**
 * In-call DTMF keypad (`phone-call-keypad`).
 *
 * Uses the unified 5-row round-ended `Keypad(starHash = true, erase = false)`: tones are sent as
 * pressed so nothing can be erased, and End call remains at footer left.
 */
@Composable
fun ColumnScope.PhoneCallKeypadContent(
    call: ActiveCallUiState,
    onDtmfDigit: (Char) -> Unit,
    onBack: () -> Unit,
    onEndCall: () -> Unit,
) {
    Header("Keypad", back = call.displayTitle, close = false, onBack = onBack)
    Spacer(Modifier.height(132.dp))
    Label(
        text = InCallFormatting.formatDtmfTones(call.dtmfTones),
        modifier = Modifier.fillMaxWidth().height(48.dp),
        size = 40.sp,
        weight = FontWeight.Light,
        align = TextAlign.Center,
        tabular = true,
        maxLines = 1,
    )
    Spacer(Modifier.height(12.dp))
    Label(
        text = "Tones are sent as you press",
        modifier = Modifier.fillMaxWidth(),
        size = 15.sp,
        color = Rams.QuietInk,
        align = TextAlign.Center,
        maxLines = 1,
    )
    Spacer(Modifier.weight(1f))
    Keypad(
        starHash = true,
        erase = false,
        onDigit = { digit ->
            digit.firstOrNull()?.let { ch ->
                if (InCallFormatting.isValidDtmfChar(ch)) {
                    onDtmfDigit(ch)
                }
            }
        },
    )
    Footer {
        HairlineButton(
            text = "End call",
            onClick = onEndCall,
            color = Rams.Red,
            main = true,
        )
    }
}

/**
 * Stateful in-call router inside a `RamsScreen` (or `MockScreen` in tests).
 *
 * Manages incoming -> active -> DTMF keypad transitions, 1-second elapsed timer ticking while a
 * call is connected, and Back handling (blocked on incoming call, returns from keypad to call,
 * closes screen without ending an active call).
 */
@Composable
fun ColumnScope.InCallScreenHost(
    call: ActiveCallUiState,
    initialShowKeypad: Boolean = false,
    openKeypadRequests: Int = 0,
    onKeypadRequestConsumed: () -> Unit = {},
    nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    enableLiveTicker: Boolean = true,
    onSilence: () -> Unit,
    onDecline: () -> Unit,
    onAnswer: () -> Unit,
    onAnswerWaiting: () -> Unit = {},
    onDeclineWaiting: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onEndHeldCall: () -> Unit = {},
    onToggleMute: (Boolean) -> Unit,
    onToggleSpeaker: (Boolean) -> Unit,
    onDtmfDigit: (Char) -> Unit,
    onEndCall: () -> Unit,
    onCloseScreen: () -> Unit,
) {
    var showKeypad by remember(call.callId) { mutableStateOf(initialShowKeypad && call.isOngoing) }
    var handledKeypadRequests by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(nowMillisProvider()) }

    LaunchedEffect(openKeypadRequests, call.isOngoing) {
        if (openKeypadRequests > handledKeypadRequests && call.isOngoing) {
            handledKeypadRequests = openKeypadRequests
            showKeypad = true
            onKeypadRequestConsumed()
        } else if (openKeypadRequests == 0) {
            handledKeypadRequests = 0
        }
    }

    LaunchedEffect(call.phase) {
        if (!call.isOngoing) {
            showKeypad = false
        }
    }

    LaunchedEffect(call.waitingCall?.callId) {
        if (call.waitingCall != null) {
            showKeypad = false
        }
    }

    LaunchedEffect(call.callId, call.connectTimeMillis, call.phase, enableLiveTicker) {
        nowMillis = nowMillisProvider()
        if (!enableLiveTicker || call.connectTimeMillis <= 0L || call.phase != ActiveCallPhase.ACTIVE) {
            return@LaunchedEffect
        }
        while (true) {
            val current = nowMillisProvider()
            nowMillis = current
            val waitMs = (1000L - ((current - call.connectTimeMillis).coerceAtLeast(0L) % 1000L))
                .coerceIn(50L, 1000L)
            delay(waitMs)
        }
    }

    // Incoming calls have no Back or Close; active calls close the screen without ending the call;
    // keypad Back returns to the active call screen.
    BackHandler(enabled = true) {
        when {
            call.isIncoming -> Unit
            showKeypad -> showKeypad = false
            else -> onCloseScreen()
        }
    }

    when {
        call.isIncoming -> {
            PhoneIncomingContent(
                call = call,
                onSilence = onSilence,
                onDecline = onDecline,
                onAnswer = onAnswer,
            )
        }
        showKeypad -> {
            PhoneCallKeypadContent(
                call = call,
                onDtmfDigit = onDtmfDigit,
                onBack = { showKeypad = false },
                onEndCall = onEndCall,
            )
        }
        else -> {
            PhoneCallContent(
                call = call,
                elapsedText = InCallFormatting.formatElapsedSince(call.connectTimeMillis, nowMillis),
                onToggleMute = onToggleMute,
                onToggleSpeaker = onToggleSpeaker,
                onOpenKeypad = { showKeypad = true },
                onEndCall = onEndCall,
                onClose = onCloseScreen,
                onAnswerWaiting = onAnswerWaiting,
                onDeclineWaiting = onDeclineWaiting,
                onSwapCalls = onSwapCalls,
                onEndHeldCall = onEndHeldCall,
            )
        }
    }
}
