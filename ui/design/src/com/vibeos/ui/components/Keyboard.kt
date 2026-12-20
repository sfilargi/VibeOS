package com.vibeos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

enum class KeyboardLanguage(val label: String, val spaceLabel: String, val lettersKey: String) {
    English("English", "English", "ABC"),
    Greek("Greek", "Ελληνικά", "ΑΒΓ"),
}

enum class KeyboardMode { Letters, Symbols, MoreSymbols }

/**
 * What the keyboard is typing and how it is set (language, letters / symbols, shift, caps
 * lock, Greek accent). Behaviour follows the mockups: shift is one-shot, a quick second tap
 * locks caps, ΄ then a vowel types the accented vowel.
 */
@Stable
class KeyboardState(
    text: String = "",
    language: KeyboardLanguage = KeyboardLanguage.English,
    mode: KeyboardMode = KeyboardMode.Letters,
) {
    var text by mutableStateOf(text)
    var language by mutableStateOf(language)
    var mode by mutableStateOf(mode)
    var shift by mutableStateOf(false)
        private set
    var capsLock by mutableStateOf(false)
        private set
    var accent by mutableStateOf(false)
        private set
    private var lastShiftAt = 0L

    /** One-shot shift for the next letter, as after sending a message (not a key press). */
    fun shiftNext() {
        shift = true; capsLock = false
    }

    fun type(key: String) {
        var c = key
        if (accent) {
            val lower = c.lowercase()
            val accented = GreekAccents[lower]
            if (accented != null) c = if (c == lower) accented else accented.uppercase()
        }
        if (shift) c = c.uppercase()
        text += c
        shift = capsLock
        accent = false
    }

    fun backspace() {
        if (text.isNotEmpty()) text = text.dropLast(1)
    }

    fun space() {
        text += " "
    }

    fun newLine() {
        text += "\n"
    }

    fun toggleAccent() {
        accent = !accent
    }

    fun pressShift(now: Long = System.currentTimeMillis()) {
        if (shift && now - lastShiftAt < 400) {
            capsLock = true; shift = true
        } else {
            shift = !shift; capsLock = false
        }
        lastShiftAt = now
    }

    fun switchLanguage() {
        language = if (language == KeyboardLanguage.Greek) KeyboardLanguage.English else KeyboardLanguage.Greek
        mode = KeyboardMode.Letters
        accent = false
    }

    fun toggleSymbols() {
        mode = if (mode == KeyboardMode.Letters) KeyboardMode.Symbols else KeyboardMode.Letters
    }

    fun toggleMoreSymbols() {
        mode = if (mode == KeyboardMode.Symbols) KeyboardMode.MoreSymbols else KeyboardMode.Symbols
    }

    /** The word being typed (after the last space or punctuation). */
    val currentWord: String get() = Regex("""([^\s.,!?;]*)$""").find(text)?.groupValues?.get(1).orEmpty()

    /** Three suggestions: the typed word in the middle, completions either side. */
    val suggestions: List<String>
        get() {
            val greek = language == KeyboardLanguage.Greek
            val cur = currentWord
            if (cur.isEmpty()) return if (greek) listOf("Θα", "Ναι", "Ευχαριστώ") else listOf("Yes", "I", "Thanks")
            val words = if (greek) GreekWords else EnglishWords
            val lc = cur.lowercase()
            val list = (listOf(cur) + words.filter { it.lowercase().startsWith(lc) && it.lowercase() != lc }).take(3).toMutableList()
            while (list.size < 3) list += ""
            return listOf(list[1], list[0], list[2])
        }

    fun pick(word: String) {
        if (word.isEmpty()) return
        text = text.dropLast(currentWord.length) + word + " "
    }

    companion object {
        val Saver = listSaver<KeyboardState, Any>(
            save = { listOf(it.text, it.language.name, it.mode.name) },
            restore = { KeyboardState(it[0] as String, KeyboardLanguage.valueOf(it[1] as String), KeyboardMode.valueOf(it[2] as String)) },
        )
    }
}

@Composable
fun rememberKeyboardState(
    text: String = "",
    language: KeyboardLanguage = KeyboardLanguage.English,
    mode: KeyboardMode = KeyboardMode.Letters,
): KeyboardState = rememberSaveable(saver = KeyboardState.Saver) { KeyboardState(text, language, mode) }

private val GreekAccents = mapOf("α" to "ά", "ε" to "έ", "η" to "ή", "ι" to "ί", "ο" to "ό", "υ" to "ύ", "ω" to "ώ")
private val EnglishWords = listOf(
    "I", "the", "yes", "you", "see", "Sunday", "soon", "sure", "dish", "dinner", "coming", "thanks", "tomorrow",
    "okay", "love", "home", "call", "bring", "blue", "will",
)
private val GreekWords = listOf(
    "και", "ναι", "όχι", "ευχαριστώ", "καλημέρα", "καληνύχτα", "Κυριακή", "αύριο", "σπίτι", "μαμά", "γεια", "σου",
    "θα", "είμαι", "έρχομαι", "τα", "λέμε", "πιάτο", "μπλε",
)
private val Layouts = mapOf(
    "en" to listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { r -> r.map(Char::toString) },
    "el" to listOf(
        listOf(";", "ς", "ε", "ρ", "τ", "υ", "θ", "ι", "ο", "π"),
        listOf("α", "σ", "δ", "φ", "γ", "η", "ξ", "κ", "λ", "΄"),
        listOf("ζ", "χ", "ψ", "ω", "β", "ν", "μ"),
    ),
    "sym" to listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "€", "_", "&", "-", "+", "(", ")", "/"),
        listOf("*", "\"", "'", ":", ";", "!", "?"),
    ),
    "sym2" to listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
        listOf("£", "¢", "$", "¥", "^", "°", "=", "{", "}", "\\"),
        listOf("%", "©", "®", "™", "✓", "[", "]"),
    ),
)

/** One key cap: plain keys are tinted caps, special keys are outlined, Enter is filled. */
private enum class KeyLook { Plain, Special, Enter }

/**
 * The VibeOS keyboard, docked at the bottom: suggestion strip, four rows of keys, home bar.
 * 316 tall with a hairline on top. [enterLabel] names the Enter key for talkback ("Send");
 * [onEnter] replaces the default new line.
 */
@Composable
fun VibeKeyboard(
    state: KeyboardState,
    modifier: Modifier = Modifier,
    enterLabel: String = "Enter",
    onEnter: (() -> Unit)? = null,
) {
    val colors = VibeTheme.colors
    val greek = state.language == KeyboardLanguage.Greek
    val letters = state.mode == KeyboardMode.Letters
    val layout = when (state.mode) {
        KeyboardMode.Letters -> if (greek) Layouts.getValue("el") else Layouts.getValue("en")
        KeyboardMode.Symbols -> Layouts.getValue("sym")
        KeyboardMode.MoreSymbols -> Layouts.getValue("sym2")
    }
    val upper = state.shift && letters

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(316.dp)
            .background(colors.background)
            .topDivider()
            .padding(top = 5.dp)
            .semantics { contentDescription = "${state.language.label} keyboard" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Suggestions
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.suggestions.forEachIndexed { i, word ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .then(if (i > 0) Modifier.startDivider() else Modifier)
                        .vibeClickable(onClick = { state.pick(word) })
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VibeTextLine(word, VibeTheme.type.label, textAlign = TextAlign.Center)
                }
            }
        }

        // Rows 1 and 2
        layout.take(2).forEachIndexed { r, keys ->
            KeyRow(padding = if (r == 1 && keys.size == 9) 26.dp else 6.dp) {
                keys.forEach { LetterKey(it, state, upper) }
            }
        }
        // Row 3: shift (or more symbols), letters, delete
        KeyRow {
            if (letters) {
                Key(KeyLook.Special, if (state.capsLock) "Caps lock on" else "Shift", 1.5f, onClick = { state.pressShift() }, dot = state.shift) {
                    VibeIcon(VibeIcons.Shift, 20.dp)
                }
            } else {
                Key(KeyLook.Special, "More symbols", 1.5f, onClick = state::toggleMoreSymbols) {
                    KeyText(if (state.mode == KeyboardMode.Symbols) "=\\<" else "?123", 15.sp)
                }
            }
            layout[2].forEach { LetterKey(it, state, upper) }
            Key(KeyLook.Special, "Delete", 1.5f, onClick = state::backspace) { VibeIcon(VibeIcons.Backspace, 20.dp) }
        }
        // Row 4: mode, comma, globe, space, period, enter
        KeyRow {
            Key(KeyLook.Special, if (letters) "Symbols" else "Letters", 1.5f, onClick = state::toggleSymbols) {
                KeyText(if (letters) "?123" else state.language.lettersKey, 15.sp)
            }
            Key(KeyLook.Plain, ",", 1f, onClick = { state.type(",") }) { KeyText(",", 21.sp) }
            Key(KeyLook.Special, if (greek) "Switch to English" else "Switch to Greek", 1f, onClick = state::switchLanguage) {
                VibeIcon(VibeIcons.Globe, 19.dp)
            }
            Key(KeyLook.Plain, "Space", 4.5f, onClick = state::space) {
                KeyText(state.language.spaceLabel, 14.sp, alpha = VibeAlpha.Muted)
            }
            Key(KeyLook.Plain, ".", 1f, onClick = { state.type(".") }) { KeyText(".", 21.sp) }
            Key(KeyLook.Enter, enterLabel, 1.5f, onClick = onEnter ?: state::newLine) {
                VibeIcon(VibeIcons.Enter, 20.dp, tint = colors.onContent)
            }
        }
        HomeBar(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun RowScope.LetterKey(ch: String, state: KeyboardState, upper: Boolean) {
    if (ch == "΄") {
        Key(KeyLook.Plain, "Accent", 1f, onClick = state::toggleAccent, dot = state.accent) { KeyText("΄", 21.sp) }
    } else {
        val label = if (upper) ch.uppercase() else ch
        Key(KeyLook.Plain, label, 1f, onClick = { state.type(ch) }) { KeyText(label, 21.sp) }
    }
}

@Composable
private fun KeyRow(padding: Dp = 6.dp, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = padding),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun RowScope.Key(
    look: KeyLook,
    label: String,
    weight: Float,
    onClick: () -> Unit,
    dot: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .weight(weight)
            .height(48.dp)
            .clip(shape)
            .then(
                when (look) {
                    KeyLook.Plain -> Modifier.background(colors.content.copy(alpha = VibeAlpha.KeyCap))
                    // No outline on shift, ?123, backspace and language (owner, 2026-12-19).
                    KeyLook.Special -> Modifier
                    KeyLook.Enter -> Modifier.background(colors.content)
                },
            )
            .vibeClickable(onClick, label = label),
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (dot) AccentDot(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp), size = 6.dp)
    }
}

@Composable
private fun KeyText(text: String, size: TextUnit, alpha: Float = 1f) {
    VibeTextLine(text, vibeTextStyle(size), alpha = alpha, textAlign = TextAlign.Center)
}

/** The 108 x 4 home bar under the keyboard (Faint). */
@Composable
fun HomeBar(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(top = 4.dp)
            .size(width = 108.dp, height = 4.dp)
            .background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Faint), RoundedCornerShape(2.dp)),
    )
}

/** 1 dp hairline on the start edge (suggestion separators). */
@Composable
private fun Modifier.startDivider(): Modifier {
    val line = VibeTheme.colors.line
    return drawBehind {
        val w = 1.dp.toPx()
        drawLine(line, Offset(w / 2, 0f), Offset(w / 2, size.height), w)
    }
}
/**
 * Typed text followed by the orange caret (2 wide, [caretHeight] tall, 1 from the text,
 * [caretDrop] below the baseline) — the "typing" state of text areas in the mockups.
 */
@Composable
fun TextWithCaret(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    caretHeight: Dp = 28.dp,
    caretDrop: Dp = 5.dp,
    alpha: Float = 1f,
) {
    val accent = VibeTheme.colors.accent
    val annotated = remember(text) {
        buildAnnotatedString {
            append(text)
            appendInlineContent("caret", "|")
        }
    }
    val density = LocalDensity.current
    val inline = remember(caretHeight, caretDrop, density) {
        with(density) {
            mapOf(
                "caret" to InlineTextContent(
                    Placeholder(
                        width = 3.dp.toSp(),
                        height = (caretHeight - caretDrop).toSp(),
                        placeholderVerticalAlign = PlaceholderVerticalAlign.AboveBaseline,
                    ),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        Spacer(
                            Modifier
                                .wrapContentHeight(Alignment.Top, unbounded = true)
                                .padding(start = 1.dp)
                                .width(2.dp)
                                .height(caretHeight)
                                .background(accent),
                        )
                    }
                },
            )
        }
    }
    BasicText(
        text = annotated,
        modifier = modifier,
        style = style.merge(color = VibeTheme.colors.content.copy(alpha = alpha)),
        inlineContent = inline,
    )
}
