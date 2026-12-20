/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Process
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.launcher.recents.TaskProfileKind
import org.vibeos.launcher.search.HomeSearchScreen
import org.vibeos.launcher.widgets.WidgetPickerScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import kotlin.math.abs

/**
 * Captures VibeOS v5.1 Launcher non-mockup surfaces (`AllAppsDrawer`, `AllAppsDrawerScrolled`,
 * `RecentsOverlay`) at exact OnePlus 15R (`macan`) resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3).
 *
 * The legacy `Home` and `Communication` HTML mockup captures were removed in v5.1 when Home moved
 * to the free-placement workspace with widgets/folders/dock/search and the Communication category
 * screen was retired per owner decision.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class LauncherV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun captureNonMockupV5Surfaces() {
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
        try {
            assertEquals("AllApps search pill must start at headerHeight (104 dp)", 312f, searchBoundsBefore.top, 1.5f)
            val cx = ((searchBoundsBefore.left + searchBoundsBefore.right) / 2f).toInt()
            val topSum = brightestRgbSum(drawerBmp, cx, searchBoundsBefore.top.toInt(), searchBoundsBefore.top.toInt() + 8)
            val botSum = brightestRgbSum(drawerBmp, cx, searchBoundsBefore.bottom.toInt() - 8, searchBoundsBefore.bottom.toInt())
            assertTrue("AllApps search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("AllApps search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            drawerBmp.recycle()
        }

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

        // HomeSearchScreen and WidgetPickerScreen also pin their search pills at headerHeight (104 dp) undimmed.
        val homeSearchBmp = screenshotRule.captureV5Screen(name = "HomeSearch", outputDir = outDir) {
            HomeSearchScreen(
                apps = sampleApps,
                contacts = emptyList(),
                settingsPages = emptyList(),
                onLaunchApp = { _, _ -> },
                onCallContact = {},
                onMessageContact = {},
                onOpenContact = {},
                onOpenSetting = {},
                onClose = {},
                initialKeyboardVisible = false,
            )
        }
        try {
            val topSum = brightestRgbSum(homeSearchBmp, 636, 312, 320)
            val botSum = brightestRgbSum(homeSearchBmp, 636, 448, 456)
            assertTrue("HomeSearch pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("HomeSearch pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            homeSearchBmp.recycle()
        }

        val widgetPickerBmp = screenshotRule.captureV5Screen(name = "WidgetPicker", outputDir = outDir) {
            WidgetPickerScreen(
                providers = emptyList(),
                onSelectWidget = {},
                onClose = {},
            )
        }
        try {
            val topSum = brightestRgbSum(widgetPickerBmp, 636, 312, 320)
            val botSum = brightestRgbSum(widgetPickerBmp, 636, 448, 456)
            assertTrue("WidgetPicker pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("WidgetPicker pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            widgetPickerBmp.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }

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
