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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Scale
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow

/*
 * Settings: every setting of the system, on one index page and a few inner pages.
 * Controls is its closest relative: the same scales, toggles and page rows, in the same words.
 * Rows have no icons, so they start at the margin and are parted by full hairlines.
 * A choice of one among a few is a row of light buttons: the chosen one shows its orange light.
 * Nothing here is set by the phone: no automatic brightness, no "recommended".
 */

/** The index: three groups, each row a toggle that acts here or an arrow that opens a page. */
@Composable
fun SettingsMainMockup() = MockScreen(status = "20:10") {
    Header("Settings")
    Section("Screen and sound")
    PageRow("Display", "Screen off after 1 minute")
    Hairline()
    PageRow("Sound", "Calls ring and vibrate")
    Hairline()
    SwitchRow("Silence", "Only people and alarms may interrupt", on = true)
    Section("Connections")
    PageRow("Internet", "Wi-Fi")
    Hairline()
    SwitchRow("Flight mode", "Calls and messages arrive", on = false)
    Hairline()
    PageRow("Bluetooth", "Devices and pairing")
    Section("This phone")
    PageRow("Keyboard", "English and Ελληνικά")
    Hairline()
    PageRow("Lock and PIN", "PIN asked at once")
    Hairline()
    PageRow("About the phone", "RamsOS 1.0")
}

/** Display: the brightness scale as in Controls, then two choices of one. Brightness is set by hand only. */
@Composable
fun SettingsDisplayMockup() = MockScreen(status = "20:10") {
    Header("Display", back = "Settings")
    Spacer(Modifier.height(20.dp))
    Scale("Brightness", 65)
    Spacer(Modifier.height(8.dp))
    Hairline()
    Spacer(Modifier.height(20.dp))
    Choice("Screen off after", listOf("30 s", "1 min", "5 min", "Never"), chosen = 1)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(20.dp))
    Choice("Text size", listOf("Standard", "Large", "Largest"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
}

/** Sound: one scale for each kind of sound, then what the phone does besides sound. */
@Composable
fun SettingsSoundMockup() = MockScreen(status = "20:10") {
    Header("Sound", back = "Settings")
    Spacer(Modifier.height(20.dp))
    Scale("Ringing", 50)
    Spacer(Modifier.height(8.dp))
    Scale("Media", 33)
    Spacer(Modifier.height(8.dp))
    Scale("Alarms", 70)
    Spacer(Modifier.height(8.dp))
    Hairline()
    SwitchRow("Vibrate", "The phone vibrates when a call comes in", on = true)
    Hairline()
    SwitchRow("Key sounds", "Keys make no sound", on = false)
    Hairline()
}

/** Keyboard: which languages the language key goes through, and how it helps. It never corrects. */
@Composable
fun SettingsKeyboardMockup() = MockScreen(status = "20:10") {
    Header("Keyboard", back = "Settings")
    Section("Languages")
    SwitchRow("English", "On the language key", on = true)
    Hairline()
    SwitchRow("Ελληνικά", "On the language key", on = true)
    Section("Writing")
    SwitchRow("Word suggestions", "Offered above the keys, used only if tapped", on = true)
    Hairline()
    SwitchRow("Clipboard history", "No clip is kept after the next copy", on = false)
}

/** Lock and PIN: when the PIN is asked, what Lock shows, and the way to a new PIN. */
@Composable
fun SettingsLockMockup() = MockScreen(status = "20:10") {
    Header("Lock and PIN", back = "Settings")
    Spacer(Modifier.height(20.dp))
    Choice("PIN after the screen goes off", listOf("At once", "1 min", "5 min"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
    PageRow("Change PIN", "4 digits")
    Hairline()
}

/** About the phone: facts, not controls, so they carry neither toggle nor arrow. Erasing is a page of its own. */
@Composable
fun SettingsAboutMockup() = MockScreen(status = "20:10") {
    Header("About the phone", back = "Settings")
    Section("This phone")
    Fact("Name", "Studio phone")
    Hairline()
    Fact("Number", "+44 7700 900123")
    Hairline()
    Fact("Software", "RamsOS 1.0, 1 December 2026")
    Hairline()
    Fact("Storage", "87 GB free of 128 GB")
    Hairline()
    Fact("Battery", "100%, charging")
    Section("Start again")
    PageRow("Erase phone", "Everything on it, for good")
}

/** Erasing: the loss said in plain words; the red act at the footer's left; Back keeps everything. */
@Composable
fun SettingsEraseMockup() = MockScreen(status = "20:10") {
    Header("Erase phone", back = "About the phone")
    Spacer(Modifier.height(16.dp))
    Label(
        "Everything on this phone is erased: people, messages, mail, notes, photos and the apps you installed. " +
            "It cannot be undone.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps everything as it is.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase phone", onClick = {}, color = Rams.Red, main = true) }
}


/** A fact: the row of a setting without its toggle or arrow, because there is nothing to change. */
@Composable
private fun Fact(title: String, value: String) {
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, size = 17.sp)
            Label(value, size = 13.sp, color = Rams.QuietInk, tabular = true)
        }
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val settingsMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "settings-main" to { SettingsMainMockup() },
    "settings-display" to { SettingsDisplayMockup() },
    "settings-sound" to { SettingsSoundMockup() },
    "settings-keyboard" to { SettingsKeyboardMockup() },
    "settings-lock" to { SettingsLockMockup() },
    "settings-about" to { SettingsAboutMockup() },
    "settings-erase" to { SettingsEraseMockup() },
)
