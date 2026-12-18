package com.vibeos.ui.screens.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeKnob
import com.vibeos.ui.components.SwipeKnobState
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.launch

private val AlarmLabelStyle = vibeTextStyle(16.sp, letterSpacing = 0.4.sp)
private val RingingTimeStyle = vibeTextStyle(104.sp, FontWeight.ExtraLight, 1.em, (-3).sp, tabularNumbers = true)
private val RingingPeriodStyle = vibeTextStyle(26.sp)

private val StatusStyle = vibeTextStyle(15.sp)

/** Groove: 364 x 92, 1.5 outline + 4.5 padding around the 80 slots and knob. */
private val SlotInset = 4.5.dp

/** How far the knob travels each way (`this.max` in the mockup). */
private val KnobTravel = 128.dp

private enum class AlarmResult { Ringing, Stopped, Snoozed }

/** Alarm ringing: swipe right to stop, left to snooze (mockup ClockRinging). */
@Composable
fun ClockRingingScreen(nav: Navigator) {
    val now = rememberNow()
    val (time, period) = clockTime(now)
    var result by rememberSaveable { mutableStateOf(AlarmResult.Ringing) }
    val knob = rememberSwipeKnobState()
    val scope = rememberCoroutineScope()

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 150.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VibeText("Alarm · Wake up", AlarmLabelStyle, alpha = VibeAlpha.Muted)
            TimeWithPeriod(time, period, RingingTimeStyle, periodStyle = RingingPeriodStyle, gap = 8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VibeIcon(VibeIcons.AlarmClock, 18.dp, tint = VibeTheme.colors.content.copy(alpha = ClockProseAlpha))
                VibeText("Thursday, December 17", VibeTheme.type.label, alpha = ClockProseAlpha)
            }
        }

        AlarmGroove(
            state = knob,
            enabled = result == AlarmResult.Ringing,
            onStop = { result = AlarmResult.Stopped },
            onSnooze = { result = AlarmResult.Snoozed },
            // 364 wide, centred (left 24 = (412 − 364) / 2).
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 640.dp),
        )

        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 756.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (result == AlarmResult.Ringing) {
                VibeText(
                    text = "Swipe left to snooze · right to stop",
                    style = VibeTheme.type.meta,
                    alpha = VibeAlpha.Muted,
                    textAlign = TextAlign.Center,
                )
            } else {
                Column(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VibeText(
                        text = if (result == AlarmResult.Stopped) "Alarm stopped" else "Snoozed for 10 minutes",
                        style = StatusStyle,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap)) {
                        PillButton("Ring again", {
                            result = AlarmResult.Ringing
                            scope.launch { knob.reset() }
                        })
                        PillButton("Alarms", { nav.go(Route.ClockAlarm) }, filled = true)
                    }
                }
            }
        }
    }
}

/**
 * The stop / snooze groove. Like TwoWaySwipeTrack, but each end slot carries its word under
 * the icon and the knob travels 128 each way, as in the mockup.
 */
@Composable
private fun AlarmGroove(
    state: SwipeKnobState,
    enabled: Boolean,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(46.dp)
    Box(
        modifier
            .size(width = 364.dp, height = 92.dp)
            .vibeOutline(shape)
            .padding(VibeTheme.dimens.outline + SlotInset),
    ) {
        GrooveSlot(VibeIcons.Clock, "Snooze", Modifier.align(Alignment.CenterStart))
        GrooveSlot(VibeIcons.Close, "Stop", Modifier.align(Alignment.CenterEnd))
        SwipeKnob(
            state = state,
            direction = SwipeDirection.Right,
            forwardTravel = KnobTravel,
            backwardTravel = KnobTravel,
            contentDescription = "Swipe right to stop, left to snooze",
            size = 80.dp,
            enabled = enabled,
            forwardActionLabel = "Stop",
            backwardActionLabel = "Snooze",
            onForward = onStop,
            onBackward = onSnooze,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

/** An 80 slot at one end of the groove: icon (22) over its word (12 sp), 2 apart. */
@Composable
private fun GrooveSlot(icon: ImageVector, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.size(80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        VibeIcon(icon, 22.dp)
        VibeText(label, VibeTheme.type.caption)
    }
}

@VibeScreenPreview
@Composable
private fun ClockRingingPreview() = PreviewFrame { ClockRingingScreen(PreviewNavigator) }
