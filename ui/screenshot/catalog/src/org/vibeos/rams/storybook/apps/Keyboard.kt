/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.drawToggle
import org.vibeos.rams.storybook.AppRow
import org.vibeos.rams.screenshot.DisplayProfile
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Lamp
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.storybook.Catalog

/*
 * The keyboard, shown where it is used: under a note being written, Done at the footer's right.
 *  - It is a layer laid at the bottom of the screen, as the system lays it; the app's footer rides
 *    on top of it. No line marks where it starts: it is a warm grey tray, its top corners the glass's.
 *  - It hangs from the same grid as everything else: the keys take the whole width of the glass,
 *    6dp from each edge and 6dp apart both ways, 48dp tall (every button's height), round-ended as every key. Ten columns of 35.8dp.
 *    Its bottom row ends 22dp above the screen's edge, lower than a footer (34dp), clear of the handle and the corners.
 *  - Two tones, as on the keypad: typing keys light, command keys dark. Command keys are words
 *    (Erase, 123, Cut) where a word fits; Shift, Enter and the clipboard are marks.
 *  - Erase is the keypad's Erase: the same word, the same dark key, at the right end of its row.
 *    It never moves; where a layer has no Shift, Shift's place stays empty, as on the keypad.
 *  - A held key shows it in its mark: Shift's arrow and the Greek tonos fill (Shift stands on a bar
 *    when locked). The open clipboard, a panel not a key held, carries the 8dp light before its mark. The keycaps do not change case as well: one signal per state.
 *  - Enter is a dark key that makes a new line. It turns orange only where it acts: in a field whose
 *    screen has no forward act of its own (a search). It never repeats the footer's act.
 *  - The strip above the keys holds commands, or, while a word is being written, three words in
 *    fixed places. Nothing is corrected, nothing capitalised by itself: Shift fills only when pressed.
 *  - The clipboard is a list of clips with their times; pinning is on/off, so it is the toggle.
 *    Removing the recent clips is Erase, as everywhere: two steps, the red act at the left.
 */

/* Measures. */

private val KeyGap = 6.dp
private val KeyHeight = Grid.Band

/**
 * The keys take the whole width of the glass: a key gap at each edge, not the page's 24dp margin. The
 * keyboard is the system's own plate, and its keys are the targets a thumb hits most; every millimetre
 * goes to them. The clipboard's words keep the page's margins.
 */
private val Edge = KeyGap

/** How far the keyboard reaches below the footer line, into the space above the gesture handle. */
private val Lower = 12.dp

/** One column: the width between the edges, in ten keys and nine gaps. */
private val Column1 = (DisplayProfile.REFERENCE_PHONE.widthDp.dp - Edge * 2 - KeyGap * 9) / 10

/** A key [n] columns wide, taking the gaps it spans, so every row ends at the edges. */
private fun span(n: Float): Dp = Column1 * n + KeyGap * (n - 1f)

/** Three rows of keys, which the clipboard takes over. */
private val RowsHeight = KeyHeight * 3 + KeyGap * 2

private enum class Tone { Type, Command, Act }
private enum class Shift { Off, Once, Locked }
private enum class Layout { English, Greek, Symbols }

private const val NAME = "Design review"
private const val BASE = "Bring the printed icon sheet.\nAsk: does the Ledger need a second page?\n"
private const val CLIP = "Brick Lane 91, London E1 6QL"

/** Letters, nothing waiting: the strip offers the last clip and Select all; Enter makes a new line. */
@Composable
fun KeyboardLettersMockup() = Writing("20:41", BASE + "Print it in A3 on the heavy paper. ") {
    Keyboard({ IdleStrip(CLIP) })
}

/** Shift, pressed for one capital: its arrow fills. The keycaps stay as they are. */
@Composable
fun KeyboardShiftMockup() = Writing("20:41", BASE + "Print it in A3 on the heavy paper.\n") {
    Keyboard({ IdleStrip(CLIP) }, shift = Shift.Once)
}

/** Shift locked, pressed twice: the filled arrow stands on a bar. */
@Composable
fun KeyboardShiftLockedMockup() = Writing("20:42", BASE + "Print it in A3 on the heavy paper.\nMark the box FRAG") {
    Keyboard({ IdleStrip(CLIP) }, shift = Shift.Locked)
}

/** Numbers and symbols: the 123 key now says where it goes back to. Erase keeps its place. */
@Composable
fun KeyboardNumbersMockup() = Writing("20:42", BASE + "Print it in A3 on the heavy paper.\nNext round: 14/1") {
    Keyboard({ IdleStrip(CLIP) }, layout = Layout.Symbols)
}

/** Greek, a tonos waiting for the next vowel: the accent key's light is on. The language key says EN. */
@Composable
fun KeyboardGreekMockup() = Writing("20:43", BASE + "Print it in A3 on the heavy paper.\nΓια τη Μαρία: ευχαριστ") {
    Keyboard({ IdleStrip(CLIP) }, layout = Layout.Greek, accent = true)
}

/** A word being written: three words in fixed places, the likeliest in the middle, all alike. Space writes what was typed. */
@Composable
fun KeyboardWordsMockup() = Writing("20:41", BASE + "Print it in A3 on the heavy pape") {
    Keyboard({ WordsStrip("papers", "paper", "paperback") })
}

/** Text selected: Cut and Copy join the strip; Paste, which would put the clip in its place, keeps its place. */
@Composable
fun KeyboardSelectionMockup() = Writing(
    "20:44",
    "Bring the ",
    selected = "printed icon sheet",
    after = ".\nAsk: does the Ledger need a second page?\nPrint it in A3 on the heavy paper.",
) {
    Keyboard({ SelectionStrip(CLIP) })
}

/** The clipboard, open: its key's light is on; the clips take the letter rows. Touch a clip to write it. */
@Composable
fun KeyboardClipboardMockup() = Writing("20:44", BASE + "Print it in A3 on the heavy paper.\nStudio: ") {
    Keyboard({ PanelStrip(erase = true) }, panel = { Clips() })
}

/** Erasing the recent clips, the second step: the loss in plain words, the red act at the left again. */
@Composable
fun KeyboardClipboardEraseMockup() = Writing("20:44", BASE + "Print it in A3 on the heavy paper.\nStudio: ") {
    Keyboard({ PanelStrip(erase = true) }, panel = { EraseClips() })
}

/** Nothing copied: one quiet sentence where the clips would start. Nothing to erase, so the left is empty. */
@Composable
fun KeyboardClipboardEmptyMockup() = Writing("20:44", BASE + "Print it in A3 on the heavy paper.\nStudio: ") {
    Keyboard({ PanelStrip(erase = false) }, panel = {
        Label("Text you copy is kept here for one hour.", Modifier.padding(top = 12.dp), size = 17.sp, color = Rams.QuietInk)
    })
}

/**
 * A search, the one place Enter acts: All apps has no forward act of its own, so Enter is it and
 * turns orange once something is typed. Its mark does not change; its colour says it is ready.
 */
@Composable
fun KeyboardSearchMockup() = MockScreen(status = "20:45") {
    Header("All apps")
    Spacer(Modifier.height(16.dp))
    SearchField("ca")
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("C")
        AppRow(Catalog.calculator)
        AppRow(Catalog.calendar)
        AppRow(Catalog.camera, line = false)
    }
    Keyboard({ IdleStrip(CLIP) }, enterActs = true)
}

/** The keyboard's tray: a warm grey, as Braun's plastics were warm greys; the paper keys stand on it. */
private val Tray = Color(0xFFE5E1D8)

/* The context: a note being written. */

/**
 * A note being written: a thing opened, so its name heads the page (Name) and its state line follows;
 * NoteMockup's page, with the cursor in the text and the keyboard below.
 * Delete stays at the footer's left; Done, the forward act, ends the writing and puts the keyboard away.
 */
@Composable
private fun Writing(
    status: String,
    before: String,
    selected: String? = null,
    after: String = "",
    keyboard: @Composable ColumnScope.() -> Unit,
) = MockScreen(status = status) {
    Header(null, back = "Notes")
    Name(NAME)
    Spacer(Modifier.height(8.dp))
    val words = (NAME + " " + before + (selected ?: "") + after).split(Regex("\\s+")).count { it.isNotEmpty() }
    Label("Edited now  ·  $words words", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f).clipToBounds()) { Written(before, selected, after) }
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Done")
    }
    keyboard()
}

/** What is written: the ink cursor where the next letter goes, or the selection on the dark tone. */
@Composable
private fun Written(before: String, selected: String?, after: String) {
    val text = buildAnnotatedString {
        append(before)
        if (selected != null) withStyle(SpanStyle(background = Rams.DarkTone)) { append(selected) }
        else appendInlineContent("cursor", "|")
        append(after)
    }
    BasicText(
        text,
        style = TextStyle(fontSize = 17.sp, color = Rams.Ink),
        inlineContent = mapOf(
            "cursor" to InlineTextContent(Placeholder(2.sp, 22.sp, PlaceholderVerticalAlign.TextCenter)) {
                Box(Modifier.fillMaxSize().background(Rams.Ink))
            },
        ),
    )
}

/** Parts' search field, holding what was typed and the cursor. */
@Composable
private fun SearchField(typed: String) {
    Row(
        Modifier.fillMaxWidth().height(Grid.Band).clip(RoundedCornerShape(Grid.Corner)).background(Rams.LightTone),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) { Magnifier(Modifier.offset(x = 12.dp)) }
        Label(typed, size = 17.sp)
        Box(Modifier.width(2.dp).height(22.dp).background(Rams.Ink))
    }
}

@Composable
private fun Magnifier(modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = 1.5.dp.toPx()
        val r = 6.5.dp.toPx()
        val c = Offset(8.5.dp.toPx(), 8.5.dp.toPx())
        drawCircle(Rams.QuietInk, r, c, style = Stroke(w))
        drawLine(Rams.QuietInk, Offset(c.x + r * 0.72f, c.y + r * 0.72f), Offset(18.dp.toPx(), 18.dp.toPx()), w, StrokeCap.Round)
    }
}

/* The keyboard. */

/**
 * The layer: the strip, three rows of keys (or the clipboard in their
 * place), and the bottom row. Always the same height, so nothing above it moves between states.
 */
@Composable
private fun Keyboard(
    strip: @Composable RowScope.() -> Unit,
    layout: Layout = Layout.English,
    shift: Shift = Shift.Off,
    accent: Boolean = false,
    enterActs: Boolean = false,
    panel: (@Composable () -> Unit)? = null,
) {
    // The layer is a tray of its own colour, edge to edge and down to the glass, as a Braun panel set
    // its controls on a plate: it says where the system's keys begin without a line. On it the typing
    // keys are paper, raised light keys on the plate; command keys stay the dark tone.
    Spacer(Modifier.height(12.dp))
    Column(Modifier.layout { measurable, constraints ->
        // Out from the page's margins to the edges of the glass, less the key gap.
        val out = (Grid.Margin - Edge).roundToPx()
        val w = constraints.maxWidth + 2 * out
        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
        // And down into the band under the footer: the bottom row ends 22dp above the glass's edge,
        // not the 34dp every footer keeps, still clear of the gesture handle and the corners.
        val down = Lower.roundToPx()
        layout(constraints.maxWidth, placeable.height - down) { placeable.place(-out, 0) }
    }.drawBehind {
        val m = Edge.toPx()
        // Its top corners round with the glass's own radius, so the tray is the screen's shape; its
        // bottom runs under the glass, which rounds it there.
        val r = DisplayProfile.REFERENCE_PHONE.cornerDp.dp.toPx()
        drawRoundRect(Tray, Offset(-m, 0f), Size(size.width + 2 * m, size.height + Grid.Bottom.toPx() + r), CornerRadius(r))
    }) {
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth().height(KeyHeight),
        horizontalArrangement = Arrangement.spacedBy(KeyGap),
        verticalAlignment = Alignment.CenterVertically,
        content = strip,
    )
    Spacer(Modifier.height(KeyGap))
    Box(Modifier.fillMaxWidth().height(RowsHeight).clipToBounds()) {
        if (panel != null) Box(Modifier.padding(horizontal = Grid.Margin - Edge)) { panel() } else Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            when (layout) {
                Layout.English -> {
                    KeyRow { "qwertyuiop".forEach { Letter(it) } }
                    KeyRow { "asdfghjkl".forEach { Letter(it) } }
                    // Shift one column, so z starts a column in and stands between a and s, as a typewriter staggers
                    // its rows; Erase, the most used command, takes the two left at the end.
                    KeyRow { ShiftKey(shift); "zxcvbnm".forEach { Letter(it) }; Command("Erase", 2f) }
                }
                Layout.Greek -> {
                    KeyRow { ";ςερτυθιοπ".forEach { Letter(it) } }
                    KeyRow { "ασδφγηξκλ".forEach { Letter(it) }; AccentKey(accent) }
                    KeyRow { ShiftKey(shift); "ζχψωβνμ".forEach { Letter(it) }; Command("Erase", 2f) }
                }
                Layout.Symbols -> {
                    KeyRow { "1234567890".forEach { Letter(it) } }
                    KeyRow { "-/:;()&@\"".forEach { Letter(it) } }
                    KeyRow { Spacer(Modifier.width(span(1f))); ".,?!'%+".forEach { Letter(it) }; Command("Erase", 2f) }
                }
            }
        }
    }
    Spacer(Modifier.height(KeyGap))
    KeyRow {
        Command(
            when (layout) {
                Layout.English -> "123"
                Layout.Greek -> "123"
                Layout.Symbols -> "ABC"
            },
            1.5f,
        )
        // The language key says where it goes, as 123 does; the letters themselves say where you are.
        Command(if (layout == Layout.Greek) "EN" else "ΕΛ", 1f)
        Letter(',')
        Cap(4f)
        Letter('.')
        Cap(1.5f, if (enterActs) Tone.Act else Tone.Command) {
            Mark(EnterMark, if (enterActs) Rams.OnOrange else Rams.Ink)
        }
    }
    }
}

/** A row of keys, centred between the margins; with whole columns it runs margin to margin. */
@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KeyGap, Alignment.CenterHorizontally),
        content = content,
    )
}

/** A key: a flat field of one tone, 6dp corners, no outline. Light to type, dark to command, orange to act. */
@Composable
private fun Cap(units: Float = 1f, tone: Tone = Tone.Type, content: @Composable () -> Unit = {}) {
    Box(
        Modifier.width(span(units)).height(KeyHeight).clip(RoundedCornerShape(Grid.KeyCorner)).background(
            when (tone) {
                Tone.Type -> Rams.Paper
                Tone.Command -> Rams.DarkTone
                Tone.Act -> Rams.Orange
            },
        ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A typing key: what it types, as it types it unshifted. */
@Composable
private fun Letter(c: Char) = Cap { Label(c.toString(), size = 18.sp) }

/** A command key with its word, Medium, as the keypad's Erase. */
@Composable
private fun Command(word: String, units: Float) = Cap(units, Tone.Command) {
    Label(word, size = 15.sp, weight = FontWeight.Medium)
}

/** Shift: the light (on once and locked), then the mark, filled when locked. */
@Composable
private fun ShiftKey(shift: Shift) = Cap(1f, Tone.Command) {
    // No light on Shift: the mark itself says the state, one signal each. Off, an outline arrow; for
    // one capital, the arrow filled; locked, filled and standing on a bar, as a typewriter's lock.
    when (shift) {
        Shift.Off -> Mark(ShiftMark)
        Shift.Once -> Mark(ShiftMark, filled = true)
        Shift.Locked -> Mark(LockMark, filled = true)
    }
}

/** The Greek accent: a held state like Shift, shown as Shift shows it, by its mark filling. */
@Composable
private fun AccentKey(on: Boolean) = Cap(1f, Tone.Command) {
    // As Shift: no light, the mark says it. The tonos is drawn as a wedge, an outline until pressed,
    // filled while the next vowel will take it.
    Mark(TonosMark, filled = on)
}

/** The light and a mark, centred together, as LightButton sets its light before its word. */
@Composable
private fun Lit(on: Boolean, gap: Dp = 8.dp, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        KeyLight(on)
        Spacer(Modifier.width(gap))
        mark()
    }
}

/**
 * Parts' 8dp light, set on a dark key. Unlit, it is the paper's tone: the lamp is still seen on the
 * key, as the grey lamp is seen on the paper. Lit, the one orange.
 */
@Composable
private fun KeyLight(on: Boolean) {
    if (on) Lamp() else Box(Modifier.size(8.dp).clip(CircleShape).background(Rams.Paper))
}

/* The strip. */

/** Nothing selected: the last clip as a Paste key, Select all, and the clipboard key at the right end. */
@Composable
private fun RowScope.IdleStrip(clip: String?) {
    if (clip != null) PasteKey(clip, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
    StripKey("Select all")
    ClipboardKey(open = false)
}

/** Text selected: Cut and Copy step in before Select all; nothing else moves. */
@Composable
private fun RowScope.SelectionStrip(clip: String) {
    PasteKey(clip, Modifier.weight(1f))
    StripKey("Cut")
    StripKey("Copy")
    StripKey("Select all")
    ClipboardKey(open = false)
}

/** The clipboard open: the red act at the left, the clipboard key lit at the right. */
@Composable
private fun RowScope.PanelStrip(erase: Boolean) {
    if (erase) HairlineButton("Erase recent", onClick = {}, color = Rams.Red)
    Spacer(Modifier.weight(1f))
    ClipboardKey(open = true)
}

/**
 * Three words in three fixed places, the likeliest in the middle, under the thumb. All three alike:
 * the phone offers, it does not urge. Plain words on the paper, parted by short rules; touched, one is written.
 */
@Composable
private fun RowScope.WordsStrip(left: String, middle: String, right: String) {
    WordPlace(left)
    Rule()
    WordPlace(middle)
    Rule()
    WordPlace(right)
}

@Composable
private fun RowScope.WordPlace(word: String) {
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Label(word, size = 17.sp, maxLines = 1) }
}

@Composable
private fun Rule() {
    Box(Modifier.width(1.dp).height(20.dp).background(Rams.Hairline))
}

/** A command of the strip: a dark key, as tall as every key, its word in Medium. */
@Composable
private fun StripKey(word: String) {
    Box(
        Modifier.height(KeyHeight).clip(RoundedCornerShape(Grid.KeyCorner)).background(Rams.DarkTone)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Label(word, size = 15.sp, weight = FontWeight.Medium) }
}

/** Paste and the first line of what it will write: the command in Medium, the clip in Regular. */
@Composable
private fun PasteKey(clip: String, modifier: Modifier) {
    Row(
        modifier.height(KeyHeight).clip(RoundedCornerShape(Grid.KeyCorner)).background(Rams.DarkTone)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("Paste", size = 15.sp, weight = FontWeight.Medium)
        Spacer(Modifier.width(8.dp))
        Label(clip, size = 15.sp, maxLines = 1, ellipsis = true)
    }
}

/** The clipboard key: its light says whether the clipboard is open. Always at the strip's right end. */
@Composable
private fun ClipboardKey(open: Boolean) = Cap(1.5f, Tone.Command) {
    Lit(open) { Mark(ClipboardMark) }
}

/* The clipboard. */

/** The clips, newest first: Messages' time at the margin, the clip on the text column, the pin as a toggle. */
@Composable
private fun Clips() {
    Column {
        ClipRow("20:38", CLIP, "Forgotten at 21:38", pinned = false)
        RowLine()
        ClipRow("20:12", "office@studio.example", "Pinned: kept until you unpin it", pinned = true)
        RowLine()
        ClipRow("19:58", "Monday 09:30 at the studio", "Forgotten at 20:58", pinned = false)
    }
}

/** A clip: touch the words to write them; the toggle pins it. SwitchRow's 62dp row, with a time. */
@Composable
private fun ClipRow(time: String, text: String, state: String, pinned: Boolean) {
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f)) {
            Label(time, Modifier.width(Grid.Text).alignByBaseline(), size = 15.sp, color = Rams.QuietInk, tabular = true)
            Column(Modifier.weight(1f).alignByBaseline()) {
                Label(text, size = 17.sp, maxLines = 1, ellipsis = true)
                Label(state, size = 13.sp, color = Rams.QuietInk, tabular = true)
            }
        }
        Spacer(Modifier.width(12.dp))
        Canvas(Modifier.size(56.dp, 32.dp)) { drawToggle(if (pinned) 1f else 0f) }
    }
}

/** The second step of Erase, in the clips' place: what is lost, what stays, and how to keep it all. */
@Composable
private fun EraseClips() {
    Column(Modifier.padding(top = 12.dp)) {
        Label("The 2 recent clips are erased now. The pinned clip stays. It cannot be undone.", size = 17.sp)
        Spacer(Modifier.height(8.dp))
        Label("The clipboard key keeps them.", size = 15.sp, color = Rams.QuietInk)
    }
}

/* Marks, drawn on a 24-unit square with the arrow's 1.5dp stroke. */

private fun mark(d: String): Path = PathParser().parsePathString(d).toPath()

private val ShiftMark = mark("M12 4 L4 12 H8.5 V20 H15.5 V12 H20 Z")
private val TonosMark = mark("M12.5 6 H16 L11 14.5 H9 Z")
private val LockMark = mark("M12 3 L4 11 H8.5 V17 H15.5 V11 H20 Z M8.5 19.5 H15.5 V21.5 H8.5 Z")
private val EnterMark = mark("M19 6 V12 A2 2 0 0 1 17 14 H6 M9 10 L5 14 L9 18")
private val ClipboardMark = mark(
    "M9 4.5 H7.5 A2 2 0 0 0 5.5 6.5 V19 A2 2 0 0 0 7.5 21 H16.5 A2 2 0 0 0 18.5 19 V6.5 A2 2 0 0 0 16.5 4.5 H15 " +
        "M9 3 H15 V6 H9 Z M9 11 H15 M9 15 H13",
)

@Composable
private fun Mark(path: Path, ink: Color = Rams.Ink, filled: Boolean = false) {
    Canvas(Modifier.size(20.dp)) {
        val k = size.width / 24f
        scale(k, Offset.Zero) {
            drawPath(
                path,
                ink,
                style = if (filled) Fill else Stroke(1.5.dp.toPx() / k, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val keyboardMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "keyboard-letters" to { KeyboardLettersMockup() },
    "keyboard-shift" to { KeyboardShiftMockup() },
    "keyboard-shift-locked" to { KeyboardShiftLockedMockup() },
    "keyboard-numbers" to { KeyboardNumbersMockup() },
    "keyboard-greek" to { KeyboardGreekMockup() },
    "keyboard-words" to { KeyboardWordsMockup() },
    "keyboard-selection" to { KeyboardSelectionMockup() },
    "keyboard-clipboard" to { KeyboardClipboardMockup() },
    "keyboard-clipboard-erase" to { KeyboardClipboardEraseMockup() },
    "keyboard-clipboard-empty" to { KeyboardClipboardEmptyMockup() },
    "keyboard-search" to { KeyboardSearchMockup() },
)
