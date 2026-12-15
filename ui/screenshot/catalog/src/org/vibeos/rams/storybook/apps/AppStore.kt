/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.storybook.AppTile
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.storybook.MockApp

/*
 * App store: getting, updating and deleting the apps the person installs (from F-Droid). A counter,
 * not a shop window: no charts, no rankings, no picks, no ads, no stars. Nothing is put forward.
 *  - The store holds only what the person installed. The tools of RamsOS come with the phone and
 *    update with the system, in Settings; the store says so once, on Updates.
 *  - Search the store comes first, on both Installed and Updates, as Browser's Address: it searches
 *    the whole store, not the list under it, so it belongs to the place and does not come and go with
 *    the choice. (Listen's search sits under its choice because it searches only the chosen list.)
 *  - Installed and Updates are a choice of one, as Mail's mailboxes and Listen's Music and Podcasts.
 *    Every app row is All apps' row (the tile at the margin, the name on the text column, 64dp) with
 *    Files' second line: what it is at the text column, its size at the right margin, always said.
 *  - Getting is by search alone: the store answers what was typed, by name, A to Z, one rule said on
 *    the page, as Maps says its order. An empty store page suggests nothing.
 *  - What an app may reach (location, the internet, the Ledger…) is the system's toggle, one row each,
 *    in plain words: shown before installing, the same rows in the same place after. Install switches
 *    none of them on, and the page says so. Ads and trackers are a fact on the page, said as plainly.
 *  - Install, Update and Stop share one place at one width, Listen's run key: the footer's right.
 *    While it installs, the state line says how much has arrived, in MB, once; no bar repeats it.
 *  - Updates wait for the person. Automatic updates are off until switched on; on, an update that asks
 *    for more reach still waits. The store looks for updates when opened, or at night when switched on.
 *  - Delete, Put back and Erase as in every app: Delete keeps the app, with what it kept, in Deleted;
 *    Put back returns it as it was; Erase is a page row, then a page with the red act.
 */

/** Installed: search the store, the choice, then the apps the person installed, Deleted at the end. */
@Composable
fun AppStoreInstalledMockup() = MockScreen(status = "20:10") {
    Header("App store")
    Spacer(Modifier.height(16.dp))
    Field("Search the store", Modifier.fillMaxWidth(), search = true)
    Spacer(Modifier.height(20.dp))
    Choice(null, listOf("Installed", "Updates"), chosen = 0)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Installed by you")
        StoreRow(app("Authenticator"), "Version 4.1", "4 MB")
        StoreRow(app("Bank"), "Version 6.2  ·  6.3 is ready", "62 MB")
        StoreRow(app("Dictionary"), "Version 2.8", "140 MB")
        StoreRow(app("Fitness"), "Version 1.9", "38 MB")
        StoreRow(app("News"), "Version 5.0", "22 MB")
        StoreRow(app("Translate"), "Version 3.3", "96 MB")
        StoreRow(app("Transit"), "Version 3.0.1  ·  3.1 is ready", "18 MB", line = false)
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow("Deleted", "2 apps, 45 MB, kept until you erase them")
    }
    Footer {
        Label("7 apps, 380 MB", size = 15.sp, color = Rams.QuietInk, tabular = true)
    }
}

/** Nothing installed yet: said once, where the list would start. The search field stays: it is the way in. */
@Composable
fun AppStoreInstalledEmptyMockup() = MockScreen(status = "20:10") {
    Header("App store")
    Spacer(Modifier.height(16.dp))
    Field("Search the store", Modifier.fillMaxWidth(), search = true)
    Spacer(Modifier.height(20.dp))
    Choice(null, listOf("Installed", "Updates"), chosen = 0)
    Spacer(Modifier.height(28.dp))
    Label("No apps installed by you.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {}
}

/**
 * Updates, waiting for the person: automatic updates off, the toggle first; then each update with
 * what it changes and what it asks for. Update all is the forward act; each row opens the app.
 */
@Composable
fun AppStoreUpdatesMockup() = MockScreen(status = "20:10") {
    Header("App store")
    Spacer(Modifier.height(16.dp))
    Field("Search the store", Modifier.fillMaxWidth(), search = true)
    Spacer(Modifier.height(20.dp))
    Choice(null, listOf("Installed", "Updates"), chosen = 1)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Automatic updates", "Updates wait here until you install them.", on = false)
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Ready")
        StoreRow(app("Bank"), "6.2 to 6.3  ·  Asks for nothing new", "12 MB")
        StoreRow(app("Transit"), "3.0.1 to 3.1  ·  Asks to reach Location", "4 MB", line = false)
        Spacer(Modifier.height(28.dp))
        SystemNote()
    }
    Footer {
        Label("2 updates, 16 MB", size = 15.sp, color = Rams.QuietInk, tabular = true)
        Spacer(Modifier.weight(1f))
        ForwardButton("Update all")
    }
}

/** No updates, automatic updates on: the toggle says when and on what terms; the list says it once. */
@Composable
fun AppStoreUpdatesNoneMockup() = MockScreen(status = "20:10") {
    Header("App store")
    Spacer(Modifier.height(16.dp))
    Field("Search the store", Modifier.fillMaxWidth(), search = true)
    Spacer(Modifier.height(20.dp))
    Choice(null, listOf("Installed", "Updates"), chosen = 1)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Automatic updates", "Installed at night, on Wi-Fi. More reach waits.", on = true)
    Hairline()
    Spacer(Modifier.height(28.dp))
    Label("No updates. The store last looked today at 03:00.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(28.dp))
    SystemNote()
    Spacer(Modifier.weight(1f))
    Footer {}
}

/** Search: what was typed, answered by name, A to Z, the rule said once. An installed app says so. */
@Composable
fun AppStoreSearchMockup() = MockScreen(status = "20:11") {
    Header("Search", back = "App store")
    Spacer(Modifier.height(16.dp))
    SearchField("map")
    Spacer(Modifier.height(16.dp))
    Label("From F-Droid, by name, A to Z.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(12.dp))
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        StoreRow(store("Atlas Offline Maps"), "Maps of the world without a connection", "96 MB")
        StoreRow(store("Map Notes"), "Pins and notes on a map", "6 MB")
        StoreRow(store("Mapper"), "Draw and print your own street plans", "11 MB")
        StoreRow(app("Transit"), "Installed  ·  Timetables and maps", "18 MB")
        StoreRow(store("Walking Maps"), "Footpaths and contours for walkers", "54 MB", line = false)
    }
    Footer { Label("5 apps", size = 15.sp, color = Rams.QuietInk) }
}

/** Nothing found: said once, where the list would start. No guess at what was meant. */
@Composable
fun AppStoreNoResultsMockup() = MockScreen(status = "20:11") {
    Header("Search", back = "App store")
    Spacer(Modifier.height(16.dp))
    SearchField("mapz")
    Spacer(Modifier.height(28.dp))
    Label("Nothing in the store matches “mapz”.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
}

/**
 * An app, not installed: what it does in its makers' words, what it asks to reach as toggles, all off,
 * and the facts. Install, the run key, at the footer's right. Nothing to delete, so the left is empty.
 */
@Composable
fun AppStoreAppMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Search")
    AtlasPage("Not installed  ·  Version 4.2  ·  96 MB", location = false)
    Footer {
        Spacer(Modifier.weight(1f))
        RunKey("Install")
    }
}

/**
 * Installing: the same page. The state line says how much has arrived, once. The person switched
 * Location on before it finished, so it is on. Stop takes Install's place at its width.
 */
@Composable
fun AppStoreInstallingMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Search")
    AtlasPage("Installing  ·  41 MB of 96 MB", location = true)
    Footer {
        Spacer(Modifier.weight(1f))
        RunKey("Stop")
    }
}

/**
 * An installed app with an update ready. The reach toggles are the same rows as before installing;
 * what the update asks for is said in its row, off until switched on. Delete red at the left, Update
 * in the run key's place at the right.
 */
@Composable
fun AppStoreAppInstalledMockup() = MockScreen(status = "20:13") {
    Header(null, back = "App store")
    AppHead("Transit", "Version 3.0.1  ·  18 MB  ·  3.1 is ready, 4 MB")
    Label(
        "Timetables and maps for buses and trains, kept on the phone. Shows the next departures from the stops you save.",
        size = 17.sp,
    )
    Section("It asks to reach")
    SwitchRow("Internet", "It connects, to fetch new timetables.", on = true)
    Hairline()
    SwitchRow("Ledger", "It writes there when a bus you saved is late.", on = true)
    Hairline()
    SwitchRow("Location", "Asked for by 3.1, to find stops. It cannot see you.", on = false)
    Hairline()
    Spacer(Modifier.height(12.dp))
    Label("Nothing else. Change these at any time.", size = 15.sp, color = Rams.QuietInk)
    Section("About it")
    Detail("Transit contributors", "Made by")
    Hairline()
    Detail("None", "Ads and trackers")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        RunKey("Update")
    }
}

/** Deleted: the apps deleted, newest first, each with what it kept. Erasing is the page row at the end. */
@Composable
fun AppStoreDeletedMockup() = MockScreen(status = "20:15") {
    Header("Deleted", back = "App store")
    Spacer(Modifier.height(16.dp))
    StoreRow(store("Weather"), "Deleted today at 19:40, with what it kept", "14 MB")
    StoreRow(store("Recipes"), "Deleted 9 Dec, with what it kept", "31 MB", line = false)
    Section("Erase")
    PageRow("Erase deleted apps", "Both, 45 MB, with what they kept, for good")
    Spacer(Modifier.weight(1f))
}

/** A deleted app: what is kept, read only. Put back returns it as it was, with its reach as it was. */
@Composable
fun AppStoreDeletedAppMockup() = MockScreen(status = "20:15") {
    Header(null, back = "Deleted")
    AppHead("Weather", "Deleted today at 19:40. Kept here until erased.")
    Hairline()
    Detail("Version 2.4, 9 MB", "The app")
    Hairline()
    Detail("Your places and settings, 5 MB", "What it kept")
    Hairline()
    Detail("Internet, on  ·  Location, off", "What it could reach, and will again")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/** Erasing, the second step: the loss in plain words, the red act at the footer's left, Back keeps them. */
@Composable
fun AppStoreEraseMockup() = MockScreen(status = "20:15") {
    Header("Erase", back = "Deleted")
    Spacer(Modifier.height(16.dp))
    Label(
        "Weather and Recipes are erased from this phone, with everything they kept, 45 MB. " +
            "It cannot be undone. Either can be installed again from the store, empty.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase 2 apps", onClick = {}, color = Rams.Red, main = true) }
}

/* Private parts. */

private fun app(name: String) = org.vibeos.rams.storybook.Catalog.all.first { it.name == name }

/** An app in the store, not on this phone: the same monogram tile the installed apps wear. */
private fun store(name: String) = MockApp(name.lowercase(), name, Glyph.Monogram)

/**
 * An app in a list: All apps' row, 64dp, the tile at the margin, the name on the text column; under
 * it Files' second line, what it is at the text column and its size at the right margin.
 */
@Composable
private fun StoreRow(app: MockApp, about: String, size: String, line: Boolean = true) {
    Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
        AppTile(app, size = Grid.Tile)
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column(Modifier.weight(1f)) {
            Label(app.name, size = 18.sp, maxLines = 1, ellipsis = true)
            Row(Modifier.fillMaxWidth()) {
                Label(about, Modifier.weight(1f), size = 13.sp, color = Rams.QuietInk, maxLines = 1, ellipsis = true, tabular = true)
                Spacer(Modifier.width(8.dp))
                Label(size, size = 13.sp, color = Rams.QuietInk, tabular = true)
            }
        }
    }
    if (line) RowLine()
}

/** The one line that says where the tools of RamsOS are updated. */
@Composable
private fun SystemNote() = Label(
    "Phone, Messages and the other tools of RamsOS update with the system, in Settings.",
    size = 15.sp,
    color = Rams.QuietInk,
)

/** The head of an app's page: its name, its state line. */
@Composable
private fun AppHead(name: String, state: String) {
    Name(name)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
}

/** Atlas Offline Maps, before and while installing: only the state line and Location differ. */
@Composable
private fun ColumnScope.AtlasPage(state: String, location: Boolean) {
    AppHead("Atlas Offline Maps", state)
    Label(
        "Maps of the whole world that work without a connection. Download the regions you need; " +
            "search and your saved places stay on the phone.",
        size = 17.sp,
    )
    Section("It asks to reach")
    SwitchRow(
        "Location",
        if (location) "It sees where you are, to show you on the map." else "It cannot see where you are. Asked for the map.",
        on = location,
    )
    Hairline()
    SwitchRow("Internet", "It cannot connect. Asked to download regions.", on = false)
    Hairline()
    Spacer(Modifier.height(12.dp))
    Label("Nothing else. Install switches none of these on; change them at any time.", size = 15.sp, color = Rams.QuietInk)
    Section("About it")
    Detail("Atlas contributors", "Made by")
    Hairline()
    Detail("None", "Ads and trackers")
    Hairline()
    Spacer(Modifier.weight(1f))
}

/** A fact: the value, then its kind in the quiet ink beneath, as People's details. */
@Composable
private fun Detail(value: String, kind: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = true)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

/** The run key: Install, Update and Stop share one place at one width, as Listen's Play and Pause. */
@Composable
private fun RunKey(word: String) = HairlineButton(word, onClick = {}, Modifier.width(Grid.Button))

/** The search field with words typed: Field's fill and magnifier, the words in the ink. As Maps draws it. */
@Composable
private fun SearchField(typed: String) {
    Row(
        Modifier.fillMaxWidth().height(Grid.Band).clip(RoundedCornerShape(Grid.Corner)).background(Rams.LightTone),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) { Magnifier(Modifier.offset(x = 12.dp)) }
        Label(typed, size = 17.sp)
    }
}

@Composable
private fun Magnifier(modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = 1.5.dp.toPx()
        val r = 6.5.dp.toPx()
        val c = Offset(8.5.dp.toPx(), 8.5.dp.toPx())
        drawCircle(Rams.QuietInk, r, c, style = Stroke(w))
        drawLine(Rams.QuietInk, Offset(c.x + r * 0.72f, c.y + r * 0.72f), Offset(18.dp.toPx(), 18.dp.toPx()), w, StrokeCap.Round)
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val appStoreMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "appstore-installed" to { AppStoreInstalledMockup() },
    "appstore-installed-empty" to { AppStoreInstalledEmptyMockup() },
    "appstore-updates" to { AppStoreUpdatesMockup() },
    "appstore-updates-none" to { AppStoreUpdatesNoneMockup() },
    "appstore-search" to { AppStoreSearchMockup() },
    "appstore-no-results" to { AppStoreNoResultsMockup() },
    "appstore-app" to { AppStoreAppMockup() },
    "appstore-installing" to { AppStoreInstallingMockup() },
    "appstore-app-installed" to { AppStoreAppInstalledMockup() },
    "appstore-deleted" to { AppStoreDeletedMockup() },
    "appstore-deleted-app" to { AppStoreDeletedAppMockup() },
    "appstore-erase" to { AppStoreEraseMockup() },
)
