/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.refreshrate

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File

/**
 * Host Robolectric Native Graphics (RNG) screenshot and behavior tests for all user-visible
 * VibeOS v5 states of `VibeOSMacanRefreshRate` at OnePlus 15R (`macan`) resolution
 * (`1272 x 2800 px` @ `480 dpi` / `424 x 933 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class VibeRefreshRateScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun autoState(): RefreshRateSettingsUiState = RefreshRateSettingsUiState(
        mode = RefreshRateMode.AUTO,
        forced60 = false,
    )

    private fun standardState(): RefreshRateSettingsUiState = RefreshRateSettingsUiState(
        mode = RefreshRateMode.STANDARD,
        forced60 = false,
    )

    private fun highState(): RefreshRateSettingsUiState = RefreshRateSettingsUiState(
        mode = RefreshRateMode.HIGH,
        forced60 = false,
        footerText = "Apps can run at up to 120 Hz. You can customize the refresh rate for each app.",
    )

    private fun forced60State(): RefreshRateSettingsUiState = RefreshRateSettingsUiState(
        mode = RefreshRateMode.HIGH,
        forced60 = true,
        footerText = "Locked at 60 Hz while Battery Saver or 60 Hz limit is active.",
    )

    private fun sampleApps(): List<AppRefreshRateItem> = listOf(
        AppRefreshRateItem("org.vibeos.calendar", "Calendar", checked = true),
        AppRefreshRateItem("org.vibeos.clock", "Clock", checked = true),
        AppRefreshRateItem("org.vibeos.maps", "Maps", checked = false),
        AppRefreshRateItem("org.vibeos.messages", "Messages", checked = true),
        AppRefreshRateItem("org.vibeos.notes", "Notes", checked = true),
        AppRefreshRateItem("org.vibeos.phone", "Phone", checked = true),
        AppRefreshRateItem("org.vibeos.photos", "Photos", checked = false),
    )

    private fun supportedAppsState(showResetDialog: Boolean = false): AppRefreshRateUiState =
        AppRefreshRateUiState(
            loading = false,
            apps = sampleApps(),
            showResetDialog = showResetDialog,
        )

    private fun catalogErrorState(): AppRefreshRateUiState = AppRefreshRateUiState(
        loading = false,
        catalogError = AppRefreshRateErrorState(
            title = "Unable to load refresh rate configuration",
            summary = "Could not read /my_product/etc/refresh_rate_config.xml (FileNotFoundException).",
        ),
    )

    @Test
    fun captureAllRefreshRateScreens() {
        val requested = RamsScreenshotRule.requestedV5Screens()
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "RefreshRateSettingsAuto" to {
                VibeTheme { RefreshRateSettingsScreen(state = autoState()) }
            },
            "RefreshRateSettingsStandard" to {
                VibeTheme { RefreshRateSettingsScreen(state = standardState()) }
            },
            "RefreshRateSettingsHigh" to {
                VibeTheme { RefreshRateSettingsScreen(state = highState()) }
            },
            "RefreshRateSettingsForced60" to {
                VibeTheme { RefreshRateSettingsScreen(state = forced60State()) }
            },
            "AppRefreshRateList" to {
                VibeTheme { AppRefreshRateScreen(state = supportedAppsState()) }
            },
            "AppRefreshRateResetDialog" to {
                VibeTheme { AppRefreshRateScreen(state = supportedAppsState(showResetDialog = true)) }
            },
            "AppRefreshRateCatalogError" to {
                VibeTheme { AppRefreshRateScreen(state = catalogErrorState()) }
            },
        )

        var captured = 0
        for ((name, content) in screens) {
            if (requested != null && name !in requested) continue
            val bitmap = screenshotRule.captureV5Screen(name = name, content = content)
            assertEquals("Unexpected width for $name", RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
            assertEquals("Unexpected height for $name", RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
            val png = File(RamsScreenshotRule.resolveV5CaptureDir(), "$name.png")
            assertTrue("Missing screenshot for $name", png.isFile && png.length() > 0L)
            captured++
        }
        assertTrue("Expected at least one screenshot", captured > 0)
    }

    @Test
    fun selectingModeInvokesCallbackAndHidesSupportedAppsInAuto() {
        var selected: RefreshRateMode? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RefreshRateSettingsScreen(
                    state = autoState(),
                    onSelectMode = { selected = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Supported apps").assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithText("High").performClick()
        assertEquals(RefreshRateMode.HIGH, selected)
        screenshotRule.composeRule.onNodeWithText("Standard").performClick()
        assertEquals(RefreshRateMode.STANDARD, selected)
    }

    @Test
    fun highModeShowsSupportedAppsAndInvokesNavigation() {
        var opened = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RefreshRateSettingsScreen(
                    state = highState(),
                    onOpenSupportedApps = { opened = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Supported apps").performClick()
        assertTrue(opened)
    }

    @Test
    fun forced60DisablesModeSelectionAndHidesSupportedApps() {
        var selected: RefreshRateMode? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RefreshRateSettingsScreen(
                    state = forced60State(),
                    onSelectMode = { selected = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Supported apps").assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithText("Auto select").performClick()
        screenshotRule.composeRule.onNodeWithText("High").performClick()
        assertNull(selected)
    }

    @Test
    fun togglingAppSwitchAndResetDialogInvokeCallbacks() {
        var toggledPkg: String? = null
        var toggledVal: Boolean? = null
        var resetRequested = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                AppRefreshRateScreen(
                    state = supportedAppsState(),
                    onToggleApp = { pkg, checked ->
                        toggledPkg = pkg
                        toggledVal = checked
                    },
                    onRequestReset = { resetRequested = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Maps").performClick()
        assertEquals("org.vibeos.maps", toggledPkg)
        assertEquals(true, toggledVal)

        screenshotRule.composeRule.onNodeWithContentDescription("Restore to defaults").performClick()
        assertTrue(resetRequested)
    }

    @Test
    fun resetDialogConfirmAndCancelInvokeCallbacks() {
        var confirmed = false
        var dismissed = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                AppRefreshRateScreen(
                    state = supportedAppsState(showResetDialog = true),
                    onConfirmReset = { confirmed = true },
                    onDismissReset = { dismissed = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Confirm").performClick()
        assertTrue(confirmed)
        screenshotRule.composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun backButtonInvokesOnBack() {
        var backed = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                RefreshRateSettingsScreen(
                    state = autoState(),
                    onBack = { backed = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backed)
    }
}
