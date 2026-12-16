/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Section
import java.time.ZoneId

/**
 * All 14 RamsFiles screens matching `mockup/apps/Files.kt` and `DESIGN-RULES.md`.
 * Every screen is written as a `ColumnScope` composable so both production [FilesActivity]
 * (inside `RamsScreen`) and Robolectric RNG golden tests (inside `MockScreen`) execute the exact
 * same UI code.
 */

/** Screen 1 (`files-main`): Top of Files — search, folders/files A–Z, Deleted row, free space, Select. */
@Composable
fun ColumnScope.FilesMainContent(
    folders: List<FileEntry>,
    files: List<FileEntry>,
    searchQuery: String,
    searchResults: List<FileEntry>,
    deletedCount: Int,
    deletedTotalBytes: Long,
    storageSummary: StorageSummary,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onSearchChange: (String) -> Unit,
    onOpenFolder: (FileEntry) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    onOpenDeleted: () -> Unit,
    onNewFolder: () -> Unit,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    Header(FilesFormatting.ROOT_TITLE, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Field(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = "Search files",
        modifier = Modifier.fillMaxWidth(),
        search = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        contentDescription = "Search files",
    )

    val isSearching = searchQuery.trim().isNotEmpty()
    val (displayFolders, displayFiles) = if (isSearching) {
        FilesFormatting.sortEntries(searchResults)
    } else {
        folders to files
    }

    LazyColumn(
        Modifier
            .weight(1f)
            .clipToBounds(),
    ) {
        if (isSearching && displayFolders.isEmpty() && displayFiles.isEmpty()) {
            item(key = "empty_search") {
                Column {
                    Spacer(Modifier.height(28.dp))
                    Label(
                        "No files called “${searchQuery.trim()}”.",
                        size = 17.sp,
                        color = Rams.QuietInk,
                    )
                }
            }
        } else if (!isSearching && displayFolders.isEmpty() && displayFiles.isEmpty()) {
            item(key = "empty_root") {
                Column {
                    Spacer(Modifier.height(28.dp))
                    Label("No files.", size = 17.sp, color = Rams.QuietInk)
                    if (deletedCount > 0) {
                        Spacer(Modifier.height(28.dp))
                        Hairline()
                        PageRow(
                            title = "Deleted",
                            state = FilesFormatting.formatDeletedPageRowSubtitle(deletedCount, deletedTotalBytes),
                            onClick = onOpenDeleted,
                            tabularState = true,
                        )
                    }
                }
            }
        } else {
            if (displayFolders.isNotEmpty()) {
                item(key = "hdr:folders") { Section("Folders") }
                itemsIndexed(
                    items = displayFolders,
                    key = { _, folder -> "dir:${folder.relativePath}" },
                ) { idx, folder ->
                    Column {
                        if (idx > 0) Hairline()
                        val about = if (isSearching && folder.parentRelativePath.isNotEmpty()) {
                            "In ${folder.parentDisplayName}  ·  ${
                                FilesFormatting.formatFolderCounts(folder.folderCount, folder.fileCount)
                            }"
                        } else {
                            FilesFormatting.formatFolderSubtitle(
                                folder.folderCount,
                                folder.fileCount,
                                folder.appNote,
                            )
                        }
                        val sizeText = if (folder.sizeBytes <= 0L) {
                            ""
                        } else {
                            FilesFormatting.formatSize(folder.sizeBytes)
                        }
                        FileItemRow(
                            name = folder.name,
                            about = about,
                            size = sizeText,
                            onClick = { onOpenFolder(folder) },
                        )
                    }
                }
            }
            if (displayFiles.isNotEmpty()) {
                item(key = "hdr:files") { Section("Files") }
                itemsIndexed(
                    items = displayFiles,
                    key = { _, file -> "file:${file.relativePath}" },
                ) { idx, file ->
                    Column {
                        if (idx > 0) Hairline()
                        val timeText = FilesFormatting.formatTimestamp(file.lastModifiedMs, nowMs, zoneId)
                        val about = if (isSearching) {
                            "In ${file.parentDisplayName}  ·  $timeText"
                        } else {
                            timeText
                        }
                        FileItemRow(
                            name = file.name,
                            about = about,
                            size = FilesFormatting.formatSize(file.sizeBytes),
                            onClick = { onOpenFile(file) },
                        )
                    }
                }
            }
            if (!isSearching && deletedCount > 0) {
                item(key = "deleted_row") {
                    Column {
                        Spacer(Modifier.height(28.dp))
                        Hairline()
                        PageRow(
                            title = "Deleted",
                            state = FilesFormatting.formatDeletedPageRowSubtitle(deletedCount, deletedTotalBytes),
                            onClick = onOpenDeleted,
                            tabularState = true,
                        )
                    }
                }
            }
        }
    }

    InlineErrorLine(errorMessage)
    NewFolderPairRow(onNewFolder = onNewFolder)
    Footer {
        Label(
            FilesFormatting.formatStorageFree(storageSummary),
            size = 15.sp,
            color = Rams.QuietInk,
            tabular = true,
        )
        Spacer(Modifier.weight(1f))
        if (!isSearching && (folders.isNotEmpty() || files.isNotEmpty())) {
            ForwardButton("Select", onClick = onSelect)
        }
    }
}

/** Screens 2 & 3 (`files-folder`, `files-empty`): An opened folder (non-empty or empty). */
@Composable
fun ColumnScope.FilesFolderContent(
    folderName: String,
    parentName: String,
    folders: List<FileEntry>,
    files: List<FileEntry>,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenFolder: (FileEntry) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    onRenameFolder: () -> Unit,
    onNewFolder: () -> Unit,
    onSelect: () -> Unit,
) {
    Header(folderName, back = parentName, onBack = onBack, onClose = onClose)

    val isEmpty = folders.isEmpty() && files.isEmpty()
    if (isEmpty) {
        Spacer(Modifier.height(28.dp))
        Label("No files.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow(
            title = "Rename this folder",
            state = FilesFormatting.formatRenameFolderSubtitle(folderName, parentName),
            onClick = onRenameFolder,
        )
        Spacer(Modifier.weight(1f))
        InlineErrorLine(errorMessage)
        NewFolderPairRow(onNewFolder = onNewFolder)
        Footer {}
        return
    }

    LazyColumn(
        Modifier
            .weight(1f)
            .clipToBounds(),
    ) {
        folderEntriesItems(
            folders = folders,
            files = files,
            selectedPaths = null,
            nowMs = nowMs,
            zoneId = zoneId,
            onEntryClick = { entry ->
                if (entry.isDirectory) onOpenFolder(entry) else onOpenFile(entry)
            },
        )
        item(key = "rename_folder") {
            Column {
                Spacer(Modifier.height(28.dp))
                Hairline()
                PageRow(
                    title = "Rename this folder",
                    state = FilesFormatting.formatRenameFolderSubtitle(folderName, parentName),
                    onClick = onRenameFolder,
                )
            }
        }
    }
    InlineErrorLine(errorMessage)
    NewFolderPairRow(onNewFolder = onNewFolder)
    Footer {
        Label(
            FilesFormatting.formatFolderCounts(folders.size, files.size),
            size = 15.sp,
            color = Rams.QuietInk,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton("Select", onClick = onSelect)
    }
}

/** Screens 4, 5, 6 (`files-file`, `files-attachment`, `files-file-no-app`): A file's detail page. */
@Composable
fun ColumnScope.FilesFileContent(
    entry: FileEntry,
    backLabel: String,
    openCapability: OpenCapability,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
) {
    Header(null, back = backLabel, onBack = onBack, onClose = onClose)
    FileHead(
        name = entry.name,
        state = FilesFormatting.formatFileHeadState(entry.sizeBytes, openCapability),
    )
    Column(
        Modifier
            .weight(1f)
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        FileDetailRow(
            value = entry.parentDisplayName,
            kind = FilesFormatting.folderFactKind(entry.parentRelativePath),
        )
        Hairline()
        FileDetailRow(
            value = FilesFormatting.formatTimestamp(entry.lastModifiedMs, nowMs, zoneId),
            kind = "Changed",
        )
        if (!entry.originInfo.isNullOrBlank()) {
            Hairline()
            FileDetailRow(value = entry.originInfo, kind = "Came from")
        }
        Hairline()
        PageRow("Rename", "Its name, and nothing in it", onClick = onRename)
        Hairline()
        PageRow("Share", "A copy in Messages or Mail", onClick = onShare)
        Hairline()
    }
    InlineErrorLine(errorMessage)
    MoveCopyPairRow(enabled = true, onMove = onMove, onCopy = onCopy)
    Footer {
        HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
        if (openCapability.canOpen) {
            Spacer(Modifier.weight(1f))
            ForwardButton("Open", onClick = onOpen)
        }
    }
}

/** Screen 7 (`files-rename`): Rename a file or folder. */
@Composable
fun ColumnScope.FilesRenameContent(
    originalName: String,
    draftName: String,
    validation: NameValidation,
    errorMessage: String? = null,
    onDraftChange: (String) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val canSave = validation is NameValidation.Valid && draftName.trim().isNotEmpty()
    Header("Rename", back = originalName, close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    FormField(
        label = "Name",
        text = draftName,
        onTextChange = onDraftChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (canSave) onSave() }),
    )
    if (validation is NameValidation.Invalid) {
        Label(validation.message, size = 14.sp, color = Rams.Red)
        Spacer(Modifier.height(8.dp))
    } else if (!errorMessage.isNullOrBlank()) {
        Label(errorMessage, size = 14.sp, color = Rams.Red)
        Spacer(Modifier.height(8.dp))
    }
    BackNote("Back keeps the name as it was.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        if (canSave) {
            ForwardButton("Save", onClick = onSave)
        } else {
            HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
        }
    }
}

/** Screen 8 (`files-new-folder`): Create a new folder inside [parentName]. */
@Composable
fun ColumnScope.FilesNewFolderContent(
    parentName: String,
    draftName: String,
    validation: NameValidation,
    errorMessage: String? = null,
    onDraftChange: (String) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val canSave = validation is NameValidation.Valid
    Header("New folder", back = parentName, close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label("In $parentName", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    FormField(
        label = "Name",
        text = draftName,
        onTextChange = onDraftChange,
        example = "Invoices",
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (canSave) onSave() }),
    )
    if (validation is NameValidation.Invalid) {
        Label(validation.message, size = 14.sp, color = Rams.Red)
        Spacer(Modifier.height(8.dp))
    } else if (!errorMessage.isNullOrBlank()) {
        Label(errorMessage, size = 14.sp, color = Rams.Red)
        Spacer(Modifier.height(8.dp))
    }
    BackNote("Back makes no folder.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        if (canSave) {
            ForwardButton("Save", onClick = onSave)
        } else {
            HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
        }
    }
}

/** Screen 9 (`files-select`): Multi-select rows with indicator lights, Move/Copy, Delete N, Share. */
@Composable
fun ColumnScope.FilesSelectContent(
    backLabel: String,
    folders: List<FileEntry>,
    files: List<FileEntry>,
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
    onClose: () -> Unit,
) {
    val selectedCount = selectedPaths.size
    val hasSelection = selectedCount > 0
    val selectedFilesOnly = files.any { it.relativePath in selectedPaths } &&
        folders.none { it.relativePath in selectedPaths }

    Header("Select", back = backLabel, onBack = onBack, onClose = onClose)
    LazyColumn(
        Modifier
            .weight(1f)
            .clipToBounds(),
    ) {
        folderEntriesItems(
            folders = folders,
            files = files,
            selectedPaths = selectedPaths,
            nowMs = nowMs,
            zoneId = zoneId,
            onEntryClick = onToggleSelect,
        )
    }
    InlineErrorLine(errorMessage)
    MoveCopyPairRow(
        enabled = hasSelection,
        onMove = onMove,
        onCopy = onCopy,
    )
    Footer {
        if (hasSelection) {
            HairlineButton("Delete $selectedCount", onClick = onDeleteSelected, color = Rams.Red)
        } else {
            HairlineButton("Delete", onClick = {}, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        if (selectedFilesOnly) {
            ForwardButton("Share", onClick = onShareSelected)
        } else {
            HairlineButton("Share", onClick = {}, color = Rams.QuietInk)
        }
    }
}

/** Screen 10 (`files-move` / Copy): Flat list of every folder on the phone; one chosen by its light. */
@Composable
fun ColumnScope.FilesMoveCopyContent(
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
    onClose: () -> Unit,
) {
    val actionWord = if (isCopy) "Copy" else "Move"
    val canAct = !busy && chosenPath != null && destinations.any {
        it.relativePath == chosenPath && !it.isCurrentLocation
    }

    Header(actionWord, back = backLabel, onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(summaryText, size = 15.sp, color = Rams.QuietInk)
    LazyColumn(
        Modifier
            .weight(1f)
            .clipToBounds(),
    ) {
        item(key = "hdr:to_folder") { Section("To the folder") }
        itemsIndexed(
            items = destinations,
            key = { _, dest -> "dest:${dest.relativePath}" },
        ) { idx, dest ->
            Column {
                if (idx > 0) Hairline()
                FileItemRow(
                    name = dest.name,
                    about = dest.locationLabel,
                    size = "",
                    chosen = if (dest.isCurrentLocation) null else (dest.relativePath == chosenPath),
                    onClick = if (dest.isCurrentLocation) {
                        null
                    } else {
                        { onChooseDestination(dest.relativePath) }
                    },
                )
            }
        }
    }
    InlineErrorLine(errorMessage)
    NewFolderPairRow(onNewFolder = onNewFolder)
    Footer {
        Spacer(Modifier.weight(1f))
        if (canAct) {
            ForwardButton(actionWord, onClick = onConfirm)
        } else {
            HairlineButton(actionWord, onClick = {}, color = Rams.QuietInk)
        }
    }
}

/** Screen 11 (`files-share`): Fixed share destinations (Messages, Mail); the original stays here. */
@Composable
fun ColumnScope.FilesShareContent(
    backLabel: String,
    summaryText: String,
    onShareMessages: () -> Unit,
    onShareMail: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Header("Share", back = backLabel, onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(summaryText, size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Hairline()
    PageRow("In Messages", "To a person, in a new message", onClick = onShareMessages)
    Hairline()
    PageRow("In Mail", "As an attachment to a new mail", onClick = onShareMail)
    Hairline()
    Spacer(Modifier.weight(1f))
}

/** Screen 12 (`files-deleted`): Deleted items newest-first + step-1 Erase page row at the end. */
@Composable
fun ColumnScope.FilesDeletedContent(
    entries: List<DeletedEntry>,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedEntry: (DeletedEntry) -> Unit,
    onOpenErase: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Header("Deleted", back = FilesFormatting.ROOT_TITLE, onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    if (entries.isEmpty()) {
        Label("No deleted files.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }

    val totalBytes = entries.sumOf { it.sizeBytes }
    LazyColumn(
        Modifier
            .weight(1f)
            .clipToBounds(),
    ) {
        itemsIndexed(
            items = entries,
            key = { _, entry -> "del:${entry.id}" },
        ) { idx, entry ->
            Column {
                if (idx > 0) Hairline()
                FileItemRow(
                    name = entry.name,
                    about = FilesFormatting.formatDeletedRowSubtitle(entry, nowMs, zoneId),
                    size = FilesFormatting.formatSize(entry.sizeBytes),
                    onClick = { onOpenDeletedEntry(entry) },
                )
            }
        }
        item(key = "erase_section") {
            Column {
                Section("Erase")
                PageRow(
                    title = "Erase deleted files",
                    state = FilesFormatting.formatErasePageRowSubtitle(entries.size, totalBytes),
                    onClick = onOpenErase,
                    tabularState = true,
                )
            }
        }
    }
}

/** Screen 13 (`files-deleted-file`): Read-only deleted item page with single forward act Put back. */
@Composable
fun ColumnScope.FilesDeletedFileContent(
    entry: DeletedEntry,
    nowMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    errorMessage: String? = null,
    onPutBack: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Header(null, back = "Deleted", onBack = onBack, onClose = onClose)
    FileHead(
        name = entry.name,
        state = FilesFormatting.formatDeletedHeadLine(entry.deletedAtMs, nowMs, zoneId),
    )
    Column(
        Modifier
            .weight(1f)
            .clipToBounds()
            .verticalScroll(rememberScrollState()),
    ) {
        FileDetailRow(
            value = entry.originalParentDisplayName,
            kind = "Where it was, and where Put back returns it",
        )
        Hairline()
        FileDetailRow(
            value = FilesFormatting.formatSize(entry.sizeBytes),
            kind = "Size",
        )
        if (!entry.originInfo.isNullOrBlank()) {
            Hairline()
            FileDetailRow(value = entry.originInfo, kind = "Came from")
        }
        Hairline()
    }
    InlineErrorLine(errorMessage)
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/** Screen 14 (`files-erase`): Step-2 permanent erase confirmation with filled red main act. */
@Composable
fun ColumnScope.FilesEraseContent(
    count: Int,
    totalBytes: Long,
    errorMessage: String? = null,
    onEraseForGood: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Header("Erase", back = "Deleted", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(
        FilesFormatting.formatEraseBody(count, totalBytes),
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    InlineErrorLine(errorMessage)
    val canErase = count > 0
    Footer {
        HairlineButton(
            text = FilesFormatting.formatEraseButtonLabel(count),
            onClick = onEraseForGood,
            color = if (canErase) Rams.Red else Rams.QuietInk,
            main = canErase,
            enabled = canErase,
        )
    }
}

/** Permission fallback shown only if the user manually revoked All Files access in Settings. */
@Composable
fun ColumnScope.FilesPermissionNeededContent(
    onOpenPermissionSettings: () -> Unit,
    onClose: () -> Unit,
) {
    Header(FilesFormatting.ROOT_TITLE, onClose = onClose)
    Spacer(Modifier.height(28.dp))
    Label(
        "Files needs permission to read and organise the folders on this phone.",
        size = 17.sp,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Allow access", onClick = onOpenPermissionSettings)
    }
}

/* Shared private parts matching mockup/apps/Files.kt geometry verbatim. */

@Composable
private fun InlineErrorLine(errorMessage: String?) {
    if (!errorMessage.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        Label(errorMessage, size = 14.sp, color = Rams.Red)
    }
}

private fun LazyListScope.folderEntriesItems(
    folders: List<FileEntry>,
    files: List<FileEntry>,
    selectedPaths: Set<String>?,
    nowMs: Long,
    zoneId: ZoneId,
    onEntryClick: (FileEntry) -> Unit,
) {
    if (folders.isNotEmpty()) {
        item(key = "hdr:folders") { Section("Folders") }
        itemsIndexed(
            items = folders,
            key = { _, folder -> "dir:${folder.relativePath}" },
        ) { idx, folder ->
            Column {
                if (idx > 0) Hairline()
                FileItemRow(
                    name = folder.name,
                    about = FilesFormatting.formatFolderCounts(folder.folderCount, folder.fileCount),
                    size = if (folder.sizeBytes <= 0L) "" else FilesFormatting.formatSize(folder.sizeBytes),
                    chosen = selectedPaths?.let { folder.relativePath in it },
                    onClick = { onEntryClick(folder) },
                )
            }
        }
    }
    if (files.isNotEmpty()) {
        item(key = "hdr:files") { Section("Files") }
        itemsIndexed(
            items = files,
            key = { _, file -> "file:${file.relativePath}" },
        ) { idx, file ->
            Column {
                if (idx > 0) Hairline()
                FileItemRow(
                    name = file.name,
                    about = FilesFormatting.formatTimestamp(file.lastModifiedMs, nowMs, zoneId),
                    size = FilesFormatting.formatSize(file.sizeBytes),
                    chosen = selectedPaths?.let { file.relativePath in it },
                    onClick = { onEntryClick(file) },
                )
            }
        }
    }
}

@Composable
internal fun FileItemRow(
    name: String,
    about: String,
    size: String,
    chosen: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = if (chosen != null) Role.Checkbox else Role.Button,
            ) {
                view.performHapticFeedback(if (chosen != null) Haptics.tick else Haptics.click)
                onClick()
            }
    } else {
        Modifier
    }

    Column(
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .then(clickModifier),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(name, Modifier.weight(1f), size = 17.sp, maxLines = 1, ellipsis = true)
            if (chosen != null) {
                Spacer(Modifier.width(16.dp))
                Light(on = chosen)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Label(
                about,
                Modifier.weight(1f),
                size = 13.sp,
                color = Rams.QuietInk,
                maxLines = 1,
                ellipsis = true,
                tabular = true,
            )
            if (size.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Label(size, size = 13.sp, color = Rams.QuietInk, tabular = true)
            }
        }
    }
}

@Composable
private fun FileHead(name: String, state: String) {
    Name(name)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
}

@Composable
private fun FileDetailRow(value: String, kind: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = true)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

@Composable
private fun MoveCopyPairRow(
    enabled: Boolean,
    onMove: () -> Unit,
    onCopy: () -> Unit,
) {
    val color = if (enabled) Rams.Ink else Rams.QuietInk
    PairRow(
        {
            HairlineButton(
                "Move",
                onClick = if (enabled) onMove else ({}),
                modifier = Modifier.width(Grid.Button),
                color = color,
            )
        },
        {
            HairlineButton(
                "Copy",
                onClick = if (enabled) onCopy else ({}),
                modifier = Modifier.width(Grid.Button),
                color = color,
            )
        },
    )
}

@Composable
private fun NewFolderPairRow(onNewFolder: () -> Unit) = PairRow(
    { HairlineButton("New folder", onClick = onNewFolder, modifier = Modifier.width(Grid.Button)) },
    {},
)
