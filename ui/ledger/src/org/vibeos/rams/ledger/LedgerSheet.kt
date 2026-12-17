/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.StatusLineState
import org.vibeos.rams.design.TimeRow

/**
 * Downward Home layer hosting the live RamsOS Ledger (`ledger-main`, `ledger-machines-only`,
 * `ledger-empty`, `ledger-entry`, `ledger-entry-machine`).
 *
 * Plugs directly into `LauncherRoot(..., ledgerSheet = { ledger, onClose -> LedgerSheet(...) })`.
 */
@Composable
fun LedgerSheet(
    drawer: DrawerState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    repository: LedgerRepository = LedgerRepository.getInstance(LocalContext.current),
    status: StatusLineState? = null,
    onStatusClick: (() -> Unit)? = null,
    nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    zoneId: ZoneId = ZoneId.systemDefault(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by repository.snapshot.collectAsState()
    var openedEntryId by remember { mutableStateOf<Long?>(null) }

    // Refresh persisted CE store whenever the sheet opens, and reset any open entry when closed.
    LaunchedEffect(drawer.progress > 0f) {
        if (drawer.progress > 0f) {
            withContext(ioDispatcher) {
                repository.refreshFromStore()
            }
        } else {
            openedEntryId = null
        }
    }

    val openedEntry = remember(snapshot, openedEntryId) {
        val targetId = openedEntryId ?: return@remember null
        snapshot.people.firstOrNull { it.id == targetId }
            ?: snapshot.machines.firstOrNull { it.id == targetId }
    }

    // If the currently opened entry was removed (e.g. Done), return cleanly to the list.
    LaunchedEffect(openedEntryId, openedEntry) {
        if (openedEntryId != null && openedEntry == null) {
            openedEntryId = null
        }
    }

    // Back inside an opened entry steps back to the Ledger list before Home's PredictiveBackHandler
    // dismisses the sheet itself.
    BackHandler(enabled = drawer.progress > 0f && openedEntry != null) {
        openedEntryId = null
    }

    val nowMillis = nowMillisProvider()
    val effectiveStatus = status ?: remember(nowMillis, zoneId) {
        val zoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        StatusLineState(
            time = zoned.format(DateTimeFormatter.ofPattern("HH:mm", Locale.UK)),
            date = zoned.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)),
            shortDateCandidates = listOf(
                zoned.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)),
                zoned.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK)),
                zoned.format(DateTimeFormatter.ofPattern("d", Locale.UK)),
            ),
        )
    }

    val sheetModifier = modifier
        .fillMaxSize()
        // Non-consuming pointer input node placed before graphicsLayer translation stops
        // hit-testing from reaching Home underneath without cancelling child drag slop
        // detection (NodeCoordinator.kt:1486-1500, :1690; Material3 Surface.kt:131;
        // DragGestureDetector.kt:920-925), and keeps local coordinates untranslated so
        // 1:1 sheet drags are never dropped by HitPathTracker.kt:621-644.
        .pointerInput(Unit) {}
        .graphicsLayer { translationY = -(1f - drawer.progress) * size.height }
        .drawBehind {
            drawLine(
                color = Rams.Hairline,
                start = Offset(0f, size.height - 1f),
                end = Offset(size.width, size.height - 1f),
                strokeWidth = 1f,
            )
        }
        .draggable(
            state = rememberDraggableState { deltaPx -> drawer.dragBy(-deltaPx) },
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> drawer.settle(-velocity) },
        )

    RamsScreen(
        modifier = sheetModifier,
        status = effectiveStatus,
        onStatusClick = onStatusClick,
    ) {
        if (openedEntry != null) {
            var machineEnabled by remember(openedEntry.id, openedEntry.packageName, openedEntry.senderKey) {
                mutableStateOf(true)
            }
            LaunchedEffect(openedEntry.id, openedEntry.packageName, openedEntry.senderKey) {
                if (openedEntry.bucket == LedgerBucket.MACHINES) {
                    machineEnabled = withContext(ioDispatcher) {
                        repository.areMachineEntriesEnabled(openedEntry)
                    }
                }
            }
            LedgerEntryContent(
                entry = openedEntry,
                nowMillis = nowMillis,
                onBack = { openedEntryId = null },
                onOpenInApp = {
                    val targetEntry = openedEntry
                    scope.launch {
                        withContext(ioDispatcher) { repository.markRead(targetEntry.id) }
                        repository.launchEntryApp(targetEntry, context)
                    }
                },
                onDone = {
                    val idToFinish = openedEntry.id
                    openedEntryId = null
                    scope.launch(ioDispatcher) { repository.markDone(idToFinish) }
                },
                machineEntriesEnabled = machineEnabled,
                onToggleMachineEntries = { next ->
                    val targetEntry = openedEntry
                    scope.launch {
                        val applied = withContext(ioDispatcher) {
                            repository.setMachineEntriesEnabled(targetEntry, next)
                        }
                        if (openedEntryId == targetEntry.id) {
                            machineEnabled = applied
                        }
                    }
                },
                zoneId = zoneId,
            )
        } else {
            LedgerListContent(
                snapshot = snapshot,
                nowMillis = nowMillis,
                onClose = onClose,
                onSelectEntry = { entry ->
                    // Opening an entry marks it read (clears its orange lamp) without removing it.
                    openedEntryId = entry.id
                    scope.launch(ioDispatcher) { repository.markRead(entry.id) }
                },
                onAllDone = {
                    openedEntryId = null
                    scope.launch(ioDispatcher) { repository.markAllDone() }
                },
                zoneId = zoneId,
            )
        }
    }
}

/**
 * Stateless Ledger list screen implementing `ledger-main`, `ledger-machines-only`, and
 * `ledger-empty` from `mockup/apps/Ledger.kt`.
 */
@Composable
fun ColumnScope.LedgerListContent(
    snapshot: LedgerSnapshot,
    nowMillis: Long,
    onClose: () -> Unit,
    onSelectEntry: (LedgerEntry) -> Unit,
    onAllDone: () -> Unit,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    Header(
        title = "Ledger",
        close = true,
        onClose = onClose,
    )

    if (snapshot.isEmpty) {
        Spacer(Modifier.height(28.dp))
        Label("Nothing waiting.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }

    LedgerRule()

    Column(
        Modifier
            .weight(1f)
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        Section(LedgerBucket.PEOPLE.sectionTitle)
        if (snapshot.people.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Label("Nothing from people.", size = 17.sp, color = Rams.QuietInk)
        } else {
            snapshot.people.forEachIndexed { index, entry ->
                LedgerEntryRow(
                    entry = entry,
                    timeText = LedgerTimeFormatter.formatRowTime(entry.postedAtMillis, nowMillis, zoneId),
                    onClick = { onSelectEntry(entry) },
                )
                if (index < snapshot.people.lastIndex) {
                    RowLine()
                }
            }
        }

        Section(LedgerBucket.MACHINES.sectionTitle)
        if (snapshot.machines.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Label("Nothing from machines.", size = 17.sp, color = Rams.QuietInk)
        } else {
            snapshot.machines.forEachIndexed { index, entry ->
                LedgerEntryRow(
                    entry = entry,
                    timeText = LedgerTimeFormatter.formatRowTime(entry.postedAtMillis, nowMillis, zoneId),
                    onClick = { onSelectEntry(entry) },
                )
                if (index < snapshot.machines.lastIndex) {
                    RowLine()
                }
            }
        }
    }

    Footer {
        if (snapshot.newCount > 0) {
            Label("${snapshot.newCount} new", size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("All done", onClick = onAllDone)
    }
}

/** The Ledger's rule, said once under the title. */
@Composable
private fun LedgerRule() {
    Spacer(Modifier.height(12.dp))
    Label("Each entry waits here until you say Done.", size = 15.sp, color = Rams.QuietInk)
}

/**
 * A single Ledger entry row: `TimeRow` with margin time/date, sender name in Medium, optional
 * quiet kept-in app name beside it, orange `Light(true)` at right edge when new, and up to two
 * lines of body text beneath.
 */
@Composable
private fun LedgerEntryRow(
    entry: LedgerEntry,
    timeText: String,
    onClick: () -> Unit,
) {
    TimeRow(time = timeText, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(
                    text = entry.from,
                    modifier = Modifier.weight(1f, fill = false),
                    size = 17.sp,
                    weight = FontWeight.Medium,
                    maxLines = 1,
                    ellipsis = true,
                )
                if (entry.keptIn != null) {
                    Spacer(Modifier.width(8.dp))
                    Label(entry.keptIn, size = 13.sp, color = Rams.QuietInk, maxLines = 1)
                }
            }
            if (entry.isNew) {
                Spacer(Modifier.width(8.dp))
                Light(on = true, modifier = Modifier.semantics { contentDescription = "New" })
            }
        }
        Spacer(Modifier.height(2.dp))
        Label(entry.text, size = 15.sp, maxLines = 2, ellipsis = true)
    }
}
