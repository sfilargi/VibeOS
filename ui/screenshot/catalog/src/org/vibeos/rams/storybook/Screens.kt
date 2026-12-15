/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook

import org.vibeos.rams.design.DayLabel
import org.vibeos.rams.design.Face
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Scale
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams

private fun app(name: String) = Catalog.all.first { it.name == name }

/** Home: the face, five apps chosen by the designer, and the way to all the others. */
@Composable
fun HomeMockup() = MockScreen {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Face("20:06")
    listOf("Phone", "Messages", "Camera", "Notes", "Maps").forEach { AppRow(app(it)) }
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("Controls", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Ledger", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer { Spacer(Modifier.weight(1f)); ForwardButton("All apps", "↑") }
}

/** Lock: the same face in the same place as Home, so nothing moves when it opens. */
@Composable
fun LockMockup() = MockScreen {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Face("20:39")
    Spacer(Modifier.height(14.dp))
    Label("3 from people and 3 from machines in the Ledger.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    PairRow(
        { LightButton("Torch", on = false, Modifier.width(Grid.Button)) },
        { HairlineButton("Camera", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer { Spacer(Modifier.weight(1f)); ForwardButton("Unlock", "↑") }
}

/** The PIN pad: Unlock where it is on the lock screen; the one keypad, in its one place. */
@Composable
fun PinMockup() = MockScreen(status = "20:39") {
    Header("Enter your PIN", back = "Lock")
    Spacer(Modifier.height(150.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        repeat(2) { Box(Modifier.size(16.dp).clip(CircleShape).background(Rams.Ink)) }
    }
    Spacer(Modifier.height(20.dp))
    Label(
        "Wrong PIN. 4 tries before a 30-second wait.",
        Modifier.fillMaxWidth(),
        size = 15.sp,
        color = Rams.Red,
        align = TextAlign.Center,
    )
    Spacer(Modifier.weight(1f))
    Keypad()
    Footer {
        HairlineButton("Emergency call", onClick = {}, color = Rams.Green, main = true)
        Spacer(Modifier.weight(1f))
        ForwardButton("Unlock", "↑")
    }
}

/** A note: Back where Back always is; Delete, the red act, at the footer's left, never in Close's place. */
@Composable
fun NoteMockup() = MockScreen(status = "21:04") {
    Header(null, back = "Notes")
    Spacer(Modifier.height(16.dp))
    Label("Edited today at 20:39  ·  16 words", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Label(
        "Design review\nBring the printed icon sheet.\nAsk: does the Ledger need a second page?",
        size = 17.sp,
    )
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Delete", onClick = {}, color = Rams.Red) }
}

/** All apps: one list with Home's rows, ordered by letter labels above each group. */
@Composable
fun AllAppsMockup() = MockScreen(status = "20:16") {
    Header("All apps")
    Spacer(Modifier.height(16.dp))
    Field("Search apps", Modifier.fillMaxWidth(), search = true)
    Column(Modifier.weight(1f).clipToBounds()) {
        Catalog.all.groupBy { it.name.first() }.forEach { (letter, apps) ->
            Section(letter.toString())
            apps.forEachIndexed { i, a -> AppRow(a, line = i < apps.lastIndex) }
        }
    }
}

/** Notes: grouped by day like the Ledger; the time at the margin, the note on the text column. */
@Composable
fun NotesMockup() = MockScreen(status = "21:04") {
    Header("Notes")
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Note("20:39", "Design review · Bring the printed icon sheet. · Ask: does the Ledger need a second page?")
        RowLine()
        Note("15:04", "Studio · Brick Lane 91, London E1 6QL · Opens at 09:00. Buzzer 4, second floor")
        Section("Yesterday")
        Note("18:04", "Shopping · Coffee beans · Rye bread · Light bulbs, E27, 2700 K · AA batteries")
        Section("This week")
        Note("9 Dec", "Train · King's Cross 07:42 to Cambridge 08:31 · Return 18:15, platform 9")
        Section("Earlier")
        Note("2 Dec", "Reading · Less but Better · The Shape of Design · Design as Art")
    }
    Footer {
        Label("5 notes", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New note")
    }
}

@Composable
private fun Note(time: String, text: String) = TimeRow(time) {
    Label(text, size = 17.sp, maxLines = 2, ellipsis = true)
}

/** Messages: the Ledger's row. Days are group labels, so the margin only holds a time or a date. */
@Composable
fun MessagesMockup() = MockScreen(status = "20:10") {
    Header("Messages")
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Thread("09:12", "Anna Weber", "Running ten minutes late. Start without me.", unread = true)
        RowLine()
        Thread("08:30", "Parcel service", "Your parcel arrives today between 14:00 and 16:00.", automated = true)
        RowLine()
        Thread("07:58", "Bank", "Your sign-in code is 482 913. It expires in 10 minutes. Do not share it.", automated = true)
        RowLine()
        Thread("07:30", "Mum", "Photos from Sunday are in the shared album.", unread = true)
        Section("Yesterday")
        Thread("18:40", "Jonas Berg", "Thanks. See you there.")
        Section("This week")
        Thread("9 Dec", "Marta Ruiz", "You: Agreed. I'll change it.")
    }
    Footer {
        Label("2 new", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New message")
    }
}

@Composable
private fun Thread(time: String, name: String, text: String, unread: Boolean = false, automated: Boolean = false) =
    TimeRow(time) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(name, size = 17.sp, weight = FontWeight.Medium)
            if (automated) {
                Spacer(Modifier.width(8.dp))
                Label("Automated", size = 13.sp, color = Rams.QuietInk)
            }
            Spacer(Modifier.weight(1f))
            if (unread) Light(on = true)
        }
        Spacer(Modifier.height(2.dp))
        Label(text, size = 15.sp, maxLines = 2, ellipsis = true)
    }

/** A conversation: no bubbles. What you receive starts at the margin; what you send sits at the right. */
@Composable
fun ConversationMockup() = MockScreen(status = "20:10") {
    Header(null, back = "Messages")
    Name("Anna Weber")
    Column(Modifier.weight(1f).clipToBounds()) {
        Spacer(Modifier.weight(1f))
        DayLabel("Yesterday")
        Sent("Are we still on for the design review tomorrow?", "21:04")
        Received("Yes. 09:30 at the studio.", "21:10")
        DayLabel("Today")
        Sent("Good. I'll bring the printed icon sheet.", "08:53 · Read 08:55")
        Received("Running ten minutes late. Start without me.", "09:12")
        Spacer(Modifier.height(16.dp))
    }
    Footer {
        Field("Message", Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        HairlineButton("Send", onClick = {}, color = Rams.QuietInk)
    }
}

/** A received message: from the margin, at most to the text column's width from the right. */
@Composable
private fun Received(text: String, time: String) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, end = Grid.Text)) {
        Label(text, size = 17.sp)
        Spacer(Modifier.height(2.dp))
        Label(time, size = 13.sp, color = Rams.QuietInk, tabular = true)
    }
}

/** A sent message: held to the right edge, never left of the text column; its lines stay flush left. */
@Composable
private fun Sent(text: String, time: String) {
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, start = Grid.Text), contentAlignment = Alignment.TopEnd) {
        Column {
            Label(text, size = 17.sp)
            Spacer(Modifier.height(2.dp))
            Label(time, size = 13.sp, color = Rams.QuietInk, tabular = true)
        }
    }
}

/** Controls: two scales and the switches, each showing its value once. */
@Composable
fun ControlsMockup() = MockScreen(status = "20:06") {
    Header("Controls")
    Spacer(Modifier.height(12.dp))
    Label("Battery 100%, charging  ·  Wi-Fi", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(20.dp))
    Scale("Brightness", 65)
    Spacer(Modifier.height(8.dp))
    Scale("Media", 33)
    Spacer(Modifier.height(8.dp))
    Hairline()
    SwitchRow("Silence", "Only people and alarms may interrupt", on = true)
    Hairline()
    SwitchRow("Torch", "Off", on = false)
    Hairline()
    PageRow("Internet", "Wi-Fi")
    Hairline()
    SwitchRow("Flight mode", "Calls and messages arrive", on = false)
    Hairline()
    PageRow("Bluetooth", "Devices and pairing")
    Hairline()
    Spacer(Modifier.weight(1f))
}

/** Every mockup by name, for the viewer and the previews. */
val Mockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "home" to { HomeMockup() },
    "lock" to { LockMockup() },
    "pin" to { PinMockup() },
    "apps" to { AllAppsMockup() },
    "notes" to { NotesMockup() },
    "note" to { NoteMockup() },
    "messages" to { MessagesMockup() },
    "conversation" to { ConversationMockup() },
    "controls" to { ControlsMockup() },
    "categories-home" to { CategoryHomeMockup() },
    "categories-apps" to { CategoryAppsMockup() },
    "place-communication" to { PlaceCommunicationMockup() },
    "place-entertainment" to { PlaceEntertainmentMockup() },
    "place-tools" to { PlaceToolsMockup() },
    "place-machine" to { PlaceMachineMockup() },
)
