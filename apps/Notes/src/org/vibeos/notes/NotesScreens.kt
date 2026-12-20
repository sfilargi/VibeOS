/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.FloatingPillButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.KeyboardState
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import java.time.ZoneId

/** Navigation routes inside RamsNotes. */
sealed interface NotesRoute {
    data object List : NotesRoute
    data object Search : NotesRoute
    data class Editor(
        val noteId: Long = Note.UNSAVED_ID,
        val autoFocus: Boolean = false,
        val sessionKey: Long = noteId,
    ) : NotesRoute
    data object DeletedList : NotesRoute
    data class DeletedDetail(val noteId: Long) : NotesRoute
    data object EraseConfirm : NotesRoute
}

private const val EDITOR_DEBOUNCE_MS = 300L
private val NoteCardShape = RoundedCornerShape(20.dp)
private val SearchFieldShape = RoundedCornerShape(24.dp)
private val OptionsMenuShape = RoundedCornerShape(20.dp)
private val EmptyCopyStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)
private val CardBodyStyle = vibeTextStyle(14.sp, FontWeight.Light, 1.4.em)
private val EditorBodyStyle = vibeTextStyle(18.sp, FontWeight.Light, 1.55.em)
private val CssNormalAlignment = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Bottom,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Top-level VibeOS v5 Notes coordinator connecting [NotesRepository] state to all screens:
 * NotesList (mockup), NoteEdit (mockup), NotesSearch, Deleted list, Deleted note detail
 * (Put back), and 2-step permanent Erase.
 */
@Composable
fun NotesApp(
    activeNotes: List<Note>,
    deletedNotes: List<Note>,
    route: NotesRoute,
    nowMillis: Long,
    isLoaded: Boolean = true,
    zone: ZoneId = ZoneId.systemDefault(),
    onRouteChange: (NotesRoute) -> Unit,
    onCreateNote: (String, (Long) -> Unit) -> Unit,
    onUpdateNote: (Long, String) -> Unit,
    onSoftDelete: (Long) -> Unit,
    onPutBack: (Long) -> Unit,
    onEraseAllDeleted: () -> Unit,
    onShareNote: (String) -> Unit = {},
    onRegisterEditorFlush: ((() -> Unit)?) -> Unit = {},
    onCloseApp: () -> Unit,
) {
    var editorSessionId by remember { mutableLongStateOf(0L) }
    var activeEditorBack by remember { mutableStateOf<(() -> Unit)?>(null) }

    BackHandler(enabled = route !is NotesRoute.List) {
        when (route) {
            is NotesRoute.Search -> onRouteChange(NotesRoute.List)
            is NotesRoute.Editor -> activeEditorBack?.invoke() ?: onRouteChange(NotesRoute.List)
            is NotesRoute.DeletedDetail -> onRouteChange(NotesRoute.DeletedList)
            is NotesRoute.EraseConfirm -> onRouteChange(NotesRoute.DeletedList)
            is NotesRoute.DeletedList -> onRouteChange(NotesRoute.List)
            is NotesRoute.List -> Unit
        }
    }

    when (route) {
        is NotesRoute.List -> {
            NotesListContent(
                activeNotes = activeNotes,
                deletedCount = deletedNotes.size,
                nowMillis = nowMillis,
                zone = zone,
                onOpenNote = { id ->
                    val nextSession = ++editorSessionId
                    onRouteChange(NotesRoute.Editor(id, autoFocus = false, sessionKey = nextSession))
                },
                onNewNote = {
                    val nextSession = ++editorSessionId
                    onRouteChange(NotesRoute.Editor(Note.UNSAVED_ID, autoFocus = true, sessionKey = nextSession))
                },
                onOpenSearch = { onRouteChange(NotesRoute.Search) },
                onOpenDeleted = { onRouteChange(NotesRoute.DeletedList) },
                onClose = onCloseApp,
            )
        }

        is NotesRoute.Search -> {
            NotesSearchContent(
                activeNotes = activeNotes,
                nowMillis = nowMillis,
                zone = zone,
                onOpenNote = { id ->
                    val nextSession = ++editorSessionId
                    onRouteChange(NotesRoute.Editor(id, autoFocus = false, sessionKey = nextSession))
                },
                onBack = { onRouteChange(NotesRoute.List) },
            )
        }

        is NotesRoute.Editor -> {
            val isNewDraft = route.noteId == Note.UNSAVED_ID
            val existingNote = if (isNewDraft) null else activeNotes.firstOrNull { it.id == route.noteId }
            if (!isNewDraft && existingNote == null) {
                if (isLoaded) {
                    LaunchedEffect(route.noteId) { onRouteChange(NotesRoute.List) }
                }
            } else {
                val note = existingNote ?: Note(
                    id = Note.UNSAVED_ID,
                    text = "",
                    editedAtMillis = nowMillis,
                )
                val sessionKey = route.sessionKey
                var persistedId by remember(sessionKey) { mutableLongStateOf(note.id) }
                var createDispatched by remember(sessionKey) { mutableStateOf(false) }
                var pendingTextAfterCreate by remember(sessionKey) { mutableStateOf<String?>(null) }
                var pendingDeleteAfterCreate by remember(sessionKey) { mutableStateOf(false) }
                var lastPersistedText by remember(sessionKey) { mutableStateOf(note.text) }
                var latestDraftText by remember(sessionKey) { mutableStateOf(note.text) }
                var stillOnEditor by remember(sessionKey) { mutableStateOf(true) }

                fun persistText(text: String) {
                    val clamped = Note.clampText(text)
                    if (clamped.isBlank()) return
                    if (persistedId != Note.UNSAVED_ID) {
                        if (clamped != lastPersistedText) {
                            lastPersistedText = clamped
                            onUpdateNote(persistedId, clamped)
                        }
                    } else if (!createDispatched) {
                        createDispatched = true
                        lastPersistedText = clamped
                        onCreateNote(clamped) { createdId ->
                            persistedId = createdId
                            val later = pendingTextAfterCreate
                            pendingTextAfterCreate = null
                            if (pendingDeleteAfterCreate) {
                                pendingDeleteAfterCreate = false
                                onSoftDelete(createdId)
                            } else {
                                if (later != null && later != clamped && later.isNotBlank()) {
                                    lastPersistedText = later
                                    onUpdateNote(createdId, later)
                                }
                                if (stillOnEditor) {
                                    onRouteChange(
                                        NotesRoute.Editor(
                                            noteId = createdId,
                                            autoFocus = false,
                                            sessionKey = sessionKey,
                                        ),
                                    )
                                }
                            }
                        }
                    } else {
                        pendingTextAfterCreate = clamped
                    }
                }

                fun leaveEditor() {
                    stillOnEditor = false
                    val text = latestDraftText
                    if (text.isNotBlank()) {
                        persistText(text)
                    } else if (persistedId != Note.UNSAVED_ID) {
                        // Never hard-delete an existing note on Back: move it to Deleted
                        // so the previous saved content remains recoverable via Put back.
                        onSoftDelete(persistedId)
                    } else if (createDispatched) {
                        pendingDeleteAfterCreate = true
                    }
                    onRouteChange(NotesRoute.List)
                }

                fun deleteCurrent() {
                    stillOnEditor = false
                    if (persistedId != Note.UNSAVED_ID) {
                        if (latestDraftText.isNotBlank() && latestDraftText != lastPersistedText) {
                            lastPersistedText = latestDraftText
                            onUpdateNote(persistedId, latestDraftText)
                        }
                        onSoftDelete(persistedId)
                    } else if (createDispatched) {
                        pendingDeleteAfterCreate = true
                    }
                    onRouteChange(NotesRoute.List)
                }

                DisposableEffect(sessionKey) {
                    activeEditorBack = { leaveEditor() }
                    onRegisterEditorFlush { persistText(latestDraftText) }
                    onDispose {
                        stillOnEditor = false
                        activeEditorBack = null
                        onRegisterEditorFlush(null)
                    }
                }

                LaunchedEffect(sessionKey, latestDraftText) {
                    if (latestDraftText.isNotBlank() && latestDraftText != lastPersistedText) {
                        delay(EDITOR_DEBOUNCE_MS)
                        persistText(latestDraftText)
                    }
                }

                NoteEditorContent(
                    note = note,
                    sessionKey = sessionKey,
                    nowMillis = nowMillis,
                    zone = zone,
                    autoFocus = route.autoFocus,
                    onTextChange = { text -> latestDraftText = text },
                    onBack = { leaveEditor() },
                    onDelete = { deleteCurrent() },
                    onShare = { text ->
                        persistText(text)
                        onShareNote(text)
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

/**
 * Notes › all notes (mockup `NotesList`).
 * 2-column grid of outlined 20 dp cards (min height 150 dp) with floating "New note" pill
 * and header Search action. When soft-deleted notes exist, shows a `Deleted` row below the grid.
 */
@Composable
fun NotesListContent(
    activeNotes: List<Note>,
    deletedCount: Int,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenNote: (Long) -> Unit = {},
    onNewNote: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val visibleNotes = remember(activeNotes) {
        activeNotes.filter { !it.isDeleted && !it.isBlank }
    }

    ListScreen(
        header = {
            ScreenHeader(title = "Notes", nav = HeaderNav.home(onClose)) {
                CircleIconButton(VibeIcons.Search, "Search notes", onClick = onOpenSearch)
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            FloatingPillButton(
                icon = VibeIcons.Pen,
                text = "New note",
                onClick = onNewNote,
                // Outlined, not cream-filled (owner 2026-12-19: "there is no reason for start chat to be
                // filled white. Same in StavMail for writing an email").
                filled = false,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 48.dp),
            )
        },
    ) {
        if (visibleNotes.isEmpty()) {
            VibeText(
                text = "No notes.",
                style = EmptyCopyStyle,
                modifier = Modifier.padding(top = 16.dp),
                alpha = VibeAlpha.Muted,
            )
        } else {
            NotesCardGrid(
                notes = visibleNotes,
                nowMillis = nowMillis,
                zone = zone,
                onOpenNote = onOpenNote,
            )
        }
        if (deletedCount > 0) {
            SectionLabel("Deleted", top = 28.dp)
            ListRow(
                title = "Deleted",
                subtitle = NoteFormatting.deletedPageRowState(deletedCount),
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenDeleted,
            )
        }
    }
}

/** Two-column grid of [NoteTile] cards, 12 dp apart; cards in each row stretch to the taller one. */
@Composable
private fun NotesCardGrid(
    notes: List<Note>,
    nowMillis: Long,
    zone: ZoneId,
    onOpenNote: (Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        notes.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { note ->
                    NoteTile(
                        title = note.cardTitle,
                        snippet = note.cardSnippet,
                        date = NoteFormatting.cardDate(note.editedAtMillis, nowMillis, zone),
                        onClick = { onOpenNote(note.id) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Outlined note card matching `NotesList.dc.html`: 150 dp min height, 20 dp corners, CSS border-box inset. */
@Composable
private fun NoteTile(
    title: String,
    snippet: String,
    date: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderInset = cssBorderInset()
    val titleStyle = VibeTheme.type.bodyMedium.copy(
        lineHeight = interNormalLineHeight(VibeTheme.type.bodyMedium.fontSize),
        lineHeightStyle = CssNormalAlignment,
    )
    val dateStyle = VibeTheme.type.caption.copy(
        lineHeight = interNormalLineHeight(VibeTheme.type.caption.fontSize),
        lineHeightStyle = CssNormalAlignment,
    )
    Column(
        modifier = modifier
            .heightIn(min = 150.dp)
            .clip(NoteCardShape)
            .vibeOutline(NoteCardShape)
            .vibeClickable(onClick)
            .padding(16.dp + borderInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(
            text = title,
            style = titleStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (snippet.isNotEmpty()) {
            VibeText(
                text = snippet,
                style = CardBodyStyle,
                alpha = VibeAlpha.Quiet,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomStart) {
            VibeText(date, dateStyle, alpha = VibeAlpha.Faint)
        }
    }
}

/**
 * Notes › search (native v5 screen built on the `MsgSearch` header + `NotesList` card grid).
 * Filters real active notes live by case-insensitive substring match.
 */
@Composable
fun NotesSearchContent(
    activeNotes: List<Note>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenNote: (Long) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val query = rememberTextFieldState()
    val q = query.text.toString().trim().lowercase()
    val visibleNotes = remember(activeNotes) {
        activeNotes.filter { !it.isDeleted && !it.isBlank }
    }
    val matches = remember(visibleNotes, q) {
        if (q.isEmpty()) visibleNotes
        else visibleNotes.filter { it.text.lowercase().contains(q) }
    }

    ListScreen(
        header = { NotesSearchHeader(query = query, onBack = onBack) },
        bottomPadding = 48.dp,
    ) {
        if (q.isNotEmpty() && matches.isEmpty()) {
            VibeText(
                text = "No notes match.",
                style = EmptyCopyStyle,
                modifier = Modifier.padding(top = 16.dp),
                alpha = VibeAlpha.Muted,
            )
        } else if (matches.isEmpty()) {
            VibeText(
                text = "No notes.",
                style = EmptyCopyStyle,
                modifier = Modifier.padding(top = 16.dp),
                alpha = VibeAlpha.Muted,
            )
        } else {
            if (q.isNotEmpty()) {
                SectionLabel(
                    text = if (matches.size == 1) "1 result" else "${matches.size} results",
                    top = 8.dp,
                    bottom = 12.dp,
                )
            }
            NotesCardGrid(
                notes = matches,
                nowMillis = nowMillis,
                zone = zone,
                onOpenNote = onOpenNote,
            )
        }
    }
}

@Composable
private fun NotesSearchHeader(query: TextFieldState, onBack: () -> Unit) {
    val d = VibeTheme.dimens
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo()
            .background(VibeTheme.colors.background)
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back", onBack)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .vibeOutline(SearchFieldShape)
                .padding(start = 18.dp + borderInset, end = 4.dp + borderInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            VibeTextField(
                state = query,
                placeholder = "Search notes",
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentDescription = "Search notes",
            )
            if (query.text.isNotEmpty()) {
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Clear search",
                    onClick = { query.clearText() },
                    size = 40.dp,
                    iconSize = 18.dp,
                    outlined = false,
                )
            }
        }
    }
}

/**
 * Notes › note editor (mockup `NoteEdit`).
 *
 * In production (`embeddedKeyboard == null`), edits the title and body with real Compose
 * [BasicTextField]s and `imePadding()` so Android invokes `RamsKeyboard` (`InputMethodService`).
 * When [embeddedKeyboard] is supplied (for full-frame `NoteEdit.dc.html` pixelmatch verification),
 * renders the exact mockup layout with [TextWithCaret] and [VibeKeyboard].
 */
@Composable
fun NoteEditorContent(
    note: Note,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    autoFocus: Boolean = false,
    sessionKey: Any = note.id,
    embeddedKeyboard: KeyboardState? = null,
    onTextChange: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onDelete: () -> Unit = {},
    onShare: (String) -> Unit = {},
) {
    val colors = VibeTheme.colors
    val initialParts = remember(sessionKey) { Note.splitTitleAndBody(note.text) }
    var titleValue by remember(sessionKey) {
        mutableStateOf(TextFieldValue(initialParts.first, TextRange(initialParts.first.length)))
    }
    var bodyValue by remember(sessionKey) {
        mutableStateOf(TextFieldValue(initialParts.second, TextRange(initialParts.second.length)))
    }
    var lastCommittedNoteText by remember(sessionKey) { mutableStateOf(note.text) }
    var showMoreOptions by remember(sessionKey) { mutableStateOf(false) }

    LaunchedEffect(note.text) {
        if (note.text != lastCommittedNoteText) {
            lastCommittedNoteText = note.text
            val combinedCurrent = Note.combineTitleAndBody(titleValue.text, bodyValue.text)
            if (note.text != combinedCurrent) {
                val (newTitle, newBody) = Note.splitTitleAndBody(note.text)
                titleValue = TextFieldValue(newTitle, TextRange(newTitle.length))
                bodyValue = TextFieldValue(newBody, TextRange(newBody.length))
            }
        }
    }

    fun emitCombined(nextTitle: String, nextBody: String) {
        val combined = Note.combineTitleAndBody(nextTitle, nextBody)
        onTextChange(combined)
    }

    val currentCombined = remember(titleValue.text, bodyValue.text, embeddedKeyboard?.text) {
        if (embeddedKeyboard != null) {
            Note.combineTitleAndBody(titleValue.text, embeddedKeyboard.text)
        } else {
            Note.combineTitleAndBody(titleValue.text, bodyValue.text)
        }
    }
    val liveWords = remember(currentCombined) {
        Note(id = note.id, text = currentCombined, editedAtMillis = note.editedAtMillis).words
    }
    val isLiveBlank = currentCombined.isBlank()
    val metaText = NoteFormatting.editorTimestamp(
        editedAtMillis = note.editedAtMillis,
        nowMillis = nowMillis,
        zone = zone,
        isNewBlank = isLiveBlank && note.id == Note.UNSAVED_ID,
    )

    val titleFocusRequester = remember { FocusRequester() }
    val bodyFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(sessionKey, autoFocus, embeddedKeyboard) {
        if (autoFocus && embeddedKeyboard == null) {
            titleFocusRequester.requestFocus()
            keyboard?.show()
        }
    }

    val titleNormalStyle = vibeTextStyle(
        size = 30.sp,
        weight = FontWeight.ExtraLight,
        lineHeight = interNormalLineHeight(30.sp),
    ).copy(lineHeightStyle = CssNormalAlignment)
    val metaNormalStyle = VibeTheme.type.meta.copy(
        lineHeight = interNormalLineHeight(VibeTheme.type.meta.fontSize),
        lineHeightStyle = CssNormalAlignment,
    )
    val selectionColors = remember(colors.accent) {
        TextSelectionColors(
            handleColor = colors.accent,
            backgroundColor = colors.accent.copy(alpha = 0.25f),
        )
    }

    VibeScreen {
        if (embeddedKeyboard != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 116.dp, start = 24.dp, end = 24.dp, bottom = 332.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VibeText(
                    text = titleValue.text,
                    style = titleNormalStyle,
                    modifier = Modifier.semantics { heading() },
                )
                VibeText(
                    text = metaText,
                    style = metaNormalStyle,
                    alpha = VibeAlpha.Faint,
                )
                TextWithCaret(
                    text = embeddedKeyboard.text,
                    style = EditorBodyStyle,
                    caretHeight = 22.dp,
                    caretDrop = 4.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .semantics { contentDescription = "Note" },
                )
            }
            NotesVibeKeyboard(embeddedKeyboard, Modifier.align(Alignment.BottomCenter))
        } else {
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(top = 116.dp, start = 24.dp, end = 24.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BasicTextField(
                        value = titleValue,
                        onValueChange = { next ->
                            val singleLine = next.text.replace('\n', ' ')
                            val bounded = if (singleLine == next.text) {
                                next
                            } else {
                                TextFieldValue(
                                    text = singleLine,
                                    selection = TextRange(
                                        next.selection.start.coerceAtMost(singleLine.length),
                                        next.selection.end.coerceAtMost(singleLine.length),
                                    ),
                                )
                            }
                            val changed = bounded.text != titleValue.text
                            titleValue = bounded
                            if (changed) emitCombined(bounded.text, bodyValue.text)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(titleFocusRequester)
                            .semantics { contentDescription = "Note title" },
                        singleLine = true,
                        textStyle = titleNormalStyle.merge(color = colors.content),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { bodyFocusRequester.requestFocus() },
                        ),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxWidth()) {
                                if (titleValue.text.isEmpty()) {
                                    VibeTextLine(
                                        text = "Title",
                                        style = titleNormalStyle,
                                        alpha = VibeAlpha.Placeholder,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                    VibeText(
                        text = metaText,
                        style = metaNormalStyle,
                        alpha = VibeAlpha.Faint,
                    )
                    BasicTextField(
                        value = bodyValue,
                        onValueChange = { next ->
                            val clampedBody = Note.clampText(next.text)
                            val bounded = if (clampedBody.length == next.text.length) {
                                next
                            } else {
                                TextFieldValue(
                                    text = clampedBody,
                                    selection = TextRange(
                                        next.selection.start.coerceAtMost(clampedBody.length),
                                        next.selection.end.coerceAtMost(clampedBody.length),
                                    ),
                                )
                            }
                            val changed = bounded.text != bodyValue.text
                            bodyValue = bounded
                            if (changed) emitCombined(titleValue.text, bounded.text)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .focusRequester(bodyFocusRequester)
                            .semantics { contentDescription = "Note text" },
                        textStyle = EditorBodyStyle.merge(color = colors.content),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxSize()) {
                                if (bodyValue.text.isEmpty()) {
                                    VibeText(
                                        text = "Write a note",
                                        style = EditorBodyStyle,
                                        alpha = VibeAlpha.Placeholder,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            }
        }

        ScreenHeader(
            title = "",
            nav = HeaderNav.back(onBack),
        ) {
            CircleIconButton(
                icon = VibeIcons.Check,
                contentDescription = "Add checklist",
                onClick = {
                    if (embeddedKeyboard != null) {
                        embeddedKeyboard.text = Note.appendChecklistItem(embeddedKeyboard.text)
                    } else {
                        val updatedBody = Note.appendChecklistItem(bodyValue.text)
                        bodyValue = TextFieldValue(updatedBody, TextRange(updatedBody.length))
                        emitCombined(titleValue.text, updatedBody)
                        bodyFocusRequester.requestFocus()
                    }
                },
            )
            CircleIconButton(
                icon = VibeIcons.Share,
                contentDescription = "Share",
                onClick = {
                    if (currentCombined.isNotBlank()) {
                        onShare(currentCombined)
                    }
                },
            )
            CircleIconButton(
                icon = VibeIcons.MoreVertical,
                contentDescription = "More options",
                onClick = { showMoreOptions = !showMoreOptions },
            )
        }

        if (showMoreOptions) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showMoreOptions = false },
                    ),
            ) {
                val borderInset = cssBorderInset()
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 104.dp, end = 24.dp)
                        .width(220.dp)
                        .blackHalo(OptionsMenuShape, blur = 18.dp, spread = 12.dp)
                        .clip(OptionsMenuShape)
                        .background(colors.background)
                        .vibeOutline(OptionsMenuShape)
                        .padding(vertical = 8.dp + borderInset),
                ) {
                    VibeText(
                        text = NoteFormatting.wordCount(liveWords),
                        style = VibeTheme.type.supporting,
                        alpha = VibeAlpha.Muted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                    if (!isLiveBlank || note.id != Note.UNSAVED_ID) {
                        Divider(Modifier.padding(horizontal = 20.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .vibeClickable(onClick = {
                                    showMoreOptions = false
                                    onDelete()
                                })
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VibeIcon(VibeIcons.Trash, 18.dp)
                            VibeTextLine("Delete", VibeTheme.type.label)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Deleted notes list (native v5 screen): newest-deleted first, each opening its read-only page
 * for Put back, followed by `SectionLabel("Erase")` and `ListRow("Erase deleted notes")`
 * (step 1 of 2-step Erase).
 */
@Composable
fun NotesDeletedContent(
    deletedNotes: List<Note>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedNote: (Long) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Deleted",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 48.dp,
    ) {
        if (deletedNotes.isEmpty()) {
            VibeText(
                text = "No deleted notes.",
                style = EmptyCopyStyle,
                modifier = Modifier.padding(top = 16.dp),
                alpha = VibeAlpha.Muted,
            )
        } else {
            deletedNotes.forEach { note ->
                ListRow(
                    title = note.cardTitle.ifEmpty { note.opening },
                    subtitle = NoteFormatting.deletedStamp(
                        deletedAtMillis = note.deletedAtMillis ?: note.editedAtMillis,
                        nowMillis = nowMillis,
                        zone = zone,
                    ),
                    onClick = { onOpenDeletedNote(note.id) },
                )
            }
            SectionLabel("Erase", top = 28.dp)
            ListRow(
                title = "Erase deleted notes",
                subtitle = NoteFormatting.erasePageRowState(deletedNotes.size),
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenErase,
            )
        }
    }
}

/**
 * Read-only view of a soft-deleted note (native v5 screen) with a filled cream `Put back` pill.
 */
@Composable
fun DeletedNoteDetailContent(
    note: Note,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val (title, body) = remember(note.text) { Note.splitTitleAndBody(note.text) }
    val displayTitle = title.ifBlank { note.cardTitle }
    val displayBody = if (title.isBlank()) "" else body
    val titleStyle = vibeTextStyle(
        size = 30.sp,
        weight = FontWeight.ExtraLight,
        lineHeight = interNormalLineHeight(30.sp),
    ).copy(lineHeightStyle = CssNormalAlignment)

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 116.dp, start = 24.dp, end = 24.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(
                text = displayTitle,
                style = titleStyle,
                modifier = Modifier.semantics { heading() },
            )
            VibeText(
                text = NoteFormatting.deletedDetailStatus(
                    deletedAtMillis = note.deletedAtMillis ?: note.editedAtMillis,
                    nowMillis = nowMillis,
                    zone = zone,
                ),
                style = VibeTheme.type.meta,
                alpha = VibeAlpha.Faint,
            )
            if (displayBody.isNotEmpty()) {
                VibeText(
                    text = displayBody,
                    style = EditorBodyStyle,
                )
            }
        }
        ScreenHeader(
            title = "",
            nav = HeaderNav.back(onBack),
        )
        BottomFloating(alignment = Alignment.BottomEnd) {
            PillButton(
                text = "Put back",
                onClick = onPutBack,
                filled = true,
                icon = VibeIcons.RotateCcw,
            )
        }
    }
}

/**
 * Step 2 of 2-step permanent Erase (native v5 screen): plain-English statement of exact loss,
 * Back keeps them in Deleted, filled cream `Erase N notes` pill at bottom.
 */
@Composable
fun NotesEraseContent(
    deletedCount: Int,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Erase",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 124.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomStart) {
                PillButton(
                    text = NoteFormatting.eraseButtonLabel(deletedCount),
                    onClick = onConfirmErase,
                    filled = true,
                    icon = VibeIcons.Trash,
                )
            }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = NoteFormatting.eraseDescription(deletedCount),
            style = EditorBodyStyle,
        )
        Spacer(Modifier.height(12.dp))
        VibeText(
            text = NoteFormatting.eraseBackNote(deletedCount),
            style = VibeTheme.type.bodySmall,
            alpha = VibeAlpha.Muted,
        )
    }
}
