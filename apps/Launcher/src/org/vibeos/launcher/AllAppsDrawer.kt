/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import org.vibeos.keyboard.ClipboardHistory
import org.vibeos.keyboard.RamsKeyboard
import org.vibeos.rams.design.AppRow
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Motion
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.StatusLineState

/**
 * Full-screen production All apps drawer for `RamsLauncher`, driven by [DrawerState]
 * (1:1 finger drag, 200 ms ease-out settle, midpoint haptic tick, and `PredictiveBackHandler`).
 *
 * Aligns strictly to `AllAppsMockup` (`Screens.kt:104-114`) and `KeyboardSearchMockup`
 * (`Keyboard.kt:195-206`):
 *  - `Header("All apps")` with `CloseKey`
 *  - `16 dp` gap + filled `LightTone` `48 dp` `AllAppsSearchField` (`"Search apps"`)
 *  - Alphabetical `Section("A")` headers with full hairlines and `64 dp` `AppRow`s
 *    (`RowLine()` at `85 dp`, quiet `"Work"` word suffix for managed-profile apps)
 *  - Prefix-first search ordering, `"No app called “<q>”."` empty state
 *  - Embedded warm-grey `#E5E1D8` `RamsKeyboard` tray where `Enter` turns orange once
 *    text matches an app and launches the top match.
 */
@Composable
fun AllAppsDrawer(
    drawer: DrawerState,
    apps: List<InstalledApp>,
    listState: LazyListState,
    query: String,
    onQuery: (String) -> Unit,
    keyboardVisible: Boolean,
    onKeyboard: (Boolean) -> Unit,
    timeText: String,
    dayOfMonth: Int?,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Back closes the embedded keyboard first; a second Back is handled by LauncherRoot's
    // PredictiveBackHandler to dismiss the drawer.
    BackHandler(enabled = keyboardVisible) { onKeyboard(false) }

    val context = LocalContext.current
    val clipboard = remember(context) { ClipboardHistory.get(context) }

    val filtered = remember(apps, query) {
        AllAppsSearchSpec.filterAndOrder(apps, query) { it.label }
    }
    val topMatch = filtered.firstOrNull()
    var topMatchBounds by remember(topMatch?.storageKey) { mutableStateOf<Rect?>(null) }

    RamsScreen(
        status = StatusLineState(time = timeText),
        includeBottomClearance = !keyboardVisible,
        modifier = modifier
            .graphicsLayer { translationY = (1f - drawer.progress) * drawer.travelPx }
            .drawBehind { drawLine(Rams.Hairline, Offset.Zero, Offset(size.width, 0f), 1f) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { if (!it.isConsumed) it.consume() }
                    }
                }
            },
    ) {
        AllAppsDrawerContent(
            apps = apps,
            query = query,
            keyboardVisible = keyboardVisible,
            listState = listState,
            dayOfMonth = dayOfMonth,
            drawer = drawer,
            onActivateSearch = { onKeyboard(true) },
            onLaunchApp = onLaunchApp,
            onTopMatchBounds = { topMatchBounds = it },
            onClose = onClose,
        )

        // The warm-grey keyboard tray rises while the list makes room for it in one 200 ms beat.
        AnimatedVisibility(
            visible = keyboardVisible,
            enter = expandVertically(Motion.standard(), expandFrom = Alignment.Top) +
                slideInVertically(Motion.standard()) { it },
            exit = shrinkVertically(Motion.standard(), shrinkTowards = Alignment.Top) +
                slideOutVertically(Motion.standard()) { it },
        ) {
            AllAppsKeyboardTrayBleed(bleedBottom = false) {
                RamsKeyboard(
                    onText = { typed -> onQuery(AllAppsSearchSpec.appendQuery(query, typed)) },
                    onDelete = { onQuery(AllAppsSearchSpec.backspaceQuery(query)) },
                    onEnter = {
                        topMatch?.let { app -> onLaunchApp(app, topMatchBounds) }
                    },
                    clipboard = clipboard,
                    hasText = query.isNotEmpty(),
                    autoCaps = false,
                    enterIsAction = query.trim().isNotEmpty() && topMatch != null,
                )
            }
        }
    }
}

/**
 * Pure slot-map body of All apps, composable inside either [RamsScreen] (production) or
 * [org.vibeos.rams.design.MockScreen] (host RNG golden screenshot tests for `apps` and
 * `keyboard-search`).
 */
@Composable
fun ColumnScope.AllAppsDrawerContent(
    apps: List<InstalledApp>,
    query: String,
    keyboardVisible: Boolean,
    onActivateSearch: () -> Unit,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onClose: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    dayOfMonth: Int? = null,
    drawer: DrawerState? = null,
    blinkCursor: Boolean = true,
    onTopMatchBounds: ((Rect?) -> Unit)? = null,
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }

    val filtered = remember(apps, query) {
        AllAppsSearchSpec.filterAndOrder(apps, query) { it.label }
    }
    val sections = remember(filtered) {
        AllAppsSearchSpec.groupIntoSections(filtered) { it.label }
    }
    val topMatchKey = filtered.firstOrNull()?.storageKey
    val scrollConnection = remember(drawer) { drawer?.let(::DrawerScrollConnection) }

    val headerDragModifier = if (drawer != null) {
        Modifier.draggable(
            state = rememberDraggableState { drawer.dragBy(it) },
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> drawer.settle(velocity) },
        )
    } else {
        Modifier
    }

    Column(Modifier.fillMaxWidth().then(headerDragModifier)) {
        Header(title = "All apps", close = true, onClose = onClose)
        Spacer(Modifier.height(16.dp))
        AllAppsSearchField(
            query = query,
            active = keyboardVisible,
            blinkCursor = blinkCursor,
            onClick = onActivateSearch,
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds()
            .then(if (scrollConnection != null) Modifier.nestedScroll(scrollConnection) else Modifier),
    ) {
        if (sections.isEmpty()) {
            item(key = "empty") {
                Label(
                    text = AllAppsSearchSpec.emptyMessage(query),
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = tween(150),
                            placementSpec = Motion.standard(),
                            fadeOutSpec = tween(100),
                        )
                        .fillMaxWidth()
                        .padding(top = Grid.SectionTop),
                    size = 17.sp,
                    color = Rams.QuietInk,
                )
            }
        } else {
            sections.forEachIndexed { sectionIndex, section ->
                item(key = "section-$sectionIndex-${section.letter}") {
                    Column(
                        Modifier.animateItem(
                            fadeInSpec = tween(150),
                            placementSpec = Motion.standard(),
                            fadeOutSpec = tween(100),
                        ),
                    ) {
                        Section(section.letter)
                    }
                }
                itemsIndexed(
                    items = section.apps,
                    key = { _, app -> app.storageKey },
                ) { index, app ->
                    var tileBounds by remember(app.storageKey) { mutableStateOf<Rect?>(null) }
                    AppRow(
                        name = app.label,
                        glyph = app.glyph,
                        monogram = app.monogram,
                        badgeText = app.profileWord,
                        line = index < section.apps.lastIndex,
                        day = dayOfMonth,
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = tween(150),
                                placementSpec = Motion.standard(),
                                fadeOutSpec = tween(100),
                            )
                            .onGloballyPositioned { coords ->
                                val windowPos = coords.positionInWindow()
                                val origin = IntArray(2)
                                view.getLocationOnScreen(origin)
                                val left = origin[0] + windowPos.x.roundToInt()
                                val top = origin[1] + windowPos.y.roundToInt() +
                                    ((coords.size.height - tileSizePx) / 2).coerceAtLeast(0)
                                val rect = Rect(left, top, left + tileSizePx, top + tileSizePx)
                                tileBounds = rect
                                if (app.storageKey == topMatchKey) {
                                    onTopMatchBounds?.invoke(rect)
                                }
                            },
                        onClick = { onLaunchApp(app, tileBounds) },
                    )
                }
            }
        }
    }
}

/**
 * Filled `LightTone` `48 dp` search field (`AllAppsMockup` / `KeyboardSearchMockup`):
 * leading magnifier in the `61 dp` margin column so text starts on the `85 dp` text column,
 * `Rams.FieldExampleInk` (`#5B5B5B`) placeholder when empty, and a `2 x 22 dp` `Rams.Ink`
 * cursor while the embedded keyboard is open.
 */
@Composable
internal fun AllAppsSearchField(
    query: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    blinkCursor: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(Grid.Band)
            .clip(RoundedCornerShape(Grid.Corner))
            .background(Rams.LightTone)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Search apps",
                onClick = onClick,
            )
            .semantics { contentDescription = "Search apps" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) {
            SearchMagnifier(Modifier.offset(x = 12.dp))
        }
        if (query.isEmpty()) {
            if (active) SearchCursor(blink = blinkCursor)
            Label(
                text = "Search apps",
                size = 17.sp,
                color = Rams.FieldExampleInk,
                maxLines = 1,
                ellipsis = true,
            )
        } else {
            Label(
                text = query,
                size = 17.sp,
                color = Rams.Ink,
                maxLines = 1,
                ellipsis = true,
            )
            if (active) SearchCursor(blink = blinkCursor)
        }
    }
}

@Composable
private fun SearchMagnifier(modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = 1.5.dp.toPx()
        val r = 6.5.dp.toPx()
        val c = Offset(8.5.dp.toPx(), 8.5.dp.toPx())
        drawCircle(Rams.QuietInk, r, c, style = Stroke(w))
        drawLine(
            Rams.QuietInk,
            Offset(c.x + r * 0.72f, c.y + r * 0.72f),
            Offset(18.dp.toPx(), 18.dp.toPx()),
            w,
            StrokeCap.Round,
        )
    }
}

/** The cursor blinks on a hard 500 ms step, never a fade; solid when [blink] is false. */
@Composable
private fun SearchCursor(blink: Boolean) {
    val alpha = if (blink) {
        val transition = rememberInfiniteTransition(label = "search-cursor")
        val animated by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                keyframes {
                    durationMillis = 1000
                    1f at 0
                    1f at 499
                    0f at 500
                    0f at 999
                },
            ),
            label = "blink",
        )
        animated
    } else {
        1f
    }
    Box(
        Modifier
            .width(2.dp)
            .height(22.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(Rams.Ink),
    )
}

/**
 * Extends the warm-grey `#E5E1D8` keyboard tray horizontally across `Grid.Margin` (`24 dp`)
 * so it sits edge-to-edge on the glass. When [bleedBottom] is true (inside `MockScreen`),
 * also extends downward across `Grid.Bottom` (`34 dp`).
 */
@Composable
fun AllAppsKeyboardTrayBleed(
    bleedBottom: Boolean,
    content: @Composable () -> Unit,
) {
    Spacer(Modifier.height(12.dp))
    Box(
        Modifier.layout { measurable, constraints ->
            val out = Grid.Margin.roundToPx()
            val w = constraints.maxWidth + 2 * out
            val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
            val down = if (bleedBottom) Grid.Bottom.roundToPx() else 0
            layout(constraints.maxWidth, (placeable.height - down).coerceAtLeast(0)) {
                placeable.place(-out, 0)
            }
        },
    ) {
        content()
    }
}

/**
 * Pull down at the top of the list to close the drawer; push up while it is arriving to finish
 * opening in one continuous finger motion.
 */
private class DrawerScrollConnection(private val drawer: DrawerState) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y < 0f && drawer.progress < 1f) {
            drawer.dragBy(available.y)
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y > 0f) {
            drawer.dragBy(available.y)
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (drawer.progress < 1f) {
            drawer.settle(available.y)
            return available
        }
        return Velocity.Zero
    }
}
