/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow
import java.time.ZoneId

/**
 * Caller detail page (`phone-caller`):
 * - Untitled header with Back to Phone and CloseKey.
 * - 34sp Light Name (contact name, or tabular number when Not in People).
 * - Number + kind (or "Not in People" when unmatched), followed by PageRow("In People")
 *   (or "Add to People" for unmatched dialable numbers).
 * - Per-caller call history grouped by day in TimeRows.
 * - Footer: red side-act "Delete calls" at left; filled green main "Call" at right.
 */
@Composable
fun ColumnScope.PhoneCallerContent(
    caller: CallerProfile,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenInPeople: () -> Unit,
    onAddToPeople: () -> Unit,
    onDeleteCalls: () -> Unit,
    onCall: () -> Unit,
    scrollable: Boolean = true,
    errorMessage: String? = null,
) {
    Header(null, back = "Phone", onBack = onBack, onClose = onClose)
    Name(caller.displayTitle, tabular = caller.isTitleTabular)
    Spacer(Modifier.height(16.dp))

    if (caller.isKnownContact) {
        Column(Modifier.fillMaxWidth().height(62.dp), verticalArrangement = Arrangement.Center) {
            Label(caller.formattedNumber, size = 17.sp, tabular = true)
            if (!caller.contactLabel.isNullOrBlank()) {
                Label(caller.contactLabel, size = 13.sp, color = Rams.QuietInk)
            }
        }
        Hairline()
        PageRow(
            title = "In People",
            state = caller.inPeopleSubtitle,
            onClick = onOpenInPeople,
        )
        Hairline()
    } else {
        Column(Modifier.fillMaxWidth().height(62.dp), verticalArrangement = Arrangement.Center) {
            Label("Not in People", size = 17.sp, color = Rams.QuietInk)
        }
        Hairline()
        if (caller.isDialable) {
            PageRow(
                title = "Add to People",
                state = "Save this number",
                onClick = onAddToPeople,
            )
            Hairline()
        }
    }

    val sections = PhoneFormatting.groupByDay(caller.calls, nowMillis, zone)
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
                    Label(
                        PhoneFormatting.formatCallSummary(entry, includeNotInPeople = false),
                        size = 17.sp,
                    )
                }
                if (index < section.calls.lastIndex) {
                    RowLine()
                }
            }
        }
    }

    if (!errorMessage.isNullOrBlank()) {
        Label(errorMessage, size = 14.sp, color = Rams.Red)
        Spacer(Modifier.height(8.dp))
    }

    Footer {
        if (caller.calls.isNotEmpty()) {
            HairlineButton("Delete calls", onClick = onDeleteCalls, color = Rams.Red)
        }
        Spacer(Modifier.weight(1f))
        if (caller.isDialable) {
            HairlineButton("Call", onClick = onCall, color = Rams.Green, main = true)
        } else {
            HairlineButton("Call", onClick = {}, color = Rams.QuietInk, enabled = false)
        }
    }
}
