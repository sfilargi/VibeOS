/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.workspace.WorkspaceConstants
import org.vibeos.launcher.workspace.WorkspaceGridEngine
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.launcher.workspace.WorkspaceState

class WorkspaceSpecTest {

    private fun sampleInstalledApps(): List<AppEntrySpec> = listOf(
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
        AppEntrySpec("org.mozilla.fennec_fdroid", ".App", 0L, "Fennec", false),
        AppEntrySpec("org.vibeos.browser", ".BrowserActivity", 0L, "Browser", false),
    )

    /** The default dock plus a page of apps placed by hand, as a user would from All apps. */
    private fun workspaceWithPageApps(): WorkspaceState {
        val apps = sampleInstalledApps()
        var state = WorkspaceGridEngine.seedDefaultWorkspace(apps)
        for (label in listOf("Mail", "Contacts", "Photos", "Listen", "Calendar", "Notes")) {
            state = WorkspaceGridEngine.addApp(state, apps.first { it.label == label })
        }
        return state
    }

    @Test
    fun firstRunSeedingPlacesOnlyPhoneMessagesMailAndBrowserInTheDock() {
        val state = WorkspaceGridEngine.seedDefaultWorkspace(sampleInstalledApps())
        val dock = state.dockItems().filterIsInstance<WorkspaceItem.App>()
        assertEquals(listOf("Phone", "Messages", "Mail", "Browser"), dock.map { it.title })
        assertEquals(listOf(0, 1, 2, 3), dock.map { it.cellX })
        assertEquals("org.vibeos.browser", dock.last().packageName)

        assertTrue("Home pages start empty", state.desktopItems(0).isEmpty())
        assertEquals(state.dockItems().size, state.items.size)
        assertEquals(1, state.pageCount)
    }

    @Test
    fun movingItemToOccupiedCellPushesOccupantAsideAndMovesAcrossPages() {
        var state = workspaceWithPageApps()
        val mail = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val contacts = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Contacts" }
        assertEquals(0, mail.cellX)
        assertEquals(0, mail.cellY)
        assertEquals(1, contacts.cellX)
        assertEquals(0, contacts.cellY)

        // Move Mail onto Contacts without folder merge -> Contacts pushed aside to nearest vacant cell.
        state = WorkspaceGridEngine.moveItem(
            state = state,
            itemId = mail.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = 1,
            targetY = 0,
            allowFolderMerge = false,
        )
        val movedMail = state.findItem(mail.id) as WorkspaceItem.App
        val pushedContacts = state.findItem(contacts.id) as WorkspaceItem.App
        assertEquals(1, movedMail.cellX)
        assertEquals(0, movedMail.cellY)
        assertFalse(pushedContacts.cellX == 1 && pushedContacts.cellY == 0)

        // Move Mail to page 1 -> pageCount grows to 2.
        state = WorkspaceGridEngine.moveItem(
            state = state,
            itemId = mail.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 1,
            targetX = 0,
            targetY = 0,
            allowFolderMerge = false,
        )
        assertEquals(2, state.pageCount)
        assertEquals(1, (state.findItem(mail.id) as WorkspaceItem.App).screen)

        // Moving Mail back to page 0 strips the now-empty page 1.
        state = WorkspaceGridEngine.moveItem(
            state = state,
            itemId = mail.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = 3,
            targetY = 4,
            allowFolderMerge = false,
        )
        assertEquals(1, state.pageCount)
    }

    @Test
    fun folderCreateAddRenameAndDissolveOnLastItem() {
        var state = workspaceWithPageApps()
        val mail = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val contacts = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Contacts" }
        val notes = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }

        // Drop Contacts onto Mail with merge -> creates Folder at Mail's position.
        state = WorkspaceGridEngine.moveItem(
            state = state,
            itemId = contacts.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = mail.cellX,
            targetY = mail.cellY,
            allowFolderMerge = true,
        )
        val folder = state.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().single()
        assertEquals("Folder", folder.title)
        assertEquals(listOf("Mail", "Contacts"), folder.items.map { it.title })

        // Rename folder.
        state = WorkspaceGridEngine.renameFolder(state, folder.id, "Work")
        val renamed = state.findItem(folder.id) as WorkspaceItem.Folder
        assertEquals("Work", renamed.title)

        // Add Notes into folder.
        state = WorkspaceGridEngine.moveItem(
            state = state,
            itemId = notes.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = renamed.cellX,
            targetY = renamed.cellY,
            allowFolderMerge = true,
        )
        val withThree = state.findItem(folder.id) as WorkspaceItem.Folder
        assertEquals(3, withThree.items.size)

        // Remove Notes -> still 2 items, folder remains.
        state = WorkspaceGridEngine.removeFromFolder(state, folder.id, notes.id)
        val withTwo = state.findItem(folder.id) as WorkspaceItem.Folder
        assertEquals(2, withTwo.items.size)

        // Remove Contacts -> only Mail left -> folder dissolves into standalone Mail at folder's cell.
        state = WorkspaceGridEngine.removeFromFolder(state, folder.id, contacts.id)
        assertNull("Folder must dissolve when only 1 item remains", state.findItem(folder.id))
        val unwrappedMail = state.findItem(mail.id) as WorkspaceItem.App
        assertEquals(WorkspaceConstants.CONTAINER_DESKTOP, unwrappedMail.container)
        assertEquals(folder.cellX, unwrappedMail.cellX)
        assertEquals(folder.cellY, unwrappedMail.cellY)
    }

    @Test
    fun widgetAddResizeAndPackageRemovalCleansWidgetIds() {
        var state = WorkspaceState()
        state = WorkspaceGridEngine.addWidget(
            state = state,
            appWidgetId = 42,
            providerPackage = "org.vibeos.clock",
            providerClass = ".ClockWidgetProvider",
            label = "Clock",
            spanX = 2,
            spanY = 2,
            minSpanX = 2,
            minSpanY = 1,
            maxSpanX = 4,
            maxSpanY = 3,
            preferredScreen = 0,
            preferredX = 0,
            preferredY = 0,
        )
        val widget = state.desktopItems(0).filterIsInstance<WorkspaceItem.Widget>().single()
        assertEquals(2, widget.spanX)
        assertEquals(2, widget.spanY)

        // Resize within min/max bounds.
        state = WorkspaceGridEngine.resizeWidget(state, widget.id, 0, 0, 4, 3)
        val resized = state.findItem(widget.id) as WorkspaceItem.Widget
        assertEquals(4, resized.spanX)
        assertEquals(3, resized.spanY)

        // Clamps below minSpanX (2) and above maxSpanY (3).
        state = WorkspaceGridEngine.resizeWidget(state, widget.id, 0, 0, 1, 5)
        val clamped = state.findItem(widget.id) as WorkspaceItem.Widget
        assertEquals(2, clamped.spanX)
        assertEquals(3, clamped.spanY)

        // Uninstalling provider package removes widget and returns its appWidgetId for cleanup.
        val removed = WorkspaceGridEngine.removePackage(state, "org.vibeos.clock")
        assertTrue(removed.state.items.isEmpty())
        assertEquals(listOf(42), removed.removedWidgetIds)
    }

    @Test
    fun packageRemovalDissolvesFolderWhenOnlyOneAppSurvives() {
        var state = workspaceWithPageApps()
        val mail = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val notes = state.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }
        state = WorkspaceGridEngine.createFolder(state, mail.id, notes.id, title = "Reading")
        assertEquals(1, state.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().size)

        val result = WorkspaceGridEngine.removePackage(state, "org.vibeos.notes", 0L)
        assertEquals(0, result.state.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().size)
        val survivor = result.state.findItem(mail.id) as? WorkspaceItem.App
        assertNotNull(survivor)
        assertEquals(WorkspaceConstants.CONTAINER_DESKTOP, survivor!!.container)
    }

    // Owner 2026-12-22: StavMail showed as "S" in the dock. It enables its VibeLauncher alias
    // (with its own monochrome icon) and disables MainActivity; the dock kept MainActivity.
    // Launcher3 PackageUpdatedTask / WorkspaceItemProcessor repoint such items.
    private val stavMailNow = AppEntrySpec("com.stavmail.mail.play", "com.stavmail.mail.VibeLauncher", 0L, "StavMail", false)

    private fun stavMailItem(id: Long, container: Int, cellX: Int, serial: Long = 0L) = WorkspaceItem.App(
        id = id,
        container = container,
        screen = 0,
        cellX = cellX,
        cellY = 0,
        packageName = "com.stavmail.mail.play",
        className = "com.stavmail.mail.MainActivity",
        userSerialNumber = serial,
        title = "StavMail (old)",
    )

    @Test
    fun itemsWhoseActivityMovedPointAtThePackagesLauncherActivity() {
        val folder = WorkspaceItem.Folder(
            id = 20,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = 0,
            cellX = 0,
            cellY = 0,
            title = "Mail",
            items = listOf(
                stavMailItem(21, 20, 0),
                WorkspaceItem.App(22, 20, 0, 0, 0, packageName = "org.vibeos.mail", className = ".MailActivity", title = "Mail"),
            ),
        )
        val state = WorkspaceState(items = listOf(stavMailItem(11, WorkspaceConstants.CONTAINER_HOTSEAT, 2), folder))

        val result = WorkspaceGridEngine.repointMovedActivities(state, sampleInstalledApps() + stavMailNow)

        val dock = result.items.filterIsInstance<WorkspaceItem.App>().single()
        assertEquals("com.stavmail.mail.VibeLauncher", dock.className)
        assertEquals("StavMail", dock.title)
        assertEquals(WorkspaceConstants.CONTAINER_HOTSEAT, dock.container)
        assertEquals(2, dock.cellX)
        val children = result.items.filterIsInstance<WorkspaceItem.Folder>().single().items
        assertEquals(listOf("com.stavmail.mail.VibeLauncher", ".MailActivity"), children.map { it.className })
    }

    @Test
    fun validItemsOtherProfilesAndShortcutsStayAsTheyAre() {
        val valid = WorkspaceItem.App(1, WorkspaceConstants.CONTAINER_HOTSEAT, 0, 0, 0, packageName = "org.vibeos.mail", className = ".MailActivity", title = "Mail")
        val workCopy = stavMailItem(2, WorkspaceConstants.CONTAINER_HOTSEAT, 1, serial = 10L)
        val shortcut = WorkspaceItem.App(
            3, WorkspaceConstants.CONTAINER_HOTSEAT, 0, 2, 0,
            packageName = "org.vibeos.settings", className = "", title = "Battery",
            intentAction = "android.intent.action.POWER_USAGE_SUMMARY",
        )
        val state = WorkspaceState(items = listOf(valid, workCopy, shortcut))

        val result = WorkspaceGridEngine.repointMovedActivities(state, sampleInstalledApps() + stavMailNow)

        assertTrue("Nothing to repoint returns the same state", result === state)
    }
}
