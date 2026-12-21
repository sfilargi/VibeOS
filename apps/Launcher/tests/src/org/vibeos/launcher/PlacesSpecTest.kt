/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.places.ControlsNetworkState
import org.vibeos.launcher.places.MissedCallNotice
import org.vibeos.launcher.places.PlaceId
import org.vibeos.launcher.places.PlaceSpecialAction
import org.vibeos.launcher.places.PlacesSpec

class PlacesSpecTest {

    @Test
    fun shelvesGroupSystemAppsByPlaceOmitUnbuiltWatchReadAndPlaceThirdPartyUnderInstalled() {
        val entries = listOf(
            AppEntrySpec("org.vibeos.phone", ".PhoneActivity", 0L, "Phone", false),
            AppEntrySpec("org.vibeos.messages", ".MessagesActivity", 0L, "Messages", false),
            AppEntrySpec("org.vibeos.mail", ".MailActivity", 0L, "Mail", false),
            AppEntrySpec("org.vibeos.people", ".PeopleActivity", 0L, "People", false),
            AppEntrySpec("org.vibeos.listen", ".ListenActivity", 0L, "Listen", false),
            AppEntrySpec("org.vibeos.photos", ".PhotosActivity", 0L, "Photos", false),
            AppEntrySpec("org.vibeos.maps", ".MapsActivity", 0L, "Maps", false),
            AppEntrySpec("org.vibeos.camera", ".CameraActivity", 0L, "Camera", false),
            AppEntrySpec("org.vibeos.clock", ".ClockActivity", 0L, "Clock", false),
            AppEntrySpec("org.vibeos.calendar", ".CalendarActivity", 0L, "Calendar", false),
            AppEntrySpec("org.vibeos.notes", ".NotesActivity", 0L, "Notes", false),
            AppEntrySpec("org.vibeos.calculator", ".CalculatorActivity", 0L, "Calculator", false),
            AppEntrySpec("org.vibeos.browser", ".BrowserActivity", 0L, "Browser", false),
            AppEntrySpec("org.vibeos.files", ".FilesActivity", 0L, "Files", false),
            AppEntrySpec("org.vibeos.appstore", ".AppStoreActivity", 0L, "App store", false),
            AppEntrySpec("org.vibeos.settings", ".SettingsActivity", 0L, "Settings", false),
            AppEntrySpec("com.example.signal", ".Main", 0L, "Signal", false),
            AppEntrySpec("com.example.bank", ".Main", 10L, "Bank", true),
            AppEntrySpec("com.example.vault", ".Main", 20L, "Vault", false, isPrivateProfile = true),
        )

        val shelves = PlacesSpec.buildShelves(entries)
        assertEquals(
            listOf("Communication", "Entertainment", "Tools", "Installed", "Private"),
            shelves.map { it.title },
        )

        val comm = shelves[0]
        assertEquals(PlaceId.Communication, comm.placeId)
        assertEquals(listOf("Phone", "Messages", "Mail", "People"), comm.entries.map { it.label })

        // Watch and Read are unbuilt and must be omitted (DECISION-2 / Rule 7).
        val ent = shelves[1]
        assertEquals(PlaceId.Entertainment, ent.placeId)
        assertEquals(listOf("Listen", "Photos"), ent.entries.map { it.label })

        val tools = shelves[2]
        assertEquals(PlaceId.Tools, tools.placeId)
        assertEquals(
            listOf(
                "Maps", "Camera", "Clock", "Torch",
                "Calendar", "Notes", "Calculator", "Controls",
                "Browser", "Files", "App store", "Settings",
            ),
            tools.entries.map { it.label },
        )
        assertEquals(PlaceSpecialAction.Torch, tools.entries[3].specialAction)
        assertEquals(PlaceSpecialAction.Controls, tools.entries[7].specialAction)

        val installed = shelves[3]
        assertNull(installed.placeId)
        assertEquals(listOf("Bank", "Signal"), installed.entries.map { it.label })

        val priv = shelves[4]
        assertNull(priv.placeId)
        assertEquals(listOf("Vault"), priv.entries.map { it.label })
    }

    @Test
    fun homeSubtitlesHonestlyReflectInstalledAppsWithoutInventingUnbuiltTiles() {
        val entries = listOf(
            AppEntrySpec("org.vibeos.phone", ".PhoneActivity", 0L, "Phone", false),
            AppEntrySpec("org.vibeos.messages", ".MessagesActivity", 0L, "Messages", false),
            AppEntrySpec("org.vibeos.mail", ".MailActivity", 0L, "Mail", false),
            AppEntrySpec("org.vibeos.people", ".PeopleActivity", 0L, "People", false),
            AppEntrySpec("org.vibeos.listen", ".ListenActivity", 0L, "Listen", false),
            AppEntrySpec("org.vibeos.photos", ".PhotosActivity", 0L, "Photos", false),
            AppEntrySpec("org.vibeos.maps", ".MapsActivity", 0L, "Maps", false),
            AppEntrySpec("org.vibeos.camera", ".CameraActivity", 0L, "Camera", false),
            AppEntrySpec("org.vibeos.clock", ".ClockActivity", 0L, "Clock", false),
            AppEntrySpec("org.vibeos.calendar", ".CalendarActivity", 0L, "Calendar", false),
            AppEntrySpec("org.vibeos.notes", ".NotesActivity", 0L, "Notes", false),
            AppEntrySpec("org.vibeos.calculator", ".CalculatorActivity", 0L, "Calculator", false),
        )

        val subtitles = PlacesSpec.buildHomeSubtitles(entries)
        assertEquals("Phone, Messages, Mail, People", subtitles.communication)
        assertEquals("Listen, Photos", subtitles.entertainment)
        assertEquals("Maps, Camera, Clock, Torch and 4 more", subtitles.tools)
        assertTrue("Watch must not be advertised", !subtitles.entertainment.contains("Watch"))
        assertTrue("Read must not be advertised", !subtitles.entertainment.contains("Read"))
    }

    @Test
    fun placeSummaryFormattersProduceExactBritishEnglishCopy() {
        assertEquals("No missed calls", PlacesSpec.formatPhoneSummary(0, null))
        assertEquals("1 missed, Anna Weber", PlacesSpec.formatPhoneSummary(1, "Anna Weber"))
        assertEquals("2 missed", PlacesSpec.formatPhoneSummary(2, null))

        assertEquals("All read", PlacesSpec.formatNewCountSummary(0))
        assertEquals("2 new", PlacesSpec.formatNewCountSummary(2))

        assertEquals("Address book", PlacesSpec.formatPeopleSummary(null))
        assertEquals("No people", PlacesSpec.formatPeopleSummary(0))
        assertEquals("1 person", PlacesSpec.formatPeopleSummary(1))
        assertEquals("214 people", PlacesSpec.formatPeopleSummary(214))

        assertEquals("Nothing playing", PlacesSpec.formatListenSummary(false, null))
        assertEquals("Paused, Morning concert", PlacesSpec.formatListenSummary(false, "Morning concert"))
        assertEquals("Playing, Morning concert", PlacesSpec.formatListenSummary(true, "Morning concert"))

        assertEquals("Photos", PlacesSpec.formatPhotosSummary(null))
        assertEquals("1 photo", PlacesSpec.formatPhotosSummary(1))
        assertEquals("1,204 photos", PlacesSpec.formatPhotosSummary(1204))

        assertEquals("No alarm", PlacesSpec.formatAlarmSummary(null))
        assertEquals("Alarm 07:00", PlacesSpec.formatAlarmSummary("07:00"))

        assertEquals("No upcoming events", PlacesSpec.formatCalendarSummary(null))
        assertEquals("Mon 09:30, Design review", PlacesSpec.formatCalendarSummary("Mon 09:30  Design review"))

        assertEquals("Flight mode", PlacesSpec.formatControlsSummary(true, "Sound on", true))
        assertEquals("Sound on, Wi-Fi on", PlacesSpec.formatControlsSummary(false, "Sound on", true))
        assertEquals("Silent, Offline", PlacesSpec.formatControlsSummary(false, "Silent", false))
        assertEquals(
            "Sound on, Mobile data",
            PlacesSpec.formatControlsSummary(false, "Sound on", ControlsNetworkState.MobileData),
        )
        assertEquals(
            "Vibrate, Online",
            PlacesSpec.formatControlsSummary(false, "Vibrate", ControlsNetworkState.Connected),
        )

        assertNull(PlacesSpec.formatFooterNewCount(0))
        assertEquals("5 new", PlacesSpec.formatFooterNewCount(5))
    }

    @Test
    fun missedCallSummarizerHandlesTelecomAndDialerNoticesAccurately() {
        // AOSP Telecom single missed call: title = "Missed call", text = caller name.
        assertEquals(
            "1 missed, Anna Weber",
            PlacesSpec.summarizeMissedCalls(
                listOf(
                    MissedCallNotice(
                        packageName = "com.android.server.telecom",
                        from = "Missed call",
                        text = "Anna Weber",
                    ),
                ),
            ),
        )
        // AOSP Telecom coalesced multi-missed-call notice: title = "Missed calls", text = "3 missed calls".
        assertEquals(
            "3 missed",
            PlacesSpec.summarizeMissedCalls(
                listOf(
                    MissedCallNotice(
                        packageName = "com.android.server.telecom",
                        from = "Missed calls",
                        text = "3 missed calls",
                    ),
                ),
            ),
        )
        // Direct dialer notice: title = caller name, text = "Missed call".
        assertEquals(
            "1 missed, Jonas Berg",
            PlacesSpec.summarizeMissedCalls(
                listOf(
                    MissedCallNotice(
                        packageName = "org.vibeos.phone",
                        from = "Jonas Berg",
                        text = "Missed call",
                    ),
                ),
            ),
        )
        assertEquals("No missed calls", PlacesSpec.summarizeMissedCalls(emptyList()))
    }

    @Test
    fun homeSubtitlesStayEmptyBeforeLoadAndDoNotInventMissingApps() {
        val loading = PlacesSpec.buildHomeSubtitles(emptyList(), catalogLoaded = false)
        assertEquals("", loading.communication)
        assertEquals("", loading.entertainment)
        assertEquals("", loading.tools)

        val emptyInstalled = PlacesSpec.buildHomeSubtitles(emptyList(), catalogLoaded = true)
        assertEquals("", emptyInstalled.communication)
        assertEquals("", emptyInstalled.entertainment)
        assertEquals("Torch, Controls", emptyInstalled.tools)
    }

    @Test
    fun numberFormatterRespectsExplicitLocale() {
        assertEquals("1,204", PlacesSpec.formatNumber(1204, Locale.US))
        assertEquals("1.204", PlacesSpec.formatNumber(1204, Locale.GERMANY))
    }
}
