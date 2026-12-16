/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.SwitchRow

/**
 * Opened Ledger entry page implementing both `ledger-entry` (person) and
 * `ledger-entry-machine` (machine) from `mockup/apps/Ledger.kt`:
 *  - Untitled `Header(null, back = "Ledger")` with `BackKey` left and no `CloseKey`.
 *  - `Name(entry.from)` (34 sp Light at the margin).
 *  - State line ("Today at 07:30" for people; "Automated  ·  Today at 08:30" for machines),
 *    then the full message text, then a hairline.
 *  - `PageRow("In <App>", subtitle)` opening the owning app (marking read without removing).
 *  - For machine entries ONLY: `SwitchRow("Ledger entries", ...)` wired to per-sender mute
 *    (automated SMS/Mail) or `INotificationManager.setNotificationsEnabledForPackage` (apps).
 *    People entries never show this toggle ("People always may: the Ledger never filters a person.").
 *  - Quiet note explaining that `Done` takes it out of the Ledger while the owning app keeps it.
 *  - `Footer` with `ForwardButton("Done")` at right (one-step forward act, never red).
 */
@Composable
fun ColumnScope.LedgerEntryContent(
    entry: LedgerEntry,
    nowMillis: Long,
    onBack: () -> Unit,
    onOpenInApp: () -> Unit,
    onDone: () -> Unit,
    machineEntriesEnabled: Boolean = true,
    onToggleMachineEntries: ((Boolean) -> Unit)? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val stateLine = LedgerTimeFormatter.formatOpenedState(entry, nowMillis, zoneId)
    val openSubtitle = LedgerTimeFormatter.formatOpenInAppSubtitle(entry, nowMillis, zoneId)
    val doneNote = LedgerTimeFormatter.formatDoneNote(entry)

    Header(
        title = null,
        back = "Ledger",
        close = false,
        onBack = onBack,
    )

    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Name(entry.from)
        LedgerOpenedBody(state = stateLine, text = entry.text)

        if (entry.targetAppName != null) {
            PageRow(
                title = "In ${entry.targetAppName}",
                state = openSubtitle,
                onClick = onOpenInApp,
            )
            Hairline()
        }

        if (entry.bucket == LedgerBucket.MACHINES) {
            val toggleState = LedgerTimeFormatter.formatMachineToggleState(entry, machineEntriesEnabled)
            SwitchRow(
                title = "Ledger entries",
                state = toggleState,
                on = machineEntriesEnabled,
                onToggle = onToggleMachineEntries,
            )
            Hairline()
        }

        Spacer(Modifier.height(12.dp))
        Label(doneNote, size = 15.sp, color = Rams.QuietInk)
    }

    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done", onClick = onDone)
    }
}

/** An opened entry: when in quiet ink, full words in 17 sp ink, then a hairline. */
@Composable
private fun LedgerOpenedBody(state: String, text: String) {
    Spacer(Modifier.height(16.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Label(text, size = 17.sp)
    Spacer(Modifier.height(20.dp))
    Hairline()
}
