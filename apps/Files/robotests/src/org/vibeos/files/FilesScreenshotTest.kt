/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Robolectric Native Graphics (`1272 x 2800 px` @ `480 dpi` / DPR 3) VibeOS v5 screenshot tests
 * capturing both Files mockups (`FilesHome`, `FilesBrowse`) through production `RamsFilesLib`
 * composables for offline pixelmatch scoring, plus render verification for all native non-mockup
 * v5 screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FilesScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    // Thursday 17 December 2026, 09:41 UTC -> Dec 17 = "Today", Dec 14 = "Mon", Dec 10 = "Dec 10".
    private val nowMs = millis(2026, 12, 17, 9, 41)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    // Matches FilesHome.dc.html categories, storage, and recent files exactly.
    private val mockupCategories = listOf(
        CategorySummary(FileCategory.Downloads, 1_400_000_000L, 12),
        CategorySummary(FileCategory.Images, 14_000_000_000L, 420),
        CategorySummary(FileCategory.Videos, 9_000_000_000L, 18),
        CategorySummary(FileCategory.Audio, 3_000_000_000L, 140),
        CategorySummary(FileCategory.Documents, 2_000_000_000L, 84),
        CategorySummary(FileCategory.Apps, 28_000_000_000L, 16),
    )

    private val mockupStorage = StorageSummary(
        freeBytes = 64_000_000_000L,
        totalBytes = 128_000_000_000L,
    )

    private val mockupRecentFiles = listOf(
        FileEntry("Downloads/review-notes.pdf", "review-notes.pdf", false, 240_000L, millis(2026, 12, 17, 9, 10), "Downloads"),
        FileEntry("Images/cafe-0412.jpg", "cafe-0412.jpg", false, 3_100_000L, millis(2026, 12, 17, 8, 30), "Images"),
        FileEntry("Downloads/train-times.pdf", "train-times.pdf", false, 88_000L, millis(2026, 12, 14, 15, 0), "Downloads"),
    )

    // Matches FilesBrowse.dc.html Downloads entries exactly.
    private val mockupBrowseDownloads = listOf(
        FileEntry("Downloads/review-notes.pdf", "review-notes.pdf", false, 240_000L, millis(2026, 12, 17, 9, 10), "Downloads"),
        FileEntry("Downloads/cafe-0412.jpg", "cafe-0412.jpg", false, 3_100_000L, millis(2026, 12, 17, 8, 30), "Downloads"),
        FileEntry("Downloads/train-times.pdf", "train-times.pdf", false, 88_000L, millis(2026, 12, 14, 15, 0), "Downloads"),
        FileEntry("Downloads/exports.zip", "exports.zip", false, 420_000_000L, millis(2026, 12, 14, 11, 20), "Downloads"),
        FileEntry("Downloads/walkthrough.mp4", "walkthrough.mp4", false, 880_000_000L, millis(2026, 12, 10, 18, 0), "Downloads"),
        FileEntry("Downloads/voice-memo-03.m4a", "voice-memo-03.m4a", false, 2_200_000L, millis(2026, 12, 9, 14, 0), "Downloads"),
        FileEntry("Downloads/recipe.txt", "recipe.txt", false, 4_000L, millis(2026, 12, 9, 11, 0), "Downloads"),
        FileEntry("Downloads/screenshot-1209.png", "screenshot-1209.png", false, 1_100_000L, millis(2026, 12, 9, 9, 0), "Downloads"),
    )

    private val mockupScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "FilesHome" to {
            VibeTheme {
                FilesHomeScreen(
                    categories = mockupCategories,
                    storageSummary = mockupStorage,
                    recentFiles = mockupRecentFiles,
                    nowMs = nowMs,
                    zoneId = zone,
                    showBrowseSection = false,
                    onSearch = {},
                    onOpenCategory = {},
                    onOpenRecentFile = {},
                    onOpenInternalStorage = {},
                    onOpenDeleted = {},
                    onClose = {},
                )
            }
        },
        "FilesBrowse" to {
            VibeTheme {
                FilesBrowseScreen(
                    title = "Downloads",
                    entries = mockupBrowseDownloads,
                    sortOrder = FilesSortOrder.Date,
                    isGridView = false,
                    nowMs = nowMs,
                    zoneId = zone,
                    itemCount = 12,
                    totalBytes = 1_400_000_000L,
                    onBack = {},
                    onToggleGridView = {},
                    onCycleSort = {},
                    onOpenEntry = {},
                    onMoreEntry = {},
                )
            }
        },
    )

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter != null) {
            mockupScreens.filter { it.first in filter }
        } else {
            mockupScreens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir, content = content)
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(selected.size, captured)
    }

    @Test
    fun nativeNonMockupScreensRenderAtMacanResolution() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val tempDir = Files.createTempDirectory("v5-files-viewer-").toFile()
        val sampleTextFile = File(tempDir, "recipe.txt").apply { writeText("Sourdough starter notes") }
        val sampleFolder = FileEntry("Documents", "Documents", true, 24_000_000L, nowMs, "", folderCount = 2, fileCount = 5)
        val sampleFile = mockupBrowseDownloads.first().copy(originInfo = "A mail from Anna Weber, today at 09:00")
        val sampleDeleted = DeletedEntry(
            id = "d1",
            name = "Boarding pass.pdf",
            isDirectory = false,
            originalRelativePath = "Downloads/Boarding pass.pdf",
            originalParentPath = "Downloads",
            sizeBytes = 180_000L,
            deletedAtMs = nowMs,
            trashFileName = "Boarding pass.pdf",
            originInfo = "Browser, from rail.example",
        )
        val destinations = FilesFormatting.buildFlatFolderDestinations(
            allFolderPaths = listOf("Documents", "Downloads", "Mail"),
            currentParentPath = "Downloads",
            movingFolderPaths = emptySet(),
            pluralItems = false,
        )
        val manyDestinations = FilesFormatting.buildFlatFolderDestinations(
            allFolderPaths = listOf(
                "Archive", "Documents", "Documents/Invoices", "Documents/Notes",
                "Downloads", "Mail", "Music", "Photos", "Photos/2026",
                "Projects", "Receipts", "Reference", "Travel", "Work",
            ),
            currentParentPath = "Downloads",
            movingFolderPaths = emptySet(),
            pluralItems = false,
        )

        val nativeScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "FilesBrowseGrid" to {
                VibeTheme {
                    FilesBrowseScreen(
                        title = "Downloads",
                        entries = mockupBrowseDownloads,
                        sortOrder = FilesSortOrder.Name,
                        isGridView = true,
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onToggleGridView = {},
                        onCycleSort = {},
                        onOpenEntry = {},
                        onMoreEntry = {},
                        onNewFolder = {},
                        onSelect = {},
                    )
                }
            },
            "FilesSearch" to {
                VibeTheme {
                    FilesSearchScreen(
                        queryState = rememberTextFieldState("pdf"),
                        results = listOf(mockupBrowseDownloads[0], mockupBrowseDownloads[2]),
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onOpenEntry = {},
                    )
                }
            },
            "FilesFileDetail" to {
                VibeTheme {
                    FilesFileDetailScreen(
                        entry = sampleFile,
                        backLabel = "Downloads",
                        openCapability = OpenCapability.Internal(InternalViewerKind.Pdf),
                        nowMs = nowMs,
                        zoneId = zone,
                        onBack = {},
                        onRename = {},
                        onShare = {},
                        onMove = {},
                        onCopy = {},
                        onDelete = {},
                        onOpen = {},
                    )
                }
            },
            "FilesFolderActions" to {
                VibeTheme {
                    FilesFolderActionsScreen(
                        entry = sampleFolder,
                        backLabel = "Internal storage",
                        onBack = {},
                        onOpenFolder = {},
                        onRename = {},
                        onMove = {},
                        onCopy = {},
                        onDelete = {},
                    )
                }
            },
            "FilesRename" to {
                VibeTheme {
                    FilesRenameScreen(
                        originalName = sampleFile.name,
                        draftState = rememberTextFieldState(sampleFile.name),
                        validation = NameValidation.Valid,
                        onBack = {},
                        onSave = {},
                    )
                }
            },
            "FilesNewFolder" to {
                VibeTheme {
                    FilesNewFolderScreen(
                        parentName = "Documents",
                        draftState = rememberTextFieldState(),
                        validation = NameValidation.Empty,
                        onBack = {},
                        onSave = {},
                    )
                }
            },
            "FilesSelect" to {
                VibeTheme {
                    FilesSelectScreen(
                        backLabel = "Downloads",
                        entries = mockupBrowseDownloads,
                        selectedPaths = setOf(mockupBrowseDownloads[0].relativePath),
                        nowMs = nowMs,
                        zoneId = zone,
                        onToggleSelect = {},
                        onMove = {},
                        onCopy = {},
                        onDeleteSelected = {},
                        onShareSelected = {},
                        onBack = {},
                    )
                }
            },
            "FilesMoveCopy" to {
                VibeTheme {
                    FilesMoveCopyScreen(
                        isCopy = false,
                        backLabel = "Downloads",
                        summaryText = FilesFormatting.formatMoveCopySummary(listOf(sampleFile), "Downloads"),
                        destinations = destinations,
                        chosenPath = "Documents",
                        onChooseDestination = {},
                        onNewFolder = {},
                        onConfirm = {},
                        onBack = {},
                    )
                }
            },
            "FilesMoveCopyScrolled" to {
                VibeTheme {
                    FilesMoveCopyScreen(
                        isCopy = false,
                        backLabel = "Downloads",
                        summaryText = FilesFormatting.formatMoveCopySummary(listOf(sampleFile), "Downloads"),
                        destinations = manyDestinations,
                        chosenPath = "Documents",
                        onChooseDestination = {},
                        onNewFolder = {},
                        onConfirm = {},
                        onBack = {},
                    )
                }
            },
            "FilesShare" to {
                VibeTheme {
                    FilesShareScreen(
                        backLabel = sampleFile.name,
                        summaryText = FilesFormatting.formatShareSummary(listOf(sampleFile)),
                        onShareMessages = {},
                        onShareMail = {},
                        onBack = {},
                    )
                }
            },
            "FilesDeleted" to {
                VibeTheme {
                    FilesDeletedScreen(
                        entries = listOf(sampleDeleted),
                        nowMs = nowMs,
                        zoneId = zone,
                        onOpenDeletedEntry = {},
                        onOpenErase = {},
                        onBack = {},
                    )
                }
            },
            "FilesDeletedDetail" to {
                VibeTheme {
                    FilesDeletedDetailScreen(
                        entry = sampleDeleted,
                        nowMs = nowMs,
                        zoneId = zone,
                        onPutBack = {},
                        onBack = {},
                    )
                }
            },
            "FilesErase" to {
                VibeTheme {
                    FilesEraseScreen(
                        count = 1,
                        totalBytes = sampleDeleted.sizeBytes,
                        onEraseForGood = {},
                        onBack = {},
                    )
                }
            },
            "FilesPermissionNeeded" to {
                VibeTheme {
                    FilesPermissionNeededScreen(
                        onOpenPermissionSettings = {},
                        onClose = {},
                    )
                }
            },
            "FilesViewerText" to {
                VibeTheme {
                    FilesViewerScreen(
                        file = sampleTextFile,
                        displayName = sampleTextFile.name,
                        viewerKind = InternalViewerKind.Text,
                        onBack = {},
                    )
                }
            },
        )

        try {
            val outDir = RamsScreenshotRule.resolveV5CaptureDir()
            for ((name, content) in nativeScreens) {
                screenshotRule.composeRule.mainClock.autoAdvance = false
                val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir, content = content)
                assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
                assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
                bmp.recycle()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun filesSearchBarStaysPinnedAndUndimmedOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val manyResults = (1..16).map { i ->
            FileEntry("Downloads/Document_$i.pdf", "Document_$i.pdf", false, 240_000L, nowMs, "Downloads")
        }
        screenshotRule.composeRule.mainClock.autoAdvance = false

        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                FilesSearchScreen(
                    queryState = rememberTextFieldState("pdf"),
                    results = manyResults,
                    nowMs = nowMs,
                    zoneId = zone,
                    onBack = {},
                    onOpenEntry = {},
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val fieldBefore = screenshotRule.composeRule
            .onNodeWithContentDescription("Search files")
            .fetchSemanticsNode().boundsInRoot
        val firstRowBefore = screenshotRule.composeRule
            .onNodeWithText("Document_1.pdf")
            .fetchSemanticsNode().boundsInRoot
        try {
            // Outer 48 dp pill sits at headerHeight = 104 dp = 312 px .. 456 px (at 3x DPR).
            val topSum = brightestRgbSum(bmpTop, 636, 312, 320)
            val botSum = brightestRgbSum(bmpTop, 636, 448, 456)
            assertTrue("Files search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Files search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        val bmpScrolled = screenshotRule.captureScreen(name = "FilesSearchScrolled") {
            VibeTheme {
                FilesSearchScreen(
                    queryState = rememberTextFieldState("pdf"),
                    results = manyResults,
                    nowMs = nowMs,
                    zoneId = zone,
                    onBack = {},
                    onOpenEntry = {},
                    scrollState = ScrollState(initial = 480),
                )
            }
        }
        try {
            val fieldAfter = screenshotRule.composeRule
                .onNodeWithContentDescription("Search files")
                .fetchSemanticsNode().boundsInRoot
            val firstRowAfter = screenshotRule.composeRule
                .onNodeWithText("Document_1.pdf")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(fieldBefore.top, fieldAfter.top, 0.5f)
            assertEquals(fieldBefore.bottom, fieldAfter.bottom, 0.5f)
            assertTrue("Files search results must scroll upward", firstRowAfter.top < firstRowBefore.top - 400f)
            assertEquals(
                "Pinned Files search pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(920, 384),
            )
        } finally {
            bmpScrolled.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }
}
