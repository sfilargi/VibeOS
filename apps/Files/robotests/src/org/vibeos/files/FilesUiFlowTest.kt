/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * End-to-end interactive UI tests driving [RamsFilesApp] against a real temporary [FilesRepository]
 * covering v5 FilesHome categories, Search, Sort/Grid toggles, folder navigation, New folder,
 * Rename, built-in Text viewer, Move/Copy, Share, 1-step Delete -> Put back, and 2-step Erase.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FilesUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var tempRoot: File
    private lateinit var repo: FilesRepository

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("rams-files-ui-").toFile()
        repo = FilesRepository(tempRoot)
        repo.createFolder("", "Documents")
        repo.createFolder("", "Downloads")
        File(tempRoot, "Documents/Notes.txt").writeText("Braun T3 radio notes")
        File(tempRoot, "Documents/Budget.ods").writeText("spreadsheet")
        File(tempRoot, "Downloads/guide.pdf").writeText("%PDF-1.4")
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun browseNewFolderRenameViewerDeletePutBackAndEraseFlow() {
        var sharedFiles: List<File> = emptyList()
        var sharedToMail: Boolean? = null

        composeRule.setContent {
            RamsFilesApp(
                repository = repo,
                onShareFiles = { files, toMail ->
                    sharedFiles = files
                    sharedToMail = toMail
                },
            )
        }

        // FilesHome shows categories, Storage, Recent, and Internal storage.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Internal storage")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Internal storage").assertIsDisplayed().performClick()

        // Internal storage lists Documents and Downloads.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Documents")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Documents").assertIsDisplayed().performClick()

        // Inside Documents: verify Sort cycles Date -> Name and Grid toggle works.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Sort: Date")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sort: Date").performClick()
        composeRule.onNodeWithText("Sort: Name").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Grid view").performClick()
        composeRule.onNodeWithContentDescription("List view").performClick()

        // Create a new folder "Invoices".
        composeRule.onNodeWithText("New folder").performClick()
        composeRule.onNodeWithContentDescription("Name").performTextInput("Invoices")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitUntil(5_000L) { File(tempRoot, "Documents/Invoices").isDirectory }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Invoices")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Invoices").assertIsDisplayed()

        // Open Notes.txt -> verify "Opens in Files" -> open built-in Text viewer -> go back.
        composeRule.onNodeWithText("Notes.txt").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Opens in Files", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Opens in Files", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Open").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Braun T3 radio notes"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Braun T3 radio notes").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to Notes.txt").performClick()

        // Rename Notes.txt -> T3.txt.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Rename")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Rename").performClick()
        composeRule.onNodeWithContentDescription("Name").performTextClearance()
        composeRule.onNodeWithContentDescription("Name").performTextInput("T3.txt")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitUntil(5_000L) { File(tempRoot, "Documents/T3.txt").exists() }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("T3.txt")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("T3.txt").assertIsDisplayed()

        // Share -> In Mail triggers share callback with T3.txt.
        composeRule.onNodeWithText("Share").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("T3.txt", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("In Mail").performClick()
        assertEquals(listOf("T3.txt"), sharedFiles.map { it.name })
        assertEquals(true, sharedToMail)
        composeRule.onNodeWithContentDescription("Back to T3.txt").performClick()

        // 1-step Delete moves T3.txt into .RamsDeleted and returns to Documents.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Delete")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitUntil(5_000L) { !File(tempRoot, "Documents/T3.txt").exists() }
        assertEquals(1, repo.listDeleted().size)

        // Check unsupported file ("Budget.ods") hides Open button.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Budget.ods")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Budget.ods").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("No app on this phone opens it", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("No app on this phone opens it", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Back to Documents").performClick()

        // Return to FilesHome -> open Deleted -> Put back -> verify restored.
        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Internal storage")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Deleted")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Deleted").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("T3.txt")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("T3.txt").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Put back")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Put back").performClick()
        composeRule.waitUntil(5_000L) { File(tempRoot, "Documents/T3.txt").exists() && repo.listDeleted().isEmpty() }

        // Delete again via Select -> then 2-step Erase removes for good.
        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Internal storage")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Internal storage").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Documents")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Documents").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Select")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Select").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("T3.txt")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("T3.txt").performClick()
        composeRule.onNodeWithText("Delete 1").performClick()
        composeRule.waitUntil(5_000L) { !File(tempRoot, "Documents/T3.txt").exists() }

        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Internal storage")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Deleted")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Deleted").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Erase deleted files"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Erase deleted files").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Erase 1 file"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Erase 1 file").performClick()
        composeRule.waitUntil(5_000L) { repo.listDeleted().isEmpty() }
        assertFalse(File(tempRoot, "Documents/T3.txt").exists())
    }

    @Test
    fun homeDownloadsTileAndSearchFlowWorkAgainstRealRepository() {
        composeRule.setContent {
            RamsFilesApp(repository = repo)
        }

        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Downloads")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Downloads").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("guide.pdf")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("guide.pdf").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to Files").performClick()

        // Search from FilesHome finds Notes.txt recursively.
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Files")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Search files").performClick()
        composeRule.onNodeWithContentDescription("Search files").performTextInput("Notes")
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodes(hasText("Notes.txt")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Notes.txt").assertIsDisplayed()
    }

    @Test
    fun importContentUriFromMailProviderSavesToMailAndDeduplicates() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val payload = "%PDF-1.4\nRail ticket".toByteArray(StandardCharsets.US_ASCII)
        val mailUri = Uri.parse("content://org.vibeos.mail.provider/mail_files/Ticket.pdf")
        val shadowCr = Shadows.shadowOf(context.contentResolver)
        shadowCr.registerInputStream(mailUri, ByteArrayInputStream(payload))

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(mailUri, "application/pdf")
            putExtra(FilesActivity.EXTRA_BACK_LABEL, "Mail")
            putExtra(FilesActivity.EXTRA_ORIGIN_INFO, "A mail from Rail tickets, today at 17:20")
        }

        val firstRoute = FilesActivity.importContentUriForView(context, intent, repo)
            as? FilesRoute.FileDetail
        assertTrue("Expected FileDetail route for Mail content:// URI", firstRoute != null)
        assertEquals("Mail/Ticket.pdf", firstRoute!!.relativePath)
        assertEquals("Mail", firstRoute.backLabelOverride)
        assertTrue(firstRoute.returnToCallerOnBack)
        assertEquals("A mail from Rail tickets, today at 17:20", repo.getEntry("Mail/Ticket.pdf")?.originInfo)

        // Opening the identical attachment again reuses Mail/Ticket.pdf instead of creating duplicates.
        shadowCr.registerInputStream(mailUri, ByteArrayInputStream(payload))
        val secondRoute = FilesActivity.importContentUriForView(context, intent, repo)
            as? FilesRoute.FileDetail
        assertEquals("Mail/Ticket.pdf", secondRoute?.relativePath)
        assertEquals(1, File(tempRoot, "Mail").listFiles()?.size)

        // Untrusted third-party authority cannot spoof Mail origin info or folder.
        val thirdPartyUri = Uri.parse("content://com.thirdparty.provider/doc/Spoof.txt")
        shadowCr.registerInputStream(
            thirdPartyUri,
            ByteArrayInputStream("hello".toByteArray(StandardCharsets.UTF_8)),
        )
        val spoofIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(thirdPartyUri, "text/plain")
            putExtra(FilesActivity.EXTRA_BACK_LABEL, "Mail")
            putExtra(FilesActivity.EXTRA_ORIGIN_INFO, "Spoofed mail")
        }
        val thirdPartyRoute = FilesActivity.importContentUriForView(context, spoofIntent, repo)
            as? FilesRoute.FileDetail
        assertEquals("Downloads/Spoof.txt", thirdPartyRoute?.relativePath)
        assertNull(thirdPartyRoute?.backLabelOverride)
        assertNull(repo.getEntry("Downloads/Spoof.txt")?.originInfo)
    }

    @Test
    fun actionSendCopiesSharedItemsIntoChosenFolder() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val photoUri1 = Uri.parse("content://media/external/images/media/101")
        val photoUri2 = Uri.parse("content://media/external/images/media/102")
        val shadowCr = Shadows.shadowOf(context.contentResolver)
        shadowCr.registerInputStream(photoUri1, ByteArrayInputStream("img1".toByteArray()))
        shadowCr.registerInputStream(photoUri2, ByteArrayInputStream("img2".toByteArray()))

        val sendIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(photoUri1, photoUri2))
        }
        val items = FilesActivity.extractSharedIncomingItems(context, sendIntent)
        assertEquals(2, items.size)
        assertEquals("101.jpg", items[0].displayName)
        assertEquals("102.jpg", items[1].displayName)

        composeRule.setContent {
            RamsFilesApp(
                repository = repo,
                initialRoute = FilesRoute.SaveShared(items = items, backLabel = "Photos"),
                onSaveSharedItems = { incoming, dest ->
                    FilesActivity.copySharedItemsToFolder(context, incoming, dest, repo)
                },
            )
        }

        // Choose Documents and tap Copy -> saves copies into Documents and navigates there.
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(hasText("Documents")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Documents").performClick()
        composeRule.onNode(hasText("Copy") and hasClickAction()).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            File(tempRoot, "Documents/101.jpg").isFile && File(tempRoot, "Documents/102.jpg").isFile
        }
        assertTrue(File(tempRoot, "Documents/101.jpg").isFile)
        assertTrue(File(tempRoot, "Documents/102.jpg").isFile)
    }

    @Test
    fun directContentViewerRouteRecognizesPdfAndTextContentUris() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val pdfUri = Uri.parse("content://com.example.docs/file/Handbook.pdf")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pdfUri, "application/pdf")
        }
        val route = FilesActivity.resolveDirectContentViewerRoute(context, intent)
        assertTrue(route != null)
        assertEquals("Handbook.pdf", route!!.displayName)
        assertEquals(InternalViewerKind.Pdf, route.viewerKind)
    }
}
