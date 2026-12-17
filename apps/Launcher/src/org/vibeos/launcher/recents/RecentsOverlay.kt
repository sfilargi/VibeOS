/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.recents

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.vibeos.launcher.HomeSurfaceColors
import org.vibeos.launcher.LauncherCatalogSpec
import org.vibeos.launcher.WallpaperContrastSpec
import org.vibeos.launcher.toGlyph
import org.vibeos.rams.design.AppTile
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Motion
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.design.hairline

/**
 * Recents overlay rendered over the system wallpaper with a translucent scrim:
 *  - Scrim follows stock OplusLauncher `OverviewState.java:201` (0.25f) over `Scrim.java:38`
 *    (`wallpaper_popup_scrim` `#1B1B1B` -> `#401B1B1B`), with foreground chrome adapted to
 *    wallpaper `HINT_SUPPORTS_DARK_TEXT` (matching Launcher3 `RecentsActivity.java:426-427`).
 *  - Horizontal snap-scrolling cards (`reverseLayout = true`, newest app centered first, older
 *    apps to the left, matching stock OxygenOS & AOSP).
 *  - Swipe up on any card to dismiss (`removeTask`); tap card to resume (`startActivityFromRecents`);
 *    tap empty background or Close/Back to return to Home; `"Clear all"` in footer left.
 */
@Composable
fun RecentsOverlay(
    tasks: List<RecentTaskEntry>,
    thumbnails: Map<Int, Bitmap>,
    status: StatusLineState?,
    onOpenTask: (RecentTaskEntry) -> Unit,
    onDismissTask: (RecentTaskEntry) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onStatusClick: (() -> Unit)? = null,
    dayOfMonth: Int? = null,
    supportsDarkText: Boolean = false,
) {
    BackHandler(onBack = onClose)

    val density = LocalDensity.current.density
    val surfaceColors = remember(supportsDarkText, density) {
        HomeSurfaceColors.fromWallpaperHints(supportsDarkText, density)
    }

    RamsScreen(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
        status = status,
        onStatusClick = onStatusClick,
        background = Color(WallpaperContrastSpec.RECENTS_SCRIM_ARGB),
        statusTextColor = surfaceColors.primaryText,
        statusQuietColor = surfaceColors.secondaryText,
        statusTextShadow = surfaceColors.textShadow,
    ) {
        Header(
            title = "Recent",
            close = true,
            onClose = onClose,
            closeDescription = "Close recent apps",
            titleColor = surfaceColors.primaryText,
            titleShadow = surfaceColors.textShadow,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 24.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Label(
                        text = "No recent apps.",
                        size = 17.sp,
                        color = surfaceColors.secondaryText,
                        shadow = surfaceColors.textShadow,
                        modifier = Modifier.padding(start = Grid.Text - Grid.Margin),
                    )
                }
            } else {
                RecentsCardCarousel(
                    tasks = tasks,
                    thumbnails = thumbnails,
                    dayOfMonth = dayOfMonth,
                    surfaceColors = surfaceColors,
                    onOpenTask = onOpenTask,
                    onDismissTask = onDismissTask,
                )
            }
        }

        Footer {
            if (tasks.isNotEmpty()) {
                HairlineButton(
                    text = "Clear all",
                    color = Rams.Red,
                    onClick = onClearAll,
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun RecentsCardCarousel(
    tasks: List<RecentTaskEntry>,
    thumbnails: Map<Int, Bitmap>,
    dayOfMonth: Int?,
    surfaceColors: HomeSurfaceColors,
    onOpenTask: (RecentTaskEntry) -> Unit,
    onDismissTask: (RecentTaskEntry) -> Unit,
) {
    val listState = rememberLazyListState()
    val snapBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val cardWidth = (maxWidth * 0.72f).coerceIn(220.dp, 320.dp)
        val cardHeight = (maxHeight * 0.80f).coerceIn(320.dp, 580.dp)
        val horizontalInset = ((maxWidth - cardWidth) / 2f).coerceAtLeast(0.dp)

        LazyRow(
            state = listState,
            reverseLayout = true,
            flingBehavior = snapBehavior,
            contentPadding = PaddingValues(horizontal = horizontalInset),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items = tasks, key = { it.taskId }) { task ->
                RecentsTaskCard(
                    task = task,
                    thumbnail = thumbnails[task.taskId],
                    cardWidth = cardWidth,
                    cardHeight = cardHeight,
                    dayOfMonth = dayOfMonth,
                    surfaceColors = surfaceColors,
                    onOpen = { onOpenTask(task) },
                    onDismiss = { onDismissTask(task) },
                )
            }
        }
    }
}

@Composable
private fun RecentsTaskCard(
    task: RecentTaskEntry,
    thumbnail: Bitmap?,
    cardWidth: Dp,
    cardHeight: Dp,
    dayOfMonth: Int?,
    surfaceColors: HomeSurfaceColors,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember(task.taskId) { Animatable(0f) }
    val cardHeightPx = with(density) { cardHeight.toPx() }
    val dismissThresholdPx = cardHeightPx * 0.30f
    val cardShape = RoundedCornerShape(Grid.Corner)

    val dismissProgress = ((-dragOffsetY.value) / dismissThresholdPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val cardAlpha = (1f - dismissProgress * 0.55f).coerceIn(0.25f, 1f)

    val tool = remember(task.packageName) { LauncherCatalogSpec.resolveTool(task.packageName) }
    val monogram = remember(task.label) { LauncherCatalogSpec.monogramChar(task.label) }
    val imageBitmap = remember(thumbnail) {
        if (thumbnail != null && !thumbnail.isRecycled) thumbnail.asImageBitmap() else null
    }

    Column(
        modifier = Modifier
            .width(cardWidth)
            .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
            .graphicsLayer { alpha = cardAlpha }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    val next = (dragOffsetY.value + delta).coerceAtMost(32f * density.density)
                    scope.launch { dragOffsetY.snapTo(next) }
                },
                onDragStopped = { velocity ->
                    val dismiss = RecentsModelSpec.shouldDismissCard(
                        dragOffsetYPx = dragOffsetY.value,
                        velocityYPxPerSec = velocity,
                        cardHeightPx = cardHeightPx,
                        density = density.density,
                    )
                    if (dismiss) {
                        view.performHapticFeedback(Haptics.click)
                        scope.launch {
                            dragOffsetY.animateTo(-cardHeightPx * 1.15f, Motion.release())
                            onDismiss()
                        }
                    } else {
                        scope.launch {
                            dragOffsetY.animateTo(0f, Motion.release())
                        }
                    }
                },
            ),
    ) {
        // App header above the snapshot: monochrome tile + single-line app title.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppTile(
                glyph = tool.toGlyph(),
                monogram = monogram,
                size = 32.dp,
                day = dayOfMonth,
            )
            Label(
                text = task.displayTitle,
                size = 17.sp,
                weight = FontWeight.Medium,
                color = surfaceColors.primaryText,
                maxLines = 1,
                ellipsis = true,
                shadow = surfaceColors.textShadow,
                modifier = Modifier.weight(1f),
            )
        }

        // Snapshot frame: 10 dp corners, crisp 1px hairline border, flat LightTone fallback.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight - 44.dp)
                .clip(cardShape)
                .background(Rams.LightTone)
                .border(hairline(), Rams.Hairline, cardShape)
                .semantics {
                    role = Role.Button
                    contentDescription = "Open ${task.displayTitle}. Swipe up to dismiss."
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    view.performHapticFeedback(Haptics.click)
                    onOpen()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppTile(
                        glyph = tool.toGlyph(),
                        monogram = monogram,
                        size = Grid.Tile,
                        day = dayOfMonth,
                    )
                    Label(
                        text = task.displayTitle,
                        size = 15.sp,
                        color = Rams.QuietInk,
                        maxLines = 1,
                        ellipsis = true,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}
