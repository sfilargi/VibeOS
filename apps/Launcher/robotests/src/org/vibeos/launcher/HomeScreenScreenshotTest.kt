/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Rect
import android.os.Process
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.workspace.WorkspaceGridEngine
import org.vibeos.launcher.workspace.WorkspaceHomeScreen
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeScreenScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun sampleWorkspace() = TestWorkspaces.withPageApps(
        listOf(
            AppEntrySpec("org.vibeos.phone", ".PhoneActivity", 0L, "Phone", false),
            AppEntrySpec("org.vibeos.messages", ".MessagesActivity", 0L, "Messages", false),
            AppEntrySpec("org.vibeos.mail", ".MailActivity", 0L, "Mail", false),
            AppEntrySpec("org.vibeos.people", ".PeopleActivity", 0L, "Contacts", false),
            AppEntrySpec("org.vibeos.camera", ".CameraActivity", 0L, "Camera", false),
            AppEntrySpec("org.vibeos.photos", ".PhotosActivity", 0L, "Photos", false),
            AppEntrySpec("org.vibeos.listen", ".ListenActivity", 0L, "Listen", false),
            AppEntrySpec("org.vibeos.calendar", ".CalendarActivity", 0L, "Calendar", false),
            AppEntrySpec("org.vibeos.calculator", ".CalculatorActivity", 0L, "Calculator", false),
            AppEntrySpec("org.vibeos.notes", ".NotesActivity", 0L, "Notes", false),
            AppEntrySpec("org.vibeos.clock", ".ClockActivity", 0L, "Clock", false),
            AppEntrySpec("org.vibeos.files", ".FilesActivity", 0L, "Files", false),
            AppEntrySpec("org.vibeos.settings", ".SettingsActivity", 0L, "Settings", false),
        ),
    )

    @Test
    fun homeControlsMeetTouchTargetsAndPassTileBoundsOnLaunch() {
        val launched = mutableListOf<Pair<WorkspaceItem.App, Rect?>>()
        var searchOpened = false

        val workspace = sampleWorkspace()

        screenshotRule.captureScreen(name = "launcher-home-v5-interactive") {
            VibeTheme {
                WorkspaceHomeScreen(
                    workspace = workspace,
                    onLaunchApp = { app, bounds -> launched.add(app to bounds) },
                    onOpenFolder = {},
                    onOpenAppInfo = {},
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = { searchOpened = true },
                )
            }
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithContentDescription("Search apps, contacts, settings")
            .assertIsDisplayed()
            .performClick()
        assertTrue(searchOpened)

        rule.onNodeWithText("Mail").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("Phone").assertIsDisplayed().performClick()

        assertEquals(listOf("Mail", "Phone"), launched.map { it.first.title })
        val mailBounds = launched.first().second
        assertNotNull("Expected non-null tile sourceBounds for Mail launch", mailBounds)
        assertTrue("Expected positive tile width", (mailBounds?.width() ?: 0) > 0)
        assertEquals(mailBounds?.width(), mailBounds?.height())
    }

    /**
     * The search bar's halo must not reach the dock (owner, 2026-12-19: on the phone it dimmed the
     * lower edge of the dock rings to 73 %). Compares the brightest outline pixel in the top and
     * bottom bands of each dock ring.
     */
    @Test
    fun searchBarHaloLeavesTheDockRingsAtFullBrightness() {
        val workspace = sampleWorkspace()
        screenshotRule.composeRule.setContent {
            VibeTheme {
                WorkspaceHomeScreen(
                    workspace = workspace,
                    onLaunchApp = { _, _ -> },
                    onOpenFolder = {},
                    onOpenAppInfo = {},
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = {},
                )
            }
        }
        val rule = screenshotRule.composeRule
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val ring = rule.onNodeWithContentDescription("Phone").fetchSemanticsNode().boundsInRoot
        val x = ring.center.x.toInt()
        fun brightest(y0: Int, y1: Int): Float =
            (y0 until y1).maxOf { y -> pixels[x, y].let { it.red + it.green + it.blue } }
        val band = 8
        val top = brightest(ring.top.toInt(), ring.top.toInt() + band)
        val bottom = brightest(ring.bottom.toInt() - band, ring.bottom.toInt())
        assertTrue("dock ring outline missing at the top ($top)", top > 1.5f)
        assertEquals("dock ring bottom dimmed by the search bar halo", top, bottom, 0.03f)
    }

    @Test
    fun homeRemainsReachableInCompactViewport() {
        var openedPhone = false
        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                Box(Modifier.size(width = 424.dp, height = 424.dp)) {
                    WorkspaceHomeScreen(
                        workspace = sampleWorkspace(),
                        onLaunchApp = { app, _ ->
                            if (app.title == "Phone") openedPhone = true
                        },
                        onOpenFolder = {},
                        onOpenAppInfo = {},
                        onMoveItem = { _, _, _, _, _, _ -> },
                        onRemoveItem = {},
                        onResizeWidget = { _, _, _, _, _ -> },
                        onOpenHomeOptions = {},
                        onOpenSearch = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Phone").assertIsDisplayed().performClick()
        assertTrue(openedPhone)
    }

    @Test
    fun homeTargetResolutionPrefersVibeosAppsAndProvidesSettingsFallbacks() {
        val user = Process.myUserHandle()
        val allApps = listOf(
            InstalledApp(ComponentName("com.android.dialer", ".Dialtacts"), user, 0L, "Phone", KnownTool.Phone, 'P', false),
            InstalledApp(ComponentName("org.vibeos.phone", ".PhoneActivity"), user, 0L, "Phone", KnownTool.Phone, 'P', false),
            InstalledApp(ComponentName("org.vibeos.camera", "org.vibeos.camera.CameraActivity"), user, 0L, "Camera", KnownTool.Camera, 'C', false),
            InstalledApp(ComponentName("org.vibeos.listen", ".ListenActivity"), user, 0L, "Listen", KnownTool.Listen, 'L', false),
            InstalledApp(ComponentName("org.vibeos.photos", ".PhotosActivity"), user, 0L, "Photos", KnownTool.Photos, 'P', false),
            InstalledApp(ComponentName("org.vibeos.files", ".FilesActivity"), user, 0L, "Files", KnownTool.Files, 'F', false),
        )

        assertEquals("org.vibeos.phone", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Phone, allApps)?.packageName)
        assertEquals("org.vibeos.camera", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Camera, allApps)?.packageName)
        assertEquals("org.vibeos.listen", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Music, allApps)?.packageName)
        assertEquals("org.vibeos.listen", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Podcasts, allApps)?.packageName)
        assertEquals("org.vibeos.photos", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Videos, allApps)?.packageName)
        assertEquals("org.vibeos.files", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Files, allApps)?.packageName)

        assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, HomeAppTarget.Camera.fallbackIntents().first().action)
        assertEquals(HomeAppTarget.ACTION_VIBEOS_SETTINGS_BATTERY, HomeAppTarget.Battery.fallbackIntents().first().action)
        assertTrue(HomeAppTarget.Battery.fallbackIntents().any { it.action == android.content.Intent.ACTION_POWER_USAGE_SUMMARY })
        assertTrue(HomeAppTarget.Network.fallbackIntents().any { it.action == HomeAppTarget.ACTION_VIBEOS_SETTINGS_INTERNET })
    }

    @Test
    fun clockAndDateFormattersMatchV5SpecAndRespectLocale() {
        assertEquals("12:05", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 0, 5)))
        assertEquals("8:23", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 8, 23)))
        assertEquals("12:00", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 12, 0)))
        assertEquals("3:30", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 15, 30)))

        val sample = LocalDateTime.of(2026, 12, 13, 20, 6)
        val enDate = formatHomeDate(sample, Locale.UK)
        val elDate = formatHomeDate(sample, Locale.forLanguageTag("el-GR"))
        assertEquals("Sunday 13 December", enDate)
        assertNotEquals("Greek locale date must not stay frozen in English", enDate, elDate)
        assertEquals(
            listOf("Sun 13 Dec", "13 Dec", "13"),
            formatStatusDateCandidates(sample.toLocalDate(), Locale.UK),
        )
    }
}
