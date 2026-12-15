/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow

/*
 * Mail. Mail arrives, so the list is Messages' TimeRow, grouped by day, newest first; nothing is
 * sorted, ranked or called "important" by the phone.
 *  - The four mailboxes are a choice of one among a few, so they are Settings' row of light buttons,
 *    as the band keys of a Braun radio: the chosen one shows its orange light. No tabs, no drawer.
 *  - Two words, two meanings: Delete is one step and keeps the mail in Deleted, from where Put back
 *    returns it; Erase removes it for good, in two steps, as erasing the phone does in Settings.
 *    Deleted keeps everything until the person erases it; the phone never empties it by itself.
 *  - A message opens with its pictures not loaded, because loading them tells the sender it was read.
 *    The person turns them on with the system's toggle.
 *  - Writing: the labels stand in the margin column, the fields start on the text column, as a
 *    TimeRow sets a time beside its content. Back keeps what was written, in Drafts.
 */

/** The inbox: Messages' rows, the light for new mail at the right of the name line, the count at the footer's left. */
@Composable
fun MailInboxMockup() = MockScreen(status = "20:10") {
    Header("Mail")
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Inbox", "Drafts", "Sent", "Deleted"), chosen = 0)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Envelope("19:48", "Anna Weber", "Agenda for Monday", new = true)
        RowLine()
        Envelope("17:20", "Rail tickets", "Your ticket: King's Cross to Cambridge, Monday 14 December", automated = true)
        RowLine()
        Envelope("12:05", "Jonas Berg", "Printer quote for the icon sheet", new = true)
        Section("Yesterday")
        Envelope("16:32", "Marta Ruiz", "Re: Studio keys")
        RowLine()
        Envelope("09:14", "Library", "Two books are due back on Friday", automated = true)
        Section("This week")
        Envelope("10 Dec", "Mum", "Christmas lunch at ours, 13:00")
    }
    Footer {
        Label("2 new", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New mail")
    }
}

/** No mail: said once, where the list would start, as Phone says it. New mail stays where it always is. */
@Composable
fun MailInboxEmptyMockup() = MockScreen(status = "20:10") {
    Header("Mail")
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Inbox", "Drafts", "Sent", "Deleted"), chosen = 0)
    Spacer(Modifier.height(28.dp))
    Label("No mail.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("New mail")
    }
}

/**
 * A mail from a person. The sender is the title, as in a conversation; the subject and who it went to
 * sit beneath, as a note's state line. An attachment is a row with the arrow: it opens a page in Files.
 * Reply is the forward act; Forward and Reply all are an equal pair above it. Delete, the red act,
 * at the left, one step: the mail goes to Deleted and can be put back.
 */
@Composable
fun MailMessageMockup() = MockScreen(status = "20:11") {
    Header(null, back = "Mail")
    Head("Agenda for Monday", "From Anna Weber, to you and Jonas Berg  ·  Today at 19:48")
    Spacer(Modifier.height(16.dp))
    Label(
        "Hello both,\n\n" +
            "We start at 09:30 at the studio.\n\n" +
            "1. The printed icon sheet\n" +
            "2. Does the Ledger need a second page?\n" +
            "3. Dates for the next round\n\n" +
            "The sheet is attached. Please print it in A3.\n\n" +
            "Anna",
        size = 17.sp,
    )
    Spacer(Modifier.height(20.dp))
    Hairline()
    PageRow("Icon sheet v4.pdf", "PDF  ·  2.4 MB  ·  Opens in Files")
    Hairline()
    Spacer(Modifier.weight(1f))
    MessagePair(replyAll = true)
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Reply")
    }
}

/**
 * A mail from a machine: "Automated" is said where the sender says it (its own headers), not guessed.
 * Its pictures are off: the toggle covers the light, and the words say what that protects.
 * It went to you alone, so there is no Reply all: Forward stands alone, pair width, at the left.
 */
@Composable
fun MailMessageAutomatedMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Mail")
    Head("Your ticket: King's Cross to Cambridge", "From Rail tickets  ·  Automated  ·  Today at 17:20")
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Pictures", "Not loaded, so the sender cannot see you read it", on = false)
    Hairline()
    Spacer(Modifier.height(16.dp))
    Label(
        "Monday 14 December\n" +
            "King's Cross 07:42 to Cambridge 08:31\n" +
            "Coach C, seat 42\n\n" +
            "Show the code on your ticket at the gate.",
        size = 17.sp,
    )
    Spacer(Modifier.height(20.dp))
    Hairline()
    PageRow("Ticket.pdf", "PDF  ·  86 KB  ·  Opens in Files")
    Hairline()
    Spacer(Modifier.weight(1f))
    MessagePair(replyAll = false)
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Reply")
    }
}

/**
 * A new mail, nothing written: the fields are empty fills, Send waits in the quiet ink as it does in
 * a conversation. With nothing written there is nothing to delete, so the footer's left is empty.
 */
@Composable
fun MailNewMockup() = MockScreen(status = "20:14") {
    Header("New mail", back = "Mail")
    Spacer(Modifier.height(16.dp))
    Label("From office@studio.example", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    FormField("To", null, example = "Anna Weber")
    FormField("Subject", null)
    FormField("Text", null, minHeight = 168.dp)
    BackNote("Back keeps what you write in Drafts.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Send", onClick = {}, color = Rams.QuietInk)
    }
}

/**
 * A reply, written: Send is ready, so it turns from the quiet ink to the ink. Orange is never type:
 * it cannot be read on paper. Delete, the red act, moves the draft to Deleted.
 * Anna's mail is not quoted: Back shows it, and keeps this reply in Drafts.
 */
@Composable
fun MailReplyMockup() = MockScreen(status = "20:16") {
    Header("Reply", back = "Anna Weber")
    Spacer(Modifier.height(16.dp))
    Label("From office@studio.example", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    FormField("To", "Anna Weber")
    FormField("Subject", "Re: Agenda for Monday")
    FormField(
        "Text",
        "Thank you. I'll bring the printed sheet and two dates for the next round.\n\nSee you at 09:30.",
        minHeight = 168.dp,
    )
    BackNote("Back keeps what you write in Drafts.")
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton("Send", onClick = {})
    }
}

/**
 * Deleted: the same list, with the rule said once beneath the mailboxes. Erasing them all is a page
 * row at the end of the list, the first of two steps; the count keeps the footer's left, New mail its right.
 */
@Composable
fun MailDeletedMockup() = MockScreen(status = "20:18") {
    Header("Mail")
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Inbox", "Drafts", "Sent", "Deleted"), chosen = 3)
    Spacer(Modifier.height(16.dp))
    Label("Kept here until you erase them.", size = 15.sp, color = Rams.QuietInk)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Envelope("08:02", "Printworks", "Your proof is ready to approve", automated = true)
        Section("This week")
        Envelope("11 Dec", "Jonas Berg", "Re: Printer quote")
        RowLine()
        Envelope("9 Dec", "Bookshop", "Your order has been sent", automated = true)
        Section("Earlier")
        Envelope("28 Nov", "Marta Ruiz", "Studio keys")
        RowLine()
        Envelope("20 Nov", "Anna Weber", "Old agenda, please ignore")
        // Erasing all is a first step on the page, as in Files and every Deleted: a row that leads to
        // the screen that says the loss and holds the one red act.
        Section("Erase")
        PageRow("Erase deleted mail", "All 5, for good")
    }
    Footer {
        Label("5 mails", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New mail")
    }
}

/**
 * A mail opened from Deleted: the page of any mail, with where it lies said in its state line.
 * Erase, for good, is the red act at the left and leads to the second step; Put back, which returns
 * it to the mailbox it came from, is the forward act. Nothing is answered from Deleted, so no pair.
 */
@Composable
fun MailDeletedMessageMockup() = MockScreen(status = "20:19") {
    Header(null, back = "Mail")
    Head("Studio keys", "From Marta Ruiz  ·  In Deleted  ·  28 Nov at 11:05")
    Spacer(Modifier.height(16.dp))
    Label(
        "The spare keys are with the porter until Friday. Ask for the envelope with your name on it.\n\nMarta",
        size = 17.sp,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Erase", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/**
 * Erasing, the second step: Settings' erase page. The loss in plain words, the red act at the left,
 * Back keeps everything. Erasing one mail from its page leads to the same page, with its own words.
 */
@Composable
fun MailEraseMockup() = MockScreen(status = "20:18") {
    Header("Erase", back = "Mail")
    Spacer(Modifier.height(16.dp))
    Label(
        "The 5 mails in Deleted are erased from this phone and from the mail server. It cannot be undone.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase 5 mails", onClick = {}, color = Rams.Red, main = true) }
}

/* Private parts. */

/** A mail in a list: Messages' thread row, with the subject where Messages has the text. */
@Composable
private fun Envelope(time: String, from: String, subject: String, new: Boolean = false, automated: Boolean = false) =
    TimeRow(time) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(from, size = 17.sp, weight = FontWeight.Medium)
            if (automated) {
                Spacer(Modifier.width(8.dp))
                Label("Automated", size = 13.sp, color = Rams.QuietInk)
            }
            Spacer(Modifier.weight(1f))
            if (new) Light(on = true)
        }
        Spacer(Modifier.height(2.dp))
        Label(subject, size = 15.sp, maxLines = 2, ellipsis = true)
    }

/** The head of an opened mail: the subject, Medium as a title, then who it went to and when, quiet. */
@Composable
private fun Head(subject: String, state: String) {
    Name(subject)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
}

/** Forward and Reply all: an equal pair above the footer. Without Reply all, Forward stands alone at the left, pair width. */
@Composable
private fun MessagePair(replyAll: Boolean) = PairRow(
    { HairlineButton("Forward", onClick = {}, Modifier.width(Grid.Button)) },
    { if (replyAll) HairlineButton("Reply all", onClick = {}, Modifier.width(Grid.Button)) },
)

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val mailMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "mail-inbox" to { MailInboxMockup() },
    "mail-inbox-empty" to { MailInboxEmptyMockup() },
    "mail-message" to { MailMessageMockup() },
    "mail-message-automated" to { MailMessageAutomatedMockup() },
    "mail-new" to { MailNewMockup() },
    "mail-reply" to { MailReplyMockup() },
    "mail-deleted" to { MailDeletedMockup() },
    "mail-deleted-message" to { MailDeletedMessageMockup() },
    "mail-erase" to { MailEraseMockup() },
)
