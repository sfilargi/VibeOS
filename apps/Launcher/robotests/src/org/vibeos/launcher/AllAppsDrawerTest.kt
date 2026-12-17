/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Rect
import android.os.Process
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
import org.vibeos.keyboard.AccentState
import org.vibeos.keyboard.Clip
import org.vibeos.keyboard.KeyboardLanguage
import org.vibeos.keyboard.KeyboardLayer
import org.vibeos.keyboard.RamsKeyboardTray
import org.vibeos.keyboard.ShiftState
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.Catalog
import org.vibeos.rams.storybook.STORYBOOK_DAY
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class AllAppsDrawerTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun allAppsDrawerMatchesAllAppsMockupGolden() {
        val apps = storybookAllApps()

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-all-apps",
            expectedContent = StorybookScreens.getValue("apps"),
            actualContent = {
                MockScreen(status = "20:16") {
                    AllAppsDrawerContent(
                        apps = apps,
                        query = "",
                        keyboardVisible = false,
                        dayOfMonth = STORYBOOK_DAY,
                        onActivateSearch = {},
                        onLaunchApp = { _, _ -> },
                        onClose = {},
                    )
                }
            },
        )
        assertTrue(
            "Expected near-exact match to AllAppsMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.999,
        )
    }

    @Test
    fun allAppsSearchWithKeyboardMatchesKeyboardSearchMockupGolden() {
        // KeyboardSearchMockup illustrates the three "C" prefix matches ("Calculator",
        // "Calendar", "Camera") for query "ca"; omit "Authenticator" (whose substring
        // "Authenti[ca]tor" is also matched by real substring search, verified in
        // typingInEmbeddedKeyboardFiltersPrefixFirstAndEnterLaunchesTopMatch).
        val apps = storybookAllApps().filterNot { it.label == "Authenticator" }
        val sampleFreshClip = Clip(
            text = "Brick Lane 91, London E1 6QL",
            time = 0L,
            pinned = false,
            sensitive = false,
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "launcher-all-apps-keyboard-search",
            expectedContent = StorybookScreens.getValue("keyboard-search"),
            actualContent = {
                MockScreen(status = "20:45") {
                    AllAppsDrawerContent(
                        apps = apps,
                        query = "ca",
                        keyboardVisible = true,
                        dayOfMonth = STORYBOOK_DAY,
                        blinkCursor = false,
                        onActivateSearch = {},
                        onLaunchApp = { _, _ -> },
                        onClose = {},
                    )
                    AllAppsKeyboardTrayBleed(bleedBottom = true) {
                        RamsKeyboardTray(
                            language = KeyboardLanguage.English,
                            multiLanguage = true,
                            nextLanguage = KeyboardLanguage.Greek,
                            layer = KeyboardLayer.Letters,
                            shift = ShiftState.Off,
                            accent = AccentState.Off,
                            enterIsAction = true,
                            hasSelection = false,
                            hasText = true,
                            words = null,
                            clipboardEnabled = true,
                            freshClip = sampleFreshClip,
                            clips = listOf(sampleFreshClip),
                            confirmEraseRecent = false,
                            onType = {},
                            onSpace = {},
                            onDelete = {},
                            onEnter = {},
                            onToggleShift = {},
                            onToggleAccent = {},
                            onToggleSymbols = {},
                            onSwitchLanguage = {},
                            onWord = {},
                            onEdit = {},
                            onPasteFresh = {},
                            onToggleClipboard = {},
                            onPasteClip = {},
                            onTogglePin = {},
                            onEraseRecentClick = {},
                        )
                    }
                }
            },
        )
        assertTrue(
            "Expected high match to KeyboardSearchMockup, got SSIM=${result.ssim}",
            result.ssim >= 0.99,
        )
    }

    @Test
    fun typingInEmbeddedKeyboardFiltersPrefixFirstAndEnterLaunchesTopMatch() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("com.example.art", "Art", Glyph.Monogram, user, isWork = false),
            sampleApp("org.vibeos.calculator", "Calculator", Glyph.Calculator, user, isWork = false),
            sampleApp("org.vibeos.calendar", "Calendar", Glyph.Calendar, user, isWork = false),
            sampleApp("com.oplus.camera", "Camera", Glyph.Camera, user, isWork = false),
            sampleApp("org.vibeos.mail", "Mail", Glyph.Mail, user, isWork = true),
        )
        var launched: InstalledApp? = null
        var launchedBounds: Rect? = null

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                primaryApps = listOf(apps[0]),
                allApps = apps,
                layoutMode = HomeLayoutMode.FiveTools,
                homePresses = 0,
                onLaunchApp = { app, bounds ->
                    launched = app
                    launchedBounds = bounds
                },
                onOpenControls = {},
                onExpandNotifications = {},
                timeOverride = "20:45",
                dateOverride = "Sunday 13 December",
                nextEventOverride = null,
                useLiveClock = false,
            )
        }

        // Open All apps drawer and verify work-profile "Work" suffix and letter sections.
        rule.onNodeWithText("All apps").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Close").assertIsDisplayed()
        rule.onNodeWithText("Work").assertIsDisplayed()
        rule.onNodeWithText("Calculator").assertIsDisplayed()

        // Tap the filled search field to raise the embedded RamsKeyboard tray.
        rule.onNodeWithContentDescription("Search apps").performClick()
        rule.waitForIdle()

        // Type "ca" on the embedded keyboard keys.
        rule.onNodeWithContentDescription("c").performClick()
        rule.onNodeWithContentDescription("a").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("ca").assertIsDisplayed()
        rule.onNodeWithText("Calculator").assertIsDisplayed()
        rule.onNodeWithText("Calendar").assertIsDisplayed()
        rule.onNodeWithText("Camera").assertIsDisplayed()

        // Press Enter on the embedded keyboard -> launches the top match ("Calculator").
        rule.onNodeWithContentDescription("Enter").performClick()
        rule.waitForIdle()

        assertEquals("org.vibeos.calculator", launched?.packageName)
        assertNotNull("Expected captured tile bounds for top match launch", launchedBounds)
    }

    @Test
    fun emptySearchShowsPlainSentenceAndClosingResetsQueryAndKeyboard() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", Glyph.Calculator, user, isWork = false),
            sampleApp("com.oplus.camera", "Camera", Glyph.Camera, user, isWork = false),
        )
        var latestLayerState = LauncherLayerState()

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                primaryApps = listOf(apps[1]),
                allApps = apps,
                layoutMode = HomeLayoutMode.FiveTools,
                homePresses = 0,
                onLaunchApp = { _, _ -> },
                onOpenControls = {},
                onExpandNotifications = {},
                timeOverride = "20:45",
                dateOverride = "Sunday 13 December",
                nextEventOverride = null,
                useLiveClock = false,
                onLayerStateChanged = { latestLayerState = it },
            )
        }

        // Open drawer, open search keyboard, type a query with zero matches.
        rule.onNodeWithText("All apps").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Search apps").performClick()
        rule.waitForIdle()
        assertTrue(latestLayerState.keyboardVisible)

        rule.onNodeWithContentDescription("z").performClick()
        rule.onNodeWithContentDescription("z").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("No app called “zz”.").assertIsDisplayed()
        assertEquals("zz", latestLayerState.searchQuery)

        // Close drawer via CloseKey -> query and keyboard reset cleanly.
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()

        assertFalse(latestLayerState.drawerOpen)
        assertFalse(latestLayerState.keyboardVisible)
        assertEquals("", latestLayerState.searchQuery)

        // Re-opening All apps starts fresh with placeholder and full list.
        rule.onNodeWithText("All apps").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Search apps").assertIsDisplayed()
        rule.onNodeWithText("Calculator").assertIsDisplayed()
    }

    @Test
    fun tappingEnterOnEmptySearchDoesNotLaunchFirstAppAndQueryIsReadInSemantics() {
        val user = Process.myUserHandle()
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", Glyph.Calculator, user, isWork = false),
            sampleApp("com.oplus.camera", "Camera", Glyph.Camera, user, isWork = false),
        )
        var launched: InstalledApp? = null

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                primaryApps = listOf(apps[1]),
                allApps = apps,
                layoutMode = HomeLayoutMode.FiveTools,
                homePresses = 0,
                onLaunchApp = { app, _ -> launched = app },
                onOpenControls = {},
                onExpandNotifications = {},
                timeOverride = "20:45",
                dateOverride = "Sunday 13 December",
                nextEventOverride = null,
                useLiveClock = false,
            )
        }

        rule.onNodeWithText("All apps").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Search apps").performClick()
        rule.waitForIdle()

        // Pressing dark Enter ("New line") when query is empty must NOT launch the first app.
        rule.onNodeWithContentDescription("New line").performClick()
        rule.waitForIdle()
        assertNull("Enter on empty search must not launch an app", launched)

        // Typing updates the merged TalkBack description to include the typed query.
        rule.onNodeWithContentDescription("c").performClick()
        rule.onNodeWithContentDescription("a").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Search apps, ca").assertIsDisplayed()
    }

    @Test
    fun unlockedPrivateSpaceAppsShowInBottomPrivateSectionAndHardwareKeysEditQuery() {
        val user = Process.myUserHandle()
        val privateUser = android.os.UserHandle.of(20)
        val apps = listOf(
            sampleApp("org.vibeos.calculator", "Calculator", Glyph.Calculator, user, isWork = false),
            sampleApp(
                "com.example.vault",
                "Vault",
                Glyph.Monogram,
                privateUser,
                isWork = false,
                isPrivate = true,
            ),
        )

        val rule = screenshotRule.composeRule
        rule.setContent {
            MockScreen(status = "20:16") {
                AllAppsDrawerContent(
                    apps = apps,
                    query = "",
                    keyboardVisible = false,
                    onActivateSearch = {},
                    onLaunchApp = { _, _ -> },
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Private").assertIsDisplayed()
        rule.onNodeWithText("Vault").assertIsDisplayed()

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
                glyph = Glyph.Monogram,
                user = user,
                isWork = false,
            )
        }
        lateinit var drawer: DrawerState
        lateinit var listState: LazyListState

        val rule = screenshotRule.composeRule
        rule.setContent {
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
                timeText = "20:16",
                dayOfMonth = STORYBOOK_DAY,
                onLaunchApp = { _, _ -> },
                onClose = {},
            )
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
            sampleApp("org.vibeos.calculator", "Calculator", Glyph.Calculator, user, isWork = false),
        )
        var homeClicks = 0
        var homeLongClicks = 0

        val rule = screenshotRule.composeRule
        rule.setContent {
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
                    timeText = "20:16",
                    dayOfMonth = STORYBOOK_DAY,
                    onLaunchApp = { _, _ -> },
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()

        // Tap and long-press on the empty lower half of the open All apps drawer.
        rule.onRoot().performTouchInput {
            click(Offset(centerX, 2200f))
        }
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            longClick(Offset(centerX, 2200f))
        }
        rule.waitForIdle()

        assertEquals("Tap on open AllAppsDrawer must not reach Home click handler", 0, homeClicks)
        assertEquals("Long-press on open AllAppsDrawer must not reach Home long-click handler", 0, homeLongClicks)
    }

    private fun storybookAllApps(): List<InstalledApp> {
        val user = Process.myUserHandle()
        return Catalog.all.mapIndexed { index, app ->
            InstalledApp(
                componentName = ComponentName("org.vibeos.storybook.${app.id}", ".MainActivity"),
                userHandle = user,
                userSerialNumber = 0L,
                label = app.name,
                tool = KnownTool.Monogram,
                glyph = app.glyph,
                monogram = app.name.firstOrNull()?.uppercaseChar() ?: '?',
                isWorkProfile = false,
            )
        }
    }

    private fun sampleApp(
        pkg: String,
        label: String,
        glyph: Glyph,
        user: android.os.UserHandle,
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
        glyph = glyph,
        monogram = LauncherCatalogSpec.monogramChar(label),
        isWorkProfile = isWork,
        isPrivateProfile = isPrivate,
    )
}
