/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Rect
import android.os.Process
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.STORYBOOK_DAY
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeScreenScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun fiveToolsHomeMatchesHomeMockupGolden() {
        val state = HomeUiState(
            time = "20:06",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            primaryApps = storybookPrimaryApps(),
            layoutMode = HomeLayoutMode.FiveTools,
            dayOfMonth = STORYBOOK_DAY,
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-home-five-tools",
            expectedContent = StorybookScreens.getValue("home"),
            actualContent = {
                MockScreen {
                    HomeScreenContent(
                        state = state,
                        onLaunchApp = { _, _ -> },
                        onControls = {},
                        onLedger = {},
                        onAllApps = {},
                    )
                }
            },
        )
        assertTrue(
            "Expected near-exact match to HomeMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun fourPlacesHomeMatchesCategoryHomeMockupGolden() {
        val state = HomeUiState(
            time = "20:06",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            primaryApps = emptyList(),
            layoutMode = HomeLayoutMode.FourPlaces,
            dayOfMonth = STORYBOOK_DAY,
            // CategoryHomeMockup draws the plain anthracite Machine tile (signal = false);
            // production defaults to showMachineSignal = true per DECISION-2 Option A.
            showMachineSignal = false,
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-home-four-places",
            expectedContent = StorybookScreens.getValue("categories-home"),
            actualContent = {
                MockScreen {
                    HomeScreenContent(
                        state = state,
                        onLaunchApp = { _, _ -> },
                        onControls = {},
                        onLedger = {},
                        onAllApps = {},
                    )
                }
            },
        )
        assertTrue(
            "Expected near-exact match to CategoryHomeMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun homeControlsMeetTouchTargetsAndPassTileBoundsOnLaunch() {
        var launchedApp: InstalledApp? = null
        var launchedBounds: Rect? = null
        var controlsTapped = false
        var ledgerTapped = false
        var allAppsTapped = false

        val state = HomeUiState(
            time = "20:06",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            primaryApps = storybookPrimaryApps(),
            layoutMode = HomeLayoutMode.FiveTools,
            dayOfMonth = STORYBOOK_DAY,
        )

        screenshotRule.captureScreen(name = "launcher-home-interactive") {
            HomeScreen(
                state = state,
                onLaunchApp = { app, bounds ->
                    launchedApp = app
                    launchedBounds = bounds
                },
                onControls = { controlsTapped = true },
                onLedger = { ledgerTapped = true },
                onAllApps = { allAppsTapped = true },
            )
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithContentDescription("Time 20:06").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Controls")
            .assertWidthIsEqualTo(Grid.Button)
            .assertHeightIsAtLeast(Grid.MinTarget)
            .performClick()
        rule.onNodeWithText("Ledger")
            .assertWidthIsEqualTo(Grid.Button)
            .assertHeightIsAtLeast(Grid.MinTarget)
            .performClick()
        rule.onNodeWithText("All apps")
            .assertWidthIsEqualTo(Grid.Button)
            .assertHeightIsAtLeast(Grid.MinTarget)
            .performClick()
        rule.onNodeWithText("Camera")
            .assertHeightIsAtLeast(Grid.RowTile)
            .performClick()

        assertTrue(controlsTapped)
        assertTrue(ledgerTapped)
        assertTrue(allAppsTapped)
        assertEquals("com.oplus.camera", launchedApp?.packageName)
        assertNotNull("Expected non-null tile sourceBounds for Camera launch", launchedBounds)
        assertTrue("Expected positive tile width", (launchedBounds?.width() ?: 0) > 0)
        assertEquals(launchedBounds?.width(), launchedBounds?.height())
    }

    private fun storybookPrimaryApps(): List<InstalledApp> {
        val user = Process.myUserHandle()
        val specs = listOf(
            Triple("org.vibeos.phone", ".PhoneActivity", "Phone"),
            Triple("org.vibeos.messages", ".MessagesActivity", "Messages"),
            Triple("com.oplus.camera", ".CameraActivity", "Camera"),
            Triple("org.vibeos.notes", ".NotesActivity", "Notes"),
            Triple("org.vibeos.maps", ".MapsActivity", "Maps"),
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
