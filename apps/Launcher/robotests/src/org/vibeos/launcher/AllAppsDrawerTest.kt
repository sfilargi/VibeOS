/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Rect
import android.os.Process
import android.os.UserHandle
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class AllAppsDrawerTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun drawerShowsAllAppsIncludingThirdPartyAndEmbeddedKeyboardFiltersAndLaunchesTopMatch() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("com.example.art", "Art", user, isWork = false),
            sampleApp("org.vibeos.calculator", "Calculator", user, isWork = false),
            sampleApp("org.vibeos.calendar", "Calendar", user, isWork = false),
            sampleApp("com.oplus.camera", "Camera", user, isWork = false),
            sampleApp("org.fdroid.fdroid", "F-Droid", user, isWork = false),
            sampleApp("org.mozilla.fennec_fdroid", "Fennec", user, isWork = false),
            sampleApp("org.vibeos.mail", "Mail", user, isWork = true),
        )
        var launched: InstalledApp? = null
        var launchedBounds: Rect? = null
        val allAppsTriggers = mutableIntStateOf(1)

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = apps,
                homePresses = 0,
                allAppsTriggers = allAppsTriggers.intValue,
                onLaunchApp = { app, bounds ->
                    launched = app
                    launchedBounds = bounds
                },
                onOpenHomeTarget = { _, _ -> },
                onExpandNotifications = {},
                timeOverride = "8:23",
                useLiveClock = false,
            )
        }
        rule.waitForIdle()

        // Third-party apps (F-Droid, Fennec), system apps, and Work profile subtitle are reachable.
        rule.onNodeWithContentDescription("Close").assertIsDisplayed()
        rule.onNodeWithText("Calculator").assertIsDisplayed()
        rule.onNodeWithText("F-Droid").assertIsDisplayed()
        rule.onNodeWithText("Fennec").assertIsDisplayed()
        rule.onNodeWithText("Work").assertIsDisplayed()

        // Tap the v5 outlined search pill to raise the embedded VibeKeyboard.
        rule.onNodeWithContentDescription("Search apps").performClick()
        rule.waitForIdle()

        // Type "ca" on the embedded VibeKeyboard keys.
        rule.onNodeWithContentDescription("c").performClick()
        rule.onNodeWithContentDescription("a").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Calculator").assertIsDisplayed()
        rule.onNodeWithText("Calendar").assertIsDisplayed()
        rule.onNodeWithText("Camera").assertIsDisplayed()

        // Press Enter ("Open") on the embedded VibeKeyboard -> launches top match ("Calculator").
        rule.onNodeWithContentDescription("Open").performClick()
        rule.waitForIdle()

        assertEquals("org.vibeos.calculator", launched?.packageName)
        assertNotNull("Expected captured badge bounds for top match launch", launchedBounds)
    }

    @Test
    fun emptySearchShowsPlainSentenceAndClosingResetsQueryAndKeyboard() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", user, isWork = false),
            sampleApp("com.oplus.camera", "Camera", user, isWork = false),
        )
        var latestLayerState = LauncherLayerState()
        val allAppsTriggers = mutableIntStateOf(1)

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = apps,
                homePresses = 0,
                allAppsTriggers = allAppsTriggers.intValue,
                onLaunchApp = { _, _ -> },
                onOpenHomeTarget = { _, _ -> },
                onExpandNotifications = {},
                timeOverride = "8:23",
                useLiveClock = false,
                onLayerStateChanged = { latestLayerState = it },
            )
        }
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Search apps").performClick()
        rule.waitForIdle()
        assertTrue(latestLayerState.keyboardVisible)

        rule.onNodeWithContentDescription("z").performClick()
        rule.onNodeWithContentDescription("z").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("No app called “zz”.").assertIsDisplayed()
        assertEquals("zz", latestLayerState.searchQuery)

        // Close drawer via ScreenHeader close button -> query and keyboard reset cleanly.
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()

        assertFalse(latestLayerState.drawerOpen)
        assertFalse(latestLayerState.keyboardVisible)
        assertEquals("", latestLayerState.searchQuery)

        // Re-opening All apps starts fresh with placeholder and full list.
        rule.runOnUiThread { allAppsTriggers.intValue++ }
        rule.waitForIdle()
        rule.onNodeWithText("Search apps").assertIsDisplayed()
        rule.onNodeWithText("Calculator").assertIsDisplayed()
    }

    @Test
    fun tappingEnterOnEmptySearchDoesNotLaunchFirstAppAndQueryIsReadInSemantics() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", user, isWork = false),
            sampleApp("com.oplus.camera", "Camera", user, isWork = false),
        )
        var launched: InstalledApp? = null

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = apps,
                homePresses = 0,
                allAppsTriggers = 1,
                onLaunchApp = { app, _ -> launched = app },
                onOpenHomeTarget = { _, _ -> },
                onExpandNotifications = {},
                timeOverride = "8:23",
                useLiveClock = false,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Search apps").performClick()
        rule.waitForIdle()

        // Pressing Enter when query is empty must NOT launch the first app.
        rule.onNodeWithContentDescription("Enter").performClick()
        rule.waitForIdle()
        assertNull("Enter on empty search must not launch an app", launched)

        // Typing updates the merged TalkBack description to include the typed query.
        rule.onNodeWithContentDescription("c").performClick()
        rule.onNodeWithContentDescription("a").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Search apps, ca").assertIsDisplayed()
    }

    @Test
    fun privateSpaceUnlockLockControlsAndHardwareKeysWorkCleanly() {
        val user = Process.myUserHandle()
        val privateUser = UserHandle.of(20)
        val privateState = mutableStateOf(
            PrivateSpaceState(userHandle = privateUser, isLocked = true, hideWhenLocked = false),
        )
        val lockRequests = mutableListOf<Boolean>()
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", user, isWork = false),
            sampleApp("com.example.vault", "Vault", privateUser, isWork = false, isPrivate = true),
        )

        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                AllAppsDrawerBody(
                    apps = apps,
                    query = "",
                    keyboardVisible = false,
                    onActivateSearch = {},
                    onClearQuery = {},
                    onLaunchApp = { _, _ -> },
                    onClose = {},
                    privateSpace = privateState.value,
                    onSetPrivateSpaceLocked = { lock ->
                        lockRequests.add(lock)
                        privateState.value = privateState.value.copy(isLocked = lock)
                    },
                )
            }
        }
        rule.waitForIdle()

        // While locked, Private Space apps must not leak, and Unlock requests unlock.
        rule.onAllNodesWithText("Vault").assertCountEquals(0)
        rule.onNodeWithText("Private").assertIsDisplayed()
        rule.onNodeWithText("Unlock").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false), lockRequests)

        // Once unlocked, Vault appears and Lock locks it back.
        rule.onNodeWithText("Vault").assertIsDisplayed()
        rule.onNodeWithText("Lock").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(false, true), lockRequests)
        rule.onAllNodesWithText("Vault").assertCountEquals(0)

        // When hideWhenLocked == true while locked, Private section is hidden completely.
        privateState.value = privateState.value.copy(hideWhenLocked = true)
        rule.waitForIdle()
        rule.onAllNodesWithText("Private").assertCountEquals(0)

        // Exercise hardware keyboard typing, backspace, enter, and escape.
        var query = ""
        var enterCount = 0
        var hidden = false
        var closed = false
        assertTrue(
            handleAllAppsHardwareKey(
                event = KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_C)),
                query = query,
                keyboardVisible = true,
                onQuery = { query = it },
                onEnter = { enterCount++ },
                onHideKeyboard = { hidden = true },
                onClose = { closed = true },
            ),
        )
        assertEquals("c", query)
        assertTrue(
            handleAllAppsHardwareKey(
                event = KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DEL)),
                query = query,
                keyboardVisible = true,
                onQuery = { query = it },
                onEnter = { enterCount++ },
                onHideKeyboard = { hidden = true },
                onClose = { closed = true },
            ),
        )
        assertEquals("", query)
        assertTrue(
            handleAllAppsHardwareKey(
                event = KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_ENTER)),
                query = "v",
                keyboardVisible = true,
                onQuery = { query = it },
                onEnter = { enterCount++ },
                onHideKeyboard = { hidden = true },
                onClose = { closed = true },
            ),
        )
        assertEquals(1, enterCount)
        assertTrue(
            handleAllAppsHardwareKey(
                event = KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_ESCAPE)),
                query = "",
                keyboardVisible = true,
                onQuery = { query = it },
                onEnter = { enterCount++ },
                onHideKeyboard = { hidden = true },
                onClose = { closed = true },
            ),
        )
        assertTrue(hidden)
        assertFalse(closed)
    }

    @Test
    fun slowSubSlopDragScrollsAllAppsListPullDownClosesAndPushUpOpens() {
        val user = Process.myUserHandle()
        val apps = (1..30).map { i ->
            sampleApp(
                pkg = "com.example.app$i",
                label = "App ${i.toString().padStart(2, '0')}",
                user = user,
                isWork = false,
            )
        }
        lateinit var drawer: DrawerState
        lateinit var listState: LazyListState

        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                drawer = rememberDrawerState()
                listState = rememberLazyListState()
                androidx.compose.runtime.LaunchedEffect(drawer) {
                    drawer.travelPx = 2800f
                    drawer.jumpTo(1f)
                }
                AllAppsDrawer(
                    drawer = drawer,
                    apps = apps,
                    listState = listState,
                    query = "",
                    onQuery = {},
                    keyboardVisible = false,
                    onKeyboard = {},
                    onLaunchApp = { _, _ -> },
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)

        // Slow upward drag made of 2 px sub-slop steps over 300 px must scroll the list.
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
        val scrolledPx = listState.firstVisibleItemIndex * 100 + listState.firstVisibleItemScrollOffset
        assertTrue(
            "Slow 2 px step drag must scroll AllAppsDrawer list (index=${listState.firstVisibleItemIndex}, offset=${listState.firstVisibleItemScrollOffset})",
            scrolledPx > 100,
        )
        assertEquals(1f, drawer.progress, 0.001f)

        // Slow downward drag returns to the top of the list.
        rule.onRoot().performTouchInput {
            val x = centerX
            var y = 1200f
            down(Offset(x, y))
            repeat(200) {
                y += 2f
                advanceEventTime(16L)
                moveTo(Offset(x, y))
            }
            up()
        }
        rule.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)

        // Pull down at the top of the list past halfway closes the drawer.
        rule.onRoot().performTouchInput {
            val x = centerX
            var y = 800f
            down(Offset(x, y))
            repeat(400) {
                y += 4f
                moveTo(Offset(x, y))
            }
            up()
        }
        rule.waitForIdle()
        assertEquals("Pulling down at top of list must close the drawer", 0f, drawer.progress, 0.001f)

        // Push up while partially open finishes opening and hands remaining travel to the list.
        rule.runOnUiThread { drawer.jumpTo(0.4f) }
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            val x = centerX
            var y = 2400f
            down(Offset(x, y))
            repeat(500) {
                y -= 4f
                moveTo(Offset(x, y))
            }
            up()
        }
        rule.waitForIdle()
        assertEquals("Pushing up while opening must finish opening the drawer", 1f, drawer.progress, 0.001f)
        assertTrue(
            "Remaining upward drag past fully open must scroll the list",
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0,
        )
    }

    @Test
    fun tappingEmptyAreaOfOpenAllAppsDrawerDoesNotInvokeHomeHandlers() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", user, isWork = false),
        )
        var homeClicks = 0
        var homeLongClicks = 0

        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                val drawer = rememberDrawerState()
                val listState = rememberLazyListState()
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
                    AllAppsDrawer(
                        drawer = drawer,
                        apps = apps,
                        listState = listState,
                        query = "",
                        onQuery = {},
                        keyboardVisible = false,
                        onKeyboard = {},
                        onLaunchApp = { _, _ -> },
                        onClose = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onRoot().performTouchInput { click(Offset(centerX, 2200f)) }
        rule.onRoot().performTouchInput { longClick(Offset(centerX, 2200f)) }
        rule.waitForIdle()

        assertEquals("Tap on open AllAppsDrawer must not reach Home click handler", 0, homeClicks)
        assertEquals("Long-press on open AllAppsDrawer must not reach Home long-click handler", 0, homeLongClicks)
    }

    private fun sampleApp(
        pkg: String,
        label: String,
        user: UserHandle,
        isWork: Boolean,
        isPrivate: Boolean = false,
    ): InstalledApp = InstalledApp(
        componentName = ComponentName(pkg, ".MainActivity"),
        userHandle = user,
        userSerialNumber = when {
            isPrivate -> 20L
            isWork -> 10L
            else -> 0L
        },
        label = label,
        tool = LauncherCatalogSpec.resolveTool(pkg),
        monogram = LauncherCatalogSpec.monogramChar(label),
        isWorkProfile = isWork,
        isPrivateProfile = isPrivate,
    )
}
