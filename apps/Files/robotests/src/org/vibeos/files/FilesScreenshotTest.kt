/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Verifies all 14 RamsFiles storybook screens (`files-main` through `files-erase`) against
 * `StorybookScreens` at OnePlus 15R (`macan`) 1272 x 2800 px @ 480 dpi resolution.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FilesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    // Sunday 13 December 2026, 20:16 UTC (matches mockup/apps/Files.kt)
    private val nowMs = millis(2026, 12, 13, 20, 16)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private val topFolders = listOf(
        FileEntry("Documents", "Documents", true, 24_000_000, nowMs, "", folderCount = 2, fileCount = 5),
        FileEntry("Downloads", "Downloads", true, 212_000_000, nowMs, "", fileCount = 14, appNote = "Browser saves here"),
        FileEntry("Mail", "Mail", true, 96_000_000, nowMs, "", fileCount = 38, appNote = "Mail keeps attachments here"),
        FileEntry("Music", "Music", true, 3_800_000_000, nowMs, "", fileCount = 412, appNote = "Listen plays these"),
        FileEntry("Photos", "Photos", true, 11_400_000_000, nowMs, "", folderCount = 0, fileCount = 1206, appNote = "Photos shows these"),
        FileEntry("Podcasts", "Podcasts", true, 540_000_000, nowMs, "", fileCount = 9, appNote = "Listen plays these"),
    )

    private val documentsFolders = listOf(
        FileEntry("Documents/Receipts", "Receipts", true, 0, nowMs, "Documents", folderCount = 0, fileCount = 0),
        FileEntry("Documents/Studio", "Studio", true, 18_000_000, nowMs, "Documents", folderCount = 0, fileCount = 6),
    )

    private val documentsFiles = listOf(
        FileEntry(
            "Documents/Icon sheet v4.pdf", "Icon sheet v4.pdf", false, 2_400_000,
            millis(2026, 12, 13, 19, 52), "Documents",
            originInfo = "A mail from Anna Weber, today at 19:48",
        ),
        FileEntry("Documents/Lease 2026.pdf", "Lease 2026.pdf", false, 1_100_000, millis(2026, 11, 3, 12, 0), "Documents"),
        FileEntry("Documents/Notes on the T3.txt", "Notes on the T3.txt", false, 4_000, millis(2026, 12, 11, 14, 0), "Documents"),
        FileEntry("Documents/Passport.jpg", "Passport.jpg", false, 2_600_000, millis(2026, 9, 2, 10, 0), "Documents"),
        FileEntry(
            "Documents/Studio budget.ods", "Studio budget.ods", false, 38_000,
            millis(2026, 12, 12, 18, 20), "Documents",
            originInfo = "A mail from Jonas Berg, yesterday at 18:02",
        ),
    )

    private val deletedEntries = listOf(
        DeletedEntry(
            id = "d1", name = "Boarding pass.pdf", isDirectory = false,
            originalRelativePath = "Downloads/Boarding pass.pdf", originalParentPath = "Downloads",
            sizeBytes = 180_000, deletedAtMs = millis(2026, 12, 13, 20, 14),
            trashFileName = "Boarding pass.pdf",
            originInfo = "Browser, from rail.example, 11 Dec at 08:02",
        ),
        DeletedEntry(
            id = "d2", name = "Draft budget.ods", isDirectory = false,
            originalRelativePath = "Documents/Draft budget.ods", originalParentPath = "Documents",
            sizeBytes = 31_000, deletedAtMs = millis(2026, 12, 12, 15, 0),
            trashFileName = "Draft budget.ods",
        ),
        DeletedEntry(
            id = "d3", name = "Invoice 0412.pdf", isDirectory = false,
            originalRelativePath = "Mail/Invoice 0412.pdf", originalParentPath = "Mail",
            sizeBytes = 220_000, deletedAtMs = millis(2026, 12, 9, 11, 0),
            trashFileName = "Invoice 0412.pdf",
        ),
        DeletedEntry(
            id = "d4", name = "Old icon sheet.pdf", isDirectory = false,
            originalRelativePath = "Documents/Old icon sheet.pdf", originalParentPath = "Documents",
            sizeBytes = 2_200_000, deletedAtMs = millis(2026, 12, 2, 16, 0),
            trashFileName = "Old icon sheet.pdf",
        ),
    )

    @Test
    fun filesMainMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-main",
            expectedContent = StorybookScreens.getValue("files-main"),
            actualContent = {
                MockScreen(status = "20:10") {
                    FilesMainContent(
                        folders = topFolders,
                        files = emptyList(),
                        searchQuery = "",
                        searchResults = emptyList(),
                        deletedCount = 4,
                        deletedTotalBytes = 2_600_000,
                        storageSummary = StorageSummary(87_000_000_000, 128_000_000_000),
                        nowMs = nowMs,
                        zoneId = zone,
                        onSearchChange = {},
                        onOpenFolder = {},
                        onOpenFile = {},
                        onOpenDeleted = {},
                        onNewFolder = {},
                        onSelect = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesFolderMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-folder",
            expectedContent = StorybookScreens.getValue("files-folder"),
            actualContent = {
                MockScreen(status = "20:11") {
                    FilesFolderContent(
                        folderName = "Documents",
                        parentName = "Files",
                        folders = documentsFolders,
                        files = documentsFiles,
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onClose = {},
                        onOpenFolder = {},
                        onOpenFile = {},
                        onRenameFolder = {},
                        onNewFolder = {},
                        onSelect = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesEmptyMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-empty",
            expectedContent = StorybookScreens.getValue("files-empty"),
            actualContent = {
                MockScreen(status = "20:11") {
                    FilesFolderContent(
                        folderName = "Receipts",
                        parentName = "Documents",
                        folders = emptyList(),
                        files = emptyList(),
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onClose = {},
                        onOpenFolder = {},
                        onOpenFile = {},
                        onRenameFolder = {},
                        onNewFolder = {},
                        onSelect = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesFileMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-file",
            expectedContent = StorybookScreens.getValue("files-file"),
            actualContent = {
                MockScreen(status = "20:12") {
                    FilesFileContent(
                        entry = documentsFiles[0],
                        backLabel = "Documents",
                        openCapability = OpenCapability.Internal(InternalViewerKind.Pdf),
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onClose = {},
                        onRename = {},
                        onShare = {},
                        onMove = {},
                        onCopy = {},
                        onDelete = {},
                        onOpen = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesAttachmentMatchesGolden() {
        val ticket = FileEntry(
            relativePath = "Mail/Ticket.pdf",
            name = "Ticket.pdf",
            isDirectory = false,
            sizeBytes = 86_000,
            lastModifiedMs = millis(2026, 12, 13, 17, 20),
            parentRelativePath = "Mail",
            originInfo = "A mail from Rail tickets, today at 17:20",
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-attachment",
            expectedContent = StorybookScreens.getValue("files-attachment"),
            actualContent = {
                MockScreen(status = "20:11") {
                    FilesFileContent(
                        entry = ticket,
                        backLabel = "Mail",
                        openCapability = OpenCapability.Internal(InternalViewerKind.Pdf),
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onClose = {},
                        onRename = {},
                        onShare = {},
                        onMove = {},
                        onCopy = {},
                        onDelete = {},
                        onOpen = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesFileNoAppMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-file-no-app",
            expectedContent = StorybookScreens.getValue("files-file-no-app"),
            actualContent = {
                MockScreen(status = "20:12") {
                    FilesFileContent(
                        entry = documentsFiles[4],
                        backLabel = "Documents",
                        openCapability = OpenCapability.None,
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onClose = {},
                        onRename = {},
                        onShare = {},
                        onMove = {},
                        onCopy = {},
                        onDelete = {},
                        onOpen = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesRenameMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-rename",
            expectedContent = StorybookScreens.getValue("files-rename"),
            actualContent = {
                MockScreen(status = "20:13") {
                    FilesRenameContent(
                        originalName = "Icon sheet v4.pdf",
                        draftName = "Icon sheet v4.pdf",
                        validation = NameValidation.Valid,
                        onDraftChange = {},
                        onBack = {},
                        onSave = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesNewFolderMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-new-folder",
            expectedContent = StorybookScreens.getValue("files-new-folder"),
            actualContent = {
                MockScreen(status = "20:13") {
                    FilesNewFolderContent(
                        parentName = "Documents",
                        draftName = "",
                        validation = NameValidation.Empty,
                        onDraftChange = {},
                        onBack = {},
                        onSave = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesSelectMatchesGolden() {
        val chosen = setOf(
            "Documents/Icon sheet v4.pdf",
            "Documents/Lease 2026.pdf",
            "Documents/Passport.jpg",
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-select",
            expectedContent = StorybookScreens.getValue("files-select"),
            actualContent = {
                MockScreen(status = "20:14") {
                    FilesSelectContent(
                        backLabel = "Documents",
                        folders = documentsFolders,
                        files = documentsFiles,
                        selectedPaths = chosen,
                        nowMs = nowMs,
                        zoneId = zone,
                        onToggleSelect = {},
                        onMove = {},
                        onCopy = {},
                        onDeleteSelected = {},
                        onShareSelected = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesMoveMatchesGolden() {
        val destinations = FilesFormatting.buildFlatFolderDestinations(
            allFolderPaths = listOf(
                "Documents", "Documents/Receipts", "Documents/Studio",
                "Downloads", "Mail", "Music", "Photos", "Podcasts",
            ),
            currentParentPath = "Documents",
            movingFolderPaths = emptySet(),
            pluralItems = true,
            includeRoot = false,
        )
        val moving = listOf(documentsFiles[0], documentsFiles[1], documentsFiles[3])
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-move",
            expectedContent = StorybookScreens.getValue("files-move"),
            actualContent = {
                MockScreen(status = "20:14") {
                    FilesMoveCopyContent(
                        isCopy = false,
                        backLabel = "Select",
                        summaryText = FilesFormatting.formatMoveCopySummary(moving, "Documents"),
                        destinations = destinations,
                        chosenPath = "Documents/Studio",
                        onChooseDestination = {},
                        onNewFolder = {},
                        onConfirm = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesShareMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-share",
            expectedContent = StorybookScreens.getValue("files-share"),
            actualContent = {
                MockScreen(status = "20:15") {
                    FilesShareContent(
                        backLabel = "Icon sheet v4.pdf",
                        summaryText = FilesFormatting.formatShareSummary(listOf(documentsFiles[0])),
                        onShareMessages = {},
                        onShareMail = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesDeletedMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-deleted",
            expectedContent = StorybookScreens.getValue("files-deleted"),
            actualContent = {
                MockScreen(status = "20:16") {
                    FilesDeletedContent(
                        entries = deletedEntries,
                        nowMs = nowMs,
                        zoneId = zone,
                        onOpenDeletedEntry = {},
                        onOpenErase = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesDeletedFileMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-deleted-file",
            expectedContent = StorybookScreens.getValue("files-deleted-file"),
            actualContent = {
                MockScreen(status = "20:16") {
                    FilesDeletedFileContent(
                        entry = deletedEntries[0],
                        nowMs = nowMs,
                        zoneId = zone,
                        onPutBack = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun filesEraseMatchesGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "files-erase",
            expectedContent = StorybookScreens.getValue("files-erase"),
            actualContent = {
                MockScreen(status = "20:16") {
                    FilesEraseContent(
                        count = 4,
                        totalBytes = 2_600_000,
                        onEraseForGood = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }
}
