package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingPillButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import androidx.compose.ui.text.font.FontWeight

private data class NotesListNote(
    val title: String,
    val text: String,
    val date: String,
    /** Only this note is wired to the editor in the mockup. */
    val opens: Boolean = false,
)

private val Notes = listOf(
    NotesListNote("Sunday at Mom’s", "Bring the blue dish. Train at 4:12, back by 9.", "Today", opens = true),
    NotesListNote("Design review", "Sliders: action vs value. Emergency slider size.", "Today"),
    NotesListNote("Groceries", "Lemons, olive oil, feta, bread", "Yesterday"),
    NotesListNote("Gift ideas", "Nina — book. Rosa — plant.", "Dec 12"),
    NotesListNote("Ridge trail", "9 AM start, water, snacks", "Dec 10"),
)

/** Notes › all notes (mockup NotesList). */
@Composable
fun NotesListScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Notes", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search notes", onClick = {})
            }
        },
        bottomPadding = 140.dp,
        overlay = {
            FloatingPillButton(
                icon = VibeIcons.Pen,
                text = "New note",
                onClick = { nav.go(Route.NoteEdit) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 48.dp),
            )
        },
    ) {
        // Two-column grid, 12 apart; cards in a row stretch to the taller one.
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Notes.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { note ->
                        NoteTile(
                            note = note,
                            onClick = if (note.opens) ({ nav.go(Route.NoteEdit) }) else ({}),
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
}

/** Outlined note card, at least 150 tall: title, first lines, date at the bottom. */
@Composable
private fun NoteTile(note: NotesListNote, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .heightIn(min = 150.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(note.title, VibeTheme.type.bodyMedium)
        VibeText(note.text, vibeTextStyle(14.sp, FontWeight.Light, 1.4.em), alpha = VibeAlpha.Quiet)
        // margin-top: auto
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomStart) {
            VibeText(note.date, VibeTheme.type.caption, alpha = VibeAlpha.Faint)
        }
    }
}

@VibeScreenPreview
@Composable
private fun NotesListPreview() = PreviewFrame { NotesListScreen(PreviewNavigator) }
