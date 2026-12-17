/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.places

import android.graphics.Rect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.launcher.DrawerScrollConnection
import org.vibeos.launcher.InstalledApp
import org.vibeos.launcher.KnownTool
import org.vibeos.launcher.PrivateSpaceControlRow
import org.vibeos.launcher.PrivateSpaceState
import org.vibeos.launcher.TileBoundsHolder
import org.vibeos.launcher.rememberDrawerSystemStatus
import org.vibeos.launcher.toGlyph
import org.vibeos.rams.design.AppTile
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Place
import org.vibeos.rams.design.PlaceRow
import org.vibeos.rams.design.PlaceTile
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.StatusLineState

/** One tile rendered on a Four-Places All apps shelf (4 tiles per row). */
@Immutable
data class ShelfTileModel(
    val name: String,
    val glyph: Glyph,
    val monogram: Char = name.firstOrNull() ?: ' ',
    val profileWord: String? = null,
    val app: InstalledApp? = null,
    val specialAction: PlaceSpecialAction? = null,
)

/** One titled shelf in Four-Places All apps. */
@Immutable
data class ShelfModel(
    val title: String,
    val place: Place?,
    val items: List<ShelfTileModel>,
)

/** Maps pure-Kotlin [PlaceId] to [RamsDesignSystem]'s [Place]. */
fun PlaceId.toDesignPlace(): Place = when (this) {
    PlaceId.Communication -> Place.Communication
    PlaceId.Entertainment -> Place.Entertainment
    PlaceId.Tools -> Place.Tools
}

/** Converts live [InstalledApp]s into Four-Places [ShelfModel]s via [PlacesSpec.buildShelves]. */
fun buildShelfModels(allApps: List<InstalledApp>): List<ShelfModel> {
    val byKey = allApps.associateBy { it.storageKey }
    return PlacesSpec.buildShelves(allApps.map { it.toSpec() }).map { shelf ->
        ShelfModel(
            title = shelf.title,
            place = shelf.placeId?.toDesignPlace(),
            items = shelf.entries.map { entry ->
                val installed = entry.app?.let { byKey[it.storageKey] }
                val glyph = when (entry.specialAction) {
                    PlaceSpecialAction.Torch -> Glyph.Torch
                    PlaceSpecialAction.Controls -> Glyph.Settings
                    null -> installed?.glyph ?: (entry.tool ?: KnownTool.Monogram).toGlyph()
                }
                ShelfTileModel(
                    name = entry.label,
                    glyph = glyph,
                    monogram = installed?.monogram ?: (entry.label.firstOrNull()?.uppercaseChar() ?: '?'),
                    profileWord = installed?.profileWord,
                    app = installed,
                    specialAction = entry.specialAction,
                )
            },
        )
    }
}

/**
 * Full-screen Four-Places All apps sheet (`CategoryAppsMockup`) driven by [DrawerState].
 *
 * Shelves installed apps 4 per row in each Place's Braun tint (`Communication` sage,
 * `Entertainment` dusty rose, `Tools` powder blue), places third-party apps on an `"Installed"`
 * neutral shelf, omits unbuilt `Watch`, `Read`, and `Machine` tiles in production (DECISION-2,
 * Rule 7), and wires `Torch` and `Controls` directly.
 */
@Composable
fun PlacesAllAppsDrawer(
    drawer: DrawerState,
    apps: List<InstalledApp>,
    timeText: String,
    dayOfMonth: Int?,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onToggleTorch: () -> Unit,
    onOpenControls: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    statusDateCandidates: List<String> = emptyList(),
    torchOn: Boolean = false,
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
) {
    val visibleApps = remember(apps, privateSpace) {
        if (privateSpace?.isLocked == true) apps.filterNot { it.isPrivateProfile } else apps
    }
    val shelves = remember(visibleApps) { buildShelfModels(visibleApps) }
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
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            // Non-consuming pointer input node placed before graphicsLayer translation stops
            // hit-testing from reaching Home underneath without cancelling child drag slop
            // detection (NodeCoordinator.kt:1486-1500, :1690; Material3 Surface.kt:131;
            // DragGestureDetector.kt:920-925), and keeps local coordinates untranslated so
            // 1:1 sheet drags are never dropped by HitPathTracker.kt:621-644.
            .pointerInput(Unit) {}
            .graphicsLayer {
                translationY = (1f - drawer.progress) * drawer.travelPx
            }
            .drawBehind { drawLine(Rams.Hairline, Offset.Zero, Offset(size.width, 0f), 1f) },
        status = statusState,
        onStatusClick = onOpenControls,
    ) {
        PlacesAllAppsContent(
            shelves = shelves,
            dayOfMonth = dayOfMonth,
            showMachine = false,
            torchOn = torchOn,
            drawer = drawer,
            privateSpace = privateSpace,
            onSetPrivateSpaceLocked = onSetPrivateSpaceLocked,
            onLaunchApp = onLaunchApp,
            onToggleTorch = onToggleTorch,
            onOpenControls = onOpenControls,
            onClose = onClose,
            headerModifier = Modifier.draggable(
                state = rememberDraggableState { deltaPx -> drawer.dragBy(deltaPx) },
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> drawer.settle(velocity) },
            ),
        )
    }
}

/**
 * Pure slot-map body of Four-Places All apps, composable inside either [RamsScreen] (production)
 * or [org.vibeos.rams.design.MockScreen] (host RNG golden screenshot tests).
 *
 * Matches `CategoryAppsMockup` (`CategoryStudy.kt:120-154`) pixel-for-pixel when [showMachine]
 * is true, and omits `Machine` in production per DECISION-2.
 */
@Composable
fun ColumnScope.PlacesAllAppsContent(
    shelves: List<ShelfModel>,
    dayOfMonth: Int?,
    showMachine: Boolean = false,
    showMachineSignal: Boolean = false,
    machineDescription: String = "Ask for anything else",
    onLaunchApp: (InstalledApp, Rect?) -> Unit = { _, _ -> },
    onToggleTorch: () -> Unit = {},
    onOpenControls: () -> Unit = {},
    onOpenMachine: () -> Unit = {},
    onClose: () -> Unit = {},
    headerModifier: Modifier = Modifier,
    torchOn: Boolean = false,
    drawer: DrawerState? = null,
    privateSpace: PrivateSpaceState? = null,
    onSetPrivateSpaceLocked: (Boolean) -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val scrollConnection = remember(drawer) { drawer?.let(::DrawerScrollConnection) }

    val privateShelf = remember(shelves, privateSpace) {
        if (privateSpace != null) shelves.firstOrNull { it.title == PlacesSpec.PRIVATE_SHELF_TITLE } else null
    }
    val renderShelves = remember(shelves, privateSpace) {
        if (privateSpace != null) shelves.filterNot { it.title == PlacesSpec.PRIVATE_SHELF_TITLE } else shelves
    }

    Header(
        title = "All apps",
        close = true,
        onClose = onClose,
        modifier = headerModifier,
    )

    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .then(if (scrollConnection != null) Modifier.nestedScroll(scrollConnection) else Modifier)
            .verticalScroll(scrollState, enabled = drawer != null || scrollState.maxValue > 0),
    ) {
        renderShelves.forEach { shelf ->
            PlaceShelf(
                shelf = shelf,
                dayOfMonth = dayOfMonth,
                torchOn = torchOn,
                onLaunchApp = onLaunchApp,
                onToggleTorch = onToggleTorch,
                onOpenControls = onOpenControls,
            )
        }

        if (privateSpace != null && privateSpace.showEntryPoint) {
            Section(PlacesSpec.PRIVATE_SHELF_TITLE)
            PrivateSpaceControlRow(
                isLocked = privateSpace.isLocked,
                onToggleLock = { onSetPrivateSpaceLocked(!privateSpace.isLocked) },
            )
            if (!privateSpace.isLocked && privateShelf != null && privateShelf.items.isNotEmpty()) {
                PlaceShelfGrid(
                    place = privateShelf.place,
                    items = privateShelf.items,
                    dayOfMonth = dayOfMonth,
                    torchOn = torchOn,
                    onLaunchApp = onLaunchApp,
                    onToggleTorch = onToggleTorch,
                    onOpenControls = onOpenControls,
                )
            }
        }
    }

    if (showMachine) {
        PlaceRow(
            place = Place.Machine,
            description = machineDescription,
            showSignal = showMachineSignal,
            line = false,
            onClick = onOpenMachine,
        )
    }
}

@Composable
private fun PlaceShelf(
    shelf: ShelfModel,
    dayOfMonth: Int?,
    torchOn: Boolean,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onToggleTorch: () -> Unit,
    onOpenControls: () -> Unit,
) {
    Section(shelf.title)
    Spacer(Modifier.height(6.dp))
    PlaceShelfGrid(
        place = shelf.place,
        items = shelf.items,
        dayOfMonth = dayOfMonth,
        torchOn = torchOn,
        onLaunchApp = onLaunchApp,
        onToggleTorch = onToggleTorch,
        onOpenControls = onOpenControls,
    )
}

@Composable
private fun PlaceShelfGrid(
    place: Place?,
    items: List<ShelfTileModel>,
    dayOfMonth: Int?,
    torchOn: Boolean,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onToggleTorch: () -> Unit,
    onOpenControls: () -> Unit,
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }

    items.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            row.forEach { item ->
                val boundsHolder = remember(item.app?.storageKey ?: item.name) { TileBoundsHolder() }
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()

                val clickModifier = if (item.specialAction == PlaceSpecialAction.Torch) {
                    Modifier.toggleable(
                        value = torchOn,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Switch,
                    ) {
                        view.performHapticFeedback(Haptics.click)
                        onToggleTorch()
                    }
                } else {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Open ${item.name}",
                    ) {
                        view.performHapticFeedback(Haptics.click)
                        when (item.specialAction) {
                            PlaceSpecialAction.Controls -> onOpenControls()
                            PlaceSpecialAction.Torch -> onToggleTorch()
                            null -> item.app?.let { onLaunchApp(it, boundsHolder.snapshotOrNull()) }
                        }
                    }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                        .then(clickModifier),
                ) {
                    Box(
                        Modifier.onGloballyPositioned { coords ->
                            boundsHolder.update(view, coords, tileSizePx)
                        },
                    ) {
                        if (place != null) {
                            PlaceTile(
                                place = place,
                                glyph = item.glyph,
                                monogram = item.monogram,
                                size = Grid.Tile,
                                pressed = pressed,
                                day = dayOfMonth,
                            )
                        } else {
                            AppTile(
                                glyph = item.glyph,
                                monogram = item.monogram,
                                size = Grid.Tile,
                                pressed = pressed,
                                day = dayOfMonth,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Label(item.name, size = 13.sp, maxLines = 2, ellipsis = true)
                    if (item.profileWord != null) {
                        Label(
                            item.profileWord,
                            size = 12.sp,
                            color = Rams.QuietInk,
                            maxLines = 1,
                            ellipsis = true,
                        )
                    }
                }
            }
            repeat(4 - row.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
