/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime

class FilesRepositoryAndModelTest {
    private lateinit var tempRoot: File
    private lateinit var repo: FilesRepository
    private val zone = ZoneId.of("UTC")

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("vibe-files-test-").toFile()
        repo = FilesRepository(tempRoot)
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun sizeAndStorageFormattingMatchesMockupSpec() {
        assertEquals("0 B", FilesFormatting.formatSize(0))
        assertEquals("4 KB", FilesFormatting.formatSize(4_000))
        assertEquals("38 KB", FilesFormatting.formatSize(38_000))
        assertEquals("86 KB", FilesFormatting.formatSize(86_000))
        assertEquals("180 KB", FilesFormatting.formatSize(180_000))
        assertEquals("1.1 MB", FilesFormatting.formatSize(1_100_000))
        assertEquals("2.4 MB", FilesFormatting.formatSize(2_400_000))
        assertEquals("24 MB", FilesFormatting.formatSize(24_000_000))
        assertEquals("212 MB", FilesFormatting.formatSize(212_000_000))
        assertEquals("3.8 GB", FilesFormatting.formatSize(3_800_000_000))
        assertEquals("11.4 GB", FilesFormatting.formatSize(11_400_000_000))
        assertEquals("87 GB free of 128 GB", FilesFormatting.formatStorageFree(StorageSummary(87_000_000_000, 128_000_000_000)))
    }

    @Test
    fun timestampsAndWellKnownNotesMatchBritishEnglishRules() {
        val now = millis(2026, 12, 13, 20, 16)
        assertEquals("Today at 19:52", FilesFormatting.formatTimestamp(millis(2026, 12, 13, 19, 52), now, zone))
        assertEquals("Yesterday at 18:20", FilesFormatting.formatTimestamp(millis(2026, 12, 12, 18, 20), now, zone))
        assertEquals("Yesterday", FilesFormatting.formatTimestamp(millis(2026, 12, 12, 18, 20), now, zone, shortYesterday = true))
        assertEquals("2 Sep", FilesFormatting.formatTimestamp(millis(2026, 9, 2, 10, 0), now, zone))
        assertEquals("3 Nov", FilesFormatting.formatTimestamp(millis(2026, 11, 3, 9, 0), now, zone))
        assertEquals(
            "Deleted today at 20:14. Kept here until erased.",
            FilesFormatting.formatDeletedHeadLine(millis(2026, 12, 13, 20, 14), now, zone),
        )
        assertEquals("Browser saves here", FilesFormatting.wellKnownAppNote("Downloads"))
        assertEquals("Mail keeps attachments here", FilesFormatting.wellKnownAppNote("Mail"))
        assertEquals("Listen plays these", FilesFormatting.wellKnownAppNote("Music"))
        assertEquals("Photos shows these", FilesFormatting.wellKnownAppNote("Photos"))
        assertEquals("Listen plays these", FilesFormatting.wellKnownAppNote("Podcasts"))
        assertNull(FilesFormatting.wellKnownAppNote("Documents"))
        assertNull(FilesFormatting.wellKnownAppNote("Documents/Mail"))
        assertEquals("Folder, where Mail keeps attachments", FilesFormatting.folderFactKind("Mail"))
        assertEquals("Folder", FilesFormatting.folderFactKind("Documents"))
    }

    @Test
    fun internalViewerClassificationCoversPdfImagesAndTextOnly() {
        assertEquals(InternalViewerKind.Pdf, FilesFormatting.detectInternalViewer("Icon sheet v4.pdf"))
        assertEquals(InternalViewerKind.Image, FilesFormatting.detectInternalViewer("Passport.jpg"))
        assertEquals(InternalViewerKind.Text, FilesFormatting.detectInternalViewer("Notes on the T3.txt"))
        assertNull(FilesFormatting.detectInternalViewer("Studio budget.ods"))
        assertEquals("Opens in Files", OpenCapability.Internal(InternalViewerKind.Pdf).stateDescription)
        assertEquals("No app on this phone opens it", OpenCapability.None.stateDescription)
        assertFalse(OpenCapability.None.canOpen)
    }

    @Test
    fun listDirectorySortsFoldersBeforeFilesAlphabeticallyAndHidesDotEntries() {
        File(tempRoot, "Downloads").mkdirs()
        File(tempRoot, "Documents").mkdirs()
        File(tempRoot, ".VibeDeleted").mkdirs()
        File(tempRoot, ".nomedia").writeText("")
        File(tempRoot, "zebra.txt").writeText("z")
        File(tempRoot, "alpha.pdf").writeText("a")

        val (folders, files) = FilesFormatting.sortEntries(repo.listDirectory(""))
        assertEquals(listOf("Documents", "Downloads"), folders.map { it.name })
        assertEquals(listOf("alpha.pdf", "zebra.txt"), files.map { it.name })
    }

    @Test
    fun createFolderAndRenameValidateAndUpdateOrigins() {
        val docs = repo.createFolder("", "Documents")
        assertEquals("Documents", docs.relativePath)

        val note = File(tempRoot, "Documents/draft.txt").apply { writeText("hello") }
        repo.setOriginInfo("Documents/draft.txt", "A mail from Anna Weber, today at 19:48")

        val renamed = repo.renameEntry("Documents/draft.txt", "Notes on the T3.txt")
        assertEquals("Documents/Notes on the T3.txt", renamed.relativePath)
        assertEquals("A mail from Anna Weber, today at 19:48", renamed.originInfo)
        assertFalse(note.exists())
        assertTrue(File(tempRoot, "Documents/Notes on the T3.txt").exists())

        assertTrue(FilesFormatting.validateEntryName("Notes on the T3.txt", setOf("Notes on the T3.txt")) is NameValidation.Invalid)
        assertTrue(FilesFormatting.validateEntryName("a/b", emptySet()) is NameValidation.Invalid)
        assertTrue(FilesFormatting.validateEntryName(".hidden", emptySet()) is NameValidation.Invalid)
        assertTrue(FilesFormatting.validateEntryName("   ", emptySet()) is NameValidation.Empty)
    }

    @Test
    fun moveCopyAndSelfMoveGuardWorkProperly() {
        repo.createFolder("", "Documents")
        repo.createFolder("Documents", "Studio")
        repo.createFolder("Documents", "Receipts")
        File(tempRoot, "Documents/Icon sheet v4.pdf").writeBytes(ByteArray(2048) { 7 })
        repo.setOriginInfo("Documents/Icon sheet v4.pdf", "A mail from Anna Weber")

        val copied = repo.copyEntries(listOf("Documents/Icon sheet v4.pdf"), "Documents/Receipts")
        assertEquals(1, copied.size)
        assertTrue(File(tempRoot, "Documents/Icon sheet v4.pdf").exists())
        assertTrue(File(tempRoot, "Documents/Receipts/Icon sheet v4.pdf").exists())
        assertEquals("A mail from Anna Weber", repo.getEntry("Documents/Receipts/Icon sheet v4.pdf")?.originInfo)

        // Second copy into same folder disambiguates cleanly instead of overwriting.
        val copiedAgain = repo.copyEntries(listOf("Documents/Icon sheet v4.pdf"), "Documents/Receipts")
        assertEquals("Icon sheet v4 (2).pdf", copiedAgain.first().name)

        // Move transfers file and remaps origin.
        repo.moveEntries(listOf("Documents/Icon sheet v4.pdf"), "Documents/Studio")
        assertFalse(File(tempRoot, "Documents/Icon sheet v4.pdf").exists())
        assertEquals("A mail from Anna Weber", repo.getEntry("Documents/Studio/Icon sheet v4.pdf")?.originInfo)

        // Cannot move a folder into itself or its child.
        var threw = false
        try {
            repo.moveEntries(listOf("Documents"), "Documents/Studio")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected moving folder into descendant to fail", threw)
    }

    @Test
    fun trashDeletePutBackAndTwoStepErasePreserveMetadataAndOrigin() {
        repo.createFolder("", "Downloads")
        val ticket = File(tempRoot, "Downloads/Boarding pass.pdf").apply {
            writeBytes(ByteArray(4096) { 42 })
        }
        repo.setOriginInfo("Downloads/Boarding pass.pdf", "Browser, from rail.example, 11 Dec at 08:02")

        // 1-step Delete moves into .VibeDeleted/ with metadata.
        val t1 = millis(2026, 12, 13, 20, 14)
        val deleted = repo.deleteEntries(listOf("Downloads/Boarding pass.pdf"), nowMs = t1)
        assertEquals(1, deleted.size)
        assertFalse(ticket.exists())
        assertTrue(File(tempRoot, ".VibeDeleted/index.json").exists())

        val listed = repo.listDeleted()
        assertEquals(1, listed.size)
        assertEquals("Boarding pass.pdf", listed[0].name)
        assertEquals("Downloads", listed[0].originalParentDisplayName)
        assertEquals(4096L, listed[0].sizeBytes)
        assertEquals("Browser, from rail.example, 11 Dec at 08:02", listed[0].originInfo)

        // Delete parent folder too, then Put back recreates it and restores file + origin!
        File(tempRoot, "Downloads").delete()
        val restored = repo.putBack(listed[0].id)
        assertNotNull(restored)
        assertEquals("Downloads/Boarding pass.pdf", restored!!.relativePath)
        assertTrue(ticket.exists())
        assertEquals(4096L, ticket.length())
        assertEquals("Browser, from rail.example, 11 Dec at 08:02", restored.originInfo)
        assertTrue(repo.listDeleted().isEmpty())

        // Delete again, then 2-step permanent Erase removes everything from disk.
        repo.deleteEntries(listOf("Downloads/Boarding pass.pdf"), nowMs = t1 + 60_000L)
        assertEquals(1, repo.listDeleted().size)
        val erased = repo.eraseAllDeleted()
        assertEquals(1, erased)
        assertTrue(repo.listDeleted().isEmpty())
        assertFalse(ticket.exists())
        val remainingTrashFiles = File(tempRoot, ".VibeDeleted/items").listFiles().orEmpty()
        assertEquals(0, remainingTrashFiles.size)
    }

    @Test
    fun flatFolderDestinationsAndRecursiveSearchWork() {
        repo.createFolder("", "Documents")
        repo.createFolder("Documents", "Receipts")
        repo.createFolder("Documents", "Studio")
        repo.createFolder("", "Downloads")
        File(tempRoot, "Documents/Studio/Icon sheet v4.pdf").writeText("pdf")
        File(tempRoot, "Downloads/icon-notes.txt").writeText("txt")

        val results = repo.search("icon")
        assertEquals(2, results.size)
        assertTrue(results.all { it.name.contains("icon", ignoreCase = true) })

        val destinations = FilesFormatting.buildFlatFolderDestinations(
            allFolderPaths = repo.listAllFolderPaths(),
            currentParentPath = "Documents",
            movingFolderPaths = emptySet(),
            pluralItems = true,
            includeRoot = false,
        )
        assertEquals(
            listOf("Documents", "Receipts", "Studio", "Downloads"),
            destinations.map { it.name },
        )
        assertTrue(destinations[0].isCurrentLocation)
        assertEquals("Where they are now", destinations[0].locationLabel)
        assertEquals("In Documents", destinations[1].locationLabel)
        assertEquals("In Files", destinations[3].locationLabel)
    }

    @Test
    fun pathTraversalIsBlocked() {
        var blocked = false
        try {
            repo.resolveSafe("../../etc/passwd")
        } catch (_: SecurityException) {
            blocked = true
        }
        assertTrue("Expected traversal outside storage root to be rejected", blocked)
    }

    @Test
    fun tamperedTrashIndexCannotTraverseOrDeleteOutsideTrash() {
        repo.createFolder("", "Documents")
        val precious = File(tempRoot, "Documents/keep.txt").apply { writeText("important") }
        val trashDir = File(tempRoot, ".VibeDeleted").apply { mkdirs() }
        File(trashDir, "items").mkdirs()
        File(trashDir, "index.json").writeText(
            """
            [
              {
                "id":"../../Documents",
                "name":"keep.txt",
                "isDirectory":false,
                "originalRelativePath":"Documents/keep.txt",
                "originalParentPath":"Documents",
                "sizeBytes":9,
                "deletedAtMs":1000,
                "trashFileName":"keep.txt"
              }
            ]
            """.trimIndent(),
        )

        assertTrue("Tampered traversal entry must be rejected from listDeleted", repo.listDeleted().isEmpty())
        assertNull("Tampered traversal entry must not restore", repo.putBack("../../Documents"))
        assertTrue("Documents/keep.txt must remain intact after putBack", precious.exists())
        repo.eraseAllDeleted()
        assertTrue("Documents/keep.txt must remain intact after eraseAllDeleted", precious.exists())
    }

    @Test
    fun privateMetaDirMigratesLegacyMetadataAndIsolatesJson() {
        val privateMeta = Files.createTempDirectory("vibe-files-meta-").toFile()
        try {
            // Seed legacy external metadata via default repo (Release 19 layout).
            repo.createFolder("", "Downloads")
            File(tempRoot, "Downloads/report.pdf").writeText("pdf")
            repo.setOriginInfo("Downloads/report.pdf", "Browser")
            repo.deleteEntries(listOf("Downloads/report.pdf"), nowMs = 5000L)
            assertTrue(File(tempRoot, ".VibeDeleted/index.json").exists())
            assertTrue(File(tempRoot, ".VibeDeleted/.nomedia").exists())

            // Open with private metaDir (Release 20 layout) -> migrates & removes legacy JSON.
            val migratedRepo = FilesRepository(tempRoot, metaDir = privateMeta)
            val deleted = migratedRepo.listDeleted()
            assertEquals(1, deleted.size)
            assertEquals("report.pdf", deleted[0].name)
            assertEquals("Browser", deleted[0].originInfo)
            assertTrue(File(privateMeta, "index.json").exists())
            assertFalse(File(tempRoot, ".VibeDeleted/index.json").exists())
        } finally {
            privateMeta.deleteRecursively()
        }
    }

    @Test
    fun circularSymlinksAreSkippedWithoutInfiniteRecursion() {
        val docs = File(tempRoot, "Documents").apply { mkdirs() }
        File(docs, "real.txt").writeText("hello")
        val loopLink = File(docs, "loop")
        Files.createSymbolicLink(loopLink.toPath(), docs.toPath())

        val entries = repo.listDirectory("Documents")
        assertEquals(listOf("real.txt"), entries.map { it.name })
        assertEquals(5L, repo.computeFolderSize("Documents"))
        assertEquals(listOf("Documents"), repo.listAllFolderPaths())
        assertEquals(listOf("real.txt"), repo.search("real").map { it.name })
    }

    @Test
    fun folderDeleteAndPutBackPreserveDescendantOrigins() {
        repo.createFolder("", "Mail")
        File(tempRoot, "Mail/Ticket.pdf").writeText("ticket")
        repo.setOriginInfo("Mail/Ticket.pdf", "A mail from Rail tickets")

        val deleted = repo.deleteEntries(listOf("Mail"), nowMs = 1000L)
        assertEquals(1, deleted.size)
        assertEquals(mapOf("Ticket.pdf" to "A mail from Rail tickets"), deleted[0].descendantOrigins)

        // Create a conflicting Mail folder so putBack restores to "Mail (2)".
        repo.createFolder("", "Mail")
        val restored = repo.putBack(deleted[0].id)
        assertNotNull(restored)
        assertEquals("Mail (2)", restored!!.relativePath)
        assertEquals(
            "A mail from Rail tickets",
            repo.getEntry("Mail (2)/Ticket.pdf")?.originInfo,
        )
    }

    @Test
    fun corruptTrashIndexSalvagesOrphanSlotsAndStrictJsonRejectsTruncatedLiterals() {
        repo.createFolder("", "Documents")
        File(tempRoot, "Documents/saved.txt").writeText("important")
        repo.deleteEntries(listOf("Documents/saved.txt"), nowMs = 2000L)
        // Corrupt index.json on disk.
        File(tempRoot, ".VibeDeleted/index.json").writeText("[{\"id\": t")

        val salvaged = repo.listDeleted()
        assertEquals(1, salvaged.size)
        assertEquals("saved.txt", salvaged[0].name)

        var jsonRejected = false
        try {
            VibeJson.parseDeletedList("[{\"id\": t}]")
        } catch (_: IllegalArgumentException) {
            jsonRejected = true
        }
        assertTrue("Expected strict JSON parser to reject malformed literal", jsonRejected)
    }

    @Test
    fun caseOnlyRenamePreservesOriginMetadata() {
        repo.createFolder("", "Documents")
        File(tempRoot, "Documents/notes.txt").writeText("hello")
        repo.setOriginInfo("Documents/notes.txt", "Local note")

        val renamed = repo.renameEntry("Documents/notes.txt", "Notes.txt")
        assertEquals("Documents/Notes.txt", renamed.relativePath)
        assertEquals("Local note", renamed.originInfo)
        assertTrue(File(tempRoot, "Documents/Notes.txt").exists())
    }

    @Test
    fun pdfRenderSizePreservesAspectRatioForTallPages() {
        // Tall page (1:4 ratio): width must shrink proportionally when height hits 2400 cap.
        val (w, h) = FilesFormatting.computePdfRenderSize(pageWidth = 300, pageHeight = 1200)
        assertEquals(2400, h)
        assertEquals(600, w)

        // Standard A4 portrait (~1:1.414): width hits 1128, height stays well under 2400.
        val (a4w, a4h) = FilesFormatting.computePdfRenderSize(pageWidth = 595, pageHeight = 842)
        assertEquals(1128, a4w)
        assertEquals(1596, a4h)
    }

    @Test
    fun v5HomeOverviewCategoriesShortDatesAndBrowseSortingWork() {
        val now = millis(2026, 12, 17, 9, 41)
        assertEquals("64 GB used of 128 GB", FilesFormatting.formatStorageUsed(StorageSummary(64_000_000_000L, 128_000_000_000L)))
        assertEquals(0.5f, FilesFormatting.storageUsedFraction(StorageSummary(64_000_000_000L, 128_000_000_000L)), 0.0001f)
        assertEquals("1.4 GB", FilesFormatting.formatCategorySize(1_400_000_000L))
        assertEquals("9 GB", FilesFormatting.formatCategorySize(9_000_000_000L))
        assertEquals("14 GB", FilesFormatting.formatCategorySize(14_000_000_000L))
        assertEquals("12 items · 1.4 GB", FilesFormatting.formatBrowseSummary(12, 1_400_000_000L))
        assertEquals("Today", FilesFormatting.formatShortDate(millis(2026, 12, 17, 8, 0), now, zone))
        assertEquals("Mon", FilesFormatting.formatShortDate(millis(2026, 12, 14, 10, 0), now, zone))
        assertEquals("Dec 10", FilesFormatting.formatShortDate(millis(2026, 12, 10, 10, 0), now, zone))

        repo.createFolder("", "Downloads")
        repo.createFolder("", "Images")
        val dlPdf = File(tempRoot, "Downloads/review-notes.pdf").apply {
            writeBytes(ByteArray(2_000))
            setLastModified(millis(2026, 12, 17, 9, 10))
        }
        val imgJpg = File(tempRoot, "Images/cafe-0412.jpg").apply {
            writeBytes(ByteArray(5_000))
            setLastModified(millis(2026, 12, 14, 12, 0))
        }
        assertTrue(dlPdf.exists() && imgJpg.exists())

        val overview = repo.scanHomeOverview(recentLimit = 5)
        val byCat = overview.categories.associateBy { it.category }
        assertEquals(2_000L, byCat.getValue(FileCategory.Downloads).sizeBytes)
        assertEquals(2_000L, byCat.getValue(FileCategory.Documents).sizeBytes)
        assertEquals(5_000L, byCat.getValue(FileCategory.Images).sizeBytes)
        assertEquals(listOf("review-notes.pdf", "cafe-0412.jpg"), overview.recentFiles.map { it.name })

        val images = repo.listCategoryFiles(FileCategory.Images)
        assertEquals(listOf("cafe-0412.jpg"), images.map { it.name })

        val bySize = FilesFormatting.sortBrowseEntries(overview.recentFiles, FilesSortOrder.Size)
        assertEquals(listOf("cafe-0412.jpg", "review-notes.pdf"), bySize.map { it.name })
        val byName = FilesFormatting.sortBrowseEntries(overview.recentFiles, FilesSortOrder.Name)
        assertEquals(listOf("cafe-0412.jpg", "review-notes.pdf"), byName.map { it.name })
        assertEquals(FilesSortOrder.Name, FilesSortOrder.Date.next())
        assertEquals(FilesSortOrder.Size, FilesSortOrder.Name.next())
        assertEquals(FilesSortOrder.Date, FilesSortOrder.Size.next())
    }

    @Test
    fun legacyTrashDirectoryMigratesOnceAndIsIdempotent() {
        val freshRoot = java.nio.file.Files.createTempDirectory("vibe_files_mig_").toFile()
        try {
            // Nothing present -> nothing created.
            val emptyRepo = FilesRepository(freshRoot)
            assertFalse(File(freshRoot, FilesFormatting.TRASH_DIR_NAME).exists())
            assertFalse(File(freshRoot, FilesFormatting.LEGACY_TRASH_DIR_NAME).exists())
            assertTrue(emptyRepo.listDeleted().isEmpty())

            // Legacy trash folder present -> moved to .VibeDeleted and legacy removed.
            val legacyTrash = File(freshRoot, FilesFormatting.LEGACY_TRASH_DIR_NAME).apply { mkdirs() }
            File(legacyTrash, "items/slot1").mkdirs()
            File(legacyTrash, "items/slot1/note.txt").writeText("kept")
            val migratedRepo = FilesRepository(freshRoot)
            assertFalse(legacyTrash.exists())
            assertTrue(File(freshRoot, "${FilesFormatting.TRASH_DIR_NAME}/items/slot1/note.txt").exists())
            assertEquals("kept", File(freshRoot, "${FilesFormatting.TRASH_DIR_NAME}/items/slot1/note.txt").readText())

            // Second init is a no-op.
            assertFalse(migratedRepo.migrateLegacyTrashDirIfNeeded())
            val secondRepo = FilesRepository(freshRoot)
            assertFalse(secondRepo.migrateLegacyTrashDirIfNeeded())
            assertTrue(File(freshRoot, "${FilesFormatting.TRASH_DIR_NAME}/items/slot1/note.txt").exists())
        } finally {
            freshRoot.deleteRecursively()
        }
    }
}
