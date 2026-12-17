/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.BatteryManager
import android.provider.Settings
import android.view.KeyCharacterMap
import android.view.inputmethod.InputMethodManager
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
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import org.vibeos.keyboard.KeyboardLanguage
import org.vibeos.keyboard.KeyboardSettings
import org.vibeos.keyboard.RamsKeyboard
import org.vibeos.rams.design.AppRow
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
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
    statusDateCandidates: List<String> = emptyList(),
    onOpenControls: (() -> Unit)? = null,
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
) {
    // Back closes the embedded keyboard first; a second Back is handled by LauncherRoot's
    // PredictiveBackHandler to dismiss the drawer.
    BackHandler(enabled = keyboardVisible) { onKeyboard(false) }

    val context = LocalContext.current
    val searchFocusRequester = remember { FocusRequester() }
    var searchSessionId by remember { mutableIntStateOf(0) }

    // Sync the embedded keyboard's starting language to the system IME subtype and reset
    // transient layer/shift/accent state each time the search keyboard opens.
    LaunchedEffect(keyboardVisible) {
        if (keyboardVisible) {
            searchSessionId++
            syncEmbeddedKeyboardLanguage(context)
        }
    }

    // Request focus when the drawer opens so Bluetooth/USB hardware keyboards type immediately.
    LaunchedEffect(Unit) {
        runCatching { searchFocusRequester.requestFocus() }
    }

    val visibleApps = remember(apps, privateSpace) {
        if (privateSpace?.isLocked == true) apps.filterNot { it.isPrivateProfile } else apps
    }
    val sections = remember(visibleApps, query) {
        AllAppsSearchSpec.buildSections(
            apps = visibleApps,
            query = query,
            labelOf = { it.label },
            isPrivate = { it.isPrivateProfile },
        )
    }
    val topMatch = sections.firstOrNull()?.apps?.firstOrNull()
    val canLaunchTopMatch = AllAppsSearchSpec.shouldLaunchOnEnter(query, topMatch != null)
    val topMatchBounds = remember { TileBoundsHolder() }
    if (topMatch == null) {
        topMatchBounds.clear()
    }

    val systemStatus = rememberDrawerSystemStatus()
    val statusState = remember(timeText, statusDateCandidates, systemStatus) {
        StatusLineState(
            time = timeText,
            date = statusDateCandidates.firstOrNull(),
            shortDateCandidates = statusDateCandidates,
            flightMode = systemStatus.flightMode,
            batteryPercent = systemStatus.batteryPercent,
            charging = systemStatus.charging,
        )
    }

    RamsScreen(
        status = statusState,
        onStatusClick = onOpenControls,
        includeBottomClearance = !keyboardVisible,
        modifier = modifier
            .focusRequester(searchFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                handleAllAppsHardwareKey(
                    event = keyEvent,
                    query = query,
                    keyboardVisible = keyboardVisible,
                    onQuery = onQuery,
                    onEnter = {
                        if (canLaunchTopMatch) {
                            topMatch?.let { app -> onLaunchApp(app, topMatchBounds.snapshotOrNull()) }
                        }
                    },
                    onHideKeyboard = { onKeyboard(false) },
                    onClose = onClose,
                )
            }
            // Non-consuming pointer input node placed before graphicsLayer translation stops
            // hit-testing from reaching Home underneath without cancelling child drag slop
            // detection (NodeCoordinator.kt:1486-1500, :1690; Material3 Surface.kt:131;
            // DragGestureDetector.kt:920-925), and keeps local coordinates untranslated so
            // 1:1 sheet drags are never dropped by HitPathTracker.kt:621-644.
            .pointerInput(Unit) {}
            .graphicsLayer { translationY = (1f - drawer.progress) * drawer.travelPx }
            .drawBehind { drawLine(Rams.Hairline, Offset.Zero, Offset(size.width, 0f), 1f) },
    ) {
        AllAppsDrawerContent(
            apps = visibleApps,
            query = query,
            keyboardVisible = keyboardVisible,
            listState = listState,
            dayOfMonth = dayOfMonth,
            drawer = drawer,
            onActivateSearch = {
                onKeyboard(true)
                runCatching { searchFocusRequester.requestFocus() }
            },
            onLaunchApp = onLaunchApp,
            onTopMatchBounds = { rect ->
                if (rect != null) topMatchBounds.copyFrom(rect) else topMatchBounds.clear()
            },
            onClose = onClose,
            privateSpace = privateSpace,
            onSetPrivateSpaceLocked = onSetPrivateSpaceLocked,
        )

        // The warm-grey keyboard tray rises while the list makes room for it in one 200 ms beat.
        // Clipboard history is omitted (clipboard = null) so RamsLauncher never creates a split
        // launcher-process ClipboardHistory / pinned-clips store separate from RamsKeyboard IME.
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
                        if (canLaunchTopMatch) {
                            topMatch?.let { app -> onLaunchApp(app, topMatchBounds.snapshotOrNull()) }
                        }
                    },
                    clipboard = null,
                    hasText = query.isNotEmpty(),
                    autoCaps = false,
                    enterIsAction = canLaunchTopMatch,
                    inputSessionId = searchSessionId,
                )
            }
        }
    }
}

internal data class DrawerSystemStatus(
    val flightMode: Boolean = false,
    val batteryPercent: Int = 100,
    val charging: Boolean = true,
)

@Composable
internal fun rememberDrawerSystemStatus(): DrawerSystemStatus {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var state by remember { mutableStateOf(DrawerSystemStatus()) }

    LaunchedEffect(context, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            fun readFlightMode(): Boolean = runCatching {
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
            }.getOrDefault(false)

            fun applyBattery(intent: Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val percent = if (level >= 0 && scale > 0) (level * 100) / scale else state.batteryPercent
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                state = state.copy(batteryPercent = percent, charging = charging)
            }

            state = state.copy(flightMode = readFlightMode())
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_BATTERY_CHANGED -> applyBattery(intent)
                        Intent.ACTION_AIRPLANE_MODE_CHANGED ->
                            state = state.copy(flightMode = readFlightMode())
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            }
            var registered = false
            val sticky = runCatching {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED).also {
                    registered = true
                }
            }.getOrNull()
            applyBattery(sticky)
            try {
                awaitCancellation()
            } finally {
                if (registered) {
                    runCatching { context.unregisterReceiver(receiver) }
                }
            }
        }
    }
    return state
}

private fun syncEmbeddedKeyboardLanguage(context: Context) {
    runCatching {
        val imm = context.getSystemService(InputMethodManager::class.java) ?: return
        val subtype = imm.currentInputMethodSubtype ?: return
        val tag = subtype.languageTag.ifEmpty { subtype.locale }
        val activeLang = KeyboardLanguage.fromLocale(tag) ?: return
        KeyboardSettings.get(context).setLanguage(activeLang)
    }
}

/** Handles hardware keyboard typing, backspace, enter, and escape in [AllAppsDrawer]. */
fun handleAllAppsHardwareKey(
    event: KeyEvent,
    query: String,
    keyboardVisible: Boolean,
    onQuery: (String) -> Unit,
    onEnter: () -> Unit,
    onHideKeyboard: () -> Unit,
    onClose: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    when (event.key) {
        Key.Backspace, Key.Delete -> {
            if (query.isNotEmpty()) {
                onQuery(AllAppsSearchSpec.backspaceQuery(query))
            }
            return true
        }
        Key.Enter, Key.NumPadEnter -> {
            onEnter()
            return true
        }
        Key.Escape -> {
            when {
                query.isNotEmpty() -> onQuery("")
                keyboardVisible -> onHideKeyboard()
                else -> onClose()
            }
            return true
        }
        else -> {
            val native = event.nativeKeyEvent
            if (native.isCtrlPressed || native.isAltPressed || native.isMetaPressed) {
                return false
            }
            val unicode = native.unicodeChar
            if (unicode != 0 &&
                (unicode and KeyCharacterMap.COMBINING_ACCENT) == 0 &&
                !Character.isISOControl(unicode)
            ) {
                onQuery(AllAppsSearchSpec.appendQuery(query, String(Character.toChars(unicode))))
                return true
            }
            return false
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
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }

    val visibleApps = remember(apps, privateSpace) {
        if (privateSpace?.isLocked == true) apps.filterNot { it.isPrivateProfile } else apps
    }
    val sections = remember(visibleApps, query) {
        AllAppsSearchSpec.buildSections(
            apps = visibleApps,
            query = query,
            labelOf = { it.label },
            isPrivate = { it.isPrivateProfile },
        )
    }
    val privateSection = sections.firstOrNull { it.letter == AllAppsSearchSpec.PRIVATE_SECTION_TITLE }
    val regularSections = remember(sections) {
        sections.filterNot { it.letter == AllAppsSearchSpec.PRIVATE_SECTION_TITLE }
    }
    val matchesPrivateSpaceSearch = query.trim().equals("private space", ignoreCase = true)
    val showManagedPrivateSection = privateSpace != null && when {
        privateSpace.isLocked -> (query.isBlank() && privateSpace.showEntryPoint) || matchesPrivateSpaceSearch
        else -> query.isBlank() || privateSection != null
    }
    val topMatchKey = sections.firstOrNull()?.apps?.firstOrNull()?.storageKey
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
        if (sections.isEmpty() && !showManagedPrivateSection) {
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
            val renderSections = if (privateSpace != null) regularSections else sections
            renderSections.forEachIndexed { sectionIndex, section ->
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
                    val boundsHolder = remember(app.storageKey) { TileBoundsHolder() }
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
                                val rect = boundsHolder.update(view, coords, tileSizePx)
                                if (app.storageKey == topMatchKey) {
                                    onTopMatchBounds?.invoke(rect)
                                }
                            },
                        onClick = { onLaunchApp(app, boundsHolder.snapshotOrNull()) },
                    )
                }
            }
            if (showManagedPrivateSection && privateSpace != null) {
                item(key = "private-space-header") {
                    Column(
                        Modifier.animateItem(
                            fadeInSpec = tween(150),
                            placementSpec = Motion.standard(),
                            fadeOutSpec = tween(100),
                        ),
                    ) {
                        Section(AllAppsSearchSpec.PRIVATE_SECTION_TITLE)
                        PrivateSpaceControlRow(
                            isLocked = privateSpace.isLocked,
                            onToggleLock = { onSetPrivateSpaceLocked(!privateSpace.isLocked) },
                        )
                    }
                }
                if (!privateSpace.isLocked && privateSection != null) {
                    itemsIndexed(
                        items = privateSection.apps,
                        key = { _, app -> app.storageKey },
                    ) { index, app ->
                        val boundsHolder = remember(app.storageKey) { TileBoundsHolder() }
                        AppRow(
                            name = app.label,
                            glyph = app.glyph,
                            monogram = app.monogram,
                            badgeText = app.profileWord,
                            line = index < privateSection.apps.lastIndex,
                            day = dayOfMonth,
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = tween(150),
                                    placementSpec = Motion.standard(),
                                    fadeOutSpec = tween(100),
                                )
                                .onGloballyPositioned { coords ->
                                    val rect = boundsHolder.update(view, coords, tileSizePx)
                                    if (app.storageKey == topMatchKey) {
                                        onTopMatchBounds?.invoke(rect)
                                    }
                                },
                            onClick = { onLaunchApp(app, boundsHolder.snapshotOrNull()) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PrivateSpaceControlRow(
    isLocked: Boolean,
    onToggleLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(
            text = if (isLocked) "Locked" else "Unlocked",
            modifier = Modifier.weight(1f),
            size = 15.sp,
            color = Rams.QuietInk,
        )
        HairlineButton(
            text = if (isLocked) "Unlock" else "Lock",
            onClick = onToggleLock,
            modifier = Modifier.width(Grid.Button),
        )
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
    val searchDescription = if (query.isEmpty()) "Search apps" else "Search apps, $query"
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
            .semantics(mergeDescendants = true) { contentDescription = searchDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) {
            SearchMagnifier(Modifier.offset(x = 12.dp))
        }
        if (query.isEmpty()) {
            if (active) SearchCursor(blink = blinkCursor)
            Label(
                text = "Search apps",
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                size = 17.sp,
                color = Rams.FieldExampleInk,
                maxLines = 1,
                ellipsis = true,
            )
        } else {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(
                    text = query,
                    modifier = Modifier.weight(1f, fill = false),
                    size = 17.sp,
                    color = Rams.Ink,
                    maxLines = 1,
                    ellipsis = true,
                )
                if (active) SearchCursor(blink = blinkCursor)
            }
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
 *
 * Aligns with Material3 `ConsumeSwipeWithinBottomSheetBoundsNestedScrollConnection`
 * (`SheetDefaults.kt:611-669`) and Launcher3 `AllAppsSwipeController` / `FastScrollRecyclerView`
 * (`AllAppsSwipeController.java:63-79`, `FastScrollRecyclerView.java:135-148`): the list owns
 * scrolling, while the drawer consumes only the actual sheet delta during upward pre-scroll
 * (when partially open) and leftover downward post-scroll (at the top of the list).
 */
internal class DrawerScrollConnection(private val drawer: DrawerState) : NestedScrollConnection {
    private fun dragDrawer(deltaY: Float): Offset {
        val before = drawer.progress
        drawer.dragBy(deltaY)
        val consumedY = (before - drawer.progress) * drawer.travelPx.coerceAtLeast(1f)
        return Offset(0f, consumedY)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y < 0f && drawer.progress < 1f) {
            return dragDrawer(available.y)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y > 0f && drawer.progress > 0f) {
            return dragDrawer(available.y)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (drawer.progress < 1f) {
            drawer.settle(available.y)
            return Velocity(0f, available.y)
        }
        return Velocity.Zero
    }
}
