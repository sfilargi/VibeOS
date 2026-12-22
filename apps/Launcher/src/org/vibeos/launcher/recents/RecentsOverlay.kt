/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.recents

import org.vibeos.launcher.ThemedIconBadge
import org.vibeos.launcher.rememberThemedIcon
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.vibeos.launcher.LauncherCatalogSpec
import org.vibeos.launcher.WallpaperContrastSpec
import org.vibeos.launcher.toVibeIcon
import org.vibeos.design.Haptics

/**
 * VibeOS v5 Recents overlay:
 * - Translucent dark scrim (`#401B1B1B`) over the `#000000` default wallpaper (or opaque black
 *   when [transparentScrim] is `false`).
 * - v5 `ScreenHeader("Recent", HeaderNav.close(...))`.
 * - Horizontal snap-scrolling cards (`reverseLayout = true`, newest centered first, older left)
 *   wearing faint 1 dp v5 line outlines over the snapshots and `IconBadge`/`InitialBadge` headers.
 * - Swipe up on any card to dismiss (`removeTask`); tap card to resume; tap empty background
 *   or Back/Close to return Home; floating v5 `PillButton("Clear all")` at bottom.
 */
@Composable
fun RecentsOverlay(
    tasks: List<RecentTaskEntry>,
    thumbnails: Map<Int, Bitmap>,
    onOpenTask: (RecentTaskEntry) -> Unit,
    onDismissTask: (RecentTaskEntry) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    transparentScrim: Boolean = true,
) {
    BackHandler(onBack = onClose)

    val bg = if (transparentScrim) {
        Color(WallpaperContrastSpec.RECENTS_SCRIM_ARGB)
    } else {
        VibeTheme.colors.background
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = VibeTheme.dimens.headerHeight, bottom = 120.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VibeTheme.dimens.pageMargin, vertical = 24.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    VibeText(
                        text = "No recent apps.",
                        style = VibeTheme.type.bodyMedium,
                        alpha = VibeAlpha.Muted,
                    )
                }
            } else {
                RecentsCardCarousel(
                    tasks = tasks,
                    thumbnails = thumbnails,
                    onOpenTask = onOpenTask,
                    onDismissTask = onDismissTask,
                )
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = "Recent",
                nav = HeaderNav.close(onClose, label = "Close recent apps"),
            )
        }

        if (tasks.isNotEmpty()) {
            BottomFloating {
                PillButton(
                    text = "Clear all",
                    onClick = onClearAll,
                )
            }
        }
    }
}

@Composable
private fun RecentsCardCarousel(
    tasks: List<RecentTaskEntry>,
    thumbnails: Map<Int, Bitmap>,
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
        val cardHeight = (maxHeight * 0.86f).coerceIn(320.dp, 580.dp)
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
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember(task.taskId) { Animatable(0f) }
    val cardHeightPx = with(density) { cardHeight.toPx() }
    val dismissThresholdPx = cardHeightPx * 0.30f
    val cardShape = RoundedCornerShape(18.dp)

    val dismissProgress = ((-dragOffsetY.value) / dismissThresholdPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val cardAlpha = (1f - dismissProgress * 0.55f).coerceIn(0.25f, 1f)

    val context = androidx.compose.ui.platform.LocalContext.current
    val cameraPackages = remember(context) {
        org.vibeos.launcher.resolveSystemCameraPackages(context)
    }
    val tool = remember(task.packageName, cameraPackages) {
        LauncherCatalogSpec.resolveTool(task.packageName, cameraPackages)
    }
    val icon = remember(tool) { tool.toVibeIcon() }
    val monogram = remember(task.label) { LauncherCatalogSpec.monogramChar(task.label).toString() }
    val taskClass = remember(task.componentName) {
        android.content.ComponentName.unflattenFromString(task.componentName)?.className
    }
    val taskUser = remember(task.userId) { android.os.UserHandle.of(task.userId) }
    val themedSmall = if (icon == null) rememberThemedIcon(task.packageName, taskClass, taskUser, 16.dp) else null
    val themedLarge = if (icon == null) rememberThemedIcon(task.packageName, taskClass, taskUser, 24.dp) else null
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
                            dragOffsetY.animateTo(-cardHeightPx * 1.15f, tween(180))
                            onDismiss()
                        }
                    } else {
                        scope.launch {
                            dragOffsetY.animateTo(0f, tween(180))
                        }
                    }
                },
            ),
    ) {
        // App header above the snapshot: v5 badge + single-line app title.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                icon != null -> IconBadge(icon, size = 36.dp, iconSize = 16.dp)
                themedSmall != null -> ThemedIconBadge(themedSmall, task.packageName, size = 36.dp, iconSize = 16.dp)
                else -> InitialBadge(monogram, size = 36.dp)
            }
            VibeTextLine(
                text = task.displayTitle,
                style = VibeTheme.type.body,
                modifier = Modifier.weight(1f),
            )
        }

        // Snapshot frame: 18 dp corners on pure black. The faint outline (v5 line, cream at
        // 0.35) is drawn over the snapshot (Modifier.border draws after the content) so a
        // dark app stays apart from the black Recents background (owner 2026-12-18).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight - 48.dp)
                .clip(cardShape)
                .background(VibeTheme.colors.background)
                .border(1.dp, VibeTheme.colors.line, cardShape)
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
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when {
                        icon != null -> IconBadge(icon, size = 56.dp, iconSize = 24.dp)
                        themedLarge != null ->
                            ThemedIconBadge(themedLarge, task.packageName, size = 56.dp, iconSize = 24.dp)
                        else -> InitialBadge(monogram, size = 56.dp)
                    }
                    VibeTextLine(
                        text = task.displayTitle,
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}
