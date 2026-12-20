/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
@file:Suppress("DEPRECATION")

package org.vibeos.rams.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.screenshot.DisplayProfile

/**
 * Test-only storybook & golden screen frame parameterized by [DisplayProfile].
 * Lives strictly in `vendor/vibeos/ui/screenshot` (never shipped in production `RamsDesignSystem`).
 */
@Composable
fun MockScreen(
    status: String? = null,
    call: String? = null,
    drawGlass: Boolean = true,
    profile: DisplayProfile = DisplayProfile.REFERENCE_PHONE,
    content: @Composable ColumnScope.() -> Unit,
) {
    val topBandHeight = (profile.holeHeightDp + GridSpec.HEADER_TOP_GAP_DP).dp
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Rams.Paper).padding(horizontal = Grid.Margin)) {
            Box(Modifier.fillMaxWidth().height(topBandHeight)) {
                if (status != null) MockStatusLine(time = status, call = call, profile = profile)
            }
            content()
            Spacer(Modifier.height(Grid.Bottom))
        }
        if (drawGlass) Glass(profile = profile)
    }
}

/**
 * Test-only bezel/cutout glass mask drawn over storybook captures using [profile]'s rounded
 * corners and centred top camera cutout.
 */
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    profile: DisplayProfile = DisplayProfile.REFERENCE_PHONE,
) {
    Canvas(modifier.fillMaxSize()) {
        val r = profile.cornerDp.dp.toPx()
        val outside = Path().apply { addRect(Rect(Offset.Zero, size)) }
        val screen = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r))) }
        drawPath(Path.combine(PathOperation.Difference, outside, screen), Rams.Glass)
        if (profile.holeWidthDp > 0f && profile.holeHeightDp > 0f) {
            drawCircle(
                color = Rams.Glass,
                radius = profile.holeWidthDp.dp.toPx() / 2f,
                center = Offset(size.width / 2f, profile.holeCentreDp.dp.toPx()),
            )
        }
    }
}

/**
 * Test-only static preview status line for storybook captures, sized from [profile].
 */
@Composable
private fun MockStatusLine(
    time: String,
    modifier: Modifier = Modifier,
    date: String = "Sun 13 Dec",
    call: String? = null,
    profile: DisplayProfile = DisplayProfile.REFERENCE_PHONE,
) {
    val bandHeight = (profile.holeCentreDp * 2f).dp
    val cutoutGap = if (profile.holeWidthDp > 0f) {
        (profile.holeWidthDp + profile.holeClearanceDp * 2f).dp
    } else {
        0.dp
    }
    Row(
        modifier.fillMaxWidth().height(bandHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Label(time, size = 14.sp, weight = FontWeight.Medium, tabular = true, maxLines = 1)
            Spacer(Modifier.width(10.dp))
            Label(date, size = 14.sp, color = Rams.QuietInk, maxLines = 1)
        }
        Spacer(Modifier.width(cutoutGap))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            if (call != null) {
                Label(
                    text = "On a call  $call",
                    size = 14.sp,
                    weight = FontWeight.Medium,
                    color = Rams.Green,
                    tabular = true,
                    maxLines = 1,
                )
            }
        }
    }
}
