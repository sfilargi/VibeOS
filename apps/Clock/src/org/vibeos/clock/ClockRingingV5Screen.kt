/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeKnob
import com.vibeos.ui.components.SwipeKnobState
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val AlarmLabelStyle = vibeTextStyle(16.sp, letterSpacing = 0.4.sp)
private val RingingTimeStyle = vibeTextStyle(104.sp, FontWeight.ExtraLight, 1.em, (-3).sp, tabularNumbers = true)
private val RingingPeriodStyle = vibeTextStyle(26.sp)

/** Groove: 364 x 92, CSS border-box snapped border + 4.5 padding around the 80 slots and knob. */
private val SlotInset = 4.5.dp

/** How far the knob travels each way (`this.max` in `ClockRinging.dc.html`). */
private val KnobTravel = 128.dp

/**
 * Full-screen ringing screen: swipe right to stop, left to snooze (mockup `ClockRinging.dc.html`).
 */
@Composable
fun ClockRingingV5Screen(
    heading: String,
    time: String,
    period: String,
    dateText: String,
    canSnooze: Boolean = true,
    onSnooze: () -> Unit = {},
    onStop: () -> Unit = {},
    knobState: SwipeKnobState = rememberSwipeKnobState(),
) {
    val labelStyle = AlarmLabelStyle.withCssNormalLineHeight()
    val periodStyle = RingingPeriodStyle.withCssNormalLineHeight()

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 150.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VibeText(heading, labelStyle, alpha = VibeAlpha.Muted)
            TimeWithPeriod(time, period, RingingTimeStyle, periodStyle = periodStyle, gap = 8.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeIcon(
                    VibeIcons.AlarmClock,
                    18.dp,
                    tint = VibeTheme.colors.content.copy(alpha = ClockProseAlpha),
                )
                VibeText(dateText, VibeTheme.type.label, alpha = ClockProseAlpha)
            }
        }

        AlarmRingingGroove(
            state = knobState,
            canSnooze = canSnooze,
            onStop = onStop,
            onSnooze = onSnooze,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 640.dp),
        )

        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 756.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            VibeText(
                text = if (canSnooze) "Swipe left to snooze · right to stop" else "Swipe right to stop",
                style = VibeTheme.type.meta.withCssNormalLineHeight(),
                alpha = VibeAlpha.Muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The stop / snooze groove (364 x 92, responsive centered): each end slot carries its label under
 * the icon and the knob travels 128 dp each way, matching `ClockRinging.dc.html`.
 */
@Composable
private fun AlarmRingingGroove(
    state: SwipeKnobState,
    canSnooze: Boolean,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(46.dp)
    val borderInset = cssBorderInset()
    Box(
        modifier
            .size(width = 364.dp, height = 92.dp)
            .vibeOutline(shape)
            .padding(borderInset + SlotInset),
    ) {
        if (canSnooze) {
            GrooveEndSlot(VibeIcons.Clock, "Snooze", Modifier.align(Alignment.CenterStart))
        }
        GrooveEndSlot(VibeIcons.Close, "Stop", Modifier.align(Alignment.CenterEnd))
        SwipeKnob(
            state = state,
            direction = SwipeDirection.Right,
            forwardTravel = KnobTravel,
            backwardTravel = if (canSnooze) KnobTravel else 0.dp,
            contentDescription = if (canSnooze) {
                "Swipe right to stop, left to snooze"
            } else {
                "Swipe right to stop"
            },
            size = 80.dp,
            enabled = true,
            forwardActionLabel = "Stop",
            backwardActionLabel = if (canSnooze) "Snooze" else null,
            onForward = onStop,
            onBackward = { if (canSnooze) onSnooze() },
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

/** An 80 dp slot at one end of the groove: 22 dp icon over 12 sp label, 2 dp apart. */
@Composable
private fun GrooveEndSlot(icon: ImageVector, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.size(80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        VibeIcon(icon, 22.dp)
        VibeText(label, VibeTheme.type.caption.withCssNormalLineHeight())
    }
}
