/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** The four main calendar tabs matching CalSchedule / CalDay / CalWeek / CalMonth. */
enum class CalendarViewTab(val label: String) {
    Schedule("Schedule"),
    Day("Day"),
    Week("Week"),
    Month("Month"),
    ;

    companion object {
        val labels: List<String> = entries.map { it.label }
        fun fromIndex(index: Int): CalendarViewTab = entries.getOrElse(index) { Month }
        fun fromName(name: String?): CalendarViewTab =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Month
    }
}

/**
 * Header of the four calendar views (ported from handover `CalendarParts.kt:129-137`):
 * Home/Close, current month title, Today circle button, and Calendar settings button.
 */
@Composable
internal fun CalendarHeader(
    monthTitle: String,
    todayDayOfMonth: Int,
    todayAccessibilityLabel: String,
    onHome: () -> Unit,
    onToday: () -> Unit,
    onSettings: () -> Unit,
) {
    ScreenHeader(title = monthTitle, nav = HeaderNav.home(onHome)) {
        CircleButton(onClick = onToday, contentDescription = todayAccessibilityLabel) {
            VibeText("$todayDayOfMonth", VibeTheme.type.label)
        }
        CircleIconButton(VibeIcons.MoreVertical, "Calendar settings", onSettings)
    }
}

/**
 * Shared frame for the four calendar views (ported from handover `CalendarParts.kt:145-184`):
 * scrollable list under [CalendarHeader] (210 dp bottom padding), floating Schedule/Day/Week/Month
 * tabs, and floating New Event button.
 */
@Composable
internal fun CalendarViewScreen(
    currentTab: CalendarViewTab,
    monthTitle: String,
    todayDayOfMonth: Int,
    todayAccessibilityLabel: String,
    onHome: () -> Unit,
    onToday: () -> Unit,
    onSettings: () -> Unit,
    onSelectTab: (CalendarViewTab) -> Unit,
    onNewEvent: () -> Unit,
    topPadding: Dp = VibeTheme.dimens.listTop,
    scrollState: ScrollState = rememberScrollState(),
    pinned: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ListScreen(
        header = {
            Box {
                pinned()
                CalendarHeader(
                    monthTitle = monthTitle,
                    todayDayOfMonth = todayDayOfMonth,
                    todayAccessibilityLabel = todayAccessibilityLabel,
                    onHome = onHome,
                    onToday = onToday,
                    onSettings = onSettings,
                )
            }
        },
        bottomPadding = 210.dp,
        topPadding = topPadding,
        scrollState = scrollState,
        overlay = {
            BottomFloating {
                BottomBar {
                    SegmentedTabs(
                        items = CalendarViewTab.labels,
                        selectedIndex = currentTab.ordinal,
                        onSelect = { onSelectTab(CalendarViewTab.fromIndex(it)) },
                    )
                }
            }
            FloatingCircleButton(
                icon = VibeIcons.Plus,
                contentDescription = "New event",
                onClick = onNewEvent,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 132.dp),
            )
        },
        content = content,
    )
}

/** Scroll state that starts [offset] down (matching `scrollTop` on mount in CalWeek / CalDay). */
@Composable
internal fun rememberInitialScroll(offset: Dp): ScrollState =
    rememberScrollState(with(LocalDensity.current) { offset.roundToPx() })

/** The 4 dp wide cream bar that leads an event row (Month, Schedule). */
@Composable
internal fun EventBar(modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(4.dp)
            .background(VibeTheme.colors.content, RoundedCornerShape(2.dp)),
    )
}

/** Title in a week block: 10 / 12, hyphenated, clipped by the block. */
private val WeekBlockText: TextStyle =
    vibeTextStyle(10.sp, FontWeight.Light, 12.sp).copy(hyphens = Hyphens.Auto)

/**
 * Event block in a week column (ported from `CalendarParts.kt:213-239`, using CSS-snapped border
 * inset via [cssBorderInset] for exact border-box padding at DPR 3).
 */
@Composable
internal fun WeekEventBlock(
    title: String,
    filled: Boolean,
    dimmed: Boolean,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(8.dp)
    val borderInset = cssBorderInset()
    Box(
        modifier
            .alpha(if (dimmed) VibeAlpha.Muted else 1f)
            .clip(shape)
            .then(if (filled) Modifier.background(colors.content) else Modifier)
            .vibeOutline(shape)
            .vibeClickable(onClick, label = label)
            .padding(horizontal = 4.dp + borderInset, vertical = 3.dp + borderInset),
    ) {
        VibeText(
            text = title,
            style = WeekBlockText,
            color = if (filled) colors.onContent else colors.content,
            overflow = TextOverflow.Visible,
            modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
        )
    }
}

/**
 * Event block on the day grid (ported from `CalendarParts.kt:247-283`, using CSS-snapped border
 * inset via [cssBorderInset] for exact border-box padding at DPR 3).
 */
@Composable
internal fun DayEventBlock(
    title: String,
    timeOnly: String,
    detail: String,
    compact: Boolean,
    dimmed: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val borderInset = cssBorderInset()
    val box = modifier
        .alpha(if (dimmed) VibeAlpha.Muted else 1f)
        .clip(shape)
        .vibeOutline(shape)
        .vibeClickable(onClick)
    val overflowing = Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
    if (compact) {
        Row(
            box.padding(horizontal = 14.dp + borderInset, vertical = 6.dp + borderInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText(title, vibeTextStyle(14.sp), overflowing, overflow = TextOverflow.Visible)
            VibeText(
                timeOnly,
                VibeTheme.type.meta,
                overflowing,
                alpha = VibeAlpha.Muted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }
    } else {
        Column(
            box.padding(horizontal = 14.dp + borderInset, vertical = 10.dp + borderInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VibeText(title, VibeTheme.type.label, overflowing, overflow = TextOverflow.Visible)
            VibeText(
                detail,
                VibeTheme.type.meta,
                overflowing,
                alpha = VibeAlpha.Muted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }
    }
}

private fun hourLabel(hour: Int, separator: String): String = when {
    hour == 0 -> "12${separator}AM"
    hour < 12 -> "$hour${separator}AM"
    hour == 12 -> "12${separator}PM"
    else -> "${hour - 12}${separator}PM"
}

/**
 * Hour grid (ported from `CalendarParts.kt:302-339`): horizontal 1 dp hour hairlines starting at
 * [lineStart] and muted hour labels raised by [labelRaise].
 */
@Composable
internal fun HourGrid(
    hours: IntRange,
    hourHeight: Dp,
    height: Dp,
    lineStart: Dp,
    labelWidth: Dp,
    labelRaise: Dp,
    labelStyle: TextStyle,
    labelSeparator: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val line = VibeTheme.colors.line
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val x = lineStart.toPx()
                for (i in 0 until hours.count()) {
                    drawRect(line, Offset(x, (hourHeight * i).toPx()), Size(size.width - x, 1.dp.toPx()))
                }
            },
    ) {
        hours.forEachIndexed { i, hour ->
            VibeText(
                text = hourLabel(hour, labelSeparator),
                style = labelStyle,
                alpha = VibeAlpha.Muted,
                maxLines = 1,
                modifier = Modifier
                    .offset(y = hourHeight * i - labelRaise)
                    .width(labelWidth),
            )
        }
        content()
    }
}

/**
 * Orange "now" line (ported from `CalendarParts.kt:364-386`): 2 dp bar at [y] with a 10 dp dot
 * offset 4 dp left of the bar start.
 */
@Composable
internal fun NowMarker(y: Dp, modifier: Modifier = Modifier) {
    val accent = VibeTheme.colors.accent
    Box(
        modifier
            .offset(y = y - 4.dp)
            .fillMaxWidth()
            .height(10.dp),
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(accent),
        )
        Box(
            Modifier
                .offset(x = (-4).dp)
                .size(10.dp)
                .background(accent, CircleShape),
        )
    }
}

/**
 * Underline text field matching CSS `height: H; border-bottom: 1.5px solid #F4ECDB` using the
 * CSS Values 4 snapped border thickness ([cssBorderInset], 4 px at 3x instead of 5 px), avoiding
 * the 1 px cumulative downward shift present in shared `UnderlineTextField` (reported for
 * `v5-design` follow-up).
 */
@Composable
internal fun CalUnderlineTextField(
    state: TextFieldState,
    placeholder: String,
    height: Dp,
    modifier: Modifier = Modifier,
    style: TextStyle = VibeTheme.type.body,
    accent: Boolean = false,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    contentDescription: String = placeholder,
) {
    val colors = VibeTheme.colors
    val border = cssBorderInset()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    VibeTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier
            .fillMaxWidth()
            .height(height + border)
            .bottomDivider(color = if (accent || focused) colors.accent else colors.content, width = border)
            .padding(bottom = border),
        style = style,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        interactionSource = interaction,
        contentDescription = contentDescription,
    )
}
