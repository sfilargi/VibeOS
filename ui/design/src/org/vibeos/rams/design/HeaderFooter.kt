/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Exactly one physical pixel. */
@Composable
fun hairline(): Dp = (1f / LocalDensity.current.density).dp

/** Separation through a crisp 1px line, never a shadow. */
@Deprecated("Replaced by com.vibeos.ui.components.Divider")
@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    color: Color = Rams.Hairline,
) {
    Box(modifier.fillMaxWidth().height(hairline()).background(color))
}

/** Line between rows of one list, starting on the text column (85 dp from screen edge). */
@Deprecated("Replaced by com.vibeos.ui.components.Divider / bottomDivider")
@Composable
fun RowLine(
    modifier: Modifier = Modifier,
    color: Color = Rams.Hairline,
) = Hairline(modifier.padding(start = Grid.Text), color = color)

/** Section heading label: 13 sp Medium in [Rams.QuietInk], 28 dp above and 10 dp below. */
@Deprecated("Replaced by com.vibeos.ui.components.SectionLabel")
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Label(
        text = text,
        modifier = modifier
            .padding(top = Grid.SectionTop, bottom = 10.dp)
            .semantics { heading() },
        size = 13.sp,
        color = Rams.QuietInk,
        weight = FontWeight.Medium,
    )
}

/** A section label followed by a full-width hairline (grouping by day or letter). */
@Deprecated("Replaced by com.vibeos.ui.components.SectionLabel")
@Composable
fun Section(text: String, modifier: Modifier = Modifier) {
    SectionTitle(text, modifier)
    Hairline()
}

/** A day label in a conversation: flush left, 13 sp Medium in [Rams.QuietInk]. */
@Deprecated("Replaced by com.vibeos.ui.components.SectionLabel")
@Composable
fun DayLabel(text: String, modifier: Modifier = Modifier) {
    Label(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Grid.SectionTop, bottom = 4.dp)
            .semantics { heading() },
        size = 13.sp,
        color = Rams.QuietInk,
        weight = FontWeight.Medium,
        align = TextAlign.Start,
    )
}

/**
 * The fixed 48 dp header band on every screen (59–107 dp, no bottom rule):
 *  - Left cell (margin to 72 dp): [BackKey] when [back] is non-null, empty otherwise.
 *  - Title (85 dp text column): Medium 28 sp name of a Place, or null when showing an opened Thing.
 *  - Right cell: [CloseKey] when [close] is true, empty otherwise.
 */
@Deprecated("Replaced by com.vibeos.ui.components.ScreenHeader")
@Composable
fun Header(
    title: String?,
    back: String? = null,
    close: Boolean = back == null,
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    closeDescription: String = "Close",
    modifier: Modifier = Modifier,
    titleColor: Color = Rams.Ink,
    titleShadow: Shadow? = null,
) {
    Row(
        modifier.fillMaxWidth().height(Grid.Band),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Band)) {
            if (back != null) BackKey(destination = back, onClick = onBack)
        }
        Spacer(Modifier.width(Grid.Text - Grid.Band))
        if (title != null) {
            Label(
                text = title,
                modifier = Modifier.weight(1f).semantics { heading() },
                size = 28.sp,
                color = titleColor,
                weight = FontWeight.Medium,
                maxLines = 1,
                ellipsis = true,
                shadow = titleShadow,
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (close) {
            CloseKey(onClick = onClose, description = closeDescription)
        }
    }
}

/**
 * The name of an opened Thing (a person, mail, event, entry, call, photo, track, file, web host):
 * first line of the page at the margin, Light 34 sp, 8 dp beneath an untitled [Header].
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeText(VibeTheme.type.titleLarge)")
@Composable
fun Name(
    text: String,
    modifier: Modifier = Modifier,
    tabular: Boolean = false,
    color: Color = Rams.Ink,
) {
    Spacer(Modifier.height(8.dp))
    Label(
        text = text,
        modifier = modifier
            .offset(x = (-1).dp)
            .semantics { heading() },
        size = 34.sp,
        weight = FontWeight.Light,
        color = color,
        maxLines = 2,
        tabular = tabular,
    )
}

/**
 * The row directly above the footer: two equal `weight(1f)` controls separated by [Grid.KeyGap]
 * (`183.5 dp` each on a `424 dp` reference display, shrinking evenly without clipping under larger
 * display sizes), or a single secondary act at the left. Followed by 8 dp separation above [Footer].
 */
@Deprecated("Replaced by com.vibeos.ui.components.ActionRow / BottomBar")
@Composable
fun PairRow(
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Grid.KeyGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            left()
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            right()
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** The fixed 48 dp footer band (851–899 dp on a 933 dp screen). */
@Deprecated("Replaced by com.vibeos.ui.components.BottomFloating / BottomBar")
@Composable
fun Footer(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().height(Grid.Band),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
