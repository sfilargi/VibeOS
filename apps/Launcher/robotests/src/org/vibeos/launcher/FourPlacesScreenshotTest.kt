/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.os.Process
import android.os.UserHandle
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.places.PlaceAppRowModel
import org.vibeos.launcher.places.PlaceDetailContent
import org.vibeos.launcher.places.PlacePageUiState
import org.vibeos.launcher.places.PlacesAllAppsContent
import org.vibeos.launcher.places.PlacesAllAppsDrawer
import org.vibeos.launcher.places.ShelfModel
import org.vibeos.launcher.places.ShelfTileModel
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Place
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.STORYBOOK_DAY
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FourPlacesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun categoriesAppsMatchesStorybookGolden() {
        val shelves = listOf(
            ShelfModel(
                title = "Communication",
                place = Place.Communication,
                items = listOf(
                    ShelfTileModel("Phone", Glyph.Phone),
                    ShelfTileModel("Messages", Glyph.Messages),
                    ShelfTileModel("Mail", Glyph.Mail),
                    ShelfTileModel("People", Glyph.People),
                ),
            ),
            ShelfModel(
                title = "Entertainment",
                place = Place.Entertainment,
                items = listOf(
                    ShelfTileModel("Listen", Glyph.Listen),
                    ShelfTileModel("Watch", Glyph.Watch),
                    ShelfTileModel("Read", Glyph.Read),
                    ShelfTileModel("Photos", Glyph.Photos),
                ),
            ),
            ShelfModel(
                title = "Tools",
                place = Place.Tools,
                items = listOf(
                    ShelfTileModel("Maps", Glyph.Maps),
                    ShelfTileModel("Camera", Glyph.Camera),
                    ShelfTileModel("Clock", Glyph.Clock),
                    ShelfTileModel("Torch", Glyph.Torch),
                    ShelfTileModel("Calendar", Glyph.Calendar),
                    ShelfTileModel("Notes", Glyph.Notes),
                    ShelfTileModel("Calculator", Glyph.Calculator),
                    ShelfTileModel("Controls", Glyph.Settings),
                ),
            ),
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-places-apps",
            expectedContent = StorybookScreens.getValue("categories-apps"),
            actualContent = {
                MockScreen(status = "20:06") {
                    PlacesAllAppsContent(
                        shelves = shelves,
                        dayOfMonth = STORYBOOK_DAY,
                        showMachine = true,
                        showMachineSignal = false,
                    )
                }
            },
        )
        assertTrue(
            "Expected near-exact match to CategoryAppsMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun placeCommunicationMatchesStorybookGolden() {
        val state = PlacePageUiState(
            place = Place.Communication,
            rows = listOf(
                PlaceAppRowModel("Phone", Glyph.Phone, "1 missed, Anna Weber", isNew = true),
                PlaceAppRowModel("Messages", Glyph.Messages, "2 new", isNew = true),
                PlaceAppRowModel("Mail", Glyph.Mail, "2 new", isNew = true),
                PlaceAppRowModel("People", Glyph.People, "214 people"),
            ),
            footerCount = "5 new",
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-place-communication",
            expectedContent = StorybookScreens.getValue("place-communication"),
            actualContent = {
                MockScreen(status = "20:06") {
                    PlaceDetailContent(state = state, dayOfMonth = STORYBOOK_DAY)
                }
            },
        )
        assertTrue(
            "Expected near-exact match to PlaceCommunicationMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun placeEntertainmentMatchesStorybookGolden() {
        val state = PlacePageUiState(
            place = Place.Entertainment,
            rows = listOf(
                PlaceAppRowModel("Listen", Glyph.Listen, "Paused, Morning concert"),
                PlaceAppRowModel("Watch", Glyph.Watch, "1 film half watched"),
                PlaceAppRowModel("Read", Glyph.Read, "Today's news, 2 books"),
                PlaceAppRowModel("Photos", Glyph.Photos, "1,204 photos"),
            ),
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-place-entertainment",
            expectedContent = StorybookScreens.getValue("place-entertainment"),
            actualContent = {
                MockScreen(status = "20:06") {
                    PlaceDetailContent(state = state, dayOfMonth = STORYBOOK_DAY)
                }
            },
        )
        assertTrue(
            "Expected near-exact match to PlaceEntertainmentMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun placeToolsMatchesStorybookGolden() {
        val state = PlacePageUiState(
            place = Place.Tools,
            rows = listOf(
                PlaceAppRowModel("Maps", Glyph.Maps, "Home, 12 min on foot"),
                PlaceAppRowModel("Camera", Glyph.Camera, "Photo"),
                PlaceAppRowModel("Clock", Glyph.Clock, "Alarm 07:00"),
                PlaceAppRowModel("Calendar", Glyph.Calendar, "Mon 09:30, Design review"),
                PlaceAppRowModel("Notes", Glyph.Notes, "12 notes"),
                PlaceAppRowModel("Calculator", Glyph.Calculator, "Last result 3,612"),
                PlaceAppRowModel("Controls", Glyph.Settings, "Sound on, Wi-Fi Home"),
            ),
            showTorchFooter = true,
            torchOn = false,
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-place-tools",
            expectedContent = StorybookScreens.getValue("place-tools"),
            actualContent = {
                MockScreen(status = "20:06") {
                    PlaceDetailContent(state = state, dayOfMonth = STORYBOOK_DAY)
                }
            },
        )
        assertTrue(
            "Expected near-exact match to PlaceToolsMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun placeMachineStorybookReferenceRendersCleanlyWhileHiddenInProduction() {
        // DECISION-2: Machine is not built as a production surface; verify the 6th places.png
        // storybook reference still renders cleanly at 1272 x 2800.
        val bitmap = screenshotRule.captureScreen(name = "launcher-place-machine-reference") {
            StorybookScreens.getValue("place-machine")()
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)
    }

    @Test
    fun productionFourPlacesHomeOpensPlacePagesAndShelvesAndHidesUnbuiltTiles() {
        val homePresses = mutableIntStateOf(0)
        var latestLayer = LauncherLayerState()
        var launchedPkg: String? = null
        var controlsOpened = false
        val allApps = fullInstalledApps()

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                primaryApps = emptyList(),
                allApps = allApps,
                layoutMode = HomeLayoutMode.FourPlaces,
                homePresses = homePresses.intValue,
                onLaunchApp = { app, _ -> launchedPkg = app.packageName },
                onOpenControls = { controlsOpened = true },
                onExpandNotifications = {},
                timeOverride = "20:06",
                dateOverride = "Sunday 13 December",
                nextEventOverride = "Mon 09:30  Design review",
                useLiveClock = false,
                onLayerStateChanged = { latestLayer = it },
            )
        }
        rule.waitForIdle()

        // Home shows the three human Places and hides Machine / Watch / Read (DECISION-2, Rule 7).
        rule.onNodeWithText("Communication").assertIsDisplayed()
        rule.onNodeWithText("Entertainment").assertIsDisplayed()
        rule.onNodeWithText("Tools").assertIsDisplayed()
        rule.onNodeWithText("Listen, Photos").assertIsDisplayed()
        rule.onAllNodesWithText("Machine").assertCountEquals(0)
        rule.onAllNodesWithText("Watch").assertCountEquals(0)
        rule.onAllNodesWithText("Read").assertCountEquals(0)

        // Tap Communication -> opens live Communication Place page.
        rule.onNodeWithText("Communication").performClick()
        rule.waitForIdle()
        assertEquals("Communication", latestLayer.activePlaceName)
        rule.onNodeWithText("Phone").assertIsDisplayed().performClick()
        assertEquals("org.vibeos.phone", launchedPkg)

        // HOME press closes Place page back to Home.
        homePresses.intValue++
        rule.waitForIdle()
        assertTrue(latestLayer.isAtHome)

        // Tap Tools -> opens live Tools Place page with Torch footer and Controls row.
        rule.onNodeWithText("Tools").performClick()
        rule.waitForIdle()
        assertEquals("Tools", latestLayer.activePlaceName)
        rule.onNodeWithText("Torch").assertIsDisplayed()
        rule.onAllNodesWithText("Controls").onLast().assertIsDisplayed().performClick()
        assertTrue(controlsOpened)

        // Close button returns to Home.
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertTrue(latestLayer.isAtHome)

        // Open All apps -> renders Four-Places shelves with Installed section, omitting Machine/Watch/Read.
        rule.onNodeWithText("All apps").performClick()
        rule.waitForIdle()
        assertTrue(latestLayer.drawerOpen)
        rule.onNodeWithText("Installed").assertIsDisplayed()
        rule.onNodeWithText("Signal").assertIsDisplayed().performClick()
        assertEquals("com.example.signal", launchedPkg)
        rule.onAllNodesWithText("Machine").assertCountEquals(0)
        rule.onAllNodesWithText("Watch").assertCountEquals(0)
        rule.onAllNodesWithText("Read").assertCountEquals(0)

        homePresses.intValue++
        rule.waitForIdle()
        assertFalse(latestLayer.drawerOpen)
        assertTrue(latestLayer.isAtHome)
    }

    @Test
    fun fourPlacesDrawerShowsPrivateSpaceUnlockAndLockControlsAndSwitchRoleForTorch() {
        val privateUser = UserHandle.of(20)
        val privateState = mutableStateOf(
            PrivateSpaceState(userHandle = privateUser, isLocked = true, hideWhenLocked = false),
        )
        val lockRequests = mutableListOf<Boolean>()
        val vault = InstalledApp(
            componentName = ComponentName("com.example.vault", ".Main"),
            userHandle = privateUser,
            userSerialNumber = 20L,
            label = "Vault",
            tool = KnownTool.Monogram,
            glyph = Glyph.Monogram,
            monogram = 'V',
            isWorkProfile = false,
            isPrivateProfile = true,
        )
        val allApps = fullInstalledApps() + vault

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                primaryApps = emptyList(),
                allApps = allApps,
                layoutMode = HomeLayoutMode.FourPlaces,
                homePresses = 0,
                onLaunchApp = { _, _ -> },
                onOpenControls = {},
                onExpandNotifications = {},
                timeOverride = "20:06",
                dateOverride = "Sunday 13 December",
                nextEventOverride = null,
                useLiveClock = false,
                privateSpace = privateState.value,
                onSetPrivateSpaceLocked = { lock ->
                    lockRequests.add(lock)
                    privateState.value = privateState.value.copy(isLocked = lock)
                },
            )
        }
        rule.waitForIdle()

        rule.onNodeWithText("All apps").performClick()
        rule.waitForIdle()

        // Torch shelf tile uses Role.Switch semantics (C-54).
        rule.onNodeWithText("Torch")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))

        // While locked, Private Space apps must not leak, and Unlock control triggers unlock.
        rule.onAllNodesWithText("Vault").assertCountEquals(0)
        rule.onNodeWithText("Private").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Unlock").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false), lockRequests)

        // Once unlocked, Vault appears and Lock control locks it back.
        rule.onNodeWithText("Vault").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Lock").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false, true), lockRequests)
        rule.onAllNodesWithText("Vault").assertCountEquals(0)

        // When hideWhenLocked == true while locked, the Private section is hidden completely.
        privateState.value = privateState.value.copy(hideWhenLocked = true)
        rule.waitForIdle()
        rule.onAllNodesWithText("Private").assertCountEquals(0)
    }

    @Test
    fun slowSubSlopDragScrollsPlacesDrawerAndTapDoesNotReachHome() {
        val user = Process.myUserHandle()
        val extraApps = (1..40).map { i ->
            val label = "Extra ${i.toString().padStart(2, '0')}"
            InstalledApp(
                componentName = ComponentName("com.example.extra$i", ".Main"),
                userHandle = user,
                userSerialNumber = 0L,
                label = label,
                tool = KnownTool.Monogram,
                glyph = Glyph.Monogram,
                monogram = 'E',
                isWorkProfile = false,
            )
        }
        val apps = fullInstalledApps() + extraApps
        var homeClicks = 0
        var homeLongClicks = 0
        lateinit var drawer: DrawerState

        val rule = screenshotRule.composeRule
        rule.setContent {
            drawer = rememberDrawerState()
            androidx.compose.runtime.LaunchedEffect(drawer) {
                drawer.travelPx = 2800f
                drawer.jumpTo(1f)
            }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            onClick = { homeClicks++ },
                            onLongClick = { homeLongClicks++ },
                        ),
                )
                PlacesAllAppsDrawer(
                    drawer = drawer,
                    apps = apps,
                    timeText = "20:06",
                    dayOfMonth = STORYBOOK_DAY,
                    onLaunchApp = { _, _ -> },
                    onToggleTorch = {},
                    onOpenControls = {},
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()

        val initialY = rule.onNodeWithText("Communication").fetchSemanticsNode().positionInRoot.y

        // Slow upward drag made of 2 px sub-slop steps over 300 px must scroll the shelf list.
        rule.onRoot().performTouchInput {
            val x = centerX
            var y = 1800f
            down(Offset(x, y))
            repeat(150) {
                y -= 2f
                advanceEventTime(16L)
                moveTo(Offset(x, y))
            }
            up()
        }
        rule.waitForIdle()

        val afterScrollY = rule.onNodeWithText("Communication").fetchSemanticsNode().positionInRoot.y
        assertTrue(
            "Slow 2 px step drag must scroll PlacesAllAppsDrawer (initialY=$initialY, afterY=$afterScrollY)",
            initialY - afterScrollY > 100f,
        )
        assertEquals(1f, drawer.progress, 0.001f)

        // Tap and long-press on the drawer must never reach Home underneath.
        rule.onRoot().performTouchInput {
            click(Offset(40f, 2200f))
        }
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            longClick(Offset(40f, 2200f))
        }
        rule.waitForIdle()
        assertEquals(0, homeClicks)
        assertEquals(0, homeLongClicks)
    }

    private fun fullInstalledApps(): List<InstalledApp> {
        val user = Process.myUserHandle()
        val specs = listOf(
            Triple("org.vibeos.phone", ".PhoneActivity", "Phone"),
            Triple("org.vibeos.messages", ".MessagesActivity", "Messages"),
            Triple("org.vibeos.mail", ".MailActivity", "Mail"),
            Triple("org.vibeos.people", ".PeopleActivity", "People"),
            Triple("org.vibeos.listen", ".ListenActivity", "Listen"),
            Triple("org.vibeos.photos", ".PhotosActivity", "Photos"),
            Triple("org.vibeos.maps", ".MapsActivity", "Maps"),
            Triple("com.oplus.camera", ".CameraActivity", "Camera"),
            Triple("org.vibeos.clock", ".ClockActivity", "Clock"),
            Triple("org.vibeos.calendar", ".CalendarActivity", "Calendar"),
            Triple("org.vibeos.notes", ".NotesActivity", "Notes"),
            Triple("org.vibeos.calculator", ".CalculatorActivity", "Calculator"),
            Triple("org.vibeos.browser", ".BrowserActivity", "Browser"),
            Triple("org.vibeos.files", ".FilesActivity", "Files"),
            Triple("org.vibeos.appstore", ".AppStoreActivity", "App store"),
            Triple("org.vibeos.settings", ".SettingsActivity", "Settings"),
            Triple("com.example.signal", ".Main", "Signal"),
        )
        return specs.map { (pkg, cls, label) ->
            val tool = LauncherCatalogSpec.resolveTool(pkg)
            InstalledApp(
                componentName = ComponentName(pkg, cls),
                userHandle = user,
                userSerialNumber = 0L,
                label = label,
                tool = tool,
                glyph = tool.toGlyph(),
                monogram = LauncherCatalogSpec.monogramChar(label),
                isWorkProfile = false,
            )
        }
    }
}
