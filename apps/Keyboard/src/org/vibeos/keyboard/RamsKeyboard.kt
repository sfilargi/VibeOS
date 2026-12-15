/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Motion
import org.vibeos.rams.design.Rams
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class Shift { Off, Once, Locked }
private enum class Layer { Letters, Symbols, Clipboard }

/** The Greek accent key: off, a tonos for the next vowel, or (tapped twice) a dialytika. */
private enum class Accent { Off, Tonos, Dialytika }

private val TONOS = mapOf('α' to 'ά', 'ε' to 'έ', 'η' to 'ή', 'ι' to 'ί', 'ο' to 'ό', 'υ' to 'ύ', 'ω' to 'ώ')
private val DIALYTIKA = mapOf('ι' to 'ϊ', 'υ' to 'ϋ')

/** The letter with the accent, or null if the letter does not take it. */
private fun accented(c: Char, accent: Accent): Char? = when (accent) {
    Accent.Off -> null
    Accent.Tonos -> TONOS[c]
    Accent.Dialytika -> DIALYTIKA[c]
}

/**
 * Interactive RamsOS keyboard composable hosted by [RamsImeService].
 *
 * P2.1 ports the working prototype UI onto `org.vibeos.rams.design.*` with password-field
 * clipboard suppression (`clipboard == null`) and subtype-synced [onSwitchLanguage];
 * P2.2 aligns the visual layout to the Dec 14 `Keyboard.kt` `#E5E1D8` tray specification
 * and adds the numeric/phone `Keypad` layout for [inputMode].
 */
@Composable
fun RamsKeyboard(
    onText: (String) -> Unit,
    onDelete: () -> Unit,
    onEnter: () -> Unit,
    modifier: Modifier = Modifier,
    clipboard: ClipboardHistory? = null,
    hasSelection: Boolean = false,
    hasText: Boolean = true,
    onEdit: ((EditAction) -> Unit)? = null,
    autoCaps: Boolean = false,
    enterIsAction: Boolean = true,
    words: WordStrip? = null,
    onWord: (String) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") inputMode: InputMode = InputMode.Text,
    onSwitchLanguage: (() -> Unit)? = null,
) {
    val settings = KeyboardSettings.get(LocalContext.current)
    val language = settings.language
    val greek = language == KeyboardLanguage.Greek
    var shift by remember { mutableStateOf(Shift.Off) }
    var shiftFromField by remember { mutableStateOf(false) }
    LaunchedEffect(autoCaps) {
        if (autoCaps && shift == Shift.Off) {
            shift = Shift.Once
            shiftFromField = true
        } else if (!autoCaps && shiftFromField && shift == Shift.Once) {
            shift = Shift.Off
        }
        if (!autoCaps) shiftFromField = false
    }
    var layer by remember { mutableStateOf(Layer.Letters) }
    // Entering a password field (clipboard == null) immediately closes any open clipboard panel.
    LaunchedEffect(clipboard) {
        if (clipboard == null && layer == Layer.Clipboard) {
            layer = Layer.Letters
        }
    }
    var lastShiftTap by remember { mutableLongStateOf(0L) }
    val caps = shift != Shift.Off && layer == Layer.Letters
    var accent by remember { mutableStateOf(Accent.Off) }
    var lastAccentTap by remember { mutableLongStateOf(0L) }
    LaunchedEffect(language, layer) { accent = Accent.Off }

    fun type(s: String) {
        val c = s.singleOrNull()
        val out = c?.let { accented(it, accent) }?.toString() ?: s
        accent = Accent.Off
        onText(if (caps) out.uppercase() else out)
        if (shift == Shift.Once) shift = Shift.Off
    }

    fun toggleAccent() {
        val now = SystemClock.uptimeMillis()
        accent = when (accent) {
            Accent.Off -> Accent.Tonos
            Accent.Tonos -> if (now - lastAccentTap < 350) Accent.Dialytika else Accent.Off
            Accent.Dialytika -> Accent.Off
        }
        lastAccentTap = now
    }

    fun toggleShift() {
        shiftFromField = false
        val now = SystemClock.uptimeMillis()
        shift = when (shift) {
            Shift.Off -> Shift.Once
            Shift.Once -> if (now - lastShiftTap < 350) Shift.Locked else Shift.Off
            Shift.Locked -> Shift.Off
        }
        lastShiftTap = now
    }

    if (clipboard != null) {
        LaunchedEffect(clipboard) {
            clipboard.capture()
            while (true) {
                clipboard.tick()
                delay(15_000)
            }
        }
    }
    var pastedFresh by remember { mutableStateOf<Clip?>(null) }

    fun paste(clip: Clip) {
        onText(clip.text)
        layer = Layer.Letters
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(Rams.Paper)
            .drawBehind { drawLine(Rams.Hairline, Offset.Zero, Offset(size.width, 0f), 1f) }
            .padding(horizontal = 3.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (words != null && layer != Layer.Clipboard) {
            WordsStrip(words, onWord)
        } else if (clipboard != null || onEdit != null) {
            Strip(
                clipboardOpen = layer == Layer.Clipboard,
                onClipboard = clipboard?.let { history ->
                    {
                        history.tick()
                        layer = if (layer == Layer.Clipboard) Layer.Letters else Layer.Clipboard
                    }
                },
                fresh = clipboard?.fresh?.takeIf { it != pastedFresh },
                onPasteFresh = {
                    pastedFresh = it
                    paste(it)
                },
                canClear = clipboard?.recent?.isNotEmpty() == true,
                onClear = { clipboard?.clearRecent() },
                hasSelection = hasSelection,
                hasText = hasText,
                onEdit = onEdit,
            )
        }

        Box(Modifier.fillMaxWidth().height(ROWS_HEIGHT)) {
            if (layer == Layer.Clipboard && clipboard != null) {
                ClipboardPanel(clipboard, onPaste = ::paste)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (layer == Layer.Symbols) {
                        KeyRow { "1234567890".forEach { CharKey(it, false, ::type) } }
                        KeyRow {
                            Gap(0.5f)
                            "-/:;()&@\"".forEach { CharKey(it, false, ::type) }
                            Gap(0.5f)
                        }
                        KeyRow {
                            Gap(1.5f)
                            ".,?!'%+".forEach { CharKey(it, false, ::type) }
                            Key(1.5f, "Delete", repeat = true, function = true, onTap = onDelete) { ink -> KeyIcon(KeyIcons.delete, ink) }
                        }
                    } else {
                        val rows = language.rows
                        KeyRow { rows[0].forEach { CharKey(it, caps, ::type, accent) } }
                        KeyRow {
                            if (greek) {
                                rows[1].forEach { CharKey(it, caps, ::type, accent) }
                                Key(
                                    weight = 1f,
                                    description = when (accent) {
                                        Accent.Off -> "Accent"
                                        Accent.Tonos -> "Accent: tonos on the next vowel"
                                        Accent.Dialytika -> "Accent: dialytika on the next vowel"
                                    },
                                    function = true,
                                    indicator = if (accent == Accent.Off) unlit() else Rams.Orange,
                                    onTap = ::toggleAccent,
                                ) { ink -> Label(if (accent == Accent.Dialytika) "¨" else "΄", size = 24.sp, color = ink) }
                            } else {
                                Gap(0.5f)
                                rows[1].forEach { CharKey(it, caps, ::type) }
                                Gap(0.5f)
                            }
                        }
                        KeyRow {
                            Key(
                                weight = 1.5f,
                                description = "Shift",
                                function = true,
                                indicator = if (shift == Shift.Off) unlit() else Rams.Orange,
                                onTap = ::toggleShift,
                            ) { ink -> KeyIcon(KeyIcons.shift, ink, filled = shift == Shift.Locked) }
                            rows[2].forEach { CharKey(it, caps, ::type, accent) }
                            Key(1.5f, "Delete", repeat = true, function = true, onTap = onDelete) { ink -> KeyIcon(KeyIcons.delete, ink) }
                        }
                    }
                }
            }
        }

        KeyRow {
            val letters = layer == Layer.Letters
            Key(
                weight = 1.5f,
                description = if (letters) "Numbers and symbols" else "Letters",
                function = true,
                onTap = { layer = if (letters) Layer.Symbols else Layer.Letters },
            ) { ink -> Label(if (letters) "123" else language.lettersLabel, size = 15.sp, color = ink, tabular = true) }
            val languages = settings.languages.size > 1
            if (languages) {
                val next = settings.next
                Key(
                    1f,
                    "Switch to ${next.nativeName}",
                    function = true,
                    onTap = { onSwitchLanguage?.invoke() ?: settings.switchLanguage() },
                ) { ink ->
                    Label(next.shortName, size = 15.sp, color = ink)
                }
            }
            CharKey(',', false, ::type)
            Key(if (languages) 4f else 5f, if (languages) "Space, ${language.nativeName}" else "Space", onTap = { accent = Accent.Off; onText(" ") }) { ink ->
                if (languages) Label(language.nativeName, size = 13.sp, color = ink.copy(alpha = 0.55f))
            }
            CharKey('.', false, ::type)
            Key(1.5f, if (enterIsAction) "Enter" else "New line", accent = enterIsAction, function = !enterIsAction, onTap = onEnter) { ink ->
                KeyIcon(KeyIcons.enter, ink)
            }
        }
    }
}

private val ROWS_HEIGHT = (3 * 48 + 2 * 8).dp

@Composable
private fun Strip(
    clipboardOpen: Boolean,
    onClipboard: (() -> Unit)?,
    fresh: Clip?,
    onPasteFresh: (Clip) -> Unit,
    canClear: Boolean,
    onClear: () -> Unit,
    hasSelection: Boolean,
    hasText: Boolean,
    onEdit: ((EditAction) -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onClipboard != null) {
            StripKey("Clipboard", onClipboard, width = 52.dp, active = clipboardOpen) { ink ->
                KeyIcon(KeyIcons.clipboard, ink)
            }
        }
        when {
            clipboardOpen -> {
                Label("Clipboard", Modifier.padding(start = 6.dp), size = 15.sp, weight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                if (canClear) {
                    StripKey("Clear", onClear, tint = Rams.RedWordOnTone) { ink -> Label("Clear", size = 15.sp, color = ink) }
                }
            }
            hasSelection && onEdit != null -> {
                StripKey("Cut", { onEdit(EditAction.Cut) }) { ink -> Label("Cut", size = 15.sp, color = ink) }
                StripKey("Copy", { onEdit(EditAction.Copy) }) { ink -> Label("Copy", size = 15.sp, color = ink) }
                Spacer(Modifier.weight(1f))
            }
            fresh != null -> PasteKey(fresh, { onPasteFresh(fresh) }, Modifier.weight(1f))
            else -> Spacer(Modifier.weight(1f))
        }
        if (!clipboardOpen && onEdit != null && hasText) {
            StripKey("Select all", { onEdit(EditAction.SelectAll) }) { ink ->
                Label("Select all", size = 15.sp, color = ink)
            }
        }
    }
}

@Composable
private fun PasteKey(clip: Clip, onTap: () -> Unit, modifier: Modifier) {
    StripKey("Paste ${if (clip.sensitive) "hidden text" else clip.text}", onTap, modifier, alignStart = true) { ink ->
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Paste", size = 15.sp, color = ink, weight = FontWeight.Medium)
            Spacer(Modifier.width(10.dp))
            Label(
                preview(clip),
                size = 15.sp,
                color = ink.copy(alpha = 0.62f),
                maxLines = 1,
                ellipsis = true,
            )
        }
    }
}

@Composable
private fun StripKey(
    description: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    active: Boolean = false,
    tint: Color = Rams.Ink,
    alignStart: Boolean = false,
    content: @Composable (ink: Color) -> Unit,
) {
    val press = remember { Animatable(0f) }
    val v = if (active) 1f else press.value
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .fillMaxHeight()
            .pressable(press, description, onTap = onTap)
            .drawBehind {
                val radius = CornerRadius(6.dp.toPx())
                drawRoundRect(lerp(functionFill(), tint, v), cornerRadius = radius)
            }
            .padding(horizontal = 12.dp),
        contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center,
    ) {
        content(lerp(tint, Rams.Paper, v))
    }
}

private class Slot(val word: String, val description: String)

@Composable
private fun WordsStrip(words: WordStrip, onWord: (String) -> Unit) {
    val slot = { i: Int -> words.suggestions.getOrNull(i)?.let { Slot(it, "Write $it") } }
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WordSlot(slot(1), onWord)
        SlotRule()
        WordSlot(slot(0), onWord, strong = !words.known)
        SlotRule()
        WordSlot(slot(2), onWord)
    }
}

@Composable
private fun SlotRule() {
    Box(Modifier.width(1.dp).height(20.dp).background(Rams.Hairline))
}

@Composable
private fun RowScope.WordSlot(slot: Slot?, onWord: (String) -> Unit, strong: Boolean = false) {
    val press = remember { Animatable(0f) }
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .then(if (slot != null) Modifier.pressable(press, slot.description, onTap = { onWord(slot.word) }) else Modifier)
            .drawBehind { drawRoundRect(Rams.Ink.copy(alpha = press.value), cornerRadius = CornerRadius(6.dp.toPx())) }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (slot != null) {
            val ink = lerp(Rams.Ink, Rams.Paper, press.value)
            Label(
                slot.word,
                size = 17.sp,
                weight = if (strong) FontWeight.Medium else FontWeight.Normal,
                color = ink,
                maxLines = 1,
                ellipsis = true,
            )
        }
    }
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun clock(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(clockFormat)

private fun preview(clip: Clip): String =
    if (clip.sensitive) "••••••••" else clip.text.trim().replace(Regex("\\s+"), " ")

private fun caption(clip: Clip): String = when {
    clip.pinned -> "${clock(clip.time)}  ·  Kept"
    clip.sensitive -> "${clock(clip.time)}  ·  Hidden, forgotten at ${clock(clip.time + ClipboardHistory.SENSITIVE_MS)}"
    else -> "${clock(clip.time)}  ·  Forgotten at ${clock(clip.time + ClipboardHistory.KEEP_MS)}"
}

@Composable
private fun ClipboardPanel(history: ClipboardHistory, onPaste: (Clip) -> Unit) {
    val pinned = history.pinned
    val recent = history.recent
    if (pinned.isEmpty() && recent.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Label(
                "Text you copy is kept here for one hour.\nPin a clip to keep it longer.",
                color = Rams.QuietInk,
                size = 15.sp,
                align = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 9.dp)) {
        if (pinned.isNotEmpty()) {
            item(key = "pinned") { PanelSection("Pinned") }
            items(pinned, key = { it.text }) { clip ->
                ClipRow(clip, history, onPaste, Modifier.animateItem(Motion.release(), Motion.standard(), Motion.release()))
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") { PanelSection("Recent") }
            items(recent, key = { it.text }) { clip ->
                ClipRow(clip, history, onPaste, Modifier.animateItem(Motion.release(), Motion.standard(), Motion.release()))
            }
        }
    }
}

@Composable
private fun PanelSection(title: String) {
    Label(
        title,
        Modifier.padding(top = 6.dp, bottom = 2.dp),
        size = 12.sp,
        color = Rams.QuietInk,
        weight = FontWeight.Medium,
    )
}

@Composable
private fun ClipRow(clip: Clip, history: ClipboardHistory, onPaste: (Clip) -> Unit, modifier: Modifier) {
    val press = remember { Animatable(0f) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pressable(press, "Paste ${if (clip.sensitive) "hidden text" else clip.text}", onTap = { onPaste(clip) })
                    .drawBehind { drawRect(Rams.Hairline.copy(alpha = press.value)) }
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Label(
                    preview(clip),
                    size = 15.sp,
                    color = if (clip.sensitive) Rams.QuietInk else Rams.Ink,
                    maxLines = 1,
                    ellipsis = true,
                )
                Label(caption(clip), size = 12.sp, color = Rams.QuietInk, tabular = true, maxLines = 1)
            }
            if (!clip.sensitive) PinKey(clip.pinned) { history.togglePin(clip) }
        }
        Hairline()
    }
}

@Composable
private fun PinKey(pinned: Boolean, onTap: () -> Unit) {
    val view = LocalView.current
    val press = remember { Animatable(0f) }
    val p = press.value
    val ink = lerp(Rams.Ink, Rams.Paper, p)
    Box(
        Modifier
            .width(92.dp)
            .height(48.dp)
            .pressable(press, if (pinned) "Unpin" else "Pin", haptic = null) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onTap()
            }
            .padding(vertical = 8.dp)
            .drawBehind {
                val radius = CornerRadius(6.dp.toPx())
                drawRoundRect(lerp(functionFill(), Rams.Ink, p), cornerRadius = radius)
                drawCircle(
                    if (pinned) Rams.Orange else unlit(),
                    3.dp.toPx(),
                    Offset(12.dp.toPx(), size.height / 2f),
                )
            }
            .padding(start = 22.dp, end = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Label(if (pinned) "Pinned" else "Pin", size = 13.sp, color = ink)
    }
}

@Composable
private fun Modifier.pressable(
    press: Animatable<Float, AnimationVector1D>,
    description: String,
    haptic: Int? = HapticFeedbackConstants.KEYBOARD_TAP,
    onTap: () -> Unit,
): Modifier {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    return this
        .semantics {
            contentDescription = description
            role = Role.Button
            onClick { tap(); true }
        }
        .pointerInput(Unit) {
            detectTapGestures(onPress = {
                if (haptic != null) view.performHapticFeedback(haptic)
                press.snapTo(1f)
                if (tryAwaitRelease()) tap()
                scope.launch { press.animateTo(0f, Motion.release()) }
            })
        }
}

private fun keyFill(): Color = Rams.LightTone
private fun functionFill(): Color = Rams.DarkTone
private fun unlit(): Color = Rams.QuietInk.copy(alpha = 0.4f)

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun RowScope.Gap(weight: Float) {
    Spacer(Modifier.weight(weight))
}

@Composable
private fun RowScope.CharKey(c: Char, caps: Boolean, onType: (String) -> Unit, accent: Accent = Accent.Off) {
    val base = (accented(c, accent) ?: c).toString()
    val label = if (caps) base.uppercase() else base
    Key(1f, label, onTap = { onType(c.toString()) }) { ink -> Label(label, size = 21.sp, color = ink) }
}

@Composable
private fun RowScope.Key(
    weight: Float,
    description: String,
    accent: Boolean = false,
    repeat: Boolean = false,
    function: Boolean = false,
    indicator: Color? = null,
    onTap: () -> Unit,
    label: @Composable (ink: Color) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)

    val base = when {
        accent -> Rams.Orange
        function -> functionFill()
        else -> keyFill()
    }
    val ink = if (accent) Rams.OnOrange else Rams.Ink
    val p = press.value

    Box(
        Modifier
            .weight(weight)
            .height(48.dp)
            .padding(horizontal = 3.dp)
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick { tap(); true }
            }
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    press.snapTo(1f)
                    if (repeat) {
                        coroutineScope {
                            var fired = false
                            val auto = launch {
                                delay(400)
                                while (true) {
                                    tap()
                                    fired = true
                                    delay(60)
                                }
                            }
                            val released = tryAwaitRelease()
                            auto.cancel()
                            if (released && !fired) tap()
                        }
                    } else if (tryAwaitRelease()) {
                        tap()
                    }
                    scope.launch { press.animateTo(0f, Motion.release()) }
                })
            }
            .drawBehind {
                val radius = CornerRadius(6.dp.toPx())
                drawRoundRect(lerp(base, Rams.Ink, p), cornerRadius = radius)
                if (indicator != null) {
                    drawCircle(indicator, 2.5.dp.toPx(), Offset(size.width - 9.dp.toPx(), 9.dp.toPx()))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        label(lerp(ink, Rams.Paper, p))
    }
}

private object KeyIcons {
    private fun path(d: String): Path = PathParser().parsePathString(d).toPath()
    val shift = path("M12 4 L4 12 H8.5 V20 H15.5 V12 H20 Z")
    val delete = path("M9 6 H20 A1 1 0 0 1 21 7 V17 A1 1 0 0 1 20 18 H9 L3 12 Z M12 9.5 L17 14.5 M17 9.5 L12 14.5")
    val enter = path("M19 6 V12 A2 2 0 0 1 17 14 H6 M9 10 L5 14 L9 18")
    val clipboard = path(
        "M9 4.5 H7.5 A2 2 0 0 0 5.5 6.5 V19 A2 2 0 0 0 7.5 21 H16.5 A2 2 0 0 0 18.5 19 V6.5 A2 2 0 0 0 16.5 4.5 H15 " +
            "M9 3 H15 V6 H9 Z M9 11 H15 M9 15 H13",
    )
}

@Composable
private fun KeyIcon(path: Path, ink: Color, filled: Boolean = false) {
    Canvas(Modifier.size(24.dp)) {
        scale(size.width / 24f, Offset.Zero) {
            drawPath(
                path,
                ink,
                style = if (filled) Fill else Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
