/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook

import org.vibeos.rams.screenshot.DisplayProfile
import org.vibeos.rams.design.Face
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.drawGlyph

/*
 * Study: three human places and one machine, each with its colour. Mid-century Braun colours,
 * pastel and quiet, as the kitchen and personal-care ranges wore them against white and grey:
 *  - Communication: sage.
 *  - Entertainment: dusty rose. Not ochre: that is Braun's own signal yellow, so it read as a key, not a place.
 *  - Tools: powder blue.
 *  - Machine: anthracite, Braun's dark grey. The machine is a thing, not a place, so it is the
 *    one that is not a pastel, and it stands apart at the bottom.
 * The three pastels share one lightness (1.7 to 1.8 against the paper), so none is louder; each
 * carries the ink glyph at 7.4:1 or more. They are tints, never signals: they cannot be mistaken
 * for green that calls, red that ends or orange that is on. The colour is the whole key, as Braun
 * coloured the whole key. Inside an app the page stays paper.
 */

private enum class Place(val title: String, val body: Color, val mark: Color, val apps: String) {
    Communication("Communication", Color(0xFFA9BBA1), Rams.Ink, "Phone, Messages, Mail, People"),
    Entertainment("Entertainment", Color(0xFFCBAAB3), Rams.Ink, "Listen, Watch, Read, Photos"),
    Tools("Tools", Color(0xFFA9BACA), Rams.Ink, "Maps, Camera, Clock, Torch and 4 more"),
    Machine("Machine", Color(0xFF4A4946), Rams.Paper, "Ask for anything else"),
}

/** A key of one colour: the place's tile. A glyph in the mark colour, or none for the place itself. */
@Composable
private fun Key(place: Place, glyph: Glyph? = null, monogram: Char = ' ', size: Dp = Grid.Tile, signal: Boolean = false) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 64f
        withTransform({ scale(s, s, Offset.Zero) }) {
            drawRoundRect(place.body, Offset.Zero, Size(64f, 64f), CornerRadius(14.5f))
            if (glyph != null) drawGlyph(glyph, place.mark, place.body, monogram)
            if (signal) {
                // The machine's mark: a point that sends, two arcs above it.
                drawCircle(place.mark, 3.5f, Offset(32f, 42f))
                listOf(10f, 18f).forEach { r ->
                    drawArc(
                        place.mark, 225f, 90f, false, Offset(32f - r, 42f - r), Size(2 * r, 2 * r),
                        style = Stroke(2.5f, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(place: Place, line: Boolean = true) {
    Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
        Key(place)
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column {
            Label(place.title, size = 18.sp)
            Label(place.apps, size = 14.sp, color = Rams.QuietInk)
        }
    }
    if (line) RowLine()
}

/** Home: the face, the three human places, and the machine apart at the bottom. */
@Composable
fun CategoryHomeMockup() = MockScreen {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Face("20:06")
    PlaceRow(Place.Communication)
    PlaceRow(Place.Entertainment)
    PlaceRow(Place.Tools, line = false)
    Spacer(Modifier.weight(1f))
    PlaceRow(Place.Machine, line = false)
}

private data class Item(val name: String, val glyph: Glyph)

@Composable
private fun Shelf(place: Place, items: List<Item>) {
    Section(place.title)
    Spacer(Modifier.height(6.dp))
    items.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            row.forEach { item ->
                Column(Modifier.width((DisplayProfile.REFERENCE_PHONE.widthDp.dp - Grid.Margin * 2) / 4)) {
                    Key(place, item.glyph, item.name.first())
                    Spacer(Modifier.height(6.dp))
                    Label(item.name, size = 13.sp)
                }
            }
        }
    }
}

/** All apps, shelved by place: each place's tiles wear its colour. */
@Composable
fun CategoryAppsMockup() = MockScreen(status = "20:06") {
    Header("All apps")
    Shelf(Place.Communication, listOf(
        Item("Phone", Glyph.Phone), Item("Messages", Glyph.Messages), Item("Mail", Glyph.Mail), Item("People", Glyph.People),
    ))
    Shelf(Place.Entertainment, listOf(
        Item("Listen", Glyph.Listen), Item("Watch", Glyph.Watch), Item("Read", Glyph.Read), Item("Photos", Glyph.Photos),
    ))
    Shelf(Place.Tools, listOf(
        Item("Maps", Glyph.Maps), Item("Camera", Glyph.Camera), Item("Clock", Glyph.Clock), Item("Torch", Glyph.Torch),
        Item("Calendar", Glyph.Calendar), Item("Notes", Glyph.Notes), Item("Calculator", Glyph.Calculator),
        Item("Controls", Glyph.Settings),
    ))
    Spacer(Modifier.weight(1f))
    PlaceRow(Place.Machine, line = false)
}

/** An app in its place: the place's key with its glyph, the name, and one quiet line of what is there. */
@Composable
private fun PlaceApp(place: Place, name: String, glyph: Glyph, now: String, new: Boolean = false, line: Boolean = true) {
    Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
        Key(place, glyph, name.first())
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column(Modifier.weight(1f)) {
            Label(name, size = 18.sp)
            Label(now, size = 14.sp, color = Rams.QuietInk)
        }
        if (new) Light(on = true)
    }
    if (line) RowLine()
}

/** Communication: the four ways to reach a person, each saying what waits in it. */
@Composable
fun PlaceCommunicationMockup() = MockScreen(status = "20:06") {
    Header("Communication")
    Spacer(Modifier.height(16.dp))
    val p = Place.Communication
    PlaceApp(p, "Phone", Glyph.Phone, "1 missed, Anna Weber", new = true)
    PlaceApp(p, "Messages", Glyph.Messages, "2 new", new = true)
    PlaceApp(p, "Mail", Glyph.Mail, "2 new", new = true)
    PlaceApp(p, "People", Glyph.People, "214 people", line = false)
    Spacer(Modifier.weight(1f))
    Footer { Label("5 new", size = 15.sp, color = Rams.QuietInk) }
}

/** Entertainment: what plays, what is half seen, what is half read. */
@Composable
fun PlaceEntertainmentMockup() = MockScreen(status = "20:06") {
    Header("Entertainment")
    Spacer(Modifier.height(16.dp))
    val p = Place.Entertainment
    PlaceApp(p, "Listen", Glyph.Listen, "Paused, Morning concert")
    PlaceApp(p, "Watch", Glyph.Watch, "1 film half watched")
    PlaceApp(p, "Read", Glyph.Read, "Today's news, 2 books")
    PlaceApp(p, "Photos", Glyph.Photos, "1,204 photos", line = false)
    Spacer(Modifier.weight(1f))
}

/** Tools: the instruments. The torch is a switch, not an app, so it is a light key in the footer. */
@Composable
fun PlaceToolsMockup() = MockScreen(status = "20:06") {
    Header("Tools")
    Spacer(Modifier.height(16.dp))
    val p = Place.Tools
    PlaceApp(p, "Maps", Glyph.Maps, "Home, 12 min on foot")
    PlaceApp(p, "Camera", Glyph.Camera, "Photo")
    PlaceApp(p, "Clock", Glyph.Clock, "Alarm 07:00")
    PlaceApp(p, "Calendar", Glyph.Calendar, "Mon 09:30, Design review")
    PlaceApp(p, "Notes", Glyph.Notes, "12 notes")
    PlaceApp(p, "Calculator", Glyph.Calculator, "Last result 3,612")
    PlaceApp(p, "Controls", Glyph.Settings, "Sound on, Wi-Fi Home", line = false)
    Spacer(Modifier.weight(1f))
    Footer { LightButton("Torch", on = false, Modifier.width(Grid.Button)) }
}

/**
 * The machine: what you asked and what it did, as the Ledger lists what arrived. It never acts on
 * its own; what spends, sends or erases waits for your press, above the field where you ask.
 */
@Composable
fun PlaceMachineMockup() = MockScreen(status = "20:06") {
    Header("Machine")
    Section("Today")
    TimeRow("12:04") {
        Label("Install a weather app", size = 17.sp, weight = FontWeight.Medium)
        Label("Installed Weather. It is with the tools.", size = 15.sp, color = Rams.QuietInk)
    }
    RowLine()
    TimeRow("16:30") {
        Label("Find the lease", size = 17.sp, weight = FontWeight.Medium)
        Label("Found Lease 2025, 12 pages. Opened in Read.", size = 15.sp, color = Rams.QuietInk)
    }
    RowLine()
    TimeRow("20:05") {
        Label("Pay the electricity bill", size = 17.sp, weight = FontWeight.Medium)
        Label("£64.20 to Electricity, due 18 December, from the current account. Waiting for you.", size = 15.sp, color = Rams.QuietInk)
    }
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("Not now", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Pay £64.20", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer { Field("Ask for anything", Modifier.fillMaxWidth()) }
}
