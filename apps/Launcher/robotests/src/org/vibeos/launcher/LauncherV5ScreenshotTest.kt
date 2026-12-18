/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Color
import android.os.Process
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.launcher.recents.TaskProfileKind
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Captures every VibeOS v5 Launcher mockup screen (`Home`, `Communication`) at exact
 * OnePlus 15R (`macan`) resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3) for offline
 * pixelmatch scoring via `vendor/vibeos/tools/pixelmatch/score.sh`, plus renders non-mockup
 * v5 surfaces (`AllAppsDrawer`, `AllAppsDrawerSearch`, `RecentsOverlay`) for inspection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class LauncherV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        // Deterministic UTC timestamp (2026-12-18 08:23:00 UTC -> "8:23" in 12h clock).
        val epoch = 1797582180L
        val clockText = formatV5HomeClock(
            Instant.ofEpochSecond(epoch).atZone(ZoneId.of("Etc/UTC")).toLocalDateTime(),
        )

        if (filter == null || "Home" in filter) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = "Home",
                outputDir = outDir,
                epochSeconds = epoch,
                timezoneId = "Etc/UTC",
            ) {
                HomeScreen(
                    state = HomeUiState(
                        clockText = clockText,
                        weather = HomeGlanceData("54°", "Partly cloudy"),
                        calendarEvent = HomeGlanceData("Design review", "3:30 PM"),
                    ),
                    onOpenTarget = { _, _ -> },
                    onExpandNotifications = {},
                    onOpenCommunication = {},
                )
            }
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }

        if (filter == null || "Communication" in filter) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = "Communication",
                outputDir = outDir,
                epochSeconds = epoch,
                timezoneId = "Etc/UTC",
            ) {
                CommunicationScreen(
                    tabs = mockupCommunicationTabs(),
                    onBack = {},
                    onCall = {},
                    onMessage = {},
                    onOpenPerson = {},
                    initialTab = 0,
                    initialScrollDp = 120.dp,
                )
            }
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun captureNonMockupV5Surfaces() {
        // Skip extra non-mockup captures when pixelmatch requests specific mockup screens.
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        val sampleApps = sampleDrawerApps()

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val drawerBmp = screenshotRule.captureV5Screen(name = "AllAppsDrawer", outputDir = outDir) {
            AllAppsDrawerBody(
                apps = sampleApps,
                query = "",
                keyboardVisible = false,
                onActivateSearch = {},
                onClearQuery = {},
                onLaunchApp = { _, _ -> },
                onClose = {},
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, drawerBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, drawerBmp.height)
        val searchBoundsBefore = screenshotRule.composeRule
            .onNodeWithContentDescription("Search apps")
            .fetchSemanticsNode().boundsInRoot
        drawerBmp.recycle()

        val scrolledDrawerBmp = screenshotRule.captureV5Screen(name = "AllAppsDrawerScrolled", outputDir = outDir) {
            AllAppsDrawerBody(
                apps = sampleApps,
                query = "",
                keyboardVisible = false,
                listState = LazyListState(firstVisibleItemIndex = 4, firstVisibleItemScrollOffset = 140),
                onActivateSearch = {},
                onClearQuery = {},
                onLaunchApp = { _, _ -> },
                onClose = {},
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, scrolledDrawerBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, scrolledDrawerBmp.height)
        val searchBoundsAfter = screenshotRule.composeRule
            .onNodeWithContentDescription("Search apps")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(searchBoundsBefore.top, searchBoundsAfter.top, 0.5f)
        assertEquals(searchBoundsBefore.bottom, searchBoundsAfter.bottom, 0.5f)
        val sampleY = (searchBoundsAfter.top + 18f).toInt()
        val sampleX = ((searchBoundsAfter.left + searchBoundsAfter.right) / 2f).toInt()
        assertEquals(
            "Pinned All apps search pill interior must be opaque black",
            Color.BLACK,
            scrolledDrawerBmp.getPixel(sampleX, sampleY),
        )
        scrolledDrawerBmp.recycle()

        val recentsBmp = screenshotRule.captureV5Screen(name = "RecentsOverlay", outputDir = outDir) {
            RecentsOverlay(
                tasks = listOf(
                    RecentTaskEntry(1, "org.vibeos.notes", "org.vibeos.notes/.NotesActivity", "Notes", 0),
                    RecentTaskEntry(2, "org.vibeos.mail", "org.vibeos.mail/.MailActivity", "Mail", 10, TaskProfileKind.WORK),
                    RecentTaskEntry(3, "org.mozilla.fennec_fdroid", "org.mozilla.fennec_fdroid/.App", "Fennec", 0),
                ),
                thumbnails = emptyMap(),
                onOpenTask = {},
                onDismissTask = {},
                onClearAll = {},
                onClose = {},
                transparentScrim = false,
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, recentsBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, recentsBmp.height)
        recentsBmp.recycle()
    }

    private fun mockupCommunicationTabs(): List<CommunicationTab> = listOf(
        CommunicationTab(
            label = "Recent",
            people = listOf(
                CommunicationPerson("1", "Maya", "Missed call · 2:05 PM", isNew = true),
                CommunicationPerson("2", "Jonas", "Message · 1:48 PM", isNew = true),
                CommunicationPerson("3", "Priya", "Call · 11:20 AM"),
                CommunicationPerson("4", "Mom", "Message · 9:02 AM", isNew = true, clickable = true),
                CommunicationPerson("5", "Leo", "Missed call · Yesterday", isNew = true),
                CommunicationPerson("6", "Sam", "Call · Yesterday"),
                CommunicationPerson("7", "Ben", "Message · Yesterday"),
                CommunicationPerson("8", "Alex", "Call · Monday"),
                CommunicationPerson("9", "Nina", "Message · Monday"),
                CommunicationPerson("10", "Omar", "Missed call · Sunday"),
                CommunicationPerson("11", "Jonas2", "Call · Sunday"),
                CommunicationPerson("12", "Rosa", "Message · Saturday"),
            ).map { if (it.id == "11") it.copy(name = "Jonas") else it },
        ),
        CommunicationTab(
            label = "Favorites",
            people = listOf(
                CommunicationPerson("f1", "Mom", "Mobile", clickable = true),
                CommunicationPerson("f2", "Maya", "Mobile"),
                CommunicationPerson("f3", "Priya", "Mobile"),
                CommunicationPerson("f4", "Leo", "Mobile"),
            ),
        ),
        CommunicationTab(
            label = "Everyone",
            people = listOf(
                CommunicationPerson("e1", "Alex", "Mobile"),
                CommunicationPerson("e2", "Ben", "Work"),
                CommunicationPerson("e3", "Jonas", "Mobile"),
                CommunicationPerson("e4", "Leo", "Mobile"),
                CommunicationPerson("e5", "Maya", "Mobile"),
                CommunicationPerson("e6", "Mom", "Mobile", clickable = true),
                CommunicationPerson("e7", "Nina", "Mobile"),
                CommunicationPerson("e8", "Omar", "Mobile"),
                CommunicationPerson("e9", "Priya", "Work"),
                CommunicationPerson("e10", "Rosa", "Mobile"),
                CommunicationPerson("e11", "Sam", "Mobile"),
                CommunicationPerson("e12", "Tom", "Work"),
            ),
        ),
    )

    private fun sampleDrawerApps(): List<InstalledApp> {
        val user = Process.myUserHandle()
        val specs = listOf(
            Triple("org.vibeos.calculator", ".CalculatorActivity", "Calculator"),
            Triple("org.vibeos.calendar", ".CalendarActivity", "Calendar"),
            Triple("com.oplus.camera", ".CameraActivity", "Camera"),
            Triple("org.vibeos.clock", ".ClockActivity", "Clock"),
            Triple("org.fdroid.fdroid", ".Main", "F-Droid"),
            Triple("org.mozilla.fennec_fdroid", ".App", "Fennec"),
            Triple("org.vibeos.files", ".FilesActivity", "Files"),
            Triple("org.vibeos.listen", ".ListenActivity", "Listen"),
            Triple("org.vibeos.mail", ".MailActivity", "Mail"),
            Triple("org.vibeos.maps", ".MapsActivity", "Maps"),
            Triple("org.vibeos.messages", ".MessagesActivity", "Messages"),
            Triple("org.vibeos.notes", ".NotesActivity", "Notes"),
            Triple("org.vibeos.people", ".PeopleActivity", "People"),
            Triple("org.vibeos.phone", ".PhoneActivity", "Phone"),
            Triple("org.vibeos.photos", ".PhotosActivity", "Photos"),
            Triple("org.vibeos.settings", ".SettingsActivity", "Settings"),
            Triple("org.thoughtcrime.securesms", ".Main", "Signal"),
        )
        return specs.map { (pkg, cls, label) ->
            InstalledApp(
                componentName = ComponentName(pkg, cls),
                userHandle = user,
                userSerialNumber = 0L,
                label = label,
                tool = LauncherCatalogSpec.resolveTool(pkg),
                monogram = LauncherCatalogSpec.monogramChar(label),
                isWorkProfile = false,
            )
        }
    }
}
