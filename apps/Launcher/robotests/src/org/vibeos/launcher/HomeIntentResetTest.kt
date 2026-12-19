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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeIntentResetTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivitySwipeUpOpensAllAppsAndHomeIntentClosesIt() {
        composeRule.waitForIdle()
        assertTrue(composeRule.activity.currentLayerState.isAtHome)

        // Open All apps via vertical swipe up on Home.
        composeRule.onRoot().performTouchInput {
            swipeUp(startY = height * 0.75f, endY = height * 0.15f)
        }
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
    fun launcherRootMiddlePullDownOpensNotificationsAndHomePressResetsDrawer() {
        val homePresses = mutableIntStateOf(0)
        var latestLayerState = LauncherLayerState()
        var notificationsExpanded = 0
        val sampleApps = listOf(
            InstalledApp(
                componentName = ComponentName("org.vibeos.phone", ".PhoneActivity"),
                userHandle = Process.myUserHandle(),
                userSerialNumber = 0L,
                label = "Phone",
                tool = KnownTool.Phone,
                monogram = 'P',
                isWorkProfile = false,
            ),
        )

        composeRule.setContent {
            LauncherRoot(
                allApps = sampleApps,
                homePresses = homePresses.intValue,
                onLaunchApp = { _, _ -> },
                onExpandNotifications = { notificationsExpanded++ },
                onLayerStateChanged = { latestLayerState = it },
            )
        }

        // 1. Tapping the top grabber opens SystemUI notifications shade.
        composeRule.onNodeWithContentDescription("Open notifications and quick settings").performClick()
        composeRule.waitForIdle()
        assertEquals(1, notificationsExpanded)
        assertTrue(latestLayerState.isAtHome)

        // 2. Pulling down in the middle of Home opens SystemUI notifications shade
        // (matching stock OnePlus OplusLauncher default slide-down behaviour).
        composeRule.onRoot().performTouchInput {
            down(Offset(centerX, height * 0.45f))
            moveTo(Offset(centerX, height * 0.65f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(2, notificationsExpanded)
        assertTrue(latestLayerState.isAtHome)

        // 3. Swipe-up opens All apps cleanly from idle Home, and HOME resets it.
        composeRule.onRoot().performTouchInput {
            down(Offset(centerX, height * 0.75f))
            moveTo(Offset(centerX, height * 0.15f))
            up()
        }
        composeRule.waitForIdle()
        assertTrue(latestLayerState.drawerOpen)

        composeRule.runOnUiThread { homePresses.intValue++ }
        composeRule.waitForIdle()
        assertFalse(latestLayerState.drawerOpen)
        assertTrue(latestLayerState.isAtHome)
    }
}
