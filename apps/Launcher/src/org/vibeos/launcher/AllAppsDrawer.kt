/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.KeyCharacterMap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingSearchPill
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedHeaderScaffold
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeKeyboard
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.rememberKeyboardState
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.launcher.notifications.NotificationDotOverlay
import org.vibeos.launcher.notifications.NotificationDotState
import org.vibeos.launcher.notifications.hasDot
import org.vibeos.rams.design.DrawerState

/**
 * VibeOS v5 App Drawer ("All apps"), driven by [DrawerState] (1:1 vertical drag from Home,
 * settle animation, midpoint haptic tick, and predictive back).
 *
 * Built strictly from v5 shared components (`VibeScreen`, `ScreenHeader`, `ListRow`,
 * `IconBadge`, `InitialBadge`, `SectionLabel`, `PillButton`, `VibeKeyboard`, `TextWithCaret`):
 * - Every installed launchable app across Personal, Work, and unlocked Private Space profiles
 *   (including third-party apps such as F-Droid and Fennec) is listed alphabetically and searchable.
 * - Known system tools render with `IconBadge(VibeIcons.*)`; third-party apps render with
 *   `InitialBadge(monogram)`.
 * - Pull down at the top of the list (or drag the header) to close 1:1.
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
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    notificationDots: NotificationDotState = NotificationDotState(),
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
    hiddenDuringDragToHome: Boolean = false,
    onStartDragToHome: ((InstalledApp, Offset) -> Unit)? = null,
    onDragToHomeDelta: ((Offset) -> Unit)? = null,
    onDragToHomeEnd: (() -> Unit)? = null,
    onDragToHomeCancel: (() -> Unit)? = null,
) {
    // Back closes the embedded keyboard first; a second Back is handled by LauncherRoot's
    // PredictiveBackHandler to dismiss the drawer.
    BackHandler(enabled = keyboardVisible) { onKeyboard(false) }

    val searchFocusRequester = remember { FocusRequester() }
    val keyboardState = rememberKeyboardState(text = query)

    // Keep KeyboardState and external query state synchronized in both directions.
    LaunchedEffect(query) {
        if (keyboardState.text != query) {
            keyboardState.text = query
        }
    }
    LaunchedEffect(keyboardState.text) {
        if (keyboardState.text != query) {
            onQuery(keyboardState.text)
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

    VibeScreen(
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
            // detection, and keeps local coordinates untranslated so 1:1 drags never drop.
            .pointerInput(Unit) {}
            .graphicsLayer {
                translationY = if (hiddenDuringDragToHome) 0f else (1f - drawer.progress) * drawer.travelPx
                alpha = if (hiddenDuringDragToHome) 0f else 1f
            }
            .topDivider(),
    ) {
        Column(Modifier.fillMaxSize()) {
            AllAppsDrawerBody(
                apps = visibleApps,
                query = query,
                keyboardVisible = keyboardVisible,
                listState = listState,
                drawer = drawer,
                onActivateSearch = {
                    onKeyboard(true)
                    runCatching { searchFocusRequester.requestFocus() }
                },
                onClearQuery = { onQuery("") },
                onLaunchApp = onLaunchApp,
                onTopMatchBounds = { rect ->
                    if (rect != null) topMatchBounds.copyFrom(rect) else topMatchBounds.clear()
                },
                onClose = onClose,
                notificationDots = notificationDots,
                privateSpace = privateSpace,
                onSetPrivateSpaceLocked = onSetPrivateSpaceLocked,
                onStartDragToHome = onStartDragToHome,
                onDragToHomeDelta = onDragToHomeDelta,
                onDragToHomeEnd = onDragToHomeEnd,
                onDragToHomeCancel = onDragToHomeCancel,
                modifier = Modifier.weight(1f),
            )

            AnimatedVisibility(
                visible = keyboardVisible,
                enter = expandVertically(tween(200), expandFrom = Alignment.Top) +
                    slideInVertically(tween(200)) { it },
                exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Top) +
                    slideOutVertically(tween(200)) { it },
            ) {
                VibeKeyboard(
                    state = keyboardState,
                    enterLabel = if (canLaunchTopMatch) "Open" else "Enter",
                    onEnter = {
                        if (canLaunchTopMatch) {
                            topMatch?.let { app -> onLaunchApp(app, topMatchBounds.snapshotOrNull()) }
                        }
                    },
                )
            }
        }
    }
}

/**
 * Pure body of the VibeOS v5 All apps drawer, reusable directly in tests and screenshot capture.
 */
@Composable
fun AllAppsDrawerBody(
    apps: List<InstalledApp>,
    query: String,
    keyboardVisible: Boolean,
    onActivateSearch: () -> Unit,
    onClearQuery: () -> Unit,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    notificationDots: NotificationDotState = NotificationDotState(),
    listState: LazyListState = rememberLazyListState(),
    drawer: DrawerState? = null,
    onTopMatchBounds: ((Rect?) -> Unit)? = null,
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
    onStartDragToHome: ((InstalledApp, Offset) -> Unit)? = null,
    onDragToHomeDelta: ((Offset) -> Unit)? = null,
    onDragToHomeEnd: (() -> Unit)? = null,
    onDragToHomeCancel: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val badgeSizePx = with(LocalDensity.current) { VibeTheme.dimens.badge.roundToPx() }
    val margin = VibeTheme.dimens.pageMargin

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

    PinnedHeaderScaffold(
        header = { halo ->
            ScreenHeader(
                title = "All apps",
                nav = HeaderNav.close(onClose),
                halo = halo,
            )
        },
        pinned = {
            AllAppsSearchPill(
                query = query,
                active = keyboardVisible,
                onClick = onActivateSearch,
                onClear = onClearQuery,
            )
        },
        modifier = modifier,
        pinnedTop = VibeTheme.dimens.headerHeight + 8.dp,
        pinnedBottomGap = 20.dp,
        headerModifier = headerDragModifier,
        pinnedModifier = headerDragModifier,
    ) { topPadding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = topPadding,
                bottom = if (keyboardVisible) 16.dp else VibeTheme.dimens.listBottom,
            ),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = margin)
                .clipToBounds()
                .then(if (scrollConnection != null) Modifier.nestedScroll(scrollConnection) else Modifier),
        ) {
            if (sections.isEmpty() && !showManagedPrivateSection) {
                item(key = "empty") {
                    VibeText(
                        text = AllAppsSearchSpec.emptyMessage(query),
                        style = VibeTheme.type.bodyMedium,
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                }
            } else {
                val renderSections = if (privateSpace != null) regularSections else sections
                renderSections.forEachIndexed { sectionIndex, section ->
                    item(key = "section-$sectionIndex-${section.letter}") {
                        SectionLabel(
                            text = section.letter,
                            top = if (sectionIndex == 0) 12.dp else 24.dp,
                            bottom = 4.dp,
                        )
                    }
                    itemsIndexed(
                        items = section.apps,
                        key = { _, app -> app.storageKey },
                    ) { _, app ->
                        val boundsHolder = remember(app.storageKey) { TileBoundsHolder() }
                        var rowRootPos by remember(app.storageKey) { mutableStateOf(Offset.Zero) }
                        val dragToHomeModifier = if (onStartDragToHome != null && !app.isPrivateProfile) {
                            Modifier.pointerInput(app.storageKey) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { localOffset ->
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        onStartDragToHome(app, rowRootPos + localOffset)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        onDragToHomeDelta?.invoke(dragAmount)
                                    },
                                    onDragEnd = { onDragToHomeEnd?.invoke() },
                                    onDragCancel = { onDragToHomeCancel?.invoke() },
                                )
                            }
                        } else {
                            Modifier
                        }
                        ListRow(
                            title = app.label,
                            subtitle = app.profileWord,
                            height = if (app.profileWord != null) 76.dp else 72.dp,
                            leading = {
                                AppBadge(
                                    app = app,
                                    hasDot = notificationDots.hasDot(app),
                                    dotTag = "notification-dot-drawer-${app.packageName}-${app.userSerialNumber}",
                                )
                            },
                            onClick = { onLaunchApp(app, boundsHolder.snapshotOrNull()) },
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    rowRootPos = coords.positionInRoot()
                                    val rect = boundsHolder.update(view, coords, badgeSizePx)
                                    if (app.storageKey == topMatchKey) {
                                        onTopMatchBounds?.invoke(rect)
                                    }
                                }
                                .then(dragToHomeModifier),
                        )
                    }
                }
                if (showManagedPrivateSection && privateSpace != null) {
                    item(key = "private-space-header") {
                        Column {
                            SectionLabel(
                                text = AllAppsSearchSpec.PRIVATE_SECTION_TITLE,
                                top = 24.dp,
                                bottom = 4.dp,
                            )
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
                        ) { _, app ->
                            val boundsHolder = remember(app.storageKey) { TileBoundsHolder() }
                            ListRow(
                                title = app.label,
                                subtitle = app.profileWord,
                                height = if (app.profileWord != null) 76.dp else 72.dp,
                                leading = {
                                    AppBadge(
                                        app = app,
                                        hasDot = notificationDots.hasDot(app),
                                        dotTag = "notification-dot-drawer-${app.packageName}-${app.userSerialNumber}",
                                    )
                                },
                                onClick = { onLaunchApp(app, boundsHolder.snapshotOrNull()) },
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    val rect = boundsHolder.update(view, coords, badgeSizePx)
                                    if (app.storageKey == topMatchKey) {
                                        onTopMatchBounds?.invoke(rect)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Leading 44 dp circular badge: v5 icon for known tools, ExtraLight monogram for 3rd-party apps. */
@Composable
internal fun AppBadge(
    app: InstalledApp,
    hasDot: Boolean = false,
    dotTag: String? = null,
) {
    val size = VibeTheme.dimens.badge
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val icon = app.tool.toVibeIcon()
        if (icon != null) {
            IconBadge(icon)
        } else {
            InitialBadge(app.monogram.toString())
        }
        NotificationDotOverlay(iconSize = size, hasDot = hasDot, tag = dotTag)
    }
}

@Composable
internal fun PrivateSpaceControlRow(
    isLocked: Boolean,
    onToggleLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListRow(
        title = if (isLocked) "Locked" else "Unlocked",
        height = 72.dp,
        leading = { IconBadge(if (isLocked) VibeIcons.Lock else VibeIcons.LockOpen) },
        trailing = {
            PillButton(
                text = if (isLocked) "Unlock" else "Lock",
                onClick = onToggleLock,
                height = 40.dp,
                contentPadding = PaddingValues(horizontal = 18.dp),
            )
        },
        modifier = modifier,
    )
}

/**
 * VibeOS v5 outlined 48 dp search pill (`SetMain` / `PhoneSearch` pattern):
 * 1.5 dp cream outline, leading 18 dp search icon, placeholder at `VibeAlpha.Placeholder`,
 * orange caret (`TextWithCaret`) while typing, and trailing clear button when non-empty.
 */
@Composable
internal fun AllAppsSearchPill(
    query: String,
    active: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchDescription = if (query.isEmpty()) "Search apps" else "Search apps, $query"
    FloatingSearchPill(
        modifier = modifier
            .semantics(mergeDescendants = true) { contentDescription = searchDescription },
        floating = LocalFloatingOverlay.current,
        onClick = onClick,
        role = Role.Button,
        contentDescription = searchDescription,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) {
                        TextWithCaret(
                            text = "",
                            style = VibeTheme.type.label,
                            caretHeight = 20.dp,
                            caretDrop = 3.dp,
                        )
                    }
                    VibeTextLine(
                        text = "Search apps",
                        style = VibeTheme.type.label,
                        alpha = VibeAlpha.Placeholder,
                    )
                }
            } else if (active) {
                TextWithCaret(
                    text = query,
                    style = VibeTheme.type.label,
                    caretHeight = 20.dp,
                    caretDrop = 3.dp,
                )
            } else {
                VibeTextLine(
                    text = query,
                    style = VibeTheme.type.label,
                )
            }
        }
        if (query.isNotEmpty()) {
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = onClear,
                size = 32.dp,
                iconSize = 16.dp,
                outlined = false,
            )
        }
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
 * Pull down at the top of the list to close the drawer; push up while it is arriving to finish
 * opening in one continuous finger motion.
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
