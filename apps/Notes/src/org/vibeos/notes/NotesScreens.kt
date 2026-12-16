/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.RamsTextSelectionColors
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow
import org.vibeos.rams.design.Footer
import java.time.ZoneId

/** Navigation routes inside RamsNotes. */
sealed interface NotesRoute {
    data object List : NotesRoute
    data class Editor(val noteId: Long, val autoFocus: Boolean = false) : NotesRoute
    data object DeletedList : NotesRoute
    data class DeletedDetail(val noteId: Long) : NotesRoute
    data object EraseConfirm : NotesRoute
}

/**
 * Top-level RamsNotes coordinator connecting [NotesRepository] state to all 5 RamsOS screens:
 * List, Editor (read & write), Deleted list, Deleted note detail (Put back), and 2-step Erase.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesApp(
    activeNotes: List<Note>,
    deletedNotes: List<Note>,
    route: NotesRoute,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onRouteChange: (NotesRoute) -> Unit,
    onCreateNote: () -> Note,
    onUpdateNote: (Long, String) -> Unit,
    onDiscardIfEmpty: (Long) -> Unit,
    onSoftDelete: (Long) -> Unit,
    onPutBack: (Long) -> Unit,
    onEraseAllDeleted: () -> Unit,
    onCloseApp: () -> Unit,
) {
    val imeVisible = WindowInsets.isImeVisible
    val isEditor = route is NotesRoute.Editor

    fun leaveEditor(noteId: Long) {
        onDiscardIfEmpty(noteId)
        onRouteChange(NotesRoute.List)
    }

    BackHandler(enabled = route !is NotesRoute.List) {
        when (route) {
            is NotesRoute.Editor -> leaveEditor(route.noteId)
            is NotesRoute.DeletedDetail -> onRouteChange(NotesRoute.DeletedList)
            is NotesRoute.EraseConfirm -> onRouteChange(NotesRoute.DeletedList)
            is NotesRoute.DeletedList -> onRouteChange(NotesRoute.List)
            is NotesRoute.List -> Unit
        }
    }

    RamsScreen(
        modifier = if (isEditor) Modifier.imePadding() else Modifier,
        includeBottomClearance = !(isEditor && imeVisible),
    ) {
        when (route) {
            is NotesRoute.List -> {
                NotesListContent(
                    activeNotes = activeNotes,
                    deletedCount = deletedNotes.size,
                    nowMillis = nowMillis,
                    zone = zone,
                    onOpenNote = { id -> onRouteChange(NotesRoute.Editor(id, autoFocus = false)) },
                    onNewNote = {
                        val created = onCreateNote()
                        onRouteChange(NotesRoute.Editor(created.id, autoFocus = true))
                    },
                    onOpenDeleted = { onRouteChange(NotesRoute.DeletedList) },
                    onClose = onCloseApp,
                )
            }

            is NotesRoute.Editor -> {
                val note = activeNotes.firstOrNull { it.id == route.noteId }
                if (note == null) {
                    LaunchedEffect(route.noteId) { onRouteChange(NotesRoute.List) }
                } else {
                    NoteEditorContent(
                        note = note,
                        nowMillis = nowMillis,
                        zone = zone,
                        autoFocus = route.autoFocus,
                        onTextChange = { text -> onUpdateNote(note.id, text) },
                        onBack = { leaveEditor(note.id) },
                        onDelete = {
                            onSoftDelete(note.id)
                            onRouteChange(NotesRoute.List)
                        },
                    )
                }
            }

            is NotesRoute.DeletedList -> {
                NotesDeletedContent(
                    deletedNotes = deletedNotes,
                    nowMillis = nowMillis,
                    zone = zone,
                    onOpenDeletedNote = { id -> onRouteChange(NotesRoute.DeletedDetail(id)) },
                    onOpenErase = { onRouteChange(NotesRoute.EraseConfirm) },
                    onBack = { onRouteChange(NotesRoute.List) },
                )
            }

            is NotesRoute.DeletedDetail -> {
                val note = deletedNotes.firstOrNull { it.id == route.noteId }
                if (note == null) {
                    LaunchedEffect(route.noteId) { onRouteChange(NotesRoute.DeletedList) }
                } else {
                    DeletedNoteDetailContent(
                        note = note,
                        nowMillis = nowMillis,
                        zone = zone,
                        onPutBack = {
                            onPutBack(note.id)
                            val remaining = deletedNotes.count { it.id != note.id }
                            onRouteChange(if (remaining == 0) NotesRoute.List else NotesRoute.DeletedList)
                        },
                        onBack = { onRouteChange(NotesRoute.DeletedList) },
                    )
                }
            }

            is NotesRoute.EraseConfirm -> {
                if (deletedNotes.isEmpty()) {
                    LaunchedEffect(Unit) { onRouteChange(NotesRoute.List) }
                } else {
                    NotesEraseContent(
                        deletedCount = deletedNotes.size,
                        onConfirmErase = {
                            onEraseAllDeleted()
                            onRouteChange(NotesRoute.List)
                        },
                        onBack = { onRouteChange(NotesRoute.DeletedList) },
                    )
                }
            }
        }
    }
}

/**
 * Main Notes list matching `NotesMockup`: grouped by Today / Yesterday / This week / Earlier,
 * time at the margin, up to 2 lines of text on the text column with line breaks as `·`,
 * optional `Deleted` PageRow at the end of the list, count at footer left, `New note` at footer right.
 */
@Composable
fun ColumnScope.NotesListContent(
    activeNotes: List<Note>,
    deletedCount: Int,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenNote: (Long) -> Unit = {},
    onNewNote: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val sections = remember(activeNotes, nowMillis, zone) {
        NoteFormatting.groupBySection(activeNotes, nowMillis, zone)
    }
    val nonBlankCount = remember(sections) { sections.sumOf { it.notes.size } }

    Header("Notes", onClose = onClose)
    LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        if (sections.isEmpty()) {
            item(key = "empty") {
                Spacer(Modifier.height(16.dp))
                Label("No notes.", size = 15.sp, color = Rams.QuietInk)
            }
        } else {
            sections.forEach { section ->
                item(key = "section_${section.title}") {
                    Section(section.title)
                }
                itemsIndexed(section.notes, key = { _, note -> note.id }) { index, note ->
                    TimeRow(
                        time = NoteFormatting.rowStamp(note.editedAtMillis, nowMillis, zone),
                        onClick = { onOpenNote(note.id) },
                    ) {
                        Label(note.opening, size = 17.sp, maxLines = 2, ellipsis = true)
                    }
                    if (index < section.notes.lastIndex) {
                        RowLine()
                    }
                }
            }
        }
        if (deletedCount > 0) {
            item(key = "deleted_row") {
                Spacer(Modifier.height(28.dp))
                Hairline()
                PageRow(
                    title = "Deleted",
                    state = NoteFormatting.deletedPageRowState(deletedCount),
                    onClick = onOpenDeleted,
                )
            }
        }
    }
    Footer {
        val countLabel = NoteFormatting.footerCount(nonBlankCount)
        if (countLabel != null) {
            Label(countLabel, size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("New note", onClick = onNewNote)
    }
}

/**
 * Single note view and editor matching `NoteMockup` and the writing state:
 * no note title (every line is 17 sp), untitled Header with BackKey to Notes,
 * quiet edited/word-count status line, BasicTextField with Rams.Ink cursor/selection,
 * Delete red side-act at footer left, and Done at footer right while writing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.NoteEditorContent(
    note: Note,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    autoFocus: Boolean = false,
    writingOverride: Boolean? = null,
    onTextChange: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onDelete: () -> Unit = {},
    onDone: (() -> Unit)? = null,
) {
    var fieldValue by remember(note.id) {
        mutableStateOf(TextFieldValue(note.text, TextRange(note.text.length)))
    }
    LaunchedEffect(note.text) {
        if (note.text != fieldValue.text) {
            fieldValue = TextFieldValue(note.text, TextRange(note.text.length))
        }
    }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var hasFocus by remember(note.id) { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    val isWriting = writingOverride ?: (imeVisible || hasFocus)

    LaunchedEffect(note.id, autoFocus) {
        if (autoFocus) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    Header(null, back = "Notes", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label(
        text = NoteFormatting.editedStatus(
            editedAtMillis = note.editedAtMillis,
            words = note.words,
            nowMillis = nowMillis,
            zone = zone,
            isNewBlank = note.isBlank,
        ),
        size = 14.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    CompositionLocalProvider(LocalTextSelectionColors provides RamsTextSelectionColors) {
        BasicTextField(
            value = fieldValue,
            onValueChange = { next ->
                val textChanged = next.text != fieldValue.text
                fieldValue = next
                if (textChanged) onTextChange(next.text)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .focusRequester(focusRequester)
                .onFocusChanged { hasFocus = it.isFocused }
                .semantics { contentDescription = "Note text" },
            textStyle = TextStyle(
                color = Rams.Ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Normal,
            ),
            cursorBrush = SolidColor(Rams.Ink),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
    Footer {
        if (!note.isBlank) {
            HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
        }
        if (isWriting) {
            Spacer(Modifier.weight(1f))
            ForwardButton("Done", onClick = {
                focusManager.clearFocus()
                keyboard?.hide()
                onDone?.invoke()
            })
        }
    }
}

/**
 * Deleted notes list: newest-deleted first, each opening its read-only page for Put back,
 * followed by Section("Erase") and PageRow("Erase deleted notes") (step 1 of 2-step Erase).
 */
@Composable
fun ColumnScope.NotesDeletedContent(
    deletedNotes: List<Note>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedNote: (Long) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Deleted", back = "Notes", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    if (deletedNotes.isEmpty()) {
        Label("No deleted notes.", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
    } else {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            itemsIndexed(deletedNotes, key = { _, note -> note.id }) { index, note ->
                DeletedNoteRow(
                    opening = note.opening,
                    deletedWhen = NoteFormatting.deletedStamp(
                        deletedAtMillis = note.deletedAtMillis ?: note.editedAtMillis,
                        nowMillis = nowMillis,
                        zone = zone,
                    ),
                    onClick = { onOpenDeletedNote(note.id) },
                )
                if (index < deletedNotes.lastIndex) {
                    Hairline()
                }
            }
            item(key = "erase_step_1") {
                Section("Erase")
                PageRow(
                    title = "Erase deleted notes",
                    state = NoteFormatting.erasePageRowState(deletedNotes.size),
                    onClick = onOpenErase,
                )
            }
        }
    }
}

@Composable
private fun DeletedNoteRow(
    opening: String,
    deletedWhen: String,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Grid.Row)
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open deleted note",
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(opening, size = 17.sp, maxLines = 2, ellipsis = true)
        Label(deletedWhen, size = 13.sp, color = Rams.QuietInk, tabular = true)
    }
}

/**
 * Read-only view of a soft-deleted note with `Put back` as the sole forward act at footer right.
 */
@Composable
fun ColumnScope.DeletedNoteDetailContent(
    note: Note,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header(null, back = "Deleted", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label(
        text = NoteFormatting.deletedDetailStatus(
            deletedAtMillis = note.deletedAtMillis ?: note.editedAtMillis,
            nowMillis = nowMillis,
            zone = zone,
        ),
        size = 14.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Label(note.text, size = 17.sp)
    }
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step 2 of 2-step permanent Erase: plain-English statement of exact loss, Back keeps them,
 * filled red main act at footer left.
 */
@Composable
fun ColumnScope.NotesEraseContent(
    deletedCount: Int,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Erase", back = "Deleted", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Label(NoteFormatting.eraseDescription(deletedCount), size = 17.sp)
    Spacer(Modifier.height(12.dp))
    Label(NoteFormatting.eraseBackNote(deletedCount), size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = NoteFormatting.eraseButtonLabel(deletedCount),
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}
