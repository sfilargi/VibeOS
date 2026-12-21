/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.launcher.workspace.WorkspaceConstants
import org.vibeos.launcher.workspace.WorkspaceDatabase
import org.vibeos.launcher.workspace.WorkspaceItem
import org.vibeos.launcher.workspace.WorkspaceRepository

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class WorkspaceRepositoryTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private val deletedWidgetIds = mutableListOf<Int>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_workspace_${System.nanoTime()}.db"
        deletedWidgetIds.clear()
    }

    @After
    fun tearDown() {
        context.createDeviceProtectedStorageContext().deleteDatabase(dbName)
    }

    private fun sampleApps(): List<InstalledApp> {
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
            Triple("org.vibeos.browser", ".BrowserActivity", "Browser"),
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
        }
    }

    private fun openRepository(): WorkspaceRepository = WorkspaceRepository(
        database = WorkspaceDatabase(context, dbName),
        onDeleteAppWidgetId = { deletedWidgetIds.add(it) },
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun seedsFirstRunPersistsMutationsAcrossReloadAndRespectsUserClear() {
        val apps = sampleApps()
        val repo1 = openRepository()
        repo1.load()
        repo1.syncWithInstalledApps(apps)

        val seeded = repo1.state.value
        assertEquals(4, seeded.dockItems().size)
        assertTrue("Home pages start empty", seeded.desktopItems(0).isEmpty())
        assertFalse(seeded.items.any { it is WorkspaceItem.App && it.title == "Communication" })

        // The user places Mail and Notes on page 0 from All apps.
        repo1.addApp(apps.first { it.label == "Mail" }, WorkspaceConstants.CONTAINER_DESKTOP)
        repo1.addApp(apps.first { it.label == "Notes" }, WorkspaceConstants.CONTAINER_DESKTOP)

        // Add Fennec to page 1, create a folder on page 0, and add a widget.
        val fennec = apps.first { it.label == "Fennec" }
        repo1.addApp(fennec, WorkspaceConstants.CONTAINER_DESKTOP, preferredScreen = 1, preferredX = 0, preferredY = 0)

        val mail = repo1.state.value.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val notes = repo1.state.value.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }
        repo1.moveItem(
            itemId = notes.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = mail.cellX,
            targetY = mail.cellY,
            allowFolderMerge = true,
        )
        val folder = repo1.state.value.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().single()
        repo1.renameFolder(folder.id, "Reading")

        repo1.addWidget(
            appWidgetId = 101,
            providerPackage = "org.vibeos.clock",
            providerClass = ".ClockWidget",
            label = "World clock",
            spanX = 4,
            spanY = 2,
            minSpanX = 2,
            minSpanY = 1,
            preferredScreen = 1,
            preferredX = 0,
            preferredY = 1,
        )
        repo1.close()

        // Reload in a brand-new repository backed by the same SQLite database.
        val repo2 = openRepository()
        repo2.load()
        val reloaded = repo2.state.value

        assertEquals(2, reloaded.pageCount)
        val reloadedFolder = reloaded.desktopItems(0).filterIsInstance<WorkspaceItem.Folder>().single()
        assertEquals("Reading", reloadedFolder.title)
        assertEquals(listOf("Mail", "Notes"), reloadedFolder.items.map { it.title })

        val reloadedWidget = reloaded.desktopItems(1).filterIsInstance<WorkspaceItem.Widget>().single()
        assertEquals(101, reloadedWidget.appWidgetId)
        assertEquals("World clock", reloadedWidget.label)
        assertEquals(4, reloadedWidget.spanX)
        assertEquals(2, reloadedWidget.spanY)

        // Removing the widget calls onDeleteAppWidgetId.
        repo2.removeItem(reloadedWidget.id)
        assertEquals(listOf(101), deletedWidgetIds)
        assertTrue(repo2.state.value.desktopItems(1).filterIsInstance<WorkspaceItem.Widget>().isEmpty())
        repo2.close()
    }

    @Test
    fun packageRemovalDeletesAppDissolvesFolderAndDeletesWidgetIds() {
        val apps = sampleApps()
        val repo = openRepository()
        repo.load()
        repo.syncWithInstalledApps(apps)
        repo.addApp(apps.first { it.label == "Mail" }, WorkspaceConstants.CONTAINER_DESKTOP)
        repo.addApp(apps.first { it.label == "Notes" }, WorkspaceConstants.CONTAINER_DESKTOP)

        val mail = repo.state.value.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Mail" }
        val notes = repo.state.value.desktopItems(0).filterIsInstance<WorkspaceItem.App>().first { it.title == "Notes" }
        repo.moveItem(
            itemId = notes.id,
            targetContainer = WorkspaceConstants.CONTAINER_DESKTOP,
            targetScreen = 0,
            targetX = mail.cellX,
            targetY = mail.cellY,
            allowFolderMerge = true,
        )
        repo.addWidget(
            appWidgetId = 77,
            providerPackage = "org.vibeos.notes",
            providerClass = ".NotesWidget",
            label = "Quick note",
            spanX = 2,
            spanY = 2,
            preferredScreen = 0,
        )

        // Uninstall org.vibeos.notes -> removes widget (id=77) and dissolves the Mail+Notes folder into Mail.
        repo.onPackageRemoved("org.vibeos.notes", 0L)

        assertEquals(listOf(77), deletedWidgetIds)
        assertTrue(repo.state.value.items.none { it is WorkspaceItem.Folder })
        val survivorMail = repo.state.value.findItem(mail.id) as? WorkspaceItem.App
        assertNotNull(survivorMail)
        assertEquals(WorkspaceConstants.CONTAINER_DESKTOP, survivorMail!!.container)
        assertNull(repo.state.value.findItem(notes.id))
        repo.close()
    }
}
