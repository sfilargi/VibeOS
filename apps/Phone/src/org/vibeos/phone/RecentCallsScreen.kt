/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow
import java.time.ZoneId

/**
 * Recent calls list and empty state (`phone-recent` and `phone-empty`).
 *
 * Design rules enforced:
 * - Grouped by day (Today, Yesterday, This week, Earlier) in TimeRows.
 * - Single tap opens the caller's page; nothing dials from a single touch.
 * - Orange Light(true) marks unseen missed calls (`IS_READ == 0`); footer left shows "N new".
 * - Soft-deleted calls appear as a Deleted PageRow at the end of the list when non-empty.
 */
@Composable
fun ColumnScope.PhoneRecentContent(
    calls: List<CallEntry>,
    deletedCallCount: Int,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenCaller: (CallEntry) -> Unit,
    onOpenDial: () -> Unit,
    onOpenDeleted: () -> Unit,
    onClose: () -> Unit,
    scrollable: Boolean = true,
) {
    Header("Phone", onClose = onClose)

    if (calls.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No calls.", size = 17.sp, color = Rams.QuietInk)
        if (deletedCallCount > 0) {
            Spacer(Modifier.height(28.dp))
            Hairline()
            PageRow(
                title = "Deleted",
                state = PhoneFormatting.formatDeletedRowSubtitle(deletedCallCount),
                onClick = onOpenDeleted,
            )
        }
        Spacer(Modifier.weight(1f))
        Footer {
            Spacer(Modifier.weight(1f))
            ForwardButton("Dial", onClick = onOpenDial)
        }
        return
    }

    val sections = PhoneFormatting.groupByDay(calls, nowMillis, zone)
    val listModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(listModifier) {
        sections.forEach { section ->
            Section(section.title)
            section.calls.forEachIndexed { index, entry ->
                RecentCallRow(
                    time = PhoneFormatting.formatRowTime(entry.timestampMillis, nowMillis, zone),
                    who = entry.displayWho,
                    what = PhoneFormatting.formatCallSummary(entry, includeNotInPeople = true),
                    isNew = entry.isUnseenMissed,
                    isNumber = entry.isWhoNumber,
                    onClick = { onOpenCaller(entry) },
                )
                if (index < section.calls.lastIndex) {
                    RowLine()
                }
            }
        }
        if (deletedCallCount > 0) {
            Spacer(Modifier.height(28.dp))
            Hairline()
            PageRow(
                title = "Deleted",
                state = PhoneFormatting.formatDeletedRowSubtitle(deletedCallCount),
                onClick = onOpenDeleted,
            )
        }
    }

    Footer {
        val footerCount = PhoneFormatting.formatRecentFooterCount(calls)
        if (footerCount != null) {
            Label(footerCount, size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("Dial", onClick = onOpenDial)
    }
}

@Composable
private fun RecentCallRow(
    time: String,
    who: String,
    what: String,
    isNew: Boolean,
    isNumber: Boolean,
    onClick: () -> Unit,
) {
    TimeRow(time = time, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(who, size = 17.sp, weight = FontWeight.Medium, tabular = isNumber)
            Spacer(Modifier.weight(1f))
            if (isNew) {
                Light(on = true)
            }
        }
        Spacer(Modifier.height(2.dp))
        Label(what, size = 15.sp, color = Rams.QuietInk)
    }
}

/** Soft-deleted calls list: newest deleted first, opening a batch to inspect or Put back, plus Erase. */
@Composable
fun ColumnScope.PhoneDeletedContent(
    deletedBatches: List<DeletedCallBatch>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenBatch: (DeletedCallBatch) -> Unit,
    onOpenErase: () -> Unit,
    scrollable: Boolean = true,
) {
    Header("Deleted", back = "Phone", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))

    val totalCalls = deletedBatches.sumOf { it.calls.size }
    if (deletedBatches.isEmpty() || totalCalls == 0) {
        Spacer(Modifier.height(12.dp))
        Label("No deleted calls.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }

    val listModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(listModifier) {
        deletedBatches.forEachIndexed { index, batch ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 62.dp)
                    .clickable { onOpenBatch(batch) }
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Label(batch.callerName, size = 17.sp, tabular = batch.isNumber)
                Label(
                    PhoneFormatting.formatBatchSubtitle(batch, nowMillis, zone),
                    size = 13.sp,
                    color = Rams.QuietInk,
                )
            }
            if (index < deletedBatches.lastIndex) {
                Hairline()
            }
        }
        Section("Erase")
        PageRow(
            title = "Erase deleted calls",
            state = PhoneFormatting.formatEraseRowSubtitle(totalCalls),
            onClick = onOpenErase,
        )
    }
}

/** Read-only deleted caller batch page with Put back at footer right. */
@Composable
fun ColumnScope.PhoneDeletedBatchContent(
    batch: DeletedCallBatch,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onClose: () -> Unit,
    onPutBack: () -> Unit,
    scrollable: Boolean = true,
) {
    Header(null, back = "Deleted", onBack = onBack, onClose = onClose)
    Name(batch.callerName, tabular = batch.isNumber)
    Spacer(Modifier.height(16.dp))
    Label(
        PhoneFormatting.formatDeletedAt(batch.deletedAtMillis, nowMillis, zone),
        size = 14.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    Hairline()

    val sections = PhoneFormatting.groupByDay(batch.calls, nowMillis, zone)
    val listModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(listModifier) {
        sections.forEach { section ->
            Section(section.title)
            section.calls.forEachIndexed { index, entry ->
                TimeRow(PhoneFormatting.formatRowTime(entry.timestampMillis, nowMillis, zone)) {
                    Label(PhoneFormatting.formatCallSummary(entry, includeNotInPeople = false), size = 17.sp)
                }
                if (index < section.calls.lastIndex) {
                    RowLine()
                }
            }
        }
    }

    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/** Step-2 permanent erase confirmation stating exact loss, with filled red main act at footer left. */
@Composable
fun ColumnScope.PhoneEraseContent(
    totalDeletedCalls: Int,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onConfirmErase: () -> Unit,
) {
    Header("Erase", back = "Deleted", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(PhoneFormatting.formatEraseMessage(totalDeletedCalls), size = 17.sp)
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = PhoneFormatting.formatEraseButton(totalDeletedCalls),
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}
