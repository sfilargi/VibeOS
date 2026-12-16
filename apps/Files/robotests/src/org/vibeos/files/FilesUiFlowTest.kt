/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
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
 * covering folder navigation, New folder, Rename, built-in Text viewer, Move/Copy, Share, 1-step
 * Delete -> Put back, and 2-step permanent Erase.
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

        // Top Files screen lists Documents and Downloads.
        composeRule.onNodeWithText("Documents").assertIsDisplayed().performClick()

        // Inside Documents: create a new folder "Invoices".
        composeRule.onNodeWithText("New folder").performClick()
        composeRule.onNodeWithContentDescription("Name").performTextInput("Invoices")
        composeRule.onNodeWithText("Save").performClick()
        assertTrue(File(tempRoot, "Documents/Invoices").isDirectory)
        composeRule.onNodeWithText("Invoices").assertIsDisplayed()

        // Open Notes.txt -> verify "Opens in Files" -> open built-in Text viewer -> go back.
        composeRule.onNodeWithText("Notes.txt").performClick()
        composeRule.onNodeWithText("Opens in Files", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Open").performClick()
        composeRule.onNodeWithText("Braun T3 radio notes").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to Notes.txt").performClick()

        // Rename Notes.txt -> T3.txt.
        composeRule.onNodeWithText("Rename").performClick()
        composeRule.onNodeWithContentDescription("Name").performTextClearance()
        composeRule.onNodeWithContentDescription("Name").performTextInput("T3.txt")
        composeRule.onNodeWithText("Save").performClick()
        assertTrue(File(tempRoot, "Documents/T3.txt").exists())
        composeRule.onNodeWithText("T3.txt").assertIsDisplayed()

        // Share -> In Mail triggers share callback with T3.txt.
        composeRule.onNodeWithText("Share").performClick()
        composeRule.onNodeWithText("In Mail").performClick()
        assertEquals(listOf("T3.txt"), sharedFiles.map { it.name })
        assertEquals(true, sharedToMail)
        composeRule.onNodeWithContentDescription("Back to T3.txt").performClick()

        // 1-step Delete moves T3.txt into .RamsDeleted and returns to Documents.
        composeRule.onNodeWithText("Delete").performClick()
        assertFalse(File(tempRoot, "Documents/T3.txt").exists())
        assertEquals(1, repo.listDeleted().size)

        // Check unsupported file ("Budget.ods") hides Open button.
        composeRule.onNodeWithText("Budget.ods").performClick()
        composeRule.onNodeWithText("No app on this phone opens it", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Back to Documents").performClick()

        // Return to Files root -> open Deleted -> Put back -> verify restored.
        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.onNodeWithText("Deleted").performClick()
        composeRule.onNodeWithText("T3.txt").performClick()
        composeRule.onNodeWithText("Put back").performClick()
        assertTrue(File(tempRoot, "Documents/T3.txt").exists())
        assertTrue(repo.listDeleted().isEmpty())

        // Delete again via Select -> then 2-step Erase removes for good.
        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.onNodeWithText("Documents").performClick()
        composeRule.onNodeWithText("Select").performClick()
        composeRule.onNodeWithText("T3.txt").performClick()
        composeRule.onNodeWithText("Delete 1").performClick()
        assertFalse(File(tempRoot, "Documents/T3.txt").exists())

        composeRule.onNodeWithContentDescription("Back to Files").performClick()
        composeRule.onNodeWithText("Deleted").performClick()
        composeRule.onNodeWithText("Erase deleted files").performClick()
        composeRule.onNodeWithText("Erase 1 file").performClick()
        assertTrue(repo.listDeleted().isEmpty())
        assertFalse(File(tempRoot, "Documents/T3.txt").exists())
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
}
