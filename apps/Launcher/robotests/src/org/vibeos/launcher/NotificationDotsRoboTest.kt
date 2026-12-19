/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.content.Context
import android.os.Process
import android.provider.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.vibeos.launcher.notifications.DotNotificationRecord
import org.vibeos.launcher.notifications.NotificationDotController
import org.vibeos.launcher.notifications.NotificationDotFilter
import org.vibeos.launcher.notifications.NotificationDotRepository
import org.vibeos.launcher.notifications.NotificationListenerRegistrar
import org.vibeos.launcher.search.HomeSearchScreen
import org.vibeos.launcher.workspace.FolderOverlay
import org.vibeos.launcher.workspace.WorkspaceConstants
import org.vibeos.launcher.workspace.WorkspaceGridEngine
import org.vibeos.launcher.workspace.WorkspaceHomeScreen
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Robolectric tests and visual review captures for VibeOS v5 orange notification dots across
 * Home grid, dock, folders (closed and open), All apps drawer, and Home search results, plus
 * `Settings.Secure.NOTIFICATION_BADGING` enforcement.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class NotificationDotsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private class FakeRegistrar : NotificationListenerRegistrar {
        var registerCount = 0
        var unregisterCount = 0
        var isRegistered = false

        override fun register(context: Context, repository: NotificationDotRepository) {
            registerCount++
            isRegistered = true
        }

        override fun unregister() {
            if (isRegistered) {
                unregisterCount++
                isRegistered = false
            }
        }
    }

    private fun sampleInstalledApps(): List<InstalledApp> {
        val user = Process.myUserHandle()
        val entries = listOf(
            Triple("org.vibeos.calculator", ".CalculatorActivity", "Calculator"),
            Triple("org.vibeos.calendar", ".CalendarActivity", "Calendar"),
            Triple("com.oplus.camera", ".CameraActivity", "Camera"),
            Triple("org.vibeos.clock", ".ClockActivity", "Clock"),
            Triple("org.fdroid.fdroid", ".Main", "F-Droid"),
            Triple("org.mozilla.fennec_fdroid", ".App", "Fennec"),
            Triple("org.vibeos.files", ".FilesActivity", "Files"),
            Triple("org.vibeos.listen", ".ListenActivity", "Listen"),
            Triple("org.vibeos.mail", ".MailActivity", "Mail"),
            Triple("org.vibeos.messages", ".MessagesActivity", "Messages"),
            Triple("org.vibeos.notes", ".NotesActivity", "Notes"),
            Triple("org.vibeos.people", ".PeopleActivity", "Contacts"),
            Triple("org.vibeos.phone", ".PhoneActivity", "Phone"),
            Triple("org.vibeos.photos", ".PhotosActivity", "Photos"),
            Triple("org.vibeos.settings", ".SettingsActivity", "Settings"),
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

    private fun seededWorkspace() = WorkspaceGridEngine.seedDefaultWorkspace(
        installedApps = sampleInstalledApps().map { it.toSpec() },
    )

    private fun record(
        key: String,
        pkg: String,
        userSerial: Long = 0L,
        canShowBadge: Boolean = true,
        channelId: String? = "alerts",
        channelCanShowBadge: Boolean = true,
        isSuppressedByDnd: Boolean = false,
        isOngoing: Boolean = false,
        isGroupSummary: Boolean = false,
        hasTitleOrText: Boolean = true,
    ) = DotNotificationRecord(
        key = key,
        packageName = pkg,
        userSerialNumber = userSerial,
        canShowBadge = canShowBadge,
        channelId = channelId,
        channelCanShowBadge = channelCanShowBadge,
        isSuppressedByDnd = isSuppressedByDnd,
        isOngoing = isOngoing,
        isGroupSummary = isGroupSummary,
        hasTitleOrText = hasTitleOrText,
    )

    @Test
    fun dotShownAndHiddenFromFakeListenerStateIncludingFilteringRules() {
        val repo = NotificationDotRepository()
        val workspace = seededWorkspace()
        val rule = screenshotRule.composeRule

        rule.setContent {
            VibeTheme {
                val dots by repo.state.collectAsState()
                WorkspaceHomeScreen(
                    workspace = workspace,
                    notificationDots = dots,
                    onLaunchApp = { _, _ -> },
                    onOpenFolder = {},
                    onOpenAppInfo = {},
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = {},
                    onExpandNotifications = {},
                )
            }
        }

        // Initially no notifications -> no dots on Home or dock.
        rule.onNodeWithTag("notification-dot-home-org.vibeos.mail", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("notification-dot-dock-org.vibeos.messages", useUnmergedTree = true)
            .assertDoesNotExist()

        // Fake listener posts eligible + ineligible notifications.
        repo.onNotificationPosted(record(key = "k-mail", pkg = "org.vibeos.mail"))
        repo.onNotificationPosted(record(key = "k-msg", pkg = "org.vibeos.messages"))
        repo.onNotificationPosted(record(key = "k-settings", pkg = "org.vibeos.settings"))
        // Ineligible: channel badge off, ongoing on misc channel, DND suppressed, group summary, empty.
        repo.onNotificationPosted(record(key = "k-notes", pkg = "org.vibeos.notes", channelCanShowBadge = false))
        repo.onNotificationPosted(
            record(
                key = "k-clock",
                pkg = "org.vibeos.clock",
                channelId = NotificationDotFilter.DEFAULT_CHANNEL_ID,
                isOngoing = true,
            ),
        )
        repo.onNotificationPosted(record(key = "k-files", pkg = "org.vibeos.files", isSuppressedByDnd = true))
        repo.onNotificationPosted(record(key = "k-cal", pkg = "org.vibeos.calendar", isGroupSummary = true))
        repo.onNotificationPosted(record(key = "k-photos", pkg = "org.vibeos.photos", hasTitleOrText = false))
        rule.waitForIdle()

        rule.onNodeWithTag("notification-dot-home-org.vibeos.mail", useUnmergedTree = true)
            .assertIsDisplayed()
        rule.onNodeWithTag("notification-dot-dock-org.vibeos.messages", useUnmergedTree = true)
            .assertIsDisplayed()
        rule.onNodeWithTag("notification-dot-dock-org.vibeos.settings", useUnmergedTree = true)
            .assertIsDisplayed()
        // Settings shortcuts on home (Battery, Network) must NOT inherit Settings dots.
        rule.onNodeWithTag("notification-dot-home-org.vibeos.settings", useUnmergedTree = true)
            .assertDoesNotExist()
        // Ineligible notifications produce no dots.
        rule.onNodeWithTag("notification-dot-home-org.vibeos.notes", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("notification-dot-home-org.vibeos.clock", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("notification-dot-home-org.vibeos.files", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("notification-dot-home-org.vibeos.calendar", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("notification-dot-home-org.vibeos.photos", useUnmergedTree = true)
            .assertDoesNotExist()

        // Removing the Mail notification hides its dot immediately while Messages stays dotted.
        repo.onNotificationRemoved("k-mail")
        rule.waitForIdle()
        rule.onNodeWithTag("notification-dot-home-org.vibeos.mail", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag("notification-dot-dock-org.vibeos.messages", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun folderShowsDotWhenAnyAppInsideHasNotificationAndOpenFolderShowsChildDot() {
        val repo = NotificationDotRepository()
        var workspace = seededWorkspace()
        val mail = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val notes = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }
        workspace = WorkspaceGridEngine.createFolder(workspace, mail.id, notes.id, title = "Work")
        val folder = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().single()
        var openFolder by mutableStateOf(false)
        val rule = screenshotRule.composeRule

        rule.setContent {
            VibeTheme {
                val dots by repo.state.collectAsState()
                WorkspaceHomeScreen(
                    workspace = workspace,
                    notificationDots = dots,
                    onLaunchApp = { _, _ -> },
                    onOpenFolder = { openFolder = true },
                    onOpenAppInfo = {},
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = {},
                    onExpandNotifications = {},
                )
                if (openFolder) {
                    FolderOverlay(
                        folder = folder,
                        notificationDots = dots,
                        onLaunchApp = { _, _ -> },
                        onRenameFolder = { _, _ -> },
                        onStartDragFromFolder = { _, _ -> },
                        onRemoveFromFolder = { _, _ -> },
                        onDismiss = { openFolder = false },
                    )
                }
            }
        }

        val folderDotTag = "notification-dot-folder-${folder.id}"
        rule.onNodeWithTag(folderDotTag, useUnmergedTree = true).assertDoesNotExist()

        // Post notification for Mail inside the folder -> folder badge appears.
        repo.onNotificationPosted(record(key = "k-mail-folder", pkg = "org.vibeos.mail"))
        rule.waitForIdle()
        rule.onNodeWithTag(folderDotTag, useUnmergedTree = true).assertIsDisplayed()

        // Open folder -> Mail inside has dot, Notes does not.
        openFolder = true
        rule.waitForIdle()
        rule.onNodeWithTag("notification-dot-folder-app-org.vibeos.mail", useUnmergedTree = true)
            .assertIsDisplayed()
        rule.onNodeWithTag("notification-dot-folder-app-org.vibeos.notes", useUnmergedTree = true)
            .assertDoesNotExist()

        // Remove Mail notification -> both folder dot and child dot disappear.
        repo.onNotificationRemoved("k-mail-folder")
        rule.waitForIdle()
        rule.onNodeWithTag("notification-dot-folder-app-org.vibeos.mail", useUnmergedTree = true)
            .assertDoesNotExist()
        rule.onNodeWithTag(folderDotTag, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun notificationBadgingSettingOffHidesDotsAndSettingOnRestoresThem() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.NOTIFICATION_BADGING, 1)
        val repo = NotificationDotRepository()
        val registrar = FakeRegistrar()
        val controller = NotificationDotController(context, repo, registrar)
        controller.start()

        assertTrue("Listener must register when NOTIFICATION_BADGING defaults on", registrar.isRegistered)
        repo.onNotificationPosted(record(key = "k-msg-setting", pkg = "org.vibeos.messages"))

        val workspace = seededWorkspace()
        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                val dots by repo.state.collectAsState()
                WorkspaceHomeScreen(
                    workspace = workspace,
                    notificationDots = dots,
                    onLaunchApp = { _, _ -> },
                    onOpenFolder = {},
                    onOpenAppInfo = {},
                    onMoveItem = { _, _, _, _, _, _ -> },
                    onRemoveItem = {},
                    onResizeWidget = { _, _, _, _, _ -> },
                    onOpenHomeOptions = {},
                    onOpenSearch = {},
                    onExpandNotifications = {},
                )
            }
        }

        rule.onNodeWithTag("notification-dot-dock-org.vibeos.messages", useUnmergedTree = true)
            .assertIsDisplayed()

        // Toggle Settings.Secure.NOTIFICATION_BADGING off -> listener unregisters and dot hides.
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.NOTIFICATION_BADGING, 0)
        Shadows.shadowOf(context.contentResolver)
            .getContentObservers(NotificationDotController.NOTIFICATION_BADGING_URI)
            .forEach { it.dispatchChange(false, NotificationDotController.NOTIFICATION_BADGING_URI) }
        rule.waitForIdle()

        assertFalse("Listener must unregister when NOTIFICATION_BADGING is 0", registrar.isRegistered)
        rule.onNodeWithTag("notification-dot-dock-org.vibeos.messages", useUnmergedTree = true)
            .assertDoesNotExist()

        // Toggle back on -> listener re-registers and dot reappears.
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.NOTIFICATION_BADGING, 1)
        Shadows.shadowOf(context.contentResolver)
            .getContentObservers(NotificationDotController.NOTIFICATION_BADGING_URI)
            .forEach { it.dispatchChange(false, NotificationDotController.NOTIFICATION_BADGING_URI) }
        rule.waitForIdle()

        assertTrue("Listener must re-register when NOTIFICATION_BADGING returns to 1", registrar.isRegistered)
        rule.onNodeWithTag("notification-dot-dock-org.vibeos.messages", useUnmergedTree = true)
            .assertIsDisplayed()

        controller.stop()
        assertFalse(registrar.isRegistered)
    }

    @Test
    fun homeSearchResultsShowDotsForAppsWithNotifications() {
        val repo = NotificationDotRepository()
        repo.onNotificationPosted(record(key = "k-mail-search", pkg = "org.vibeos.mail"))
        val apps = sampleInstalledApps()
        val rule = screenshotRule.composeRule

        rule.setContent {
            VibeTheme {
                val dots by repo.state.collectAsState()
                HomeSearchScreen(
                    apps = apps,
                    contacts = emptyList(),
                    settingsPages = emptyList(),
                    notificationDots = dots,
                    initialQuery = "M",
                    initialKeyboardVisible = false,
                    onLaunchApp = { _, _ -> },
                    onCallContact = {},
                    onMessageContact = {},
                    onOpenContact = {},
                    onOpenSetting = {},
                    onClose = {},
                )
            }
        }

        rule.onNodeWithTag("notification-dot-search-org.vibeos.mail-0", useUnmergedTree = true)
            .assertIsDisplayed()
        rule.onNodeWithTag("notification-dot-search-org.vibeos.messages-0", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun captureHomeAndDrawerScreenshotsWithOrangeDots() {
        val repo = NotificationDotRepository()
        repo.onFullRefresh(
            listOf(
                record(key = "k-1", pkg = "org.vibeos.phone"),
                record(key = "k-2", pkg = "org.vibeos.messages"),
                record(key = "k-3", pkg = "org.vibeos.mail"),
                record(key = "k-4", pkg = "org.vibeos.calendar"),
                record(key = "k-5", pkg = "org.vibeos.photos"),
                record(key = "k-6", pkg = "org.mozilla.fennec_fdroid"),
            ),
        )
        val apps = sampleInstalledApps()
        var workspace = WorkspaceGridEngine.seedDefaultWorkspace(apps.map { it.toSpec() })
        val mail = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val notes = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }
        workspace = WorkspaceGridEngine.createFolder(workspace, mail.id, notes.id, title = "Work")
        val folder = workspace.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().single()
        val dots = repo.state.value

        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        val accentRgb = 0xF26B1F

        val homeBmp = screenshotRule.captureV5Screen(name = "HomeWithNotificationDots", outputDir = outDir) {
            WorkspaceHomeScreen(
                workspace = workspace,
                notificationDots = dots,
                onLaunchApp = { _, _ -> },
                onOpenFolder = {},
                onOpenAppInfo = {},
                onMoveItem = { _, _, _, _, _, _ -> },
                onRemoveItem = {},
                onResizeWidget = { _, _, _, _, _ -> },
                onOpenHomeOptions = {},
                onOpenSearch = {},
                onExpandNotifications = {},
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, homeBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, homeBmp.height)

        // Verify orange AccentDot pixels (#F26B1F) rendered inside home, dock, and folder dot bounds.
        for (tag in listOf(
            "notification-dot-dock-org.vibeos.messages",
            "notification-dot-home-org.vibeos.calendar",
            "notification-dot-folder-${folder.id}",
        )) {
            val bounds = screenshotRule.composeRule
                .onNodeWithTag(tag, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val cx = ((bounds.left + bounds.right) / 2f).toInt().coerceIn(0, homeBmp.width - 1)
            val cy = ((bounds.top + bounds.bottom) / 2f).toInt().coerceIn(0, homeBmp.height - 1)
            assertEquals(
                "Expected orange AccentDot (#F26B1F) at center of $tag",
                accentRgb,
                homeBmp.getPixel(cx, cy) and 0xFFFFFF,
            )
        }
        homeBmp.recycle()

        val drawerBmp = screenshotRule.captureV5Screen(name = "DrawerWithNotificationDots", outputDir = outDir) {
            AllAppsDrawerBody(
                apps = apps,
                query = "",
                keyboardVisible = false,
                notificationDots = dots,
                onActivateSearch = {},
                onClearQuery = {},
                onLaunchApp = { _, _ -> },
                onClose = {},
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, drawerBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, drawerBmp.height)

        for (tag in listOf(
            "notification-dot-drawer-org.vibeos.calendar-0",
            "notification-dot-drawer-org.mozilla.fennec_fdroid-0",
        )) {
            val bounds = screenshotRule.composeRule
                .onNodeWithTag(tag, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val cx = ((bounds.left + bounds.right) / 2f).toInt().coerceIn(0, drawerBmp.width - 1)
            val cy = ((bounds.top + bounds.bottom) / 2f).toInt().coerceIn(0, drawerBmp.height - 1)
            assertEquals(
                "Expected orange AccentDot (#F26B1F) at center of $tag",
                accentRgb,
                drawerBmp.getPixel(cx, cy) and 0xFFFFFF,
            )
        }
        drawerBmp.recycle()
    }
}
