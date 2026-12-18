/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.ActionRow
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import java.time.ZoneId

/**
 * VibeOS v5 screens for RamsFiles:
 * - Mockup-backed screens: [FilesHomeScreen] (`FilesHome.dc.html`), [FilesBrowseScreen] (`FilesBrowse.dc.html`).
 * - Native non-mockup screens built on the same `VibeTheme` and `com.vibeos.ui.*` components:
 *   [FilesSearchScreen], [FilesFileDetailScreen], [FilesFolderActionsScreen], [FilesRenameScreen],
 *   [FilesNewFolderScreen], [FilesSelectScreen], [FilesMoveCopyScreen], [FilesShareScreen],
 *   [FilesDeletedScreen], [FilesDeletedDetailScreen], [FilesEraseScreen],
 *   [FilesPermissionNeededScreen], and [FilesViewerScreen].
 */

/** Files › categories, storage bar, recent files (mockup `FilesHome`). */
@Composable
fun FilesHomeScreen(
    categories: List<CategorySummary>,
    storageSummary: StorageSummary,
    recentFiles: List<FileEntry>,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    showBrowseSection: Boolean = false,
    browseFolderCount: Int = 0,
    browseFileCount: Int = 0,
    deletedCount: Int = 0,
    deletedTotalBytes: Long = 0L,
    errorMessage: String? = null,
    onSearch: () -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenRecentFile: (FileEntry) -> Unit,
    onOpenInternalStorage: () -> Unit,
    onOpenDeleted: () -> Unit,
    onClose: () -> Unit,
) {
    val barInset = cssBorderInset()
    ListScreen(
        header = {
            ScreenHeader(title = FilesFormatting.ROOT_TITLE, nav = HeaderNav.home(onClose)) {
                CircleIconButton(VibeIcons.Search, "Search files", onClick = onSearch)
            }
        },
    ) {
        FilesGrid(
            items = categories,
            columns = 3,
            spacing = 12.dp,
            modifier = Modifier.padding(bottom = 8.dp),
        ) { summary ->
            FilesTileCard(
                icon = categoryIcon(summary.category),
                title = summary.category.title,
                subtitle = FilesFormatting.formatCategorySize(summary.sizeBytes),
                onClick = { onOpenCategory(summary.category) },
            )
        }

        SectionLabel("Storage", top = 20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .vibeClickable(onOpenInternalStorage)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText(FilesFormatting.formatStorageUsed(storageSummary), VibeTheme.type.label)
            val barShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .vibeOutline(barShape)
                    .padding(2.dp + barInset),
            ) {
                val fraction = FilesFormatting.storageUsedFraction(storageSummary)
                if (fraction > 0f) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .background(VibeTheme.colors.accent, barShape),
                    )
                }
            }
        }

        SectionLabel("Recent", top = 20.dp)
        if (recentFiles.isEmpty()) {
            VibeText(
                text = "No recent files.",
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            recentFiles.forEach { file ->
                FilesEntryRow(
                    name = file.name,
                    detail = FilesFormatting.formatRecentSubtitle(file, nowMs, zoneId),
                    icon = entryIcon(file),
                    onClick = { onOpenRecentFile(file) },
                )
            }
        }

        if (showBrowseSection || deletedCount > 0) {
            SectionLabel("Browse", top = 20.dp)
            if (showBrowseSection) {
                FilesEntryRow(
                    name = "Internal storage",
                    detail = FilesFormatting.formatFolderCounts(browseFolderCount, browseFileCount),
                    icon = VibeIcons.HardDrive,
                    onClick = onOpenInternalStorage,
                )
            }
            if (deletedCount > 0) {
                FilesEntryRow(
                    name = "Deleted",
                    detail = FilesFormatting.formatDeletedPageRowSubtitle(deletedCount, deletedTotalBytes),
                    icon = VibeIcons.Trash,
                    onClick = onOpenDeleted,
                )
            }
        }

        FilesErrorNotice(errorMessage)
    }
}

/** Files › folder or category browse list / grid (mockup `FilesBrowse`). */
@Composable
fun FilesBrowseScreen(
    title: String,
    entries: List<FileEntry>,
    sortOrder: FilesSortOrder,
    isGridView: Boolean,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    itemCount: Int = entries.size,
    totalBytes: Long = entries.sumOf { it.sizeBytes },
    backContentDescription: String = "Back",
    errorMessage: String? = null,
    onBack: () -> Unit,
    onToggleGridView: () -> Unit,
    onCycleSort: () -> Unit,
    onOpenEntry: (FileEntry) -> Unit,
    onMoreEntry: (FileEntry) -> Unit,
    onNewFolder: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    onRenameFolder: (() -> Unit)? = null,
    renameFolderSubtitle: String? = null,
) {
    val summaryStyle = vibeTextStyle(
        size = 14.sp,
        lineHeight = interNormalLineHeight(14.sp),
    ).copy(lineHeightStyle = FilesCssNormalLineHeight)

    ListScreen(
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack, backContentDescription),
            ) {
                CircleIconButton(
                    icon = VibeIcons.Grid,
                    contentDescription = if (isGridView) "List view" else "Grid view",
                    onClick = onToggleGridView,
                    filled = isGridView,
                )
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(
                text = FilesFormatting.formatBrowseSummary(itemCount, totalBytes),
                style = summaryStyle,
                alpha = VibeAlpha.Muted,
            )
            PillButton("Sort: ${sortOrder.label}", onClick = onCycleSort)
        }

        if (entries.isEmpty()) {
            VibeText(
                text = "No files.",
                style = VibeTheme.type.bodyMedium,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 20.dp, bottom = 12.dp),
            )
        } else if (isGridView) {
            FilesGrid(
                items = entries,
                columns = 2,
                spacing = 12.dp,
                modifier = Modifier.padding(top = 8.dp),
            ) { entry ->
                FilesTileCard(
                    icon = entryIcon(entry),
                    title = entry.name,
                    subtitle = FilesFormatting.formatBrowseSubtitle(entry, nowMs, zoneId),
                    onClick = { onOpenEntry(entry) },
                )
            }
        } else {
            entries.forEach { entry ->
                FilesEntryRow(
                    name = entry.name,
                    detail = FilesFormatting.formatBrowseSubtitle(entry, nowMs, zoneId),
                    icon = entryIcon(entry),
                    onClick = { onOpenEntry(entry) },
                ) {
                    CircleIconButton(
                        icon = VibeIcons.MoreVertical,
                        contentDescription = "More options for ${entry.name}",
                        onClick = { onMoreEntry(entry) },
                        size = 40.dp,
                        iconSize = 16.dp,
                    )
                }
            }
        }

        if (onRenameFolder != null) {
            Spacer(Modifier.height(16.dp))
            FilesEntryRow(
                name = "Rename this folder",
                detail = renameFolderSubtitle.orEmpty(),
                icon = VibeIcons.Pen,
                onClick = onRenameFolder,
            )
        }

        FilesErrorNotice(errorMessage)

        if (onNewFolder != null || (onSelect != null && entries.isNotEmpty())) {
            ActionRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
            ) {
                if (onNewFolder != null) {
                    PillButton("New folder", onClick = onNewFolder)
                }
                if (onSelect != null && entries.isNotEmpty()) {
                    PillButton("Select", onClick = onSelect)
                }
            }
        }
    }
}

/** Native v5 screen: recursive global search across external storage. */
@Composable
fun FilesSearchScreen(
    queryState: TextFieldState,
    results: List<FileEntry>,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onOpenEntry: (FileEntry) -> Unit,
) {
    val query = queryState.text.toString().trim()
    val pillShape = RoundedCornerShape(24.dp)
    ListScreen(
        header = {
            ScreenHeader(
                title = "Search",
                nav = HeaderNav.back(onBack, "Back to Files"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(pillShape)
                .vibeOutline(pillShape)
                .padding(horizontal = 16.dp + cssBorderInset()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted))
            VibeTextField(
                state = queryState,
                placeholder = "Search files",
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                contentDescription = "Search files",
            )
            if (query.isNotEmpty()) {
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Clear search",
                    onClick = { queryState.clearText() },
                    size = 32.dp,
                    iconSize = 14.dp,
                    outlined = false,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        when {
            query.isEmpty() -> {
                VibeText(
                    text = "Type a file or folder name to search storage.",
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }
            results.isEmpty() -> {
                VibeText(
                    text = "No files called \u201C$query\u201D.",
                    style = VibeTheme.type.bodyMedium,
                    alpha = VibeAlpha.Muted,
                )
            }
            else -> {
                results.forEach { entry ->
                    val detail = if (entry.isDirectory) {
                        val loc = if (entry.parentRelativePath.isEmpty()) FilesFormatting.ROOT_TITLE else entry.parentDisplayName
                        "In $loc · ${FilesFormatting.formatFolderCounts(entry.folderCount, entry.fileCount)}"
                    } else {
                        FilesFormatting.formatRecentSubtitle(entry, nowMs, zoneId)
                    }
                    FilesEntryRow(
                        name = entry.name,
                        detail = detail,
                        icon = entryIcon(entry),
                        onClick = { onOpenEntry(entry) },
                    )
                }
            }
        }
    }
}

/** Native v5 screen: file detail, metadata, and file operations (Rename, Share, Move, Copy, Delete, Open). */
@Composable
fun FilesFileDetailScreen(
    entry: FileEntry,
    backLabel: String,
    openCapability: OpenCapability,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = entry.name,
                nav = HeaderNav.back(onBack, "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("Delete", onClick = onDelete)
                    if (openCapability.canOpen) {
                        PillButton("Open", onClick = onOpen, filled = true)
                    }
                }
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(entryIcon(entry), size = 56.dp, iconSize = 24.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VibeText(
                    text = FilesFormatting.formatFileHeadState(entry.sizeBytes, openCapability),
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }
        }

        SectionLabel("Details", top = 20.dp)
        ListRow(
            title = entry.parentDisplayName,
            subtitle = FilesFormatting.folderFactKind(entry.parentRelativePath),
            height = 72.dp,
        )
        ListRow(
            title = FilesFormatting.formatTimestamp(entry.lastModifiedMs, nowMs, zoneId),
            subtitle = "Changed",
            height = 72.dp,
        )
        if (!entry.originInfo.isNullOrBlank()) {
            ListRow(
                title = entry.originInfo,
                subtitle = "Came from",
                height = 72.dp,
            )
        }

        SectionLabel("Actions", top = 24.dp)
        FilesEntryRow(
            name = "Rename",
            detail = "Its name, and nothing in it",
            icon = VibeIcons.Pen,
            onClick = onRename,
        )
        FilesEntryRow(
            name = "Share",
            detail = "A copy in Messages or Mail",
            icon = VibeIcons.Share,
            onClick = onShare,
        )
        FilesEntryRow(
            name = "Move",
            detail = "Move to another folder",
            icon = VibeIcons.Folder,
            onClick = onMove,
        )
        FilesEntryRow(
            name = "Copy",
            detail = "Keep a copy in another folder",
            icon = VibeIcons.Copy,
            onClick = onCopy,
        )

        FilesErrorNotice(errorMessage)
    }
}

/** Native v5 screen: overflow actions for a folder row tapped via More options. */
@Composable
fun FilesFolderActionsScreen(
    entry: FileEntry,
    backLabel: String,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onOpenFolder: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = entry.name,
                nav = HeaderNav.back(onBack, "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("Delete", onClick = onDelete)
                    PillButton("Open", onClick = onOpenFolder, filled = true)
                }
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(VibeIcons.Folder, size = 56.dp, iconSize = 24.dp)
            VibeText(
                text = FilesFormatting.formatFolderSubtitle(entry.folderCount, entry.fileCount, entry.appNote),
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
        }

        SectionLabel("Actions", top = 20.dp)
        FilesEntryRow(
            name = "Rename",
            detail = "Change this folder\u2019s name",
            icon = VibeIcons.Pen,
            onClick = onRename,
        )
        FilesEntryRow(
            name = "Move",
            detail = "Move folder and contents",
            icon = VibeIcons.Folder,
            onClick = onMove,
        )
        FilesEntryRow(
            name = "Copy",
            detail = "Copy folder and contents",
            icon = VibeIcons.Copy,
            onClick = onCopy,
        )

        FilesErrorNotice(errorMessage)
    }
}

/** Native v5 screen: rename a file or folder. */
@Composable
fun FilesRenameScreen(
    originalName: String,
    draftState: TextFieldState,
    validation: NameValidation,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val canSave = validation is NameValidation.Valid && draftState.text.toString().trim().isNotEmpty()
    ListScreen(
        header = {
            ScreenHeader(
                title = "Rename",
                nav = HeaderNav.back(onBack, "Back to $originalName"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = "Save",
                    onClick = if (canSave) onSave else null,
                    filled = canSave,
                    modifier = Modifier.blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                )
            }
        },
    ) {
        SectionLabel("Name", top = 8.dp)
        UnderlineTextField(
            state = draftState,
            placeholder = originalName,
            height = 44.dp,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = KeyboardActionHandler { if (canSave) onSave() },
            contentDescription = "Name",
        )
        val validationError = (validation as? NameValidation.Invalid)?.message ?: errorMessage
        FilesErrorNotice(validationError)
        Spacer(Modifier.height(16.dp))
        VibeText(
            text = "Back keeps the name as it was.",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
    }
}

/** Native v5 screen: create a new folder inside [parentName]. */
@Composable
fun FilesNewFolderScreen(
    parentName: String,
    draftState: TextFieldState,
    validation: NameValidation,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val canSave = validation is NameValidation.Valid
    ListScreen(
        header = {
            ScreenHeader(
                title = "New folder",
                nav = HeaderNav.back(onBack, "Back to $parentName"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = "Save",
                    onClick = if (canSave) onSave else null,
                    filled = canSave,
                    modifier = Modifier.blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                )
            }
        },
    ) {
        VibeText(
            text = "In $parentName",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
        SectionLabel("Name", top = 20.dp)
        UnderlineTextField(
            state = draftState,
            placeholder = "Invoices",
            height = 44.dp,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = KeyboardActionHandler { if (canSave) onSave() },
            contentDescription = "Name",
        )
        val validationError = (validation as? NameValidation.Invalid)?.message ?: errorMessage
        FilesErrorNotice(validationError)
        Spacer(Modifier.height(16.dp))
        VibeText(
            text = "Back makes no folder.",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
    }
}

/** Native v5 screen: multi-select rows with Move, Copy, Share, and Delete N actions. */
@Composable
fun FilesSelectScreen(
    backLabel: String,
    entries: List<FileEntry>,
    selectedPaths: Set<String>,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onToggleSelect: (FileEntry) -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDeleteSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onBack: () -> Unit,
) {
    val selectedCount = selectedPaths.size
    val hasSelection = selectedCount > 0
    val selectedFilesOnly = entries.any { !it.isDirectory && it.relativePath in selectedPaths } &&
        entries.none { it.isDirectory && it.relativePath in selectedPaths }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Select",
                nav = HeaderNav.back(onBack, "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 176.dp,
        overlay = {
            BottomFloating {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 12.dp)
                        .background(VibeTheme.colors.background),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ActionRow(modifier = Modifier.fillMaxWidth()) {
                        Chip("Move", onClick = if (hasSelection) onMove else null)
                        Chip("Copy", onClick = if (hasSelection) onCopy else null)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PillButton(
                            text = if (hasSelection) "Delete $selectedCount" else "Delete",
                            onClick = if (hasSelection) onDeleteSelected else null,
                        )
                        PillButton(
                            text = "Share",
                            onClick = if (selectedFilesOnly) onShareSelected else null,
                            filled = selectedFilesOnly,
                        )
                    }
                }
            }
        },
    ) {
        entries.forEach { entry ->
            val isSelected = entry.relativePath in selectedPaths
            FilesEntryRow(
                name = entry.name,
                detail = FilesFormatting.formatBrowseSubtitle(entry, nowMs, zoneId),
                icon = entryIcon(entry),
                onClick = { onToggleSelect(entry) },
                role = Role.Checkbox,
            ) {
                FilesSelectionIndicator(selected = isSelected)
            }
        }
        FilesErrorNotice(errorMessage)
    }
}

/** Native v5 screen: flat destination folder picker for Move, Copy, and SaveShared. */
@Composable
fun FilesMoveCopyScreen(
    isCopy: Boolean,
    backLabel: String,
    summaryText: String,
    destinations: List<FolderDestination>,
    chosenPath: String?,
    errorMessage: String? = null,
    busy: Boolean = false,
    onChooseDestination: (String) -> Unit,
    onNewFolder: () -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val actionWord = if (isCopy) "Copy" else "Move"
    val canAct = !busy && chosenPath != null && destinations.any {
        it.relativePath == chosenPath && !it.isCurrentLocation
    }

    ListScreen(
        header = {
            ScreenHeader(
                title = actionWord,
                nav = HeaderNav.back(onBack, "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("New folder", onClick = onNewFolder)
                    PillButton(
                        text = actionWord,
                        onClick = if (canAct) onConfirm else null,
                        filled = canAct,
                    )
                }
            }
        },
    ) {
        VibeText(
            text = summaryText,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
        SectionLabel("To the folder", top = 20.dp)
        destinations.forEach { dest ->
            val isChosen = !dest.isCurrentLocation && dest.relativePath == chosenPath
            FilesEntryRow(
                name = dest.name,
                detail = dest.locationLabel,
                icon = VibeIcons.Folder,
                onClick = if (dest.isCurrentLocation) null else ({ onChooseDestination(dest.relativePath) }),
                role = Role.RadioButton,
            ) {
                if (!dest.isCurrentLocation) {
                    FilesSelectionIndicator(selected = isChosen)
                }
            }
        }
        FilesErrorNotice(errorMessage)
    }
}

/** Native v5 screen: deterministic share targets (Messages, Mail); originals remain untouched. */
@Composable
fun FilesShareScreen(
    backLabel: String,
    summaryText: String,
    onShareMessages: () -> Unit,
    onShareMail: () -> Unit,
    onBack: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Share",
                nav = HeaderNav.back(onBack, "Back to $backLabel"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        VibeText(
            text = summaryText,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        FilesEntryRow(
            name = "In Messages",
            detail = "To a person, in a new message",
            icon = VibeIcons.Message,
            onClick = onShareMessages,
        )
        FilesEntryRow(
            name = "In Mail",
            detail = "As an attachment to a new mail",
            icon = VibeIcons.Mail,
            onClick = onShareMail,
        )
    }
}

/** Native v5 screen: Deleted items newest-first + step-1 Erase deleted files row. */
@Composable
fun FilesDeletedScreen(
    entries: List<DeletedEntry>,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedEntry: (DeletedEntry) -> Unit,
    onOpenErase: () -> Unit,
    onBack: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Deleted",
                nav = HeaderNav.back(onBack, "Back to ${FilesFormatting.ROOT_TITLE}"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (entries.isEmpty()) {
            VibeText(
                text = "No deleted files.",
                style = VibeTheme.type.bodyMedium,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 12.dp),
            )
            return@ListScreen
        }

        val totalBytes = entries.sumOf { it.sizeBytes }
        entries.forEach { entry ->
            val icon = if (entry.isDirectory) {
                VibeIcons.Folder
            } else {
                fileIcon(FilesFormatting.iconKindForName(entry.name))
            }
            FilesEntryRow(
                name = entry.name,
                detail = "${FilesFormatting.formatSize(entry.sizeBytes)} · ${
                    FilesFormatting.formatDeletedRowSubtitle(entry, nowMs, zoneId)
                }",
                icon = icon,
                onClick = { onOpenDeletedEntry(entry) },
            )
        }

        SectionLabel("Erase", top = 28.dp)
        FilesEntryRow(
            name = "Erase deleted files",
            detail = FilesFormatting.formatErasePageRowSubtitle(entries.size, totalBytes),
            icon = VibeIcons.Trash,
            onClick = onOpenErase,
        )
    }
}

/** Native v5 screen: read-only deleted item details with Put back restoration action. */
@Composable
fun FilesDeletedDetailScreen(
    entry: DeletedEntry,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onPutBack: () -> Unit,
    onBack: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = entry.name,
                nav = HeaderNav.back(onBack, "Back to Deleted"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = "Put back",
                    onClick = onPutBack,
                    filled = true,
                    modifier = Modifier.blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                )
            }
        },
    ) {
        VibeText(
            text = FilesFormatting.formatDeletedHeadLine(entry.deletedAtMs, nowMs, zoneId),
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        ListRow(
            title = entry.originalParentDisplayName,
            subtitle = "Where it was, and where Put back returns it",
            height = 72.dp,
        )
        ListRow(
            title = FilesFormatting.formatSize(entry.sizeBytes),
            subtitle = "Size",
            height = 72.dp,
        )
        if (!entry.originInfo.isNullOrBlank()) {
            ListRow(
                title = entry.originInfo,
                subtitle = "Came from",
                height = 72.dp,
            )
        }
        FilesErrorNotice(errorMessage)
    }
}

/** Native v5 screen: step-2 permanent Erase confirmation. */
@Composable
fun FilesEraseScreen(
    count: Int,
    totalBytes: Long,
    errorMessage: String? = null,
    onEraseForGood: () -> Unit,
    onBack: () -> Unit,
) {
    val canErase = count > 0
    ListScreen(
        header = {
            ScreenHeader(
                title = "Erase",
                nav = HeaderNav.back(onBack, "Back to Deleted"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomStart) {
                PillButton(
                    text = FilesFormatting.formatEraseButtonLabel(count),
                    onClick = if (canErase) onEraseForGood else null,
                    filled = canErase,
                    modifier = Modifier.blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                )
            }
        },
    ) {
        VibeText(
            text = FilesFormatting.formatEraseBody(count, totalBytes),
            style = VibeTheme.type.bodyLarge,
        )
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = "Back keeps them in Deleted.",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
        FilesErrorNotice(errorMessage)
    }
}

/** Native v5 screen: fallback shown only if All Files access was manually revoked in Settings. */
@Composable
fun FilesPermissionNeededScreen(
    onOpenPermissionSettings: () -> Unit,
    onClose: () -> Unit,
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = FilesFormatting.ROOT_TITLE,
                nav = HeaderNav.home(onClose),
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = "Allow access",
                    onClick = onOpenPermissionSettings,
                    filled = true,
                    modifier = Modifier.blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp),
                )
            }
        },
    ) {
        VibeText(
            text = "Files needs permission to read and organise the folders on this phone.",
            style = VibeTheme.type.bodyLarge,
        )
    }
}
