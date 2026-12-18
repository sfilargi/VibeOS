/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.TwoWaySwipeTrack
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import org.vibeos.phone.AndroidPhoneSettingsStore
import org.vibeos.phone.NumberPresentation
import org.vibeos.phone.PhoneDialKeys
import org.vibeos.phone.PhonePillButton
import org.vibeos.phone.cssBorderInset
import org.vibeos.phone.phoneInitial

private const val ToneLimit = 14
private const val VideoStatusAlpha = 0.85f
private val SelfViewShape = RoundedCornerShape(20.dp)

private class CallControl(
    val label: String,
    val icon: ImageVector,
    val on: Boolean?,
    val onClick: () -> Unit,
)

/** Formats caller subtitle in v5 single-space middle-dot style ("Mobile · +1 555 0142"). */
internal fun formatV5IncomingSubtitle(call: ActiveCallUiState): String {
    if (call.isKnownContact) {
        val label = call.contactLabel?.trim().orEmpty()
        val num = call.formattedNumber.ifBlank { call.rawNumber }.trim()
        return when {
            label.isNotEmpty() && num.isNotEmpty() -> "$label \u00B7 $num"
            num.isNotEmpty() -> num
            label.isNotEmpty() -> label
            else -> ""
        }
    }
    return when (call.presentation) {
        NumberPresentation.RESTRICTED -> "Number withheld"
        else -> "Not in People"
    }
}

/** Formats active-call status in v5 style ("Mobile · 00:42", "On hold", "Calling"). */
internal fun formatV5CallStatus(call: ActiveCallUiState, elapsedText: String): String = when (call.phase) {
    ActiveCallPhase.HOLDING -> "On hold"
    ActiveCallPhase.DIALING -> "Calling"
    ActiveCallPhase.DISCONNECTING, ActiveCallPhase.DISCONNECTED -> "Call ended"
    else -> {
        val label = call.contactLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (call.isKnownContact) "Mobile" else null
        if (label != null) "$label \u00B7 $elapsedText" else elapsedText
    }
}

/**
 * Phone › Incoming call (mockup PhoneIncoming).
 * Swipe up to answer, swipe down to decline; Message sends a quick response; Remind me silences.
 */
@Composable
fun PhoneIncomingScreen(
    call: ActiveCallUiState,
    quickResponses: List<String> = AndroidPhoneSettingsStore.DEFAULT_QUICK_RESPONSES,
    onSilence: () -> Unit,
    onDecline: () -> Unit,
    onAnswer: () -> Unit,
    onRejectWithMessage: (String) -> Unit = { onDecline() },
) {
    val knob = rememberSwipeKnobState()
    var showQuickReplies by rememberSaveable(call.callId) { mutableStateOf(false) }

    VibeScreen {
        VibeText(
            text = "Incoming call",
            style = vibeTextStyle(15.sp, FontWeight.Light, letterSpacing = 0.4.sp),
            alpha = VibeAlpha.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 72.dp)
                .fillMaxWidth(),
        )

        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 120.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            InitialBadge(
                phoneInitial(call.displayTitle),
                size = 112.dp,
                style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 1.em),
            )
            VibeText(
                text = call.displayTitle,
                style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 52.sp),
                modifier = Modifier.semantics { heading() },
            )
            VibeText(formatV5IncomingSubtitle(call), VibeTheme.type.label, alpha = VibeAlpha.Muted)
        }

        // Responsive centered two-way swipe track (Answer up / Decline down).
        TwoWaySwipeTrack(
            direction = SwipeDirection.Up,
            length = 332.dp,
            forwardIcon = VibeIcons.Phone,
            backwardIcon = VibeIcons.PhoneOff,
            contentDescription = "Swipe up to answer, down to decline",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 440.dp),
            knobSize = 80.dp,
            iconSize = 26.dp,
            forwardActionLabel = "Answer",
            backwardActionLabel = "Decline",
            enabled = !showQuickReplies,
            state = knob,
            onForward = onAnswer,
            onBackward = onDecline,
        )

        RingOption(
            label = "Message",
            icon = VibeIcons.Message,
            onClick = { showQuickReplies = !showQuickReplies },
            modifier = Modifier.align(Alignment.TopStart).padding(top = 566.dp, start = 32.dp),
        )
        RingOption(
            label = if (call.ringerSilenced) "Silenced" else "Remind me",
            icon = VibeIcons.Clock,
            onClick = onSilence,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 566.dp, end = 32.dp),
        )

        VibeText(
            text = "Swipe up to answer \u00B7 down to decline",
            style = vibeTextStyle(13.sp, FontWeight.Light),
            alpha = VibeAlpha.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 790.dp)
                .fillMaxWidth()
                .clearAndSetSemantics {},
        )

        if (showQuickReplies) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VibeTheme.colors.background.copy(alpha = 0.94f))
                    .padding(horizontal = 24.dp, vertical = 48.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VibeText(
                        text = "Decline with message",
                        style = VibeTheme.type.section,
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    quickResponses.forEach { reply ->
                        ListRow(
                            title = reply,
                            height = 64.dp,
                            onClick = {
                                showQuickReplies = false
                                onRejectWithMessage(reply)
                            },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        PhonePillButton(
                            text = "Cancel",
                            onClick = { showQuickReplies = false },
                            height = 44.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RingOption(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(96.dp)
            .vibeClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, size = 56.dp, iconSize = 22.dp)
        VibeText(label, vibeTextStyle(13.sp, FontWeight.Light))
    }
}

/**
 * Phone › In call (mockup PhoneInCall).
 * Supports Mute, inline DTMF Keypad, Speaker, Add call, Hold, Video toggle, plus
 * Call Waiting and Held Call secondary call controls when present.
 */
@Composable
fun PhoneInCallScreen(
    call: ActiveCallUiState,
    elapsedText: String,
    showKeypad: Boolean,
    onShowKeypadChange: (Boolean) -> Unit,
    onToggleMute: (Boolean) -> Unit,
    onToggleSpeaker: (Boolean) -> Unit,
    onAddCall: () -> Unit,
    onToggleHold: () -> Unit,
    onToggleVideo: () -> Unit,
    onDtmfDigit: (Char) -> Unit,
    onEndCall: () -> Unit,
    onAnswerWaiting: () -> Unit = {},
    onDeclineWaiting: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onEndHeldCall: () -> Unit = {},
) {
    val isHeld = call.phase == ActiveCallPhase.HOLDING
    val status = formatV5CallStatus(call, elapsedText)
    val controls = listOf(
        CallControl("Mute", VibeIcons.MicOff, call.isMuted) { onToggleMute(!call.isMuted) },
        CallControl("Keypad", VibeIcons.Dialpad, showKeypad) { onShowKeypadChange(!showKeypad) },
        CallControl("Speaker", VibeIcons.Volume, call.isSpeakerOn) { onToggleSpeaker(!call.isSpeakerOn) },
        CallControl("Add call", VibeIcons.UserPlus, null, onAddCall),
        CallControl("Hold", VibeIcons.Pause, isHeld, onToggleHold),
        CallControl("Video", VibeIcons.Video, false, onToggleVideo),
    )
    val colors = VibeTheme.colors

    VibeScreen {
        // Caller and call status (top 88 dp).
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 88.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialBadge(phoneInitial(call.displayTitle), size = 96.dp)
            VibeText(
                text = call.displayTitle,
                style = vibeTextStyle(40.sp, FontWeight.ExtraLight, 48.sp),
                modifier = Modifier.semantics { heading() },
            )
            VibeText(
                text = status,
                style = vibeTextStyle(16.sp, FontWeight.Light, tabularNumbers = true),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (!showKeypad) {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 376.dp, start = 40.dp, end = 40.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                controls.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { c ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                CallControlButton(c)
                            }
                        }
                    }
                }
            }
        } else {
            val tones = call.dtmfTones.takeLast(ToneLimit)
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 340.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                VibeTextLine(
                    text = tones,
                    style = vibeTextStyle(26.sp, FontWeight.ExtraLight, letterSpacing = 2.sp),
                    modifier = Modifier
                        .height(32.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                Column(Modifier.width(264.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PhoneDialKeys.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { (key, _) ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    CircleButton(
                                        onClick = {
                                            key.firstOrNull()?.let { ch ->
                                                if (InCallFormatting.isValidDtmfChar(ch)) onDtmfDigit(ch)
                                            }
                                        },
                                        contentDescription = key,
                                        size = 64.dp,
                                    ) {
                                        VibeText(key, vibeTextStyle(24.sp, FontWeight.Light))
                                    }
                                }
                            }
                        }
                    }
                }
                PhonePillButton(
                    text = "Hide keypad",
                    onClick = { onShowKeypadChange(false) },
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    textStyle = vibeTextStyle(14.sp, FontWeight.Light),
                )
            }
        }

        // Secondary Call Waiting or Held Call strip (rendered only when a second call exists).
        val waiting = call.waitingCall
        val held = call.heldCall
        if (waiting != null) {
            SecondaryCallStrip(
                label = "Incoming call \u00B7 ${waiting.displayTitle}",
                leftText = "Decline",
                onLeft = onDeclineWaiting,
                rightText = "Answer",
                onRight = onAnswerWaiting,
                rightFilled = true,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 640.dp, start = 24.dp, end = 24.dp),
            )
        } else if (held != null) {
            SecondaryCallStrip(
                label = "On hold \u00B7 ${held.displayTitle}",
                leftText = "Swap",
                onLeft = onSwapCalls,
                rightText = "End held",
                onRight = onEndHeldCall,
                rightFilled = false,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 640.dp, start = 24.dp, end = 24.dp),
            )
        }

        // Orange 80 dp circular End call button (centered, top 768 dp).
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 768.dp)
                .size(80.dp)
                .clip(CircleShape)
                .background(colors.accent)
                .vibeClickable(onEndCall, label = "End call"),
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(VibeIcons.PhoneOff, 30.dp, tint = colors.onContent)
        }
    }
}

@Composable
private fun SecondaryCallStrip(
    label: String,
    leftText: String,
    onLeft: () -> Unit,
    rightText: String,
    onRight: () -> Unit,
    rightFilled: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val inset = cssBorderInset()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .floatingSurface(shape)
            .clip(shape)
            .vibeOutline(shape)
            .padding(horizontal = 16.dp + inset, vertical = 12.dp + inset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VibeTextLine(label, vibeTextStyle(15.sp, FontWeight.Light), alpha = VibeAlpha.Muted)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PhonePillButton(text = leftText, onClick = onLeft, height = 40.dp, filled = false)
            PhonePillButton(
                text = rightText,
                onClick = onRight,
                height = 40.dp,
                filled = rightFilled,
                bordered = !rightFilled,
            )
        }
    }
}

@Composable
private fun CallControlButton(control: CallControl) {
    val on = control.on
    Column(
        modifier = Modifier
            .width(96.dp)
            .then(
                if (on != null) {
                    Modifier.toggleable(value = on, role = Role.Button, onValueChange = { control.onClick() })
                } else {
                    Modifier.vibeClickable(control.onClick)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(72.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
            VibeIcon(control.icon, 24.dp)
            if (on == true) {
                AccentDot(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 9.dp + cssBorderInset()),
                    size = 7.dp,
                )
            }
        }
        VibeText(control.label, vibeTextStyle(13.sp, FontWeight.Light))
    }
}

/**
 * Phone › Video call (mockup PhoneVideoCall).
 * Full-screen remote video frame with self-view PiP and floating circular call controls.
 */
@Composable
fun PhoneVideoCallScreen(
    callerName: String,
    elapsedText: String,
    isMuted: Boolean,
    isCameraOff: Boolean,
    onToggleMute: (Boolean) -> Unit,
    onToggleCameraOff: (Boolean) -> Unit,
    onFlipCamera: () -> Unit,
    onEndCall: () -> Unit,
) {
    val colors = VibeTheme.colors
    VibeScreen {
        // Remote video placeholder surface.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.content.copy(alpha = VibeAlpha.Tint))
                .border(cssBorderInset(), colors.line)
                .clearAndSetSemantics {
                    contentDescription = "$callerName on video"
                    role = Role.Image
                },
            contentAlignment = Alignment.Center,
        ) {
            InitialBadge(
                phoneInitial(callerName),
                size = 140.dp,
                style = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 48.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(callerName, vibeTextStyle(34.sp, FontWeight.ExtraLight))
            VibeText(
                text = "Video call \u00B7 $elapsedText",
                style = vibeTextStyle(15.sp, tabularNumbers = true),
                alpha = VideoStatusAlpha,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        // Self view PiP.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 140.dp, end = 24.dp)
                .size(width = 112.dp, height = 150.dp)
                .floatingSurface(SelfViewShape)
                .clip(SelfViewShape)
                .vibeOutline(SelfViewShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isCameraOff) {
                VibeIcon(VibeIcons.Video, 22.dp)
            } else {
                VibeText(
                    text = "You",
                    style = VibeTheme.type.meta,
                    alpha = VibeAlpha.Quiet,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "Your camera"
                        role = Role.Image
                    },
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoCallToggle(VibeIcons.MicOff, "Mute", isMuted, onToggleMute)
            VideoCallToggle(VibeIcons.Video, "Camera off", isCameraOff, onToggleCameraOff)
            VideoCallCircle(Modifier.vibeClickable(onClick = onFlipCamera, label = "Flip camera")) {
                VibeIcon(VibeIcons.RotateCw, 24.dp)
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .blackHalo(CircleShape)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .vibeClickable(onClick = onEndCall, label = "End call"),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(VibeIcons.PhoneOff, 28.dp, tint = colors.onContent)
            }
        }
    }
}

@Composable
private fun VideoCallCircle(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .floatingSurface(CircleShape)
            .clip(CircleShape)
            .vibeOutline(CircleShape)
            .then(modifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun VideoCallToggle(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    VideoCallCircle(
        Modifier
            .toggleable(value = on, role = Role.Button, onValueChange = onToggle)
            .semantics { contentDescription = label },
    ) {
        VibeIcon(icon, 24.dp)
        if (on) {
            AccentDot(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp + cssBorderInset()),
                size = 7.dp,
            )
        }
    }
}

/**
 * Stateful in-call router inside `VibeTheme` (shared between `InCallActivity` and tests).
 *
 * Manages incoming -> active -> DTMF keypad / video call transitions, 1-second elapsed timer
 * ticking while connected, and Back handling (blocked on incoming call, returns from keypad/video
 * to active call, closes screen without ending an active call).
 */
@Composable
fun InCallScreenHost(
    call: ActiveCallUiState,
    initialShowKeypad: Boolean = false,
    openKeypadRequests: Int = 0,
    onKeypadRequestConsumed: () -> Unit = {},
    quickResponses: List<String> = AndroidPhoneSettingsStore.DEFAULT_QUICK_RESPONSES,
    nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    enableLiveTicker: Boolean = true,
    onSilence: () -> Unit,
    onDecline: () -> Unit,
    onAnswer: () -> Unit,
    onRejectWithMessage: (String) -> Unit = { onDecline() },
    onAnswerWaiting: () -> Unit = {},
    onDeclineWaiting: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onEndHeldCall: () -> Unit = {},
    onToggleMute: (Boolean) -> Unit,
    onToggleSpeaker: (Boolean) -> Unit,
    onAddCall: () -> Unit = {},
    onDtmfDigit: (Char) -> Unit,
    onEndCall: () -> Unit,
    onCloseScreen: () -> Unit,
) {
    var showKeypad by remember(call.callId) { mutableStateOf(initialShowKeypad && call.isOngoing) }
    var showVideo by remember(call.callId) { mutableStateOf(false) }
    var cameraOff by remember(call.callId) { mutableStateOf(false) }
    var handledKeypadRequests by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(nowMillisProvider()) }

    LaunchedEffect(openKeypadRequests, call.isOngoing) {
        if (openKeypadRequests > handledKeypadRequests && call.isOngoing) {
            handledKeypadRequests = openKeypadRequests
            showVideo = false
            showKeypad = true
            onKeypadRequestConsumed()
        } else if (openKeypadRequests == 0) {
            handledKeypadRequests = 0
        }
    }

    LaunchedEffect(call.phase) {
        if (!call.isOngoing) {
            showKeypad = false
            showVideo = false
        }
    }

    LaunchedEffect(call.waitingCall?.callId) {
        if (call.waitingCall != null) {
            showKeypad = false
            showVideo = false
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

    BackHandler(enabled = true) {
        when {
            call.isIncoming -> Unit
            showVideo -> showVideo = false
            showKeypad -> showKeypad = false
            else -> onCloseScreen()
        }
    }

    val elapsedText = InCallFormatting.formatElapsedSince(call.connectTimeMillis, nowMillis)
    when {
        call.isIncoming -> {
            PhoneIncomingScreen(
                call = call,
                quickResponses = quickResponses,
                onSilence = onSilence,
                onDecline = onDecline,
                onAnswer = onAnswer,
                onRejectWithMessage = onRejectWithMessage,
            )
        }
        showVideo -> {
            PhoneVideoCallScreen(
                callerName = call.displayTitle,
                elapsedText = elapsedText,
                isMuted = call.isMuted,
                isCameraOff = cameraOff,
                onToggleMute = onToggleMute,
                onToggleCameraOff = { cameraOff = it },
                onFlipCamera = {},
                onEndCall = onEndCall,
            )
        }
        else -> {
            PhoneInCallScreen(
                call = call,
                elapsedText = elapsedText,
                showKeypad = showKeypad,
                onShowKeypadChange = { showKeypad = it },
                onToggleMute = onToggleMute,
                onToggleSpeaker = onToggleSpeaker,
                onAddCall = onAddCall,
                onToggleHold = onSwapCalls,
                onToggleVideo = { showVideo = true },
                onDtmfDigit = onDtmfDigit,
                onEndCall = onEndCall,
                onAnswerWaiting = onAnswerWaiting,
                onDeclineWaiting = onDeclineWaiting,
                onSwapCalls = onSwapCalls,
                onEndHeldCall = onEndHeldCall,
            )
        }
    }
}
