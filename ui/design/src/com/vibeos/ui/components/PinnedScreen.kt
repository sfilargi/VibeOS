/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets

private enum class PinnedScaffoldSlot {
    Content,
    Backdrop,
    Pinned,
    Header,
    Overlay,
}

/**
 * Shared scaffold for screens with floating controls (search pill, filter chip row, or both)
 * pinned directly beneath a fixed [header] while [content] scrolls full-bleed underneath them.
 *
 * Uses [SubcomposeLayout] to measure [pinned] in a single pass and derive:
 * 1. `topPadding` passed to [content] (`pinnedTop + pinnedHeight + pinnedBottomGap`, or
 *    [VibeDimens.listTop] when [pinned] is null or empty), so initial list layout sits cleanly
 *    below the pinned controls. [pinnedTop] defaults to [VibeDimens.headerHeight] (16 dp below
 *    the title row via the header's bottom padding, shifting automatically with the status bar),
 *    so the header and pinned controls form a single block with no extra gap.
 * 2. A solid black [floatingSurface] backdrop ([backdropHalo], default [HaloSize.Header]) from the top of the screen down
 *    to the bottom edge of the pinned bar, hiding scrolled rows behind the header-to-control
 *    gap, inter-chip gaps, and rounded corners; the whole halo fades out below the bar.
 *    Owner 2026-12-22: the backdrop no longer stops 8 dp above the bar's bottom ("Remove this
 *    everywhere"), so the halo is not hidden behind the bar.
 * 3. Drawing order (bottom to top): [content] → backdrop → [pinned] (with
 *    [LocalFloatingOverlay] = `false` so adjacent chips and stacked search/chip rows paint crisp
 *    opaque fills without casting halos onto each other) → [header] (invoked with `halo = false`
 *    when [pinned] is present) → [overlay].
 */
@Composable
fun PinnedHeaderScaffold(
    header: @Composable (halo: Boolean) -> Unit,
    pinned: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    pinnedTop: Dp = VibeTheme.dimens.headerHeight,
    pinnedBottomGap: Dp = 12.dp,
    pinnedHorizontalPadding: Dp = VibeTheme.dimens.pageMargin,
    backdropHalo: HaloSize = HaloSize.Header,
    headerModifier: Modifier = Modifier,
    pinnedModifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.(topPadding: Dp) -> Unit,
) {
    val d = VibeTheme.dimens
    val topExtraInsets = vibeTopExtraInsets()
    SubcomposeLayout(modifier = modifier.fillMaxSize()) { constraints ->
        val layoutWidth = constraints.maxWidth
        val layoutHeight = constraints.maxHeight
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        // Read live top inset extra in the measure/layout phase (matching Material3 Scaffold.kt:163-172)
        // so frame 1 places the header, pinned bar, backdrop, and list accurately before draw.
        val extraTopPx = topExtraInsets.getTop(this)
        val extraTopDp = extraTopPx.toDp()
        val effectivePinnedTop = pinnedTop + extraTopDp
        val effectivePinnedTopPx = pinnedTop.roundToPx() + extraTopPx

        val pinnedPlaceables = if (pinned != null) {
            subcompose(PinnedScaffoldSlot.Pinned) {
                // The unified backdrop behind the pinned bar owns the 20/14 blackHalo; resetting
                // LocalFloatingOverlay prevents adjacent chips (8 dp apart) or stacked search +
                // chip rows from casting shadows across neighboring cream pills and outlines.
                CompositionLocalProvider(LocalFloatingOverlay provides false) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = pinnedHorizontalPadding)
                            .then(pinnedModifier),
                    ) {
                        pinned()
                    }
                }
            }.map { it.measure(looseConstraints) }
        } else {
            emptyList()
        }

        val pinnedHeightPx = pinnedPlaceables.maxOfOrNull { it.height } ?: 0
        val hasPinned = pinned != null && pinnedHeightPx > 0
        val pinnedHeightDp = pinnedHeightPx.toDp()
        val contentTopPadding = if (hasPinned) {
            effectivePinnedTop + pinnedHeightDp + pinnedBottomGap
        } else {
            d.listTop + extraTopDp
        }

        val backdropPlaceables = if (hasPinned) {
            val backdropHeight = (effectivePinnedTop + pinnedHeightDp)
                .coerceAtLeast(d.headerHeight + extraTopDp)
            subcompose(PinnedScaffoldSlot.Backdrop) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(backdropHeight)
                        .floatingSurface(blur = backdropHalo.blur, spread = backdropHalo.spread)
                        .then(headerModifier),
                )
            }.map { it.measure(looseConstraints) }
        } else {
            emptyList()
        }

        val headerPlaceables = subcompose(PinnedScaffoldSlot.Header) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(headerModifier),
            ) {
                header(!hasPinned)
            }
        }.map { it.measure(looseConstraints) }

        val contentPlaceables = subcompose(PinnedScaffoldSlot.Content) {
            Box(Modifier.fillMaxSize()) {
                content(contentTopPadding)
            }
        }.map { it.measure(constraints) }

        val overlayPlaceables = subcompose(PinnedScaffoldSlot.Overlay) {
            Box(Modifier.fillMaxSize()) {
                overlay()
            }
        }.map { it.measure(constraints) }

        layout(layoutWidth, layoutHeight) {
            contentPlaceables.forEach { it.placeRelative(0, 0) }
            backdropPlaceables.forEach { it.placeRelative(0, 0) }
            pinnedPlaceables.forEach { it.placeRelative(0, effectivePinnedTopPx) }
            headerPlaceables.forEach { it.placeRelative(0, 0) }
            overlayPlaceables.forEach { it.placeRelative(0, 0) }
        }
    }
}

/**
 * [ListScreen] counterpart with a [pinned] floating bar (search pill and/or filter chips) below
 * [header]. The scrolling [Column] starts below the pinned controls and scrolls full-bleed
 * beneath them.
 */
@Composable
fun PinnedListScreen(
    header: @Composable (halo: Boolean) -> Unit,
    pinned: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    pinnedTop: Dp = VibeTheme.dimens.headerHeight,
    pinnedBottomGap: Dp = 12.dp,
    pinnedHorizontalPadding: Dp = VibeTheme.dimens.pageMargin,
    bottomPadding: Dp = VibeTheme.dimens.listBottom,
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val d = VibeTheme.dimens
    VibeScreen(modifier) {
        PinnedHeaderScaffold(
            header = header,
            pinned = pinned,
            pinnedTop = pinnedTop,
            pinnedBottomGap = pinnedBottomGap,
            pinnedHorizontalPadding = pinnedHorizontalPadding,
            overlay = overlay,
        ) { topPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin)
                    .verticalScroll(scrollState)
                    .padding(PaddingValues(top = topPadding, bottom = bottomPadding)),
                verticalArrangement = verticalArrangement,
                content = content,
            )
        }
    }
}
