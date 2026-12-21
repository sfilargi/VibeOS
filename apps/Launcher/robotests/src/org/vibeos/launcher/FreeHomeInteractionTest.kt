/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.runtime.mutableIntStateOf
import org.vibeos.launcher.search.HomeSearchCatalog
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.search.ContactSearchResult
import org.vibeos.launcher.search.HomeSearchScreen
import org.vibeos.launcher.search.HomeSearchSpec
import org.vibeos.launcher.search.SettingsSearchResult
import org.vibeos.launcher.widgets.WidgetPickerScreen
import org.vibeos.launcher.widgets.WidgetProviderItem
import org.vibeos.launcher.workspace.ActiveHomeDrag
import org.vibeos.launcher.workspace.DragHoverTarget
import org.vibeos.launcher.workspace.ExternalDragBridge
import org.vibeos.launcher.workspace.FolderOverlay
import org.vibeos.launcher.workspace.HomeOptionsOverlay
import org.vibeos.launcher.workspace.WorkspaceConstants
import org.vibeos.launcher.workspace.WorkspaceGridEngine
import org.vibeos.launcher.workspace.WorkspaceHomeScreen
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Robolectric UI tests and visual review captures for the VibeOS v5.1 free-placement home screen:
 * icons + fixed bottom dock + floating search pill, drag-and-drop with Remove/App info drop
 * targets, folder create/rename/dissolve, widget picker + placement + resize, home options,
 * and universal on-device search (apps, contacts, settings).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FreeHomeInteractionTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun sampleInstalledApps(): List<InstalledApp> {
        val user = Process.myUserHandle()
        val entries = listOf(
            Triple("org.vibeos.phone", ".PhoneActivity", "Phone"),
            Triple("org.vibeos.messages", ".MessagesActivity", "Messages"),
            Triple("org.vibeos.mail", ".MailActivity", "Mail"),
            Triple("org.vibeos.people", ".PeopleActivity", "Contacts"),
            Triple("org.vibeos.camera", ".CameraActivity", "Camera"),
            Triple("org.vibeos.photos", ".PhotosActivity", "Photos"),
            Triple("org.vibeos.listen", ".ListenActivity", "Listen"),
            Triple("org.vibeos.calendar", ".CalendarActivity", "Calendar"),
            Triple("org.vibeos.calculator", ".CalculatorActivity", "Calculator"),
            Triple("org.vibeos.notes", ".NotesActivity", "Notes"),
            Triple("org.vibeos.clock", ".ClockActivity", "Clock"),
            Triple("org.vibeos.files", ".FilesActivity", "Files"),
            Triple("org.vibeos.settings", ".SettingsActivity", "Settings"),
            Triple("org.mozilla.fennec_fdroid", ".App", "Fennec"),
        )
        return entries.map { (pkg, cls, label) ->
            InstalledApp(
                componentName = ComponentName(pkg, cls),
                userHandle = user,
                userSerialNumber = 0L,
                label = label,
                tool = LauncherCatalogSpec.resolveTool(pkg),
                monogram = LauncherCatalogSpec.monogramChar(label),
                isWorkProfile = false,
            )
        }.sortedBy { it.label }
    }

    private fun seededWorkspace() = TestWorkspaces.withPageApps(
        sampleInstalledApps().map { it.toSpec() },
    )

    @Test
    fun homeShowsIconsDockAndSearchBarAndLongPressEmptyOpensOptions() {
        val workspace = seededWorkspace()
        var launchedApp: WorkspaceItem.App? = null
        var searchOpened = false
        var optionsOpened = false

        val bmp = screenshotRule.captureV5Screen(name = "FreeHome_Default") {
            WorkspaceHomeScreen(
                workspace = workspace,
                onLaunchApp = { app, _ -> launchedApp = app },
                onOpenFolder = {},
                onOpenAppInfo = {},
                onMoveItem = { _, _, _, _, _, _ -> },
                onRemoveItem = {},
                onResizeWidget = { _, _, _, _, _ -> },
                onOpenHomeOptions = { optionsOpened = true },
                onOpenSearch = { searchOpened = true },
            )
        }
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
        assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Mail").assertIsDisplayed().performClick()
        assertEquals("Mail", launchedApp?.title)

        // Dock icon (no text label, accessible via contentDescription).
        rule.onNodeWithContentDescription("Phone").assertIsDisplayed().performClick()
        assertEquals("Phone", launchedApp?.title)

        // Bottom floating search bar.
        rule.onNodeWithContentDescription("Search apps, contacts, settings").assertIsDisplayed().performClick()
        assertTrue(searchOpened)

        // Long-press empty space on row 4 -> opens Home options.
        rule.onNodeWithContentDescription("Home screen page 1").performTouchInput {
            longClick(Offset(centerX, height * 0.88f))
        }
        rule.waitForIdle()
        assertTrue("Long-press on empty workspace must open Home options", optionsOpened)
    }

    @Test
    fun dockIconsSitUnderTheHomeColumnsAsLauncher3sHotseatDoes() {
        val workspace = seededWorkspace()
        screenshotRule.captureV5Screen(name = "FreeHome_DockAligned") {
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
        val rule = screenshotRule.composeRule
        fun centerX(node: androidx.compose.ui.test.SemanticsNodeInteraction) =
            node.fetchSemanticsNode().boundsInRoot.center.x
        // Page 0 starts Mail (column 0), Contacts (column 1); the dock starts Phone, Messages.
        assertEquals(centerX(rule.onNodeWithText("Mail")), centerX(rule.onNodeWithContentDescription("Phone")), 1f)
        assertEquals(centerX(rule.onNodeWithText("Contacts")), centerX(rule.onNodeWithContentDescription("Messages")), 1f)
    }

    @Test
    fun dragInProgressShowsDropTargetsAndCapturesScreenshot() {
        val workspace = seededWorkspace()
        val mail = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val activeDrag = ActiveHomeDrag(
            item = mail,
            pointerInRoot = Offset(620f, 840f),
            hoverTarget = DragHoverTarget.DesktopCell(screen = 0, cellX = 2, cellY = 2, mergeFolder = false),
        )

        val bmp = screenshotRule.captureV5Screen(name = "FreeHome_DragDropTargets") {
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
                externalDrag = activeDrag,
            )
        }
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)

        val rule = screenshotRule.composeRule
        rule.onNodeWithContentDescription("Remove").assertIsDisplayed()
        rule.onNodeWithContentDescription("App info").assertIsDisplayed()
    }

    /**
     * Launcher3 `SecondaryDropTarget`: "Uninstall" is offered only for apps that can be
     * uninstalled, and dropping a drawer drag on it starts the uninstall for that app.
     */
    @Test
    fun uninstallTargetShownOnlyForUninstallableAppsAndDropStartsUninstall() {
        val apps = sampleInstalledApps()
        val fennec = apps.first { it.packageName == "org.mozilla.fennec_fdroid" }
        val mail = apps.first { it.packageName == "org.vibeos.mail" }
        val bridge = ExternalDragBridge()
        var uninstalled: WorkspaceItem.App? = null
        var appInfoOpened = false
        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                WorkspaceHomeScreen(
                    workspace = seededWorkspace(),
                    onLaunchApp = { _, _ -> },
                    onOpenFolder = {},
                    onOpenAppInfo = { appInfoOpened = true },
                    canUninstall = { it.packageName == fennec.packageName },
                    onUninstallApp = { uninstalled = it },
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = {},
                    externalDragBridge = bridge,
                )
            }
        }

        // A built-in app: Remove/Cancel only, no Uninstall.
        rule.runOnIdle { bridge.start(mail, Offset(620f, 1400f)) }
        rule.onNodeWithContentDescription("Cancel").assertIsDisplayed()
        rule.onNodeWithContentDescription("Uninstall").assertDoesNotExist()
        rule.runOnIdle { bridge.cancel() }
        rule.waitForIdle()

        // A user-installed app: Uninstall appears; dropping on it uninstalls that app.
        val start = Offset(620f, 1400f)
        rule.runOnIdle { bridge.start(fennec, start) }
        val pill = rule.onNodeWithContentDescription("Uninstall")
        pill.assertIsDisplayed()
        val target = pill.fetchSemanticsNode().boundsInRoot.center
        rule.runOnIdle { bridge.moveBy(target - start) }
        rule.runOnIdle { bridge.end() }
        rule.waitForIdle()
        assertEquals(fennec.packageName, uninstalled?.packageName)
        assertTrue(!appInfoOpened)
        rule.onNodeWithContentDescription("Uninstall").assertDoesNotExist()
    }

    /**
     * Owner 2026-12-20: a pill's halo dimmed the right end of the Remove pill next to it. With
     * every halo 2 dp max, each drop target pill's outline is equally bright at both ends.
     */
    @Test
    fun dropTargetPillsAreNotDimmedByTheirNeighboursHalo() {
        val workspace = seededWorkspace()
        val mail = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                WorkspaceHomeScreen(
                    workspace = workspace,
                    onLaunchApp = { _, _ -> },
                    onOpenFolder = {},
                    onOpenAppInfo = {},
                    canUninstall = { true },
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = {},
                    externalDrag = ActiveHomeDrag(item = mail, pointerInRoot = Offset(620f, 1400f)),
                )
            }
        }
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        for (label in listOf("Remove", "Uninstall", "App info")) {
            val pill = rule.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
            val y = pill.center.y.toInt()
            fun brightest(x0: Int, x1: Int): Float =
                (x0 until x1).maxOf { x -> pixels[x, y].let { it.red + it.green + it.blue } }
            val band = 8
            val left = brightest(pill.left.toInt(), pill.left.toInt() + band)
            val right = brightest(pill.right.toInt() - band, pill.right.toInt())
            assertTrue("$label outline missing on the left ($left)", left > 1.5f)
            assertEquals("$label outline dimmed by a neighbouring halo", left, right, 0.03f)
        }
    }

    @Test
    fun folderOverlayDisplaysRenameAndDissolveOnRemove() {
        var workspace = seededWorkspace()
        val mail = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val notes = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }
        val calendar = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Calendar" }
        workspace = WorkspaceGridEngine.createFolder(workspace, mail.id, notes.id, title = "Productivity")
        val folder0 = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().single()
        workspace = WorkspaceGridEngine.moveItem(
            state = workspace,
            itemId = calendar.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = folder0.cellX,
            targetY = folder0.cellY,
            allowFolderMerge = true,
        )
        val stateHolder = mutableStateOf(workspace)
        var openFolderId by mutableStateOf<Long?>(folder0.id)

        val bmp = screenshotRule.captureV5Screen(name = "FreeHome_FolderOpen") {
            val current = stateHolder.value
            WorkspaceHomeScreen(
                workspace = current,
                onLaunchApp = { _, _ -> },
                onOpenFolder = { openFolderId = it.id },
                onOpenAppInfo = {},
                onMoveItem = { _, _, _, _, _, _ -> },
                onRemoveItem = {},
                onResizeWidget = { _, _, _, _, _ -> },
                onOpenHomeOptions = {},
                onOpenSearch = {},
            )
            val openFolder = openFolderId?.let { current.findItem(it) as? WorkspaceItem.Folder }
            if (openFolder != null) {
                FolderOverlay(
                    folder = openFolder,
                    onLaunchApp = { _, _ -> },
                    onRenameFolder = { id, title ->
                        stateHolder.value = WorkspaceGridEngine.renameFolder(stateHolder.value, id, title)
                    },
                    onStartDragFromFolder = { _, _ -> },
                    onRemoveFromFolder = { fId, appId ->
                        stateHolder.value = WorkspaceGridEngine.removeFromFolder(stateHolder.value, fId, appId)
                    },
                    onDismiss = { openFolderId = null },
                )
            }
        }
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)

        val rule = screenshotRule.composeRule
        rule.onNodeWithContentDescription("Rename folder Productivity").assertIsDisplayed()
        rule.onNodeWithContentDescription("Rename folder").performClick()
        rule.waitForIdle()
        // Remove two items -> folder dissolves cleanly when 1 remains.
        rule.onNodeWithContentDescription("Remove Calendar from folder").performClick()
        rule.waitForIdle()
        assertNotNull(stateHolder.value.findItem(folder0.id))
        rule.onNodeWithContentDescription("Remove Notes from folder").performClick()
        rule.waitForIdle()
        assertNull("Folder must dissolve when only 1 app remains", stateHolder.value.findItem(folder0.id))
    }

    @Test
    fun widgetPickerAddsWidgetWithFakeProviderAndHomeDisplaysWidget() {
        val fakeProviders = listOf(
            WidgetProviderItem(
                provider = ComponentName("org.vibeos.clock", ".AnalogClockWidget"),
                appLabel = "Clock",
                widgetLabel = "World clock",
                description = "Current time in selected cities",
                spanX = 4,
                spanY = 2,
                minSpanX = 2,
                minSpanY = 1,
            ),
            WidgetProviderItem(
                provider = ComponentName("org.vibeos.calendar", ".AgendaWidget"),
                appLabel = "Calendar",
                widgetLabel = "Upcoming events",
                description = "Next commitments from your calendar",
                spanX = 4,
                spanY = 2,
                minSpanX = 2,
                minSpanY = 2,
            ),
            WidgetProviderItem(
                provider = ComponentName("org.vibeos.notes", ".QuickNoteWidget"),
                appLabel = "Notes",
                widgetLabel = "Pinned note",
                description = "Keep one note on Home",
                spanX = 2,
                spanY = 2,
                minSpanX = 2,
                minSpanY = 1,
            ),
        )
        var picked: WidgetProviderItem? = null

        val pickerBmp = screenshotRule.captureV5Screen(name = "FreeHome_WidgetPicker") {
            WidgetPickerScreen(
                providers = fakeProviders,
                onSelectWidget = { picked = it },
                onClose = {},
            )
        }
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, pickerBmp.width)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("World clock").assertIsDisplayed().performClick()
        assertEquals("org.vibeos.clock", picked?.provider?.packageName)

        // Place the picked widget onto the workspace and verify rendering + resize overlay.
        val withWidget = WorkspaceGridEngine.addWidget(
            state = seededWorkspace(),
            appWidgetId = 501,
            providerPackage = picked!!.provider.packageName,
            providerClass = picked!!.provider.className,
            label = picked!!.widgetLabel,
            spanX = picked!!.spanX,
            spanY = picked!!.spanY,
            minSpanX = picked!!.minSpanX,
            minSpanY = picked!!.minSpanY,
            preferredScreen = 0,
            preferredX = 0,
            preferredY = 3,
        )
        val placedWidget = withWidget.desktopItems(0).filterIsInstance<WorkspaceItem.Widget>().single()
        assertEquals(3, placedWidget.cellY)

        val widgetBmp = screenshotRule.captureV5Screen(name = "FreeHome_WidgetPlaced") {
            WorkspaceHomeScreen(
                workspace = withWidget,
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
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, widgetBmp.width)
        rule.onNodeWithText("World clock").assertIsDisplayed()
    }

    @Test
    fun homeOptionsOverlayTriggersWidgetsAndWallpaper() {
        var widgetsClicked = false
        var wallpaperClicked = false

        val bmp = screenshotRule.captureV5Screen(name = "FreeHome_HomeOptions") {
            WorkspaceHomeScreen(
                workspace = seededWorkspace(),
                onLaunchApp = { _, _ -> },
                onOpenFolder = {},
                onOpenAppInfo = {},
                onMoveItem = { _, _, _, _, _, _ -> },
                onRemoveItem = {},
                onResizeWidget = { _, _, _, _, _ -> },
                onOpenHomeOptions = {},
                onOpenSearch = {},
            )
            HomeOptionsOverlay(
                onOpenWidgets = { widgetsClicked = true },
                onOpenWallpaper = { wallpaperClicked = true },
                onDismiss = {},
            )
        }
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Widgets").assertIsDisplayed().performClick()
        assertTrue(widgetsClicked)
        rule.onNodeWithText("Wallpaper").assertIsDisplayed().performClick()
        assertTrue(wallpaperClicked)
    }

    @Test
    fun universalSearchReturnsAppsContactsAndSettingsAndLaunchesEach() {
        val apps = sampleInstalledApps()
        val contacts = listOf(
            ContactSearchResult("1", "Camille Laurent", "Mobile · 555-0142", "555-0142", "content://contacts/1"),
            ContactSearchResult("2", "Marcus Chen", "Work · 555-0188", "555-0188", "content://contacts/2"),
        )
        val settings = HomeSearchSpec.defaultSettingsPages() + SettingsSearchResult(
            id = "idx:camera-gesture",
            title = "Camera quick launch",
            subtitle = "Press power button twice for camera",
            keywords = "camera gesture",
            intentAction = "android.settings.GESTURE_SETTINGS",
        )
        var launchedApp: InstalledApp? = null
        var calledContact: ContactSearchResult? = null
        var openedSetting: SettingsSearchResult? = null

        val bmp = screenshotRule.captureV5Screen(name = "FreeHome_SearchResults") {
            HomeSearchScreen(
                apps = apps,
                contacts = contacts,
                settingsPages = settings,
                onLaunchApp = { app, _ -> launchedApp = app },
                onCallContact = { calledContact = it },
                onMessageContact = {},
                onOpenContact = {},
                onOpenSetting = { openedSetting = it },
                onClose = {},
                initialQuery = "cam",
                initialKeyboardVisible = false,
            )
        }
        assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Apps").assertIsDisplayed()
        rule.onNodeWithText("Contacts").assertIsDisplayed()
        rule.onNodeWithText("Settings").assertIsDisplayed()

        rule.onNodeWithText("Camera").assertIsDisplayed().performClick()
        assertEquals("org.vibeos.camera", launchedApp?.packageName)

        rule.onNodeWithContentDescription("Call Camille Laurent").assertIsDisplayed().performClick()
        assertEquals("Camille Laurent", calledContact?.name)

        rule.onNodeWithText("Camera quick launch").assertIsDisplayed().performClick()
        assertEquals("android.settings.GESTURE_SETTINGS", openedSetting?.intentAction)
    }

    @Test
    fun longPressAppInDrawerClosesDrawerAndPlacesAppOnHome() {
        val apps = sampleInstalledApps()
        val workspaceState = mutableStateOf(seededWorkspace())
        val allAppsTriggers = mutableIntStateOf(1)
        var latestLayer = LauncherLayerState()

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = apps,
                homePresses = 0,
                allAppsTriggers = allAppsTriggers.intValue,
                workspace = workspaceState.value,
                onLaunchApp = { _, _ -> },
                onDropDrawerApp = { app, container, screen, x, y, merge ->
                    workspaceState.value = WorkspaceGridEngine.addApp(
                        state = workspaceState.value,
                        app = app.toSpec(),
                        targetContainer = container,
                        preferredScreen = screen,
                        preferredX = x,
                        preferredY = y,
                        allowFolderMerge = merge,
                    )
                },
                onExpandNotifications = {},
                onLayerStateChanged = { latestLayer = it },
            )
        }
        rule.waitForIdle()
        assertTrue(latestLayer.drawerOpen)

        // Long-press and drag Fennec from AllAppsDrawer onto Home grid -> drawer closes and Fennec is added.
        rule.onNodeWithText("Fennec").assertIsDisplayed().performTouchInput {
            down(center)
            advanceEventTime(700L)
            moveBy(Offset(0f, -300f))
            advanceEventTime(100L)
            up()
        }
        rule.waitForIdle()

        assertTrue(
            "Expected Fennec to be added to workspace after drag from AllAppsDrawer",
            workspaceState.value.items.any { it is WorkspaceItem.App && it.packageName == "org.mozilla.fennec_fdroid" },
        )
    }

    /**
     * Owner 2026-12-19: dragging StavMail (far down the drawer) to Home did nothing: closing the
     * drawer scrolled it back to the top and disposed the dragged row, which owned the gesture.
     * The drag layer in LauncherRoot owns it now (Launcher3 DragLayer), and the drawer still
     * resets when the drag starts (Launcher.onStateSetEnd resets the apps view).
     */
    @Test
    fun appFarDownTheDrawerCanBeDraggedToHome() {
        val user = Process.myUserHandle()
        val filler = (1..30).map { i ->
            val label = "Filler %02d".format(i)
            InstalledApp(
                componentName = ComponentName("org.example.filler$i", ".Main"),
                userHandle = user,
                userSerialNumber = 0L,
                label = label,
                tool = LauncherCatalogSpec.resolveTool("org.example.filler$i"),
                monogram = LauncherCatalogSpec.monogramChar(label),
                isWorkProfile = false,
            )
        }
        val last = InstalledApp(
            componentName = ComponentName("com.stavmail.mail", ".MainActivity"),
            userHandle = user,
            userSerialNumber = 0L,
            label = "StavMail",
            tool = LauncherCatalogSpec.resolveTool("com.stavmail.mail"),
            monogram = LauncherCatalogSpec.monogramChar("StavMail"),
            isWorkProfile = false,
        )
        val apps = (sampleInstalledApps() + filler + last).sortedBy { it.label }
        val workspaceState = mutableStateOf(seededWorkspace())
        val allAppsTriggers = mutableIntStateOf(1)
        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = apps,
                homePresses = 0,
                allAppsTriggers = allAppsTriggers.intValue,
                workspace = workspaceState.value,
                onLaunchApp = { _, _ -> },
                onDropDrawerApp = { app, container, screen, x, y, merge ->
                    workspaceState.value = WorkspaceGridEngine.addApp(
                        state = workspaceState.value,
                        app = app.toSpec(),
                        targetContainer = container,
                        preferredScreen = screen,
                        preferredX = x,
                        preferredY = y,
                        allowFolderMerge = merge,
                    )
                },
                onExpandNotifications = {},
            )
        }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("StavMail"))
        rule.waitForIdle()

        rule.onNodeWithText("StavMail").assertIsDisplayed().performTouchInput {
            down(center)
            advanceEventTime(700L)
            moveBy(Offset(0f, -300f))
            advanceEventTime(100L)
            up()
        }
        rule.waitForIdle()

        assertTrue(
            "Expected StavMail to be added to the workspace after a drag from the bottom of the drawer",
            workspaceState.value.items.any { it is WorkspaceItem.App && it.packageName == "com.stavmail.mail" },
        )

        // The drawer reset when the drag started: opened again, it shows the top of the list.
        allAppsTriggers.intValue++
        rule.waitForIdle()
        rule.onNodeWithText(apps.first().label).assertIsDisplayed()
    }

    @Test
    fun launcherRootOpensSearchFromHomeBottomBarAndHomePressResetsIt() {
        val apps = sampleInstalledApps()
        val homePresses = mutableIntStateOf(0)
        var latestLayer = LauncherLayerState()
        val fakeCatalog = HomeSearchCatalog(
            contacts = listOf(
                ContactSearchResult("1", "Camille Laurent", "Mobile · 555-0142", "555-0142"),
            ),
            settings = HomeSearchSpec.defaultSettingsPages(),
        )

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = apps,
                homePresses = homePresses.intValue,
                workspace = seededWorkspace(),
                onLaunchApp = { _, _ -> },
                onExpandNotifications = {},
                searchCatalogOverride = fakeCatalog,
                onLayerStateChanged = { latestLayer = it },
            )
        }
        rule.waitForIdle()
        assertTrue(latestLayer.isAtHome)

        // Open universal search from the bottom floating search pill on Home.
        rule.onNodeWithContentDescription("Search apps, contacts, settings").performClick()
        rule.waitForIdle()
        assertTrue(latestLayer.searchOpen)
        rule.onNodeWithText("Search").assertIsDisplayed()

        // HOME press resets Search cleanly back to Home.
        rule.runOnUiThread { homePresses.intValue++ }
        rule.waitForIdle()
        assertTrue(latestLayer.isAtHome)
    }
}
