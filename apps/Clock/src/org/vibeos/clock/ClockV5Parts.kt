/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import java.time.DayOfWeek

/** The clock's five main sections, in the exact order of the v5 bottom tabs. */
enum class ClockTab(val label: String) {
    Alarm("Alarm"),
    World("Clock"),
    Timer("Timer"),
    Stopwatch("Stopwatch"),
    Bedtime("Bedtime"),
}

/** S25: 14 sp, 300, CSS normal line height (shown at Muted). */
internal val ClockCaptionStyle: TextStyle = vibeTextStyle(14.sp)

/** S42: the AM / PM after a time, 18 sp, 300. */
internal val ClockPeriodStyle: TextStyle = vibeTextStyle(18.sp)

/** S47: a city name, 19 sp, 300, CSS normal line height. */
internal val ClockNameStyle: TextStyle = vibeTextStyle(19.sp)

/** CSS `opacity: 0.85` on the clock's quiet prose lines. */
internal const val ClockProseAlpha = 0.85f

internal val ClockCssNormalLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Bottom,
    trim = LineHeightStyle.Trim.None,
)

/** Applies Blink's CSS `line-height: normal` for Inter 4.1 to [base]. */
@Composable
internal fun TextStyle.withCssNormalLineHeight(): TextStyle = copy(
    lineHeight = interNormalLineHeight(fontSize),
    lineHeightStyle = ClockCssNormalLineHeight,
)

/** Header of the clock's main sections: Home/Close, "Clock", settings. */
@Composable
internal fun ClockHeader(
    onHome: () -> Unit,
    onSettings: () -> Unit,
) {
    ScreenHeader(title = "Clock", nav = HeaderNav.home(onHome)) {
        CircleIconButton(VibeIcons.MoreVertical, "Clock settings", onSettings)
    }
}

/** Horizontally round-centered, vertically floor-centered alignment matching Blink's flex tab boxes. */
private val CssTabCenter = Alignment { size, space, layoutDirection ->
    val x = Alignment.CenterHorizontally.align(size.width, space.width, layoutDirection)
    val y = (space.height - size.height) / 2
    IntOffset(x, y)
}

/** Bottom floating bar with the five clock sections; [current] is filled cream. */
@Composable
internal fun BoxScope.ClockTabs(
    current: ClockTab,
    onSelectTab: (ClockTab) -> Unit,
) {
    val entries = ClockTab.entries
    val selectedIndex = entries.indexOf(current)
    val shape = RoundedCornerShape(30.dp)
    val colors = VibeTheme.colors
    val tabTextStyle = VibeTheme.type.meta.withCssNormalLineHeight()
    BottomFloating {
        BottomBar {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .vibeOutline(shape)
                    // CSS border-box: snapped 1.5 border (4 px at 3x) + 4.5 padding (13.5 px).
                    .padding(cssBorderInset() + 4.5.dp)
                    .semantics { contentDescription = "Clock sections" },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                entries.forEachIndexed { index, tab ->
                    val isSelected = index == selectedIndex
                    val pill = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(pill)
                            .then(if (isSelected) Modifier.background(colors.content) else Modifier)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { if (tab != current) onSelectTab(tab) },
                            ),
                        contentAlignment = CssTabCenter,
                    ) {
                        VibeTextLine(
                            text = tab.label,
                            style = tabTextStyle,
                            color = if (isSelected) colors.onContent else colors.content,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A time and its AM / PM on one baseline (S83 and its variants).
 *
 * Per CSS Text 3 §8.2, non-zero `letter-spacing`:
 * 1. Applies to the trailing edge of the inline box, whereas Android Minikin
 *    (`Layout.cpp:107-171`, `adjustAdvanceLetterSpacingEdge`) strips `letterSpacing/2` from both
 *    edges; so the visual gap before the adjacent period flex sibling is `gap + letterSpacing`.
 * 2. Disables optional contextual alternates (`calt 0`, keeping Inter 4.1's un-raised colon in
 *    Blink `HarfBuzzShaper`), whereas Minikin (`FontFeatureUtils.cpp:47-52`) only disables
 *    `liga`/`clig` above `0.03 em` and leaves `calt` enabled.
 */
@Composable
internal fun TimeWithPeriod(
    time: String,
    period: String,
    timeStyle: TextStyle,
    modifier: Modifier = Modifier,
    periodStyle: TextStyle = ClockPeriodStyle,
    gap: Dp = 6.dp,
) {
    val hasLetterSpacing = timeStyle.letterSpacing.isSp && timeStyle.letterSpacing.value != 0f
    val effectiveGap = if (hasLetterSpacing && timeStyle.letterSpacing.value < 0f) {
        (gap + timeStyle.letterSpacing.value.dp).coerceAtLeast(0.dp)
    } else {
        gap
    }
    val effectiveTimeStyle = if (hasLetterSpacing) {
        val features = listOfNotNull(timeStyle.fontFeatureSettings?.takeIf { it.isNotBlank() }, "calt 0")
            .joinToString(", ")
        timeStyle.copy(fontFeatureSettings = features)
    } else {
        timeStyle
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(effectiveGap)) {
        VibeText(time, effectiveTimeStyle, Modifier.alignByBaseline())
        VibeText(period, periodStyle, Modifier.alignByBaseline())
    }
}

private val DayLetterStyle = vibeTextStyle(15.sp)

/** "Repeat on": seven 42 round day buttons, spread across the width; picked days are filled cream. */
@Composable
internal fun DayPicker(
    orderedDays: List<DayOfWeek>,
    selectedDays: Set<DayOfWeek>,
    onToggleDay: (DayOfWeek) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Repeat on" },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        orderedDays.forEach { day ->
            val on = day in selectedDays
            CircleButton(
                onClick = { onToggleDay(day) },
                contentDescription = day.fullEnglishName(),
                modifier = Modifier.semantics { selected = on },
                size = 42.dp,
                filled = on,
                outlined = true,
            ) {
                VibeText(
                    text = AlarmSchedule.singleLetterDay(day),
                    style = DayLetterStyle,
                    color = if (on) colors.onContent else colors.content,
                )
            }
        }
    }
}
