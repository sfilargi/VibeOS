/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.StatusLineState

private const val LEDGER_BODY_ALPHA = 0.85f

internal fun iconForLedgerEntry(entry: LedgerEntry): ImageVector {
    val kept = (entry.keptIn ?: entry.targetAppName ?: entry.from).lowercase()
    return when {
        "phone" in kept || "call" in kept -> VibeIcons.PhoneMissed
        "message" in kept || "sms" in kept -> VibeIcons.Message
        "mail" in kept -> VibeIcons.Mail
        "calendar" in kept -> VibeIcons.Calendar
        "clock" in kept || "alarm" in kept -> VibeIcons.AlarmClock
        entry.bucket == LedgerBucket.PEOPLE -> VibeIcons.Message
        else -> VibeIcons.Bell
    }
}

/**
 * Downward Home layer hosting the live VibeOS v5 Ledger (`LedgerSheet`).
 *
 * Plugs directly into `LauncherRoot(..., ledgerSheet = { ledger, onClose -> LedgerSheet(...) })`.
 */
@Composable
fun LedgerSheet(
    drawer: DrawerState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    repository: LedgerRepository = LedgerRepository.getInstance(LocalContext.current),
    @Suppress("UNUSED_PARAMETER") status: StatusLineState? = null,
    @Suppress("UNUSED_PARAMETER") onStatusClick: (() -> Unit)? = null,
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

    LaunchedEffect(openedEntryId, openedEntry) {
        if (openedEntryId != null && openedEntry == null) {
            openedEntryId = null
        }
    }

    BackHandler(enabled = drawer.progress > 0f && openedEntry != null) {
        openedEntryId = null
    }

    val nowMillis = nowMillisProvider()

    val sheetModifier = modifier
        .fillMaxSize()
        // Non-consuming pointer input node placed before graphicsLayer translation stops
        // hit-testing from reaching Home underneath without cancelling child drag slop
        // detection (NodeCoordinator.kt:1486-1500, :1690; DragGestureDetector.kt:920-925).
        .pointerInput(Unit) {}
        .graphicsLayer { translationY = -(1f - drawer.progress) * size.height }
        .draggable(
            state = rememberDraggableState { deltaPx -> drawer.dragBy(-deltaPx) },
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> drawer.settle(-velocity) },
        )

    VibeTheme {
        VibeScreen(modifier = sheetModifier) {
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
}

/**
 * Stateless VibeOS v5 Ledger notification list following the `PanelShade` card pattern
 * (`RoundedCornerShape(24.dp)`, `vibeOutline`, `40 dp` `IconBadge`, `6 dp` `AccentDot` for new).
 */
@Composable
fun LedgerListContent(
    snapshot: LedgerSnapshot,
    nowMillis: Long,
    onClose: () -> Unit,
    onSelectEntry: (LedgerEntry) -> Unit,
    onAllDone: () -> Unit,
    zoneId: ZoneId = ZoneId.systemDefault(),
    modifier: Modifier = Modifier,
) {
    VibeTheme {
        val d = VibeTheme.dimens
        VibeScreen(modifier = modifier) {
            if (snapshot.isEmpty) {
                VibeText(
                    text = "Nothing waiting.",
                    style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = d.listTop + 20.dp, start = d.pageMargin, end = d.pageMargin),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = d.pageMargin, end = d.pageMargin)
                        .clipToBounds()
                        .verticalScroll(rememberScrollState())
                        .padding(top = d.listTop, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VibeText(
                        text = "Each entry waits here until you say Done.",
                        style = VibeTheme.type.bodySmall,
                        alpha = VibeAlpha.Muted,
                    )

                    SectionLabel(LedgerBucket.PEOPLE.sectionTitle, top = 12.dp, bottom = 4.dp)
                    if (snapshot.people.isEmpty()) {
                        VibeText(
                            text = "Nothing from people.",
                            style = VibeTheme.type.bodyMedium,
                            alpha = VibeAlpha.Muted,
                        )
                    } else {
                        snapshot.people.forEach { entry ->
                            LedgerNotificationCard(
                                entry = entry,
                                timeText = LedgerTimeFormatter.formatRowTime(entry.postedAtMillis, nowMillis, zoneId),
                                onClick = { onSelectEntry(entry) },
                            )
                        }
                    }

                    SectionLabel(LedgerBucket.MACHINES.sectionTitle, top = 16.dp, bottom = 4.dp)
                    if (snapshot.machines.isEmpty()) {
                        VibeText(
                            text = "Nothing from machines.",
                            style = VibeTheme.type.bodyMedium,
                            alpha = VibeAlpha.Muted,
                        )
                    } else {
                        snapshot.machines.forEach { entry ->
                            LedgerNotificationCard(
                                entry = entry,
                                timeText = LedgerTimeFormatter.formatRowTime(entry.postedAtMillis, nowMillis, zoneId),
                                onClick = { onSelectEntry(entry) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                BottomFloating {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (snapshot.newCount > 0) {
                            Box(
                                modifier = Modifier
                                    .floatingSurface(RoundedCornerShape(16.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                VibeText(
                                    text = "${snapshot.newCount} new",
                                    style = VibeTheme.type.bodySmall,
                                    alpha = VibeAlpha.Muted,
                                )
                            }
                        } else {
                            Spacer(Modifier.height(1.dp))
                        }
                        PillButton("All done", onClick = onAllDone, filled = true)
                    }
                }
            }

            Box(Modifier.align(Alignment.TopStart)) {
                ScreenHeader(
                    title = "Ledger",
                    nav = HeaderNav.close(onClose),
                )
            }
        }
    }
}

/** VibeOS v5 notification card matching `PanelShade.dc.html` geometry and tokens. */
@Composable
private fun LedgerNotificationCard(
    entry: LedgerEntry,
    timeText: String,
    onClick: () -> Unit,
) {
    val outline = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(24.dp)
    val source = if (entry.keptIn != null) "${entry.keptIn} · $timeText" else timeText

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(horizontal = 18.dp + outline, vertical = 16.dp + outline),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(iconForLedgerEntry(entry), size = 40.dp, iconSize = 18.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .alpha(VibeAlpha.Quiet)
                    .clearAndSetSemantics {
                        contentDescription = if (entry.isNew) "$source, New" else source
                    },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText(source, VibeTheme.type.meta)
                if (entry.isNew) {
                    AccentDot(
                        size = 6.dp,
                        modifier = Modifier.semantics { contentDescription = "New" },
                    )
                }
            }
            VibeText(
                text = entry.from,
                style = VibeTheme.type.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            VibeText(
                text = entry.text,
                style = vibeTextStyle(15.sp),
                alpha = LEDGER_BODY_ALPHA,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
