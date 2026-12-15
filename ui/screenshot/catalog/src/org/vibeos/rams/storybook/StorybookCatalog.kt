/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import org.vibeos.rams.design.AppRow as DesignAppRow
import org.vibeos.rams.design.AppTile as DesignAppTile
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Grid
import org.vibeos.rams.storybook.apps.AppMockups

/** Fixed sample calendar day matching the handover storybooks (Sunday 13 December). */
const val STORYBOOK_DAY = 13

/** Static sample app descriptor used by the storybook mockups. */
data class MockApp(val id: String, val name: String, val glyph: Glyph)

/** Fixed sample catalog matching the handover storybooks (`model/Apps.kt`). */
object Catalog {
    val phone = MockApp("phone", "Phone", Glyph.Phone)
    val messages = MockApp("messages", "Messages", Glyph.Messages)
    val people = MockApp("people", "People", Glyph.People)
    val mail = MockApp("mail", "Mail", Glyph.Mail)
    val camera = MockApp("camera", "Camera", Glyph.Camera)
    val photos = MockApp("photos", "Photos", Glyph.Photos)
    val listen = MockApp("listen", "Listen", Glyph.Listen)
    val calendar = MockApp("calendar", "Calendar", Glyph.Calendar)
    val notes = MockApp("notes", "Notes", Glyph.Notes)
    val clock = MockApp("clock", "Clock", Glyph.Clock)
    val calculator = MockApp("calculator", "Calculator", Glyph.Calculator)
    val maps = MockApp("maps", "Maps", Glyph.Maps)
    val browser = MockApp("browser", "Browser", Glyph.Browser)
    val files = MockApp("files", "Files", Glyph.Files)
    val settings = MockApp("settings", "Settings", Glyph.Settings)
    val appStore = MockApp("appstore", "App store", Glyph.AppStore)

    val core = listOf(
        phone, messages, people, camera, photos, calendar,
        clock, browser, files, appStore, settings,
    )

    val system = core + listOf(notes, maps, mail, listen, calculator)

    private val installed = listOf(
        "Authenticator", "Bank", "Dictionary", "Fitness", "News", "Translate", "Transit",
    ).map { MockApp(it.lowercase(), it, Glyph.Monogram) }

    val all = (system + installed).sortedBy { it.name }

    val primary = listOf(phone, messages, camera, notes, maps)
}

/** Deterministic storybook shim delegating to [org.vibeos.rams.design.AppRow] with day = 13. */
@Composable
fun AppRow(app: MockApp, line: Boolean = true) {
    DesignAppRow(
        name = app.name,
        glyph = app.glyph,
        monogram = app.name.firstOrNull() ?: ' ',
        line = line,
        day = STORYBOOK_DAY,
    )
}

/** Deterministic storybook shim delegating to [org.vibeos.rams.design.AppTile] with day = 13. */
@Composable
fun AppTile(app: MockApp, modifier: Modifier = Modifier, size: Dp = Grid.Tile) {
    DesignAppTile(
        glyph = app.glyph,
        modifier = modifier,
        monogram = app.name.firstOrNull() ?: ' ',
        size = size,
        day = STORYBOOK_DAY,
    )
}

/**
 * All 165 non-study RamsOS storybook screens:
 *  - 9 core screens (`Screens.kt`: home, lock, pin, apps, notes, note, messages, conversation, controls)
 *  - 6 Four-Places screens (`CategoryStudy.kt`: categories-home, categories-apps, place-*)
 *  - 150 app storybook screens (`apps/Registry.kt` across 16 apps)
 */
val StorybookScreens: Map<String, @Composable () -> Unit>
    get() = Mockups + AppMockups

/** The 9 representative screens exercised by the P1.3 host screenshot suite. */
val RepresentativeScreens: List<String> = listOf(
    "home",
    "lock",
    "pin",
    "controls",
    "settings-main",
    "phone-incoming",
    "calculator-sum",
    "keyboard-letters",
    "categories-home",
)
