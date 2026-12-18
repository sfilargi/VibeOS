/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.time.ZoneId

/**
 * Opened VibeOS v5 Ledger entry detail page:
 *  - `ScreenHeader(entry.from, nav = HeaderNav.back(onBack))`
 *  - Outlined message card with timestamp/automated state line and full message text
 *  - `ListRow("In <App>", subtitle)` opening the owning app (marks read without removing)
 *  - For machine entries ONLY: `SwitchRow("Ledger entries", ...)` wired to per-sender mute
 *    (automated SMS/Mail) or `INotificationManager.setNotificationsEnabledForPackage` (apps).
 *    People entries never show a mute toggle.
 *  - Bottom filled cream `PillButton("Done")`.
 */
@Composable
fun LedgerEntryContent(
    entry: LedgerEntry,
    nowMillis: Long,
    onBack: () -> Unit,
    onOpenInApp: () -> Unit,
    onDone: () -> Unit,
    machineEntriesEnabled: Boolean = true,
    onToggleMachineEntries: ((Boolean) -> Unit)? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
    modifier: Modifier = Modifier,
) {
    val stateLine = LedgerTimeFormatter.formatOpenedState(entry, nowMillis, zoneId)
    val openSubtitle = LedgerTimeFormatter.formatOpenInAppSubtitle(entry, nowMillis, zoneId)
    val doneNote = LedgerTimeFormatter.formatDoneNote(entry)

    VibeTheme {
        val d = VibeTheme.dimens
        val cardShape = RoundedCornerShape(24.dp)

        VibeScreen(modifier = modifier) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin)
                    .verticalScroll(rememberScrollState())
                    .padding(top = d.listTop, bottom = 120.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vibeOutline(cardShape)
                        .padding(horizontal = 18.dp + d.outline, vertical = 16.dp + d.outline),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VibeText(
                        text = stateLine,
                        style = VibeTheme.type.supporting,
                        alpha = VibeAlpha.Muted,
                    )
                    VibeText(
                        text = entry.text,
                        style = vibeTextStyle(17.sp, lineHeight = 1.45.em),
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (entry.targetAppName != null) {
                    ListRow(
                        title = "In ${entry.targetAppName}",
                        subtitle = openSubtitle,
                        leading = { IconBadge(iconForLedgerEntry(entry)) },
                        onClick = onOpenInApp,
                    )
                }

                if (entry.bucket == LedgerBucket.MACHINES) {
                    val toggleState = LedgerTimeFormatter.formatMachineToggleState(entry, machineEntriesEnabled)
                    SwitchRow(
                        title = "Ledger entries",
                        subtitle = toggleState,
                        checked = machineEntriesEnabled,
                        onCheckedChange = { next -> onToggleMachineEntries?.invoke(next) },
                        leading = { IconBadge(VibeIcons.Bell) },
                    )
                }

                Spacer(Modifier.height(16.dp))
                VibeText(
                    text = doneNote,
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, bottom = d.floatingBottom),
                horizontalArrangement = Arrangement.End,
            ) {
                PillButton("Done", onClick = onDone, filled = true)
            }

            Box(Modifier.align(Alignment.TopStart)) {
                ScreenHeader(
                    title = entry.from,
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            }
        }
    }
}
