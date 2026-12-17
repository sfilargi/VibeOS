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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.vibeos.rams.design.Device
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.KeyHitArea
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Lamp
import org.vibeos.rams.design.Motion
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Toggle
import org.vibeos.rams.design.keyHitTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ShiftState { Off, Once, Locked }
enum class KeyboardLayer { Letters, Symbols, SymbolsMore, Clipboard }

private enum class KeyTone { Type, Command, Act }

private val KeyGap = Grid.KeyboardGap
private val KeyHeight = Grid.Band
private val Edge = Grid.KeyboardGap
private val RowsHeight = KeyHeight * 3 + KeyGap * 2
private val KeyShape = RoundedCornerShape(Grid.KeyCorner)
private const val MAX_KEYCAP_FONT_SCALE = 1.25f

object RamsKeyboardTags {
    const val KEY_AREA = "rams_keyboard_key_area"
}

/**
 * Caps font scaling inside fixed-geometry keycaps so accessibility font sizes up to 2.0x stay
 * legible without wrapping or clipping out of 48 dp / 35.8 dp keys. At 1.0x this is a no-op.
 */
@Composable
internal fun WithKeyCapFontScale(
    maxScale: Float = MAX_KEYCAP_FONT_SCALE,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    if (density.fontScale <= maxScale) {
        content()
    } else {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, maxScale),
            content = content,
        )
    }
}

/**
 * Interactive RamsOS keyboard composable hosted by [RamsImeService] (and embeddable in
 * `RamsLauncher`'s `All apps` drawer).
 *
 * Follows the settled 14 December `Keyboard.kt` specification:
 * - Warm-grey [Rams.KeyboardTray] (`#E5E1D8`) edge-to-edge plate with [Device.Corner] top corners,
 *   no top hairline, and [Grid.KeyboardLow] (`22 dp`) bottom clearance.
 * - 10-column grid of `48 dp` round-ended keys (`6 dp` edge inset & gaps): [Rams.Paper] typing
 *   keys (`18 sp` Regular), [Rams.DarkTone] command keys (`15 sp` Medium words `"Erase"`, `"123"`,
 *   `"ABC"`, `"ΕΛ"`, `"EN"`, `"Cut"`, `"Copy"`, `"Select all"`), and [Rams.Orange] `Enter` only
 *   when [enterIsAction] is true.
 * - Held `Shift` and Greek `Accent` signal their state solely in their mark (keycaps stay
 *   lowercase per Rule 4: one signal per state).
 * - Clipboard panel with `62 dp` `ClipRow`s, [Toggle] pin, and 2-step `Erase recent`.
 * - For [InputMode.Number] and [InputMode.Phone], renders [NumericKeyboard] (`RamsDesignSystem`'s
 *   5-row round-ended `Keypad`) on the warm-grey tray.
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
    allowCopyCut: Boolean = true,
    onEdit: ((EditAction) -> Unit)? = null,
    autoCaps: Boolean = false,
    enterIsAction: Boolean = true,
    words: WordStrip? = null,
    onWord: (String) -> Unit = {},
    inputMode: InputMode = InputMode.Text,
    allowDecimal: Boolean = false,
    allowSigned: Boolean = false,
    inputSessionId: Int = 0,
    onSwitchLanguage: (() -> Unit)? = null,
) {
    // Lifecycle-gated one-shot clipboard expiry timer: runs ONLY while RESUMED (never polls
    // while the IME is hidden) and wakes at the exact next sensitive/fresh/1h expiry boundary.
    val view = LocalView.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(view) {
        val owner = view.findViewTreeLifecycleOwner()
        if (owner == null) {
            onDispose {}
        } else {
            isResumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            val observer = LifecycleEventObserver { _, _ ->
                isResumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
    }

    if (clipboard != null && isResumed) {
        val headClip = clipboard.items.firstOrNull()
        val clipCount = clipboard.items.size
        LaunchedEffect(clipboard, headClip, clipCount) {
            clipboard.tick()
            clipboard.capture()
            while (true) {
                val nextAt = clipboard.nextExpiryAtMs() ?: break
                val waitMs = (nextAt - System.currentTimeMillis()).coerceAtLeast(1L)
                delay(waitMs)
                clipboard.tick()
            }
        }
    }

    var layer by remember { mutableStateOf(KeyboardLayer.Letters) }
    var confirmEraseRecent by remember { mutableStateOf(false) }
    var pastedFresh by remember { mutableStateOf<Clip?>(null) }

    // Entering a password field (clipboard == null) immediately closes any open clipboard panel.
    LaunchedEffect(clipboard) {
        if (clipboard == null && layer == KeyboardLayer.Clipboard) {
            layer = KeyboardLayer.Letters
            confirmEraseRecent = false
        }
    }

    fun paste(clip: Clip) {
        onText(clip.text)
        layer = KeyboardLayer.Letters
        confirmEraseRecent = false
    }

    val settings = KeyboardSettings.get(LocalContext.current)
    val language = settings.language
    var shift by remember { mutableStateOf(ShiftState.Off) }
    var shiftFromField by remember { mutableStateOf(false) }
    var lastShiftTap by remember { mutableLongStateOf(0L) }
    var accent by remember { mutableStateOf(AccentState.Off) }
    var lastAccentTap by remember { mutableLongStateOf(0L) }

    // Reset transient layer / shift / accent / clipboard UI state whenever switching fields.
    LaunchedEffect(inputSessionId) {
        if (inputSessionId > 0) {
            layer = KeyboardLayer.Letters
            accent = AccentState.Off
            confirmEraseRecent = false
            pastedFresh = null
            shift = if (autoCaps) ShiftState.Once else ShiftState.Off
            shiftFromField = autoCaps
        }
    }

    if (inputMode == InputMode.Number || inputMode == InputMode.Phone) {
        NumericKeyboard(
            inputMode = inputMode,
            allowDecimal = allowDecimal,
            allowSigned = allowSigned,
            enterIsAction = enterIsAction,
            onDigit = onText,
            onErase = onDelete,
            onEnter = onEnter,
            clipboardEnabled = clipboard != null,
            clipboardOpen = layer == KeyboardLayer.Clipboard && clipboard != null,
            freshClip = clipboard?.fresh?.takeIf { it != pastedFresh },
            clips = clipboard?.items ?: emptyList(),
            confirmEraseRecent = confirmEraseRecent,
            hasSelection = hasSelection,
            hasText = hasText,
            allowCopyCut = allowCopyCut,
            onEdit = onEdit,
            onPasteFresh = { clip ->
                pastedFresh = clip
                paste(clip)
            },
            onToggleClipboard = {
                clipboard?.tick()
                if (layer == KeyboardLayer.Clipboard) {
                    layer = KeyboardLayer.Letters
                    confirmEraseRecent = false
                } else {
                    layer = KeyboardLayer.Clipboard
                    confirmEraseRecent = false
                }
            },
            onPasteClip = ::paste,
            onTogglePin = { clip -> clipboard?.togglePin(clip) },
            onEraseRecentClick = {
                if (!confirmEraseRecent) {
                    confirmEraseRecent = true
                } else {
                    clipboard?.clearRecent()
                    confirmEraseRecent = false
                }
            },
            modifier = modifier,
        )
        return
    }

    LaunchedEffect(autoCaps) {
        if (autoCaps && shift == ShiftState.Off) {
            shift = ShiftState.Once
            shiftFromField = true
        } else if (!autoCaps && shiftFromField && shift == ShiftState.Once) {
            shift = ShiftState.Off
        }
        if (!autoCaps) shiftFromField = false
    }

    LaunchedEffect(language, layer) {
        accent = AccentState.Off
        if (layer != KeyboardLayer.Clipboard) {
            confirmEraseRecent = false
        }
    }

    val caps = shift != ShiftState.Off && layer == KeyboardLayer.Letters

    fun type(s: String) {
        val c = s.singleOrNull()
        val out = c?.let { KeyboardLayouts.accented(it, accent) }?.toString() ?: s
        accent = AccentState.Off
        onText(KeyboardLayouts.applyCase(out, caps))
        if (shift == ShiftState.Once) shift = ShiftState.Off
    }

    fun toggleAccent() {
        val now = SystemClock.uptimeMillis()
        accent = when (accent) {
            AccentState.Off -> AccentState.Tonos
            AccentState.Tonos -> if (now - lastAccentTap < 350) AccentState.Dialytika else AccentState.Off
            AccentState.Dialytika -> if (now - lastAccentTap < 350) AccentState.DialytikaTonos else AccentState.Off
            AccentState.DialytikaTonos -> AccentState.Off
        }
        lastAccentTap = now
    }

    fun toggleShift() {
        shiftFromField = false
        val now = SystemClock.uptimeMillis()
        shift = when (shift) {
            ShiftState.Off -> ShiftState.Once
            ShiftState.Once -> if (now - lastShiftTap < 350) ShiftState.Locked else ShiftState.Off
            ShiftState.Locked -> ShiftState.Off
        }
        lastShiftTap = now
    }

    RamsKeyboardTray(
        language = language,
        multiLanguage = settings.languages.size > 1,
        nextLanguage = settings.next,
        layer = layer,
        shift = shift,
        accent = accent,
        enterIsAction = enterIsAction,
        hasSelection = hasSelection,
        hasText = hasText,
        allowCopyCut = allowCopyCut,
        words = words,
        clipboardEnabled = clipboard != null,
        freshClip = clipboard?.fresh?.takeIf { it != pastedFresh },
        clips = clipboard?.items ?: emptyList(),
        confirmEraseRecent = confirmEraseRecent,
        onType = ::type,
        onSpace = {
            accent = AccentState.Off
            onText(" ")
        },
        onDelete = onDelete,
        onEnter = onEnter,
        onToggleShift = ::toggleShift,
        onToggleAccent = ::toggleAccent,
        onToggleSymbols = {
            layer = if (layer == KeyboardLayer.Symbols || layer == KeyboardLayer.SymbolsMore) {
                KeyboardLayer.Letters
            } else {
                KeyboardLayer.Symbols
            }
        },
        onToggleSymbolsMore = {
            layer = if (layer == KeyboardLayer.SymbolsMore) {
                KeyboardLayer.Symbols
            } else {
                KeyboardLayer.SymbolsMore
            }
        },
        onSwitchLanguage = { onSwitchLanguage?.invoke() ?: settings.switchLanguage() },
        onWord = onWord,
        onEdit = onEdit,
        onPasteFresh = { clip ->
            pastedFresh = clip
            paste(clip)
        },
        onToggleClipboard = {
            clipboard?.tick()
            if (layer == KeyboardLayer.Clipboard) {
                layer = KeyboardLayer.Letters
                confirmEraseRecent = false
            } else {
                layer = KeyboardLayer.Clipboard
                confirmEraseRecent = false
            }
        },
        onPasteClip = ::paste,
        onTogglePin = { clip -> clipboard?.togglePin(clip) },
        onEraseRecentClick = {
            if (!confirmEraseRecent) {
                confirmEraseRecent = true
            } else {
                clipboard?.clearRecent()
                confirmEraseRecent = false
            }
        },
        modifier = modifier,
    )
}

/**
 * Stateless tray presentation of [RamsKeyboard], driven directly by [RamsKeyboard] in production
 * and exercised across all 11 storybook states in `RamsKeyboardScreenshotTest`.
 */
@Composable
fun RamsKeyboardTray(
    language: KeyboardLanguage,
    multiLanguage: Boolean,
    nextLanguage: KeyboardLanguage,
    layer: KeyboardLayer,
    shift: ShiftState,
    accent: AccentState,
    enterIsAction: Boolean,
    hasSelection: Boolean,
    hasText: Boolean,
    words: WordStrip?,
    clipboardEnabled: Boolean,
    freshClip: Clip?,
    clips: List<Clip>,
    confirmEraseRecent: Boolean,
    onType: (String) -> Unit,
    onSpace: () -> Unit,
    onDelete: () -> Unit,
    onEnter: () -> Unit,
    onToggleShift: () -> Unit,
    onToggleAccent: () -> Unit,
    onToggleSymbols: () -> Unit,
    onSwitchLanguage: () -> Unit,
    onWord: (String) -> Unit,
    onEdit: ((EditAction) -> Unit)?,
    onPasteFresh: (Clip) -> Unit,
    onToggleClipboard: () -> Unit,
    onPasteClip: (Clip) -> Unit,
    onTogglePin: (Clip) -> Unit,
    onEraseRecentClick: () -> Unit,
    modifier: Modifier = Modifier,
    allowCopyCut: Boolean = true,
    onToggleSymbolsMore: () -> Unit = {},
    bottomClearance: Dp? = null,
    formatClock: (Long) -> String = ::defaultClock,
) {
    // Pad by all bottom system bars (navigationBars + IME captionBar) matching CTS MockIme
    // (MockIme.java:1084-1120) and WindowInsets.Type.systemBars(), keeping Grid.KeyboardLow as
    // the lower bound. System-bar clearance sits outside KeyHitArea so taps on the IME nav bar
    // never route to keys.
    val systemBottomInsets = WindowInsets.systemBars.only(WindowInsetsSides.Bottom)
    val systemBottom = systemBottomInsets.asPaddingValues().calculateBottomPadding()
    val outerBottom = if (bottomClearance != null) 0.dp else systemBottom
    val keyAreaBottom = bottomClearance ?: (Grid.KeyboardLow - systemBottom).coerceAtLeast(0.dp)
    val trayShape = RoundedCornerShape(topStart = Device.Corner, topEnd = Device.Corner)

    val recentCount = clips.count { !it.pinned }
    val pinnedCount = clips.count { it.pinned }
    val canEraseRecent = recentCount > 0
    val density = LocalDensity.current
    val keyGapPx = with(density) { KeyGap.roundToPx() }
    val topHalfGap = with(density) { (keyGapPx / 2).toDp() }
    val bottomHalfGap = with(density) { (keyGapPx - keyGapPx / 2).toDp() }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(trayShape)
            .background(Rams.KeyboardTray)
            .consumeWindowInsets(systemBottomInsets)
            .padding(top = 12.dp, bottom = outerBottom),
    ) {
        val contentWidth = maxWidth - Edge * 2
        val column1 = (contentWidth - KeyGap * 9) / 10f
        fun span(units: Float): Dp = column1 * units + KeyGap * (units - 1f)

        val clipboardOpen = layer == KeyboardLayer.Clipboard && clipboardEnabled

        Column(Modifier.fillMaxWidth()) {
            // Top strip (48 dp tall): suggestions while writing a word, clipboard controls when
            // open, or Paste / Cut / Copy / Select all / Clipboard key when idle. Adjacent strip
            // keys share the inter-key gap via touch padding so no dead zones sit between them.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Edge)
                    .height(KeyHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    clipboardOpen -> {
                        if (canEraseRecent) {
                            HairlineButton(
                                text = "Erase recent",
                                onClick = onEraseRecentClick,
                                color = Rams.Red,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ClipboardKey(
                            width = span(1.5f),
                            open = true,
                            onTap = onToggleClipboard,
                        )
                    }
                    words != null -> {
                        WordsStrip(words = words, onWord = onWord)
                    }
                    else -> {
                        val hasPaste = freshClip != null
                        val hasCopyCut = hasSelection && allowCopyCut && onEdit != null
                        val hasSelectAll = onEdit != null && hasText
                        val hasClipboard = clipboardEnabled
                        if (hasPaste) {
                            PasteKey(
                                clip = freshClip!!,
                                onTap = { onPasteFresh(freshClip) },
                                modifier = Modifier.weight(1f),
                                touchPaddingEnd = if (hasCopyCut || hasSelectAll || hasClipboard) topHalfGap else 0.dp,
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (hasCopyCut) {
                            StripKey(
                                word = "Cut",
                                onTap = { onEdit!!(EditAction.Cut) },
                                touchPaddingStart = if (hasPaste) bottomHalfGap else 0.dp,
                                touchPaddingEnd = topHalfGap,
                            )
                            StripKey(
                                word = "Copy",
                                onTap = { onEdit!!(EditAction.Copy) },
                                touchPaddingStart = bottomHalfGap,
                                touchPaddingEnd = if (hasSelectAll || hasClipboard) topHalfGap else 0.dp,
                            )
                        }
                        if (hasSelectAll) {
                            StripKey(
                                word = "Select all",
                                onTap = { onEdit!!(EditAction.SelectAll) },
                                touchPaddingStart = if (hasPaste || hasCopyCut) bottomHalfGap else 0.dp,
                                touchPaddingEnd = if (hasClipboard) topHalfGap else 0.dp,
                            )
                        }
                        if (hasClipboard) {
                            ClipboardKey(
                                width = span(1.5f),
                                open = false,
                                onTap = onToggleClipboard,
                                touchPaddingStart = if (hasPaste || hasCopyCut || hasSelectAll) bottomHalfGap else 0.dp,
                            )
                        }
                    }
                }
            }

            if (clipboardOpen) {
                Spacer(Modifier.height(KeyGap))

                // Clipboard panel (fixed 156 dp height) keeps its own scrolling and touch handling.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Edge)
                        .height(RowsHeight)
                        .clipToBounds(),
                ) {
                    Box(Modifier.fillMaxSize().padding(horizontal = Grid.Margin - Edge)) {
                        when {
                            confirmEraseRecent -> EraseClipsPanel(
                                recentCount = recentCount,
                                pinnedCount = pinnedCount,
                            )
                            clips.isEmpty() -> Label(
                                text = "Text you copy is kept here for one hour.",
                                modifier = Modifier.padding(top = 12.dp),
                                size = 17.sp,
                                color = Rams.QuietInk,
                            )
                            else -> ClipboardListPanel(
                                clips = clips,
                                formatClock = formatClock,
                                onPaste = onPasteClip,
                                onTogglePin = onTogglePin,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(topHalfGap))

                // Bottom row keeps gap-free nearest-key routing to tray side and bottom edges.
                KeyHitArea(
                    Modifier
                        .fillMaxWidth()
                        .semantics { testTag = RamsKeyboardTags.KEY_AREA },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = Edge, end = Edge, top = bottomHalfGap, bottom = keyAreaBottom),
                    ) {
                        BottomKeyRow(
                            language = language,
                            multiLanguage = multiLanguage,
                            nextLanguage = nextLanguage,
                            layer = layer,
                            enterIsAction = enterIsAction,
                            span = ::span,
                            onType = onType,
                            onSpace = onSpace,
                            onEnter = onEnter,
                            onToggleSymbols = onToggleSymbols,
                            onSwitchLanguage = onSwitchLanguage,
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(topHalfGap))

                // Whole key area: starts half the gap below the top strip and extends to the tray's
                // left, right, and bottom edges with a single nearest-key touch handler.
                KeyHitArea(
                    Modifier
                        .fillMaxWidth()
                        .semantics { testTag = RamsKeyboardTags.KEY_AREA },
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = Edge, end = Edge, top = bottomHalfGap, bottom = keyAreaBottom),
                    ) {
                        // Middle 3-row area (fixed 156 dp height so nothing above shifts between states).
                        Box(Modifier.fillMaxWidth().height(RowsHeight).clipToBounds()) {
                            Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
                                when {
                                    layer == KeyboardLayer.Symbols -> {
                                        val rows = KeyboardLayouts.SYMBOLS_ROWS
                                        KeyRow { rows[0].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow { rows[1].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow {
                                            CommandKey(
                                                word = "#+=",
                                                width = span(1f),
                                                description = "More symbols",
                                                onTap = onToggleSymbolsMore,
                                            )
                                            rows[2].forEach { LetterKey(it, span(1f), onType) }
                                            CommandKey("Erase", span(2f), repeat = true, onTap = onDelete)
                                        }
                                    }
                                    layer == KeyboardLayer.SymbolsMore -> {
                                        val rows = KeyboardLayouts.SYMBOLS_MORE_ROWS
                                        KeyRow { rows[0].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow { rows[1].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow {
                                            CommandKey(
                                                word = "123",
                                                width = span(1f),
                                                description = "Numbers and symbols",
                                                onTap = onToggleSymbolsMore,
                                            )
                                            rows[2].forEach { LetterKey(it, span(1f), onType) }
                                            CommandKey("Erase", span(2f), repeat = true, onTap = onDelete)
                                        }
                                    }
                                    language == KeyboardLanguage.Greek -> {
                                        val rows = language.rows
                                        KeyRow { rows[0].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow {
                                            rows[1].forEach { LetterKey(it, span(1f), onType) }
                                            AccentKey(accent, span(1f), onToggleAccent)
                                        }
                                        KeyRow {
                                            ShiftKey(shift, span(1f), onToggleShift)
                                            rows[2].forEach { LetterKey(it, span(1f), onType) }
                                            CommandKey("Erase", span(2f), repeat = true, onTap = onDelete)
                                        }
                                    }
                                    else -> {
                                        val rows = language.rows
                                        KeyRow { rows[0].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow { rows[1].forEach { LetterKey(it, span(1f), onType) } }
                                        KeyRow {
                                            ShiftKey(shift, span(1f), onToggleShift)
                                            rows[2].forEach { LetterKey(it, span(1f), onType) }
                                            CommandKey("Erase", span(2f), repeat = true, onTap = onDelete)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(KeyGap))

                        BottomKeyRow(
                            language = language,
                            multiLanguage = multiLanguage,
                            nextLanguage = nextLanguage,
                            layer = layer,
                            enterIsAction = enterIsAction,
                            span = ::span,
                            onType = onType,
                            onSpace = onSpace,
                            onEnter = onEnter,
                            onToggleSymbols = onToggleSymbols,
                            onSwitchLanguage = onSwitchLanguage,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomKeyRow(
    language: KeyboardLanguage,
    multiLanguage: Boolean,
    nextLanguage: KeyboardLanguage,
    layer: KeyboardLayer,
    enterIsAction: Boolean,
    span: (Float) -> Dp,
    onType: (String) -> Unit,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onToggleSymbols: () -> Unit,
    onSwitchLanguage: () -> Unit,
) {
    // Bottom row: 123/ABC (or ΑΒΓ in Greek), language switch, comma, space, period, Enter.
    KeyRow {
        val isSymbols = layer == KeyboardLayer.Symbols || layer == KeyboardLayer.SymbolsMore
        CommandKey(
            word = if (isSymbols) language.lettersLabel else "123",
            width = span(1.5f),
            description = if (isSymbols) "Letters" else "Numbers and symbols",
            onTap = onToggleSymbols,
        )
        if (multiLanguage) {
            CommandKey(
                word = nextLanguage.shortName,
                width = span(1f),
                description = "Switch to ${nextLanguage.nativeName}",
                onTap = onSwitchLanguage,
            )
        }
        LetterKey(',', span(1f), onType)
        KeyCap(
            width = span(if (multiLanguage) 4f else 5f),
            tone = KeyTone.Type,
            description = if (multiLanguage) "Space, ${language.nativeName}" else "Space",
            onTap = onSpace,
        )
        LetterKey('.', span(1f), onType)
        KeyCap(
            width = span(1.5f),
            tone = if (enterIsAction) KeyTone.Act else KeyTone.Command,
            description = if (enterIsAction) "Enter" else "New line",
            onTap = onEnter,
        ) { ink ->
            Mark(EnterMark, ink)
        }
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KeyGap, Alignment.CenterHorizontally),
        content = content,
    )
}

@Composable
private fun KeyCap(
    width: Dp,
    tone: KeyTone = KeyTone.Type,
    description: String,
    repeat: Boolean = false,
    onTap: () -> Unit,
    content: @Composable (ink: Color) -> Unit = {},
) {
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)

    val baseBg = when (tone) {
        KeyTone.Type -> Rams.Paper
        KeyTone.Command -> Rams.DarkTone
        KeyTone.Act -> Rams.Orange
    }
    val baseInk = if (tone == KeyTone.Act) Rams.OnOrange else Rams.Ink
    val p = press.value

    Box(
        Modifier
            .width(width)
            .height(KeyHeight)
            .clip(KeyShape)
            .background(lerp(baseBg, Rams.Ink, p))
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { tap(); true }
            }
            .keyHitTarget(
                press = press,
                repeat = repeat,
                haptic = HapticFeedbackConstants.KEYBOARD_TAP,
                onTap = { tap() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        content(lerp(baseInk, Rams.Paper, p))
    }
}

/** A typing key: always shown lowercase (Rule 4: one signal per state). */
@Composable
private fun LetterKey(c: Char, width: Dp, onType: (String) -> Unit) {
    val text = c.toString()
    KeyCap(width = width, tone = KeyTone.Type, description = text, onTap = { onType(text) }) { ink ->
        WithKeyCapFontScale {
            Label(text, size = 18.sp, color = ink, maxLines = 1)
        }
    }
}

/** A command key with its word in 15 sp Medium, as on the keypad's Erase. */
@Composable
private fun CommandKey(
    word: String,
    width: Dp,
    description: String = word,
    repeat: Boolean = false,
    onTap: () -> Unit,
) {
    KeyCap(width = width, tone = KeyTone.Command, description = description, repeat = repeat, onTap = onTap) { ink ->
        WithKeyCapFontScale {
            Label(word, size = 15.sp, weight = FontWeight.Medium, color = ink, maxLines = 1)
        }
    }
}

@Composable
private fun ShiftKey(shift: ShiftState, width: Dp, onTap: () -> Unit) {
    val desc = when (shift) {
        ShiftState.Off -> "Shift"
        ShiftState.Once -> "Shift on"
        ShiftState.Locked -> "Shift locked"
    }
    KeyCap(width = width, tone = KeyTone.Command, description = desc, onTap = onTap) { ink ->
        when (shift) {
            ShiftState.Off -> Mark(ShiftMark, ink, filled = false)
            ShiftState.Once -> Mark(ShiftMark, ink, filled = true)
            ShiftState.Locked -> Mark(LockMark, ink, filled = true)
        }
    }
}

@Composable
private fun AccentKey(accent: AccentState, width: Dp, onTap: () -> Unit) {
    val desc = when (accent) {
        AccentState.Off -> "Accent"
        AccentState.Tonos -> "Accent: tonos on the next vowel"
        AccentState.Dialytika -> "Accent: dialytika on the next vowel"
        AccentState.DialytikaTonos -> "Accent: dialytika and tonos on the next vowel"
    }
    KeyCap(width = width, tone = KeyTone.Command, description = desc, onTap = onTap) { ink ->
        when (accent) {
            AccentState.Off -> Mark(TonosMark, ink, filled = false)
            AccentState.Tonos -> Mark(TonosMark, ink, filled = true)
            AccentState.Dialytika -> DialytikaMark(ink)
            AccentState.DialytikaTonos -> DialytikaTonosMark(ink)
        }
    }
}

@Composable
internal fun ClipboardKey(
    width: Dp,
    open: Boolean,
    onTap: () -> Unit,
    height: Dp = KeyHeight,
    touchPaddingStart: Dp = 0.dp,
    touchPaddingEnd: Dp = 0.dp,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)
    val p = press.value
    val ink = lerp(Rams.Ink, Rams.Paper, p)
    Box(
        Modifier
            .width(width + touchPaddingStart + touchPaddingEnd)
            .height(height)
            .clearAndSetSemantics {
                contentDescription = if (open) "Close clipboard" else "Clipboard"
                role = Role.Button
                onClick { tap(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    press.snapTo(1f)
                    if (tryAwaitRelease()) tap()
                    scope.launch { press.animateTo(0f, Motion.release()) }
                })
            }
            .padding(start = touchPaddingStart, end = touchPaddingEnd)
            .clip(KeyShape)
            .background(lerp(Rams.DarkTone, Rams.Ink, p)),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KeyLight(open)
            Spacer(Modifier.width(8.dp))
            Mark(ClipboardMark, ink)
        }
    }
}

/** 8 dp indicator on a dark command key: unlit is Paper so it reads on DarkTone; lit is Lamp(). */
@Composable
private fun KeyLight(on: Boolean) {
    if (on) Lamp() else Box(Modifier.size(Grid.Light).clip(CircleShape).background(Rams.Paper))
}

@Composable
internal fun StripKey(
    word: String,
    onTap: () -> Unit,
    height: Dp = KeyHeight,
    touchPaddingStart: Dp = 0.dp,
    touchPaddingEnd: Dp = 0.dp,
) {
    val press = remember { Animatable(0f) }
    val p = press.value
    Box(
        Modifier
            .height(height)
            .pressable(press, word, onTap = onTap)
            .padding(start = touchPaddingStart, end = touchPaddingEnd)
            .clip(KeyShape)
            .background(lerp(Rams.DarkTone, Rams.Ink, p))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        WithKeyCapFontScale {
            Label(word, size = 15.sp, weight = FontWeight.Medium, color = lerp(Rams.Ink, Rams.Paper, p), maxLines = 1)
        }
    }
}

@Composable
internal fun PasteKey(
    clip: Clip,
    onTap: () -> Unit,
    modifier: Modifier,
    height: Dp = KeyHeight,
    touchPaddingStart: Dp = 0.dp,
    touchPaddingEnd: Dp = 0.dp,
) {
    val press = remember { Animatable(0f) }
    val p = press.value
    val ink = lerp(Rams.Ink, Rams.Paper, p)
    Row(
        modifier
            .height(height)
            .pressable(press, "Paste ${if (clip.sensitive) "hidden text" else clip.text}", onTap = onTap)
            .padding(start = touchPaddingStart, end = touchPaddingEnd)
            .clip(KeyShape)
            .background(lerp(Rams.DarkTone, Rams.Ink, p))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WithKeyCapFontScale {
            Label("Paste", size = 15.sp, weight = FontWeight.Medium, color = ink, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Label(preview(clip), size = 15.sp, color = ink, maxLines = 1, ellipsis = true)
        }
    }
}

@Composable
private fun WordsStrip(words: WordStrip, onWord: (String) -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .drawBehind {
                val totalPx = size.width.toInt()
                val gapPx = KeyGap.roundToPx()
                val rulePx = 1.dp.roundToPx()
                val slotPx = ((totalPx - gapPx * 4 - rulePx * 2) / 3).coerceAtLeast(0)
                val ruleH = 20.dp.toPx()
                val top = (size.height - ruleH) * 0.5f
                val x1 = (slotPx + gapPx).toFloat()
                val x2 = (totalPx - slotPx - gapPx - rulePx).toFloat()
                drawRect(Rams.Hairline, topLeft = Offset(x1, top), size = Size(rulePx.toFloat(), ruleH))
                drawRect(Rams.Hairline, topLeft = Offset(x2, top), size = Size(rulePx.toFloat(), ruleH))
            },
    ) {
        val totalPx = constraints.maxWidth
        val gapPx = with(density) { KeyGap.roundToPx() }
        val rulePx = with(density) { 1.dp.roundToPx() }
        val slotPx = ((totalPx - gapPx * 4 - rulePx * 2) / 3).coerceAtLeast(0)
        val leftOuterPx = slotPx + gapPx + rulePx / 2
        val rightOuterPx = slotPx + gapPx + (rulePx - rulePx / 2)
        val midStartPadPx = (slotPx + gapPx * 2 + rulePx) - leftOuterPx
        val midEndPadPx = (totalPx - rightOuterPx) - (totalPx - slotPx - gapPx * 2 - rulePx)

        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            WordPlace(
                word = words.suggestions.getOrNull(1),
                onWord = onWord,
                modifier = Modifier.width(with(density) { leftOuterPx.toDp() }),
                visualPaddingStart = 0.dp,
                visualPaddingEnd = with(density) { (leftOuterPx - slotPx).toDp() },
            )
            WordPlace(
                word = words.suggestions.getOrNull(0),
                onWord = onWord,
                modifier = Modifier.weight(1f),
                visualPaddingStart = with(density) { midStartPadPx.toDp() },
                visualPaddingEnd = with(density) { midEndPadPx.toDp() },
            )
            WordPlace(
                word = words.suggestions.getOrNull(2),
                onWord = onWord,
                modifier = Modifier.width(with(density) { rightOuterPx.toDp() }),
                visualPaddingStart = with(density) { (rightOuterPx - slotPx).toDp() },
                visualPaddingEnd = 0.dp,
            )
        }
    }
}

@Composable
private fun WordPlace(
    word: String?,
    onWord: (String) -> Unit,
    modifier: Modifier,
    visualPaddingStart: Dp,
    visualPaddingEnd: Dp,
) {
    val press = remember { Animatable(0f) }
    val p = press.value
    Box(
        modifier
            .fillMaxHeight()
            .then(
                if (word != null) {
                    Modifier.pressable(press, "Write $word", onTap = { onWord(word) })
                } else {
                    Modifier
                },
            )
            .padding(start = visualPaddingStart, end = visualPaddingEnd)
            .drawBehind {
                if (p > 0f) {
                    val r = size.height / 2f
                    drawRoundRect(Rams.Ink.copy(alpha = p), cornerRadius = CornerRadius(r, r))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (word != null) {
            WithKeyCapFontScale {
                Label(word, size = 17.sp, color = lerp(Rams.Ink, Rams.Paper, p), maxLines = 1, ellipsis = true)
            }
        }
    }
}

@Composable
internal fun ClipboardListPanel(
    clips: List<Clip>,
    formatClock: (Long) -> String,
    onPaste: (Clip) -> Unit,
    onTogglePin: (Clip) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(clips, key = { _, clip -> "${clip.time}:${clip.text}" }) { index, clip ->
            ClipRow(
                time = formatClock(clip.time),
                text = preview(clip),
                state = clipStateLine(clip, formatClock),
                pinned = clip.pinned,
                sensitive = clip.sensitive,
                onPaste = { onPaste(clip) },
                onTogglePin = { onTogglePin(clip) },
            )
            if (index < clips.lastIndex) {
                RowLine()
            }
        }
    }
}

@Composable
private fun ClipRow(
    time: String,
    text: String,
    state: String,
    pinned: Boolean,
    sensitive: Boolean,
    onPaste: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val press = remember { Animatable(0f) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Grid.Row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = Grid.Row)
                .pressable(press, "Paste ${if (sensitive) "hidden text" else text}", onTap = onPaste)
                .drawBehind {
                    if (press.value > 0f) drawRect(Rams.Hairline.copy(alpha = press.value))
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.fillMaxWidth()) {
                Label(
                    text = time,
                    modifier = Modifier.width(Grid.Text).alignByBaseline(),
                    size = 15.sp,
                    color = Rams.QuietInk,
                    tabular = true,
                )
                Column(Modifier.weight(1f).alignByBaseline()) {
                    Label(
                        text = text,
                        size = 17.sp,
                        color = if (sensitive) Rams.QuietInk else Rams.Ink,
                        maxLines = 1,
                        ellipsis = true,
                    )
                    Label(
                        text = state,
                        size = 13.sp,
                        color = Rams.QuietInk,
                        tabular = true,
                        maxLines = 1,
                    )
                }
            }
        }
        if (!sensitive) {
            Spacer(Modifier.width(12.dp))
            Toggle(
                checked = pinned,
                onChange = { onTogglePin() },
                description = if (pinned) "Unpin clip" else "Pin clip",
            )
        }
    }
}

@Composable
internal fun EraseClipsPanel(recentCount: Int, pinnedCount: Int) {
    val recentSentence = if (recentCount == 1) {
        "The recent clip is erased now."
    } else {
        "The $recentCount recent clips are erased now."
    }
    val pinnedSentence = when (pinnedCount) {
        0 -> ""
        1 -> " The pinned clip stays."
        else -> " The $pinnedCount pinned clips stay."
    }
    Column(Modifier.padding(top = 12.dp)) {
        Label("$recentSentence$pinnedSentence It cannot be undone.", size = 17.sp)
        Spacer(Modifier.height(8.dp))
        Label("The clipboard key keeps them.", size = 15.sp, color = Rams.QuietInk)
    }
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

internal fun defaultClock(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(clockFormat)

private fun preview(clip: Clip): String =
    if (clip.sensitive) "••••••••" else clip.text.trim().replace(Regex("\\s+"), " ")

private fun clipStateLine(clip: Clip, formatClock: (Long) -> String): String = when {
    clip.pinned -> "Pinned: kept until you unpin it"
    clip.sensitive -> "Hidden, forgotten at ${formatClock(clip.time + ClipboardHistory.SENSITIVE_MS)}"
    else -> "Forgotten at ${formatClock(clip.time + ClipboardHistory.KEEP_MS)}"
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
        .clearAndSetSemantics {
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

/* Marks, drawn on a 24-unit square with the arrow's 1.5 dp stroke. */

private fun mark(d: String): Path = PathParser().parsePathString(d).toPath()

private val ShiftMark = mark("M12 4 L4 12 H8.5 V20 H15.5 V12 H20 Z")
private val LockMark = mark("M12 3 L4 11 H8.5 V17 H15.5 V11 H20 Z M8.5 19.5 H15.5 V21.5 H8.5 Z")
private val TonosMark = mark("M12.5 6 H16 L11 14.5 H9 Z")
private val DialytikaTonosWedge = mark("M12 4.5 H15.2 L11.2 11.5 H9.2 Z")
internal val EnterMark = mark("M19 6 V12 A2 2 0 0 1 17 14 H6 M9 10 L5 14 L9 18")
private val ClipboardMark = mark(
    "M9 4.5 H7.5 A2 2 0 0 0 5.5 6.5 V19 A2 2 0 0 0 7.5 21 H16.5 A2 2 0 0 0 18.5 19 V6.5 A2 2 0 0 0 16.5 4.5 H15 " +
        "M9 3 H15 V6 H9 Z M9 11 H15 M9 15 H13",
)

@Composable
internal fun Mark(path: Path, ink: Color = Rams.Ink, filled: Boolean = false) {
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

@Composable
private fun DialytikaMark(ink: Color) {
    Canvas(Modifier.size(20.dp)) {
        val k = size.width / 24f
        scale(k, Offset.Zero) {
            drawCircle(ink, radius = 2.1f, center = Offset(8.5f, 11f))
            drawCircle(ink, radius = 2.1f, center = Offset(15.5f, 11f))
        }
    }
}

@Composable
private fun DialytikaTonosMark(ink: Color) {
    Canvas(Modifier.size(20.dp)) {
        val k = size.width / 24f
        scale(k, Offset.Zero) {
            drawPath(DialytikaTonosWedge, ink, style = Fill)
            drawCircle(ink, radius = 1.9f, center = Offset(7.5f, 15f))
            drawCircle(ink, radius = 1.9f, center = Offset(16.5f, 15f))
        }
    }
}
