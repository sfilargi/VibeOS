/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow

/*
 * The Ledger: everything that would otherwise interrupt, kept until the person reads it. It is a
 * layer, opened from Home's Ledger key, so it has Close and no Back. Nothing here pulls: no sound,
 * no badge, no count on Home, no order but time.
 *  - Two parts, as Lock already says them: From people, then From machines. A machine never sits
 *    among people. The labels say "From", because "People" is the name of an app (one word, one meaning).
 *  - Each part is Messages' row, newest first. The margin holds the time; an entry from an earlier
 *    day holds its date there, as Mail does past this week.
 *  - Where an entry is kept is said once, in the quiet ink beside the name, as Messages says
 *    "Automated": Phone, Mail, Messages. An app writing about itself (Calendar) needs no second name.
 *  - New (not yet opened) is the orange light at the right of the name line, and "3 new" at the
 *    footer's left, exactly as in Messages and Mail.
 *  - An entry leaves only when the person says Done. Opening it does not remove it; nothing in the
 *    Ledger goes by itself. Done loses nothing: the call, the mail, the message stay in their app,
 *    so Done is a forward act, not a red one, and takes one step.
 *  - Which machines may write here is the person's choice, made on a machine's entry with the
 *    system's toggle. People always may: the Ledger never filters a person.
 */

/** The Ledger: the rule said once, then the two parts. "3 new" at the left, All done at the right. */
@Composable
fun LedgerMainMockup() = MockScreen(status = "20:10") {
    Header("Ledger")
    Rule()
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("From people")
        Entry("20:02", "Anna Weber", "Phone", "Missed call", new = true)
        RowLine()
        Entry("12:05", "Jonas Berg", "Mail", "Printer quote for the icon sheet", new = true)
        RowLine()
        Entry("07:30", "Mum", "Messages", "Photos from Sunday are in the shared album.")
        Section("From machines")
        Entry("18:00", "Calendar", null, "Tomorrow at 09:30: Design review, at the studio.", new = true)
        RowLine()
        Entry("08:30", "Parcel service", "Messages", "Your parcel arrives today between 14:00 and 16:00.")
        RowLine()
        Entry("12 Dec", "Library", "Mail", "Two books are due back on Friday")
    }
    Footer {
        Label("3 new", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("All done")
    }
}

/**
 * Nothing from people, only machines: the part keeps its label and its place, with one quiet line
 * where its rows would be. Knowing that no person is waiting is itself the reading.
 */
@Composable
fun LedgerMachinesOnlyMockup() = MockScreen(status = "20:10") {
    Header("Ledger")
    Rule()
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("From people")
        Spacer(Modifier.height(12.dp))
        Label("Nothing from people.", size = 17.sp, color = Rams.QuietInk)
        Section("From machines")
        Entry("18:00", "Calendar", null, "Tomorrow at 09:30: Design review, at the studio.", new = true)
        RowLine()
        Entry("08:30", "Parcel service", "Messages", "Your parcel arrives today between 14:00 and 16:00.")
    }
    Footer {
        Label("1 new", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("All done")
    }
}

/** Nothing waiting: said once, where the list would start, as Phone says "No calls.". Nothing to finish, so no act. */
@Composable
fun LedgerEmptyMockup() = MockScreen(status = "20:10") {
    Header("Ledger")
    Spacer(Modifier.height(28.dp))
    Label("Nothing waiting.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
}

/**
 * An entry from a person, opened: who is the title, when beneath, then the words in full, as a note
 * is set. Where it is kept is a page row, as People reaches Phone and Messages. Replying happens there.
 * Done, the forward act, takes it out of the Ledger; the line beneath says what Done keeps.
 */
@Composable
fun LedgerEntryMockup() = MockScreen(status = "20:11") {
    Header(null, back = "Ledger")
    Name("Mum")
    Opened("Today at 07:30", "Photos from Sunday are in the shared album.")
    PageRow("In Messages", "The conversation, the last today at 07:30")
    Hairline()
    Spacer(Modifier.height(12.dp))
    Label("Done takes it out of the Ledger. Messages keeps it.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done")
    }
}

/**
 * An entry from a machine, opened: the same page, with "Automated" where Mail says it. Below the way
 * to Messages, the system's toggle: whether this sender may write to the Ledger at all. On uncovers
 * the light; the words beneath say what that means. The person sets it; the phone never does.
 */
@Composable
fun LedgerEntryMachineMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Ledger")
    Name("Parcel service")
    Opened("Automated  ·  Today at 08:30", "Your parcel arrives today between 14:00 and 16:00.")
    PageRow("In Messages", "The conversation with Parcel service")
    Hairline()
    SwitchRow("Ledger entries", "Its messages wait here as they arrive", on = true)
    Hairline()
    Spacer(Modifier.height(12.dp))
    Label("Done takes it out of the Ledger. Messages keeps it.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done")
    }
}

/* Private parts. */

/** The Ledger's rule, said once under the title, as Mail's Deleted says its own. */
@Composable
private fun Rule() {
    Spacer(Modifier.height(12.dp))
    Label("Each entry waits here until you say Done.", size = 15.sp, color = Rams.QuietInk)
}

/**
 * An entry: Messages' thread row. The name in Medium; where it is kept, quiet, beside it; the
 * new light at the right end of the name line; the words beneath, at most two lines.
 */
@Composable
private fun Entry(time: String, from: String, kept: String?, text: String, new: Boolean = false) =
    TimeRow(time) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(from, size = 17.sp, weight = FontWeight.Medium)
            if (kept != null) {
                Spacer(Modifier.width(8.dp))
                Label(kept, size = 13.sp, color = Rams.QuietInk)
            }
            Spacer(Modifier.weight(1f))
            if (new) Light(on = true)
        }
        Spacer(Modifier.height(2.dp))
        Label(text, size = 15.sp, maxLines = 2, ellipsis = true)
    }

/** An opened entry: when, in the quiet ink, then the words in full, then a hairline to the rows below. As a note. */
@Composable
private fun Opened(state: String, text: String) {
    Spacer(Modifier.height(16.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Label(text, size = 17.sp)
    Spacer(Modifier.height(20.dp))
    Hairline()
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val ledgerMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "ledger-main" to { LedgerMainMockup() },
    "ledger-machines-only" to { LedgerMachinesOnlyMockup() },
    "ledger-empty" to { LedgerEmptyMockup() },
    "ledger-entry" to { LedgerEntryMockup() },
    "ledger-entry-machine" to { LedgerEntryMachineMockup() },
)
