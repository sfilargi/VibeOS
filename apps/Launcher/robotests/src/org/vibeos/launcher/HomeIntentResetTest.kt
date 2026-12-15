/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.content.Intent
import android.os.Process
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Label

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeIntentResetTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityHomeIntentClosesOpenAllAppsDrawer() {
        composeRule.waitForIdle()
        assertTrue(composeRule.activity.currentLayerState.isAtHome)

        // Open the All apps layer by tapping the real Home footer ForwardButton.
        composeRule.onNodeWithText("All apps").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.activity.currentLayerState.drawerOpen)
        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()

        // Deliver a real CATEGORY_HOME intent via Android Instrumentation -> MainActivity.onNewIntent().
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        composeRule.runOnUiThread {
            InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(composeRule.activity, homeIntent)
        }
        composeRule.waitForIdle()

        assertFalse(composeRule.activity.currentLayerState.drawerOpen)
        assertTrue(composeRule.activity.currentLayerState.isAtHome)
    }

    @Test
    fun mainActivityAllAppsIntentOpensDrawerAndHomeResetsIt() {
        composeRule.waitForIdle()
        assertTrue(composeRule.activity.currentLayerState.isAtHome)

        val allAppsIntent = Intent(Intent.ACTION_ALL_APPS).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        composeRule.runOnUiThread {
            InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(composeRule.activity, allAppsIntent)
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.activity.currentLayerState.drawerOpen)

        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        composeRule.runOnUiThread {
            InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(composeRule.activity, homeIntent)
        }
        composeRule.waitForIdle()
        assertFalse(composeRule.activity.currentLayerState.drawerOpen)
        assertTrue(composeRule.activity.currentLayerState.isAtHome)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class LauncherRootLayerResetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun launcherRootHomePressResetsLedgerAndDrawerLayers() {
        val homePresses = mutableIntStateOf(0)
        var latestLayerState = LauncherLayerState()
        val sampleApps = listOf(
            InstalledApp(
                componentName = ComponentName("org.vibeos.phone", ".PhoneActivity"),
                userHandle = Process.myUserHandle(),
                userSerialNumber = 0L,
                label = "Phone",
                tool = KnownTool.Phone,
                glyph = Glyph.Phone,
                monogram = 'P',
                isWorkProfile = false,
            ),
        )

        composeRule.setContent {
            LauncherRoot(
                primaryApps = sampleApps,
                allApps = sampleApps,
                layoutMode = HomeLayoutMode.FiveTools,
                homePresses = homePresses.intValue,
                onLaunchApp = { _, _ -> },
                onOpenControls = {},
                onExpandNotifications = {},
                timeOverride = "20:06",
                dateOverride = "Sunday 13 December",
                nextEventOverride = "Mon 09:30  Design review",
                useLiveClock = false,
                onLayerStateChanged = { latestLayerState = it },
                ledgerSheet = { _, _ ->
                    Box(Modifier.fillMaxSize()) { Label("Ledger layer open") }
                },
            )
        }

        // Open Ledger layer via Home PairRow button.
        composeRule.onNodeWithText("Ledger").performClick()
        composeRule.waitForIdle()
        assertTrue(latestLayerState.ledgerOpen)
        composeRule.onNodeWithText("Ledger layer open").assertIsDisplayed()

        // Simulate HOME press -> Ledger layer closes and Home returns unobstructed.
        composeRule.runOnUiThread { homePresses.intValue++ }
        composeRule.waitForIdle()
        assertFalse(latestLayerState.ledgerOpen)
        assertTrue(latestLayerState.isAtHome)
    }
}
