/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.places

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.launcher.InstalledApp
import org.vibeos.launcher.TileBoundsHolder
import org.vibeos.launcher.rememberDrawerSystemStatus
import org.vibeos.rams.design.AppRow
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.StatusLineState

/**
 * Full-screen Place detail page (`Communication`, `Entertainment`, or `Tools`), showing live
 * state summaries for each installed app in that Place, unread orange lamps, and (for `Tools`)
 * a live `Torch` [LightButton] in the footer.
 */
@Composable
fun PlaceDetailScreen(
    state: PlacePageUiState,
    timeText: String,
    dayOfMonth: Int?,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onOpenControls: () -> Unit,
    onToggleTorch: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    statusDateCandidates: List<String> = emptyList(),
) {
    BackHandler(onBack = onClose)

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
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { if (!it.isConsumed) it.consume() }
                    }
                }
            },
        status = statusState,
        onStatusClick = onOpenControls,
    ) {
        PlaceDetailContent(
            state = state,
            dayOfMonth = dayOfMonth,
            onLaunchApp = onLaunchApp,
            onOpenControls = onOpenControls,
            onToggleTorch = onToggleTorch,
            onClose = onClose,
        )
    }
}

/**
 * Pure slot-map body of a Place detail page, composable inside either [RamsScreen] (production)
 * or [org.vibeos.rams.design.MockScreen] (host RNG golden screenshot tests).
 *
 * Matches `PlaceCommunicationMockup`, `PlaceEntertainmentMockup`, and `PlaceToolsMockup`
 * (`CategoryStudy.kt:173-213`).
 */
@Composable
fun ColumnScope.PlaceDetailContent(
    state: PlacePageUiState,
    dayOfMonth: Int? = null,
    onLaunchApp: (InstalledApp, Rect?) -> Unit = { _, _ -> },
    onOpenControls: () -> Unit = {},
    onToggleTorch: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }
    val scrollState = rememberScrollState()

    Header(
        title = state.place.title,
        close = true,
        onClose = onClose,
    )
    Spacer(Modifier.height(16.dp))

    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(scrollState, enabled = scrollState.maxValue > 0),
    ) {
        state.rows.forEachIndexed { index, row ->
            val boundsHolder = remember(row.app?.storageKey ?: row.name) { TileBoundsHolder() }
            AppRow(
                name = row.name,
                glyph = row.glyph,
                monogram = row.monogram,
                subtitle = row.subtitle,
                new = row.isNew,
                place = state.place,
                line = index < state.rows.lastIndex,
                day = dayOfMonth,
                modifier = Modifier.onGloballyPositioned { coords ->
                    boundsHolder.update(view, coords, tileSizePx)
                },
                onClick = {
                    when (row.specialAction) {
                        PlaceSpecialAction.Controls -> onOpenControls()
                        PlaceSpecialAction.Torch -> onToggleTorch()
                        null -> row.app?.let { onLaunchApp(it, boundsHolder.snapshotOrNull()) }
                    }
                },
            )
        }
    }

    when {
        state.showTorchFooter -> {
            Footer {
                LightButton(
                    text = "Torch",
                    on = state.torchOn,
                    modifier = Modifier.width(Grid.Button),
                    onClick = onToggleTorch,
                )
            }
        }
        state.footerCount != null -> {
            Footer {
                Label(state.footerCount, size = 15.sp, color = Rams.QuietInk)
            }
        }
    }
}
