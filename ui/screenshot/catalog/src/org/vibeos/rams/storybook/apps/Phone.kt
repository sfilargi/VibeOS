/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Key
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow

/*
 * Phone. Calls are things that arrive, so the list is the Ledger's TimeRow, grouped by day.
 * Green is kept for the call itself (Call, Answer); red for what ends or refuses one (Decline, End call),
 * always at the footer's left. A row opens the caller's page; nothing dials from a single touch.
 */

/** Recent calls: the time at the margin, who at the text column, what happened beneath. */
@Composable
fun PhoneRecentMockup() = MockScreen(status = "20:10") {
    Header("Phone")
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Call("20:02", "Anna Weber", "Missed", new = true)
        RowLine()
        Call("19:40", "Jonas Berg", "Outgoing  ·  12 min")
        RowLine()
        Call("17:15", "+44 20 7946 0321", "Incoming  ·  1 min  ·  Not in People", number = true)
        RowLine()
        Call("09:05", "Studio", "Outgoing  ·  Not answered")
        Section("Yesterday")
        Call("18:22", "Mum", "Incoming  ·  26 min")
        Section("This week")
        Call("10 Dec", "Marta Ruiz", "Missed")
        RowLine()
        Call("9 Dec", "Dentist", "Outgoing  ·  3 min")
    }
    Footer {
        Label("1 new", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("Dial")
    }
}

/**
 * A call in the list. What happened is said in words, once; colour adds nothing to it. The orange
 * light means what it means in Messages: not yet seen. It goes when the caller's page is opened.
 */
@Composable
private fun Call(time: String, who: String, what: String, new: Boolean = false, number: Boolean = false) =
    TimeRow(time) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(who, size = 17.sp, weight = FontWeight.Medium, tabular = number)
            Spacer(Modifier.weight(1f))
            if (new) Light(on = true)
        }
        Spacer(Modifier.height(2.dp))
        Label(what, size = 15.sp, color = Rams.QuietInk)
    }

/** No calls: said once, where the list would start. Dial stays where it always is. */
@Composable
fun PhoneEmptyMockup() = MockScreen(status = "20:10") {
    Header("Phone")
    Spacer(Modifier.height(28.dp))
    Label("No calls.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Dial")
    }
}

/** A caller's page, opened from the list: the number, the calls, and Call as the one forward act. */
@Composable
fun PhoneCallerMockup() = MockScreen(status = "20:11") {
    Header(null, back = "Phone")
    Name("Anna Weber")
    Spacer(Modifier.height(16.dp))
    Column(Modifier.fillMaxWidth().height(62.dp), verticalArrangement = Arrangement.Center) {
        Label("+44 7700 900 412", size = 17.sp, tabular = true)
        Label("Mobile", size = 13.sp, color = Rams.QuietInk)
    }
    Hairline()
    PageRow("In People", "Numbers, addresses and a note")
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Logged("20:02", "Missed")
        RowLine()
        Logged("09:10", "Incoming  ·  2 min")
        Section("This week")
        Logged("8 Dec", "Outgoing  ·  14 min")
        RowLine()
        Logged("7 Dec", "Outgoing  ·  Not answered")
    }
    Footer {
        HairlineButton("Delete calls", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton("Call", onClick = {}, color = Rams.Green, main = true)
    }
}

@Composable
private fun Logged(time: String, what: String) = TimeRow(time) { Label(what, size = 17.sp) }

/** The dial pad with nothing entered: the display is empty and Call waits in the quiet ink, as Send does. */
@Composable
fun PhoneDialEmptyMockup() = MockScreen(status = "20:12") {
    Header("Dial", back = "Phone")
    Display(null, null)
    Spacer(Modifier.weight(1f))
    DialPad(erase = true)
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Call", onClick = {}, color = Rams.QuietInk)
    }
}

/** A number entered: Call turns green, the call's colour. The name is shown only when People has it. */
@Composable
fun PhoneDialMockup() = MockScreen(status = "20:12") {
    Header("Dial", back = "Phone")
    Display("07700 900412", "Anna Weber  ·  Mobile")
    Spacer(Modifier.weight(1f))
    DialPad(erase = true)
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Call", onClick = {}, color = Rams.Green, main = true)
    }
}

/** The figures entered, Light and centred above the symmetric pad, where the PIN pad shows its dots. */
@Composable
private fun Display(number: String?, who: String?) {
    Spacer(Modifier.height(132.dp))
    Label(
        number ?: "",
        Modifier.fillMaxWidth().height(48.dp),
        size = 40.sp,
        weight = FontWeight.Light,
        align = TextAlign.Center,
        tabular = true,
    )
    Spacer(Modifier.height(12.dp))
    Label(who ?: "", Modifier.fillMaxWidth(), size = 15.sp, color = Rams.QuietInk, align = TextAlign.Center)
}

/** The one keypad, with the star and the hash that menus ask for. In a call nothing can be erased. */
@Composable
private fun DialPad(erase: Boolean) = Keypad(starHash = true, erase = erase)

/**
 * An incoming call. Who is calling is the name, the first line of the page; the number sits beneath, as a note's state line does.
 * The call screen keeps every line in this place, so nothing moves when the call is answered. Answer is the forward act, green; Decline refuses, so it is red, at the footer's left.
 * No Back, no Close: the call is answered or declined, never left hanging.
 */
@Composable
fun PhoneIncomingMockup() = MockScreen(status = "20:12") {
    Header(null, close = false)
    Name("Anna Weber")
    Spacer(Modifier.height(16.dp))
    Label("Mobile  ·  +44 7700 900 412", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(40.dp))
    Label("Incoming call", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    PairRow({ HairlineButton("Silence", onClick = {}, Modifier.width(Grid.Button)) }, {})
    Footer {
        // Every button is one width, so Silence stands over Decline in one column and Answer mirrors it.
        HairlineButton("Decline", onClick = {}, Modifier.width(Grid.Button), color = Rams.Red, main = true)
        Spacer(Modifier.weight(1f))
        HairlineButton("Answer", onClick = {}, Modifier.width(Grid.Button), color = Rams.Green, main = true)
    }
}

/** A number People does not know: the number is the name, and the phone guesses nothing about it. */
@Composable
fun PhoneIncomingUnknownMockup() = MockScreen(status = "20:12") {
    Header(null, close = false)
    Name("+44 20 7946 0321", tabular = true)
    Spacer(Modifier.height(16.dp))
    Label("Not in People", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(40.dp))
    Label("Incoming call", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    PairRow({ HairlineButton("Silence", onClick = {}, Modifier.width(Grid.Button)) }, {})
    Footer {
        // Every button is one width, so Silence stands over Decline in one column and Answer mirrors it.
        HairlineButton("Decline", onClick = {}, Modifier.width(Grid.Button), color = Rams.Red, main = true)
        Spacer(Modifier.weight(1f))
        HairlineButton("Answer", onClick = {}, Modifier.width(Grid.Button), color = Rams.Green, main = true)
    }
}

/**
 * A call in progress. The time on the call is the one large figure, Light, like the clock's.
 * Mute and Speaker are states, so they are the system's toggle: on uncovers the light, and the words
 * beneath say what that means. End call is red, at the footer's left.
 */
@Composable
fun PhoneCallMockup() = MockScreen(status = "20:16") {
    Header(null, close = true)
    Name("Anna Weber")
    Spacer(Modifier.height(16.dp))
    Label("Mobile  ·  +44 7700 900 412", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(40.dp))
    Label("On the call", size = 15.sp, color = Rams.QuietInk)
    // The figure 0 carries space on its left; it moves 4dp left so its ink meets the margin, as the clock does.
    Label("04:12", Modifier.offset(x = (-4).dp), size = 88.sp, weight = FontWeight.Light, tabular = true)
    Spacer(Modifier.height(24.dp))
    Hairline()
    SwitchRow("Mute", "They cannot hear you", on = true)
    Hairline()
    SwitchRow("Speaker", "Sound from the earpiece", on = false)
    Hairline()
    PageRow("Keypad", "Send tones to a menu")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("End call", onClick = {}, color = Rams.Red, main = true) }
}

/** The keypad during a call: the tones sent so far, the pad without Delete, End call where it was. */
@Composable
fun PhoneCallKeypadMockup() = MockScreen(status = "20:17") {
    Header("Keypad", back = "Anna Weber", close = false)
    Display("1 4 #", "Tones are sent as you press")
    Spacer(Modifier.weight(1f))
    DialPad(erase = false)
    Footer { HairlineButton("End call", onClick = {}, color = Rams.Red, main = true) }
}

/**
 * Looking elsewhere during a call: Close on the call screen closes the screen, not the call. The
 * status line says the call goes on, in green, on every screen; touching it returns to the call.
 */
@Composable
fun PhoneCallElsewhereMockup() = MockScreen(status = "20:18", call = "06:02") {
    Header("Notes")
    Spacer(Modifier.height(20.dp))
    Section("Today")
    TimeRow("20:39") { Label("Design review  ·  Bring the printed icon sheet.", size = 17.sp) }
    RowLine()
    TimeRow("15:04") { Label("Studio  ·  Brick Lane 91, London E1 6QL", size = 17.sp) }
    Spacer(Modifier.weight(1f))
    Footer {
        Label("5 notes", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New note")
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val phoneMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "phone-recent" to { PhoneRecentMockup() },
    "phone-empty" to { PhoneEmptyMockup() },
    "phone-caller" to { PhoneCallerMockup() },
    "phone-dial-empty" to { PhoneDialEmptyMockup() },
    "phone-dial" to { PhoneDialMockup() },
    "phone-incoming" to { PhoneIncomingMockup() },
    "phone-incoming-unknown" to { PhoneIncomingUnknownMockup() },
    "phone-call" to { PhoneCallMockup() },
    "phone-call-elsewhere" to { PhoneCallElsewhereMockup() },
    "phone-call-keypad" to { PhoneCallKeypadMockup() },
)
