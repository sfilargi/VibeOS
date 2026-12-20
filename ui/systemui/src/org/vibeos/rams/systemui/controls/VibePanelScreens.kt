/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** CSS opacity 0.85 of the panel's status line and notification text (`PanelParts.kt:50`). */
internal const val PanelTextAlpha = 0.85f

private val PanelTimeFormat = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val PanelDateFormat = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

fun LocalDateTime.formatPanelTime(): String = format(PanelTimeFormat)
fun LocalDateTime.formatPanelDate(): String = format(PanelDateFormat)

/** Status at top-right of Shade & Expanded: Wi-Fi 16, battery 18, "82%", 14 sp, all at 0.85. */
@Composable
internal fun VibePanelStatus(
    batteryPercent: Int,
    wifiConnected: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val label = if (batteryPercent >= 0) "${batteryPercent.coerceIn(0, 100)}%" else ""
    Row(
        modifier = modifier.alpha(PanelTextAlpha),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (wifiConnected) {
            VibeIcon(VibeIcons.Wifi, 16.dp)
        }
        VibeIcon(VibeIcons.BatteryHalf, 18.dp)
        if (label.isNotEmpty()) {
            VibeText(label, vibeTextStyle(14.sp))
        }
    }
}

/**
 * VibeOS v5 Notification Shade (mockup `PanelShade`, ported from `PanelShadeScreen.kt`).
 *
 * Uses [snappedOutlineInset] on bordered notification cards so CSS `box-sizing: border-box`
 * (`1.5 px` snapped to `4 px` at DPR 3 + `16 px` padding) produces zero cumulative vertical drift.
 */
@Composable
fun VibePanelShadeScreen(
    timeText: String,
    dateText: String,
    batteryPercent: Int,
    wifiConnected: Boolean,
    tiles: List<VibePanelTileState>,
    notices: List<VibePanelNotice>,
    onToggleTile: (String) -> Unit,
    onExpand: () -> Unit,
    onClickNotice: (VibePanelNotice) -> Unit,
    onManage: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
) {
    val margin = VibeTheme.dimens.pageMargin

    VibeTheme {
        VibeScreen(modifier = modifier) {
            // Notifications list scrolls full-bleed beneath both the top QS area (232 dp) and the
            // floating bottom Manage / Clear all pills (48..96 dp from bottom), with initial
            // resting clearance matching PanelShade.dc.html (top = 248 dp, bottom = 120 dp).
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = margin)
                    .verticalScroll(scrollState)
                    .padding(top = 248.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (notices.isNotEmpty()) {
                    SectionLabel("Notifications", top = 0.dp, bottom = 8.dp)
                    notices.forEach { notice ->
                        VibeShadeCard(notice = notice, onClick = { onClickNotice(notice) })
                    }
                } else {
                    VibeText(
                        text = "No notifications",
                        style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.padding(top = 40.dp),
                    )
                }
            }

            // Fixed top QS area (clock/status, 6 tiles, grabber): opaque black surface with the
            // standard 20/14 halo so notifications scrolling upward fade smoothly beneath the
            // grabber and tiles instead of hard-clipping at 248 dp.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(232.dp)
                    .floatingSurface(),
            ) {
                CompositionLocalProvider(LocalFloatingOverlay provides false) {
                    // Clock and status, bottom-aligned, 40 from top (`PanelShade.dc.html:22`).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp, start = margin, end = margin),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            VibeText(
                                timeText,
                                vibeTextStyle(52.sp, FontWeight.ExtraLight, 1.em, tabularNumbers = true),
                            )
                            VibeText(dateText, vibeTextStyle(15.sp), alpha = VibeAlpha.Quiet)
                        }
                        VibePanelStatus(batteryPercent = batteryPercent, wifiConnected = wifiConnected)
                    }

                    // Six round 56 dp quick-settings tiles (`PanelShade.dc.html:22`).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 132.dp, start = margin, end = margin),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        tiles.take(6).forEach { tile ->
                            VibeShadeTile(
                                tile = tile,
                                onClick = { onToggleTile(tile.spec.id) },
                            )
                        }
                    }

                    // Grabber: 48 x 28 target, 40 x 4 bar at Faint (`PanelShade.dc.html:22`).
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 204.dp)
                            .size(width = 48.dp, height = 28.dp)
                            .vibeClickable(onExpand, label = "Expand quick settings"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(width = 40.dp, height = 4.dp)
                                .background(
                                    VibeTheme.colors.content.copy(alpha = VibeAlpha.Faint),
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                    }
                }
            }

            // Bottom pills floating in BottomFloating: Manage (outlined on opaque black) and
            // Clear all (filled cream when non-empty), each with its own 20/14 black halo.
            BottomFloating(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("Manage", onClick = onManage)
                    if (notices.isNotEmpty()) {
                        PillButton("Clear all", onClick = onClearAll, filled = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun VibeShadeTile(tile: VibePanelTileState, onClick: () -> Unit) {
    val snapped = snappedOutlineInset()
    Box(
        modifier = Modifier
            .size(56.dp)
            .alpha(if (tile.enabled) 1f else VibeAlpha.Muted)
            .clip(CircleShape)
            .vibeOutline(CircleShape)
            .toggleable(
                value = tile.active,
                enabled = tile.enabled,
                role = Role.Button,
                onValueChange = { onClick() },
            )
            .semantics { contentDescription = tile.spec.label },
        contentAlignment = Alignment.Center,
    ) {
        VibeIcon(tile.spec.icon, 22.dp)
        if (tile.active) {
            AccentDot(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 7.dp + snapped),
                size = 6.dp,
            )
        }
    }
}

/** Outlined notification card (radius 24, padding 16 / 18 inside snapped border). */
@Composable
internal fun VibeShadeCard(notice: VibePanelNotice, onClick: () -> Unit) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(horizontal = 18.dp + snapped, vertical = 16.dp + snapped),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(notice.icon, size = 40.dp, iconSize = 18.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val spoken = if (notice.fresh) "${notice.source}, new" else notice.source
            Row(
                modifier = Modifier
                    .alpha(VibeAlpha.Quiet)
                    .clearAndSetSemantics { contentDescription = spoken },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(notice.source, VibeTheme.type.meta)
                if (notice.fresh) AccentDot(size = 6.dp)
            }
            VibeText(notice.title, VibeTheme.type.bodyMedium)
            VibeText(notice.body, vibeTextStyle(15.sp), alpha = PanelTextAlpha)
        }
    }
}

/**
 * VibeOS v5 Expanded Quick Settings (mockup `PanelExpanded`, ported from `PanelExpandedScreen.kt`).
 *
 * Page 0 matches `PanelExpanded.dc.html` 1:1 (clock/status, Brightness [LevelSlider], 12 wide
 * pill tiles in 2 columns, optional Now Playing media card, and bottom Edit / page dots /
 * Settings / Power buttons). Page 1 provides owner-requested extra controls (Auto-brightness
 * switch and Media volume [LevelSlider]). Pages are paged horizontally with Compose
 * [HorizontalPager] (matching `WorkspaceHomeScreen.kt`) or picked with the bottom page dots.
 */
@Composable
fun VibePanelExpandedScreen(
    timeText: String,
    dateText: String,
    batteryPercent: Int,
    wifiConnected: Boolean,
    brightnessPercent: Int,
    brightnessEditable: Boolean,
    onBrightnessChange: (Int) -> Unit,
    tiles: List<VibePanelTileState>,
    onTileClick: (VibePanelTileState) -> Unit,
    media: VibePanelMedia?,
    onMediaPrev: () -> Unit = {},
    onMediaPlayPause: () -> Unit = {},
    onMediaNext: () -> Unit = {},
    onEditTiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPower: () -> Unit,
    pageIndex: Int = 0,
    onSelectPage: ((Int) -> Unit)? = null,
    secondaryPageContent: (@Composable ColumnScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
    pagerState: PagerState? = null,
) {
    val margin = VibeTheme.dimens.pageMargin
    val snapped = snappedOutlineInset()
    val scope = rememberCoroutineScope()
    val pageCount = if (secondaryPageContent != null) 2 else 1
    val effectivePagerState = pagerState ?: rememberPagerState(
        initialPage = pageIndex.coerceIn(0, pageCount - 1),
        pageCount = { pageCount },
    )
    if (pagerState == null) {
        LaunchedEffect(pageIndex, pageCount) {
            val target = pageIndex.coerceIn(0, pageCount - 1)
            if (effectivePagerState.currentPage != target && !effectivePagerState.isScrollInProgress) {
                effectivePagerState.animateScrollToPage(target)
            }
        }
    }
    val shownPageIndex = effectivePagerState.currentPage

    VibeTheme {
        VibeScreen(modifier = modifier) {
            // Standard Compose HorizontalPager (as in WorkspaceHomeScreen.kt): pages follow the
            // finger 1:1, settle with the pager's fling, mirror automatically in RTL, and hand
            // unconsumed start-edge horizontal drags up via nested scrolling (e.g. to
            // SceneTransitionLayout's Swipe.End -> NotificationsShade).
            HorizontalPager(
                state = effectivePagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { testTag = "rams_controls_pager" },
            ) { shownPage ->
                Box(Modifier.fillMaxSize()) {
                    if (shownPage == 0 || secondaryPageContent == null) {
                        // 2-column grid of up to 12 wide 64 dp pill tiles; 204 from top.
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 204.dp, start = margin, end = margin),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            tiles.take(12).chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { tile ->
                                        VibeWideTile(
                                            tile = tile,
                                            onClick = { onTileClick(tile) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        // Now playing card (only rendered when media is supplied/playing); 676 from top.
                        if (media != null) {
                            val cardShape = RoundedCornerShape(24.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 676.dp, start = margin, end = margin)
                                    .vibeOutline(cardShape)
                                    .padding(horizontal = 16.dp + snapped, vertical = 14.dp + snapped),
                                horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconBadge(VibeIcons.Music)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    VibeText(media.title, VibeTheme.type.label)
                                    VibeText(media.subtitle, VibeTheme.type.meta, alpha = VibeAlpha.Soft)
                                }
                                CircleIconButton(
                                    VibeIcons.SkipBack,
                                    "Previous",
                                    onClick = onMediaPrev,
                                    size = 40.dp,
                                    iconSize = 16.dp,
                                )
                                CircleIconButton(
                                    if (media.playing) VibeIcons.Pause else VibeIcons.Play,
                                    if (media.playing) "Pause" else "Play",
                                    onClick = onMediaPlayPause,
                                    size = 44.dp,
                                    iconSize = 18.dp,
                                    filled = true,
                                )
                                CircleIconButton(
                                    VibeIcons.SkipForward,
                                    "Next",
                                    onClick = onMediaNext,
                                    size = 40.dp,
                                    iconSize = 16.dp,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 204.dp, start = margin, end = margin),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            content = secondaryPageContent,
                        )
                    }
                }
            }

            // Clock (34 sp) and date on one baseline, status at right; 40 from top.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp, start = margin, end = margin),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VibeText(
                        text = timeText,
                        style = vibeTextStyle(34.sp, FontWeight.ExtraLight, tabularNumbers = true),
                        modifier = Modifier.alignByBaseline(),
                    )
                    VibeText(
                        text = dateText,
                        style = vibeTextStyle(15.sp),
                        alpha = VibeAlpha.Quiet,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                VibePanelStatus(batteryPercent = batteryPercent, wifiConnected = wifiConnected)
            }

            // Brightness slider: padding 16 top / 12 bottom, 84 from top.
            // Placed above HorizontalPager so LevelSlider claims horizontal drags first.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 84.dp, start = margin, end = margin)
                    .padding(top = 16.dp, bottom = 12.dp)
                    .alpha(if (brightnessEditable) 1f else VibeAlpha.Muted),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VibeText("Brightness", VibeTheme.type.bodySmall)
                LevelSlider(
                    value = brightnessPercent,
                    onValueChange = { if (brightnessEditable) onBrightnessChange(it) },
                    contentDescription = "Brightness",
                    modifier = Modifier.semantics { testTag = "rams_controls_brightness" },
                )
            }

            // Bottom action row: Edit, page dots, Settings, Power; 48 above bottom.
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = margin, end = margin, bottom = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(VibeIcons.Pen, "Edit tiles", onClick = onEditTiles)
                Row(
                    modifier = Modifier.then(
                        if (pageCount > 1) {
                            Modifier.vibeClickable(
                                onClick = {
                                    val target = if (shownPageIndex == 0) 1 else 0
                                    scope.launch { effectivePagerState.animateScrollToPage(target) }
                                    onSelectPage?.invoke(target)
                                },
                                label = "Switch quick settings page",
                            )
                        } else {
                            Modifier
                        },
                    ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .then(
                                if (shownPageIndex == 0) Modifier.background(VibeTheme.colors.content, CircleShape)
                                else Modifier.vibeOutline(CircleShape),
                            ),
                    )
                    Box(
                        Modifier
                            .size(8.dp)
                            .then(
                                if (shownPageIndex == 1) Modifier.background(VibeTheme.colors.content, CircleShape)
                                else Modifier.vibeOutline(CircleShape),
                            ),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap)) {
                    CircleIconButton(VibeIcons.Gear, "Settings", onClick = onOpenSettings)
                    CircleIconButton(VibeIcons.Power, "Power menu", onClick = onOpenPower)
                }
            }
        }
    }
}

@Composable
private fun VibeWideTile(
    tile: VibePanelTileState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(32.dp)
    val action = if (tile.spec.opensDialog != null) {
        Modifier.vibeClickable(
            onClick = if (tile.enabled) onClick else null,
            label = "${tile.spec.label}, ${tile.detail}",
        )
    } else {
        Modifier.toggleable(
            value = tile.active,
            enabled = tile.enabled,
            role = Role.Button,
            onValueChange = { onClick() },
        )
    }
    Row(
        modifier = modifier
            .height(64.dp)
            .alpha(if (tile.enabled) 1f else VibeAlpha.Muted)
            .clip(shape)
            .vibeOutline(shape)
            .then(action)
            .padding(start = 10.dp + snapped, end = 14.dp + snapped)
            .semantics { testTag = "rams_controls_tile_${tile.spec.id}" },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(tile.spec.icon, size = 40.dp, iconSize = 18.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VibeTextLine(tile.spec.label, vibeTextStyle(15.sp))
            Row(
                modifier = Modifier.alpha(VibeAlpha.Soft),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tile.active) AccentDot(size = 6.dp)
                VibeTextLine(tile.detail, VibeTheme.type.caption)
            }
        }
    }
}

private const val EditColumns = 4

/** VibeOS v5 Edit Tiles screen (mockup `PanelEdit`, ported from `PanelEditScreen.kt`). */
@Composable
fun VibePanelEditScreen(
    usedIds: List<String>,
    spareIds: List<String>,
    onRemoveTile: (String) -> Unit,
    onAddTile: (String) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = vibeTextStyle(13.sp, lineHeight = 1.45.em)

    VibeTheme {
        ListScreen(
            modifier = modifier,
            header = {
                ScreenHeader(
                    title = "Edit tiles",
                    nav = HeaderNav.back(onBack),
                ) {
                    PillButton("Done", onClick = onDone, filled = true)
                }
            },
        ) {
            SectionLabel("In use · tap to remove", top = 8.dp)
            VibeEditGrid(ids = usedIds, inUse = true, onMove = onRemoveTile)
            SectionLabel("Tap to add", top = 20.dp)
            VibeEditGrid(ids = spareIds, inUse = false, onMove = onAddTile)
            if (spareIds.isEmpty()) {
                VibeText(
                    "All tiles are in use",
                    vibeTextStyle(15.sp, lineHeight = 1.45.em),
                    alpha = VibeAlpha.Muted,
                )
            }
            VibeText(
                text = "Tiles are shown in this order when you pull down from the top of the screen.",
                style = muted,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 20.dp),
            )
        }
    }
}

@Composable
private fun VibeEditGrid(ids: List<String>, inUse: Boolean, onMove: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ids.chunked(EditColumns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { id ->
                    val tile = VibePanelCatalog.TILE_BY_ID[id]
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        if (tile != null) {
                            VibeEditTile(tile = tile, inUse = inUse, onClick = { onMove(id) })
                        }
                    }
                }
                repeat(EditColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun VibeEditTile(tile: VibePanelTileSpec, inUse: Boolean, onClick: () -> Unit) {
    val colors = VibeTheme.colors
    val badgeShift = 4.dp - snappedOutlineInset()
    Column(
        modifier = Modifier.vibeClickable(onClick, label = (if (inUse) "Remove " else "Add ") + tile.label),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(60.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
            VibeIcon(tile.icon, 22.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = badgeShift, y = -badgeShift)
                    .size(22.dp)
                    .background(colors.content, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(
                    if (inUse) VibeIcons.CloseBold else VibeIcons.PlusBold,
                    12.dp,
                    tint = colors.onContent,
                )
            }
        }
        VibeText(
            text = tile.label,
            style = VibeTheme.type.caption,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 76.dp),
        )
    }
}

/** Shared bottom-aligned outlined dialog frame for `PanelInternet` & `PanelBluetooth`. */
@Composable
internal fun VibePanelDialogFrame(
    icon: ImageVector,
    title: String,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val snapped = snappedOutlineInset()
    val shape = RoundedCornerShape(32.dp)

    VibeTheme {
        VibeScreen(modifier = modifier) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
                    .fillMaxWidth()
                    .heightIn(max = 760.dp)
                    .background(VibeTheme.colors.background, shape)
                    .vibeOutline(shape)
                    .semantics { paneTitle = title }
                    // CSS padding 24 20 20 inside the snapped 1.5 border (`PanelInternet.dc.html:22`).
                    .padding(
                        start = 20.dp + snapped,
                        end = 20.dp + snapped,
                        top = 24.dp + snapped,
                        bottom = 20.dp + snapped,
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconBadge(icon, size = 52.dp, iconSize = 22.dp)
                    VibeText(
                        text = title,
                        style = vibeTextStyle(28.sp, FontWeight.ExtraLight),
                        modifier = Modifier.semantics { heading() },
                    )
                }
                content()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PillButton("Settings", onClick = onSettings)
                    PillButton("Done", onClick = onDone, filled = true)
                }
            }
        }
    }
}

@Composable
internal fun VibePanelPickRow(
    icon: ImageVector,
    name: String,
    detail: String,
    live: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    ListRow(
        modifier = Modifier.semantics { contentDescription = label },
        height = 64.dp,
        onClick = onClick,
        leading = { IconBadge(icon, size = 40.dp, iconSize = 16.dp) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeTextLine(name, VibeTheme.type.bodyMedium)
                if (live) AccentDot(size = 7.dp)
            }
            VibeText(detail, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
        }
    }
}

/** VibeOS v5 Internet sheet (mockup `PanelInternet`, ported from `PanelInternetScreen.kt`). */
@Composable
fun VibePanelInternetDialog(
    mobileDataEnabled: Boolean,
    mobileDataSubtitle: String,
    onMobileDataChange: (Boolean) -> Unit,
    wifiEnabled: Boolean,
    onWifiChange: (Boolean) -> Unit,
    networks: List<VibeInternetNetwork>,
    onSelectNetwork: (VibeInternetNetwork) -> Unit,
    onSeeAllNetworks: () -> Unit,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VibePanelDialogFrame(
        icon = VibeIcons.Wifi,
        title = "Internet",
        onSettings = onSettings,
        onDone = onDone,
        modifier = modifier,
    ) {
        SwitchRow(
            title = "Mobile data",
            subtitle = mobileDataSubtitle,
            checked = mobileDataEnabled,
            onCheckedChange = onMobileDataChange,
            leading = { IconBadge(VibeIcons.SimCard) },
        )
        SwitchRow(
            title = "Wi-Fi",
            checked = wifiEnabled,
            onCheckedChange = onWifiChange,
            leading = { IconBadge(VibeIcons.Wifi) },
        )
        if (wifiEnabled) {
            networks.forEach { net ->
                VibePanelPickRow(
                    icon = VibeIcons.Wifi,
                    name = net.name,
                    detail = net.detail,
                    live = net.connected,
                    label = (if (net.connected) "Connected to " else "Connect to ") + net.name,
                    onClick = { onSelectNetwork(net) },
                )
            }
        }
        ListRow(
            title = "See all networks",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onSeeAllNetworks,
        )
    }
}

/** VibeOS v5 Bluetooth sheet (mockup `PanelBluetooth`, ported from `PanelBluetoothScreen.kt`). */
@Composable
fun VibePanelBluetoothDialog(
    bluetoothEnabled: Boolean,
    onBluetoothChange: (Boolean) -> Unit,
    devices: List<VibeBluetoothDevice>,
    onToggleDevice: (VibeBluetoothDevice) -> Unit,
    onPairNewDevice: () -> Unit,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VibePanelDialogFrame(
        icon = VibeIcons.Bluetooth,
        title = "Bluetooth",
        onSettings = onSettings,
        onDone = onDone,
        modifier = modifier,
    ) {
        SwitchRow(
            title = "Bluetooth",
            checked = bluetoothEnabled,
            onCheckedChange = onBluetoothChange,
            leading = { IconBadge(VibeIcons.Bluetooth) },
        )
        if (bluetoothEnabled) {
            devices.forEach { dev ->
                VibePanelPickRow(
                    icon = dev.icon,
                    name = dev.name,
                    detail = dev.detail,
                    live = dev.connected,
                    label = (if (dev.connected) "Disconnect " else "Connect ") + dev.name,
                    onClick = { onToggleDevice(dev) },
                )
            }
        }
        ListRow(
            title = "Pair new device",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onPairNewDevice,
        )
    }
}
