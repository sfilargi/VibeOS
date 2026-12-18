package com.vibeos.ui.screens.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.TwoWaySwipeTrack
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.launch

/** What became of the call. */
private enum class CallOutcome { Ringing, Answered, Declined, Replied }

/** Phone › Incoming call (mockup PhoneIncoming). */
@Composable
fun PhoneIncomingScreen(nav: Navigator) {
    var outcome by rememberSaveable { mutableStateOf(CallOutcome.Ringing) }
    val knob = rememberSwipeKnobState()
    val scope = rememberCoroutineScope()
    val ringAgain: () -> Unit = {
        outcome = CallOutcome.Ringing
        scope.launch { knob.reset() }
    }
    val ringing = outcome == CallOutcome.Ringing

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

        // Caller.
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 120.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            InitialBadge("M", size = 112.dp, style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 1.em))
            VibeText(
                text = "Mom",
                style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 52.sp),
                modifier = Modifier.semantics { heading() },
            )
            VibeText("Mobile · +1 555 0142", VibeTheme.type.label, alpha = VibeAlpha.Muted)
        }

        // Answer (up) / decline (down): centred (left 160 = (412 − 92) / 2).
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
            enabled = ringing,
            state = knob,
            onForward = { outcome = CallOutcome.Answered },
            onBackward = { outcome = CallOutcome.Declined },
        )

        if (ringing) {
            // Message and Remind me: 32 in from each side (left 32 and 284 = 412 − 32 − 96).
            RingOption(
                label = "Message",
                icon = VibeIcons.Message,
                onClick = { outcome = CallOutcome.Replied },
                modifier = Modifier.align(Alignment.TopStart).padding(top = 566.dp, start = 32.dp),
            )
            RingOption(
                label = "Remind me",
                icon = VibeIcons.Clock,
                onClick = ringAgain,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 566.dp, end = 32.dp),
            )
            VibeText(
                text = "Swipe up to answer · down to decline",
                style = vibeTextStyle(13.sp, FontWeight.Light),
                alpha = VibeAlpha.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 790.dp)
                    .fillMaxWidth()
                    .clearAndSetSemantics {},
            )
        } else {
            val (message, action) = when (outcome) {
                CallOutcome.Answered -> "Answered" to "Go to call"
                CallOutcome.Declined -> "Declined" to "Ring again"
                else -> "Sent “Can’t talk now. What’s up?”" to "Ring again"
            }
            val answered = outcome == CallOutcome.Answered
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 790.dp)
                    .fillMaxWidth()
                    .background(VibeTheme.colors.background)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VibeText(message, vibeTextStyle(15.sp, FontWeight.Light))
                PillButton(
                    text = action,
                    onClick = if (answered) ({ nav.go(Route.PhoneInCall) }) else ringAgain,
                    filled = answered,
                    height = 44.dp,
                    textStyle = vibeTextStyle(15.sp, FontWeight.Light),
                )
            }
        }
    }
}

/** 96 wide option under the caller: 56 outlined circle with the icon, label 13 sp under it, 8 apart. */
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

@VibeScreenPreview
@Composable
private fun PhoneIncomingPreview() = PreviewFrame { PhoneIncomingScreen(PreviewNavigator) }
