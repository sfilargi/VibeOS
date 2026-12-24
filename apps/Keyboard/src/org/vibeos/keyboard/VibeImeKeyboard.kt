/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.HomeBar
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.vibeos.design.Grid
import org.vibeos.design.KeyHitArea
import org.vibeos.design.Motion
import org.vibeos.design.keyHitTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class ShiftState { Off, Once, Locked }
enum class KeyboardLayer { Letters, Symbols, SymbolsMore, Clipboard }

private enum class KeyLook { Plain, Special, Enter }

private data class KeySpec(
    val look: KeyLook,
    val description: String,
    val weight: Float,
    val repeat: Boolean = false,
    val dot: Boolean = false,
    val previewLabel: String? = null,
    val onTap: () -> Unit,
    val content: @Composable (ink: Color) -> Unit,
)

private data class KeyPreview(
    val label: String,
    val centerXInTray: Float,
    val topYInTray: Float,
    val keyWidthPx: Float,
)

object VibeKeyboardMetrics {
    val TopPad: Dp = 5.dp
    // Matches AOSP LatinIME config_suggestions_strip_height (40 dp, config.xml:71) + 1 dp vertical
    // margin around the 40 dp strip buttons.
    val StripHeight: Dp = 42.dp
    val StripButtonHeight: Dp = 40.dp
    // +10 dp taller keys (+20.8% over 48 dp), delivering +10.2% live IME height (295 -> 325 dp)
    // and +10.1% with a 24 dp AOSP gesture nav bar (297 -> 327 dp).
    val KeyHeight: Dp = 58.dp
    val KeyGap: Dp = 3.dp
    val RowGap: Dp = 6.dp
    // Full-width keys flush to display edges, matching AOSP LatinIME config_keyboard_left_padding
    // and config_keyboard_right_padding (0%p, config-common.xml:101-102).
    val EdgePad: Dp = 0.dp
    // English 9-key row 2 turns its former 26 dp side indents into 1.5x edge keys ('a' and 'l'),
    // matching AOSP LatinIME rows_qwerty.xml:31-38 and Key.java:581-587.
    val Row2IndentPad: Dp = 0.dp
}

internal val VibeKeyboardTopPad = VibeKeyboardMetrics.TopPad
internal val VibeStripHeight = VibeKeyboardMetrics.StripHeight
internal val VibeStripButtonHeight = VibeKeyboardMetrics.StripButtonHeight
internal val VibeKeyHeight = VibeKeyboardMetrics.KeyHeight
internal val VibeKeyGap = VibeKeyboardMetrics.KeyGap
internal val VibeRowGap = VibeKeyboardMetrics.RowGap
internal val VibeEdgePad = VibeKeyboardMetrics.EdgePad
internal val VibeRow2IndentPad = VibeKeyboardMetrics.Row2IndentPad
internal val VibeRowsHeight = VibeKeyHeight * 3 + VibeRowGap * 2
internal val VibeKeyShape = RoundedCornerShape(10.dp)
private val VibeHomeBarBottomSpace = 27.dp
private val VibeMockupHeight = 344.dp
private const val MAX_KEYCAP_FONT_SCALE = 1.25f

object VibeKeyboardTags {
    const val KEY_AREA = "vibe_keyboard_key_area"
}

/**
 * Caps font scaling inside fixed-geometry keycaps so accessibility font sizes up to 2.0x stay
 * legible without wrapping or clipping out of 48 dp keys. At 1.0x this is a no-op.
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
 * Interactive VibeOS v5 system keyboard composable hosted by [VibeImeService].
 *
 * Matches the VibeOS v5 keyboard mockups (`KeyboardEnglish`, `KeyboardGreek`, `KeyboardSymbols`):
 * - Pure black `#000000` plate with a 1 dp cream hairline along the top edge (`topDivider`).
 * - 42 dp top strip showing 3-column dictionary suggestions (`WordsStrip`) while composing,
 *   Paste / Cut / Copy / Select all / Clipboard controls when idle, or inline 1-hour / pinned
 *   clipboard history with 2-step `Erase recent` confirmation.
 * - Four full-width rows of 58 dp rounded-10dp keys spaced 6 dp vertically and 3 dp horizontally
 *   with 0 dp outer edge margin (`Plain` tinted `10%` cream caps, `Special` caps with no fill or
 *   outline (owner 2026-12-19), filled cream `Enter` cap with black icon). English 9-key row 2
 *   is set in half a key at each side with keys as wide as row 1's (AOSP `rows_qwerty.xml`); the
 *   touch boxes of `a` and `l` reach the screen edges (AOSP `Key.markAsLeftEdge`/`markAsRightEdge`),
 *   with gap-free [KeyHitArea] nearest-key touch routing, multi-touch rollover,
 *   repeating `Erase`, and key-press previews.
 * - For [InputMode.Number] and [InputMode.Phone], renders [NumericKeyboard] in the v5 palette.
 */
@Composable
fun VibeImeKeyboard(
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
    commaKey: String = ",",
    inputSessionId: Int = 0,
    onSwitchLanguage: (() -> Unit)? = null,
    autofillStrip: (@Composable RowScope.() -> Unit)? = null,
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
            ShiftState.Once -> if (now - lastShiftTap < 400) ShiftState.Locked else ShiftState.Off
            ShiftState.Locked -> ShiftState.Off
        }
        lastShiftTap = now
    }

    VibeKeyboardTray(
        autofillStrip = autofillStrip,
        commaKey = commaKey,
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
 * Stateless VibeOS v5 keyboard presentation driven directly by [VibeImeKeyboard] in production
 * and scored against `KeyboardEnglish`, `KeyboardGreek`, and `KeyboardSymbols` in
 * `VibeKeyboardScreenshotTest`.
 */
@Composable
fun VibeKeyboardTray(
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
    showHomeBar: Boolean = false,
    formatClock: (Long) -> String = ::defaultClock,
    autofillStrip: (@Composable RowScope.() -> Unit)? = null,
    commaKey: String = ",",
) {
    val colors = VibeTheme.colors
    // Pad by all bottom system bars (navigationBars + IME captionBar) matching CTS MockIme
    // (MockIme.java:1084-1120) and WindowInsets.Type.systemBars(), keeping Grid.KeyboardLow as
    // the lower bound. Both modifiers run in the layout phase (WindowInsetsPadding.kt:474-514):
    // outerBottomModifier applies and consumes systemBars outside KeyHitArea so taps on the IME
    // nav bar never route to keys, and keyAreaBottomModifier pads only the unconsumed remainder
    // (max(Grid.KeyboardLow - systemBottom, 0)) inside KeyHitArea.
    val systemBottomInsets = WindowInsets.systemBars.only(WindowInsetsSides.Bottom)
    val useLiveSystemBottom = !showHomeBar && bottomClearance == null
    val outerBottomModifier = if (useLiveSystemBottom) {
        Modifier.windowInsetsPadding(systemBottomInsets)
    } else {
        Modifier.consumeWindowInsets(systemBottomInsets)
    }
    val keyAreaBottomModifier = when {
        showHomeBar -> Modifier
        bottomClearance != null -> Modifier.padding(bottom = bottomClearance)
        else -> Modifier.windowInsetsPadding(WindowInsets(bottom = Grid.KeyboardLow))
    }

    val recentCount = clips.count { !it.pinned }
    val pinnedCount = clips.count { it.pinned }
    val canEraseRecent = recentCount > 0
    val density = LocalDensity.current
    val rowGapPx = with(density) { VibeRowGap.roundToPx() }
    val topHalfRowGap = with(density) { (rowGapPx / 2).toDp() }
    val bottomHalfRowGap = with(density) { (rowGapPx - rowGapPx / 2).toDp() }
    val stripGapPx = with(density) { VibeKeyGap.roundToPx() }
    val stripHalfA = with(density) { (stripGapPx / 2).toDp() }
    val stripHalfB = with(density) { (stripGapPx - stripGapPx / 2).toDp() }

    val clipboardOpen = layer == KeyboardLayer.Clipboard && clipboardEnabled
    val upper = shift != ShiftState.Off && layer == KeyboardLayer.Letters

    var trayTopLeftInRoot by remember { mutableStateOf(Offset.Zero) }
    var trayWidthPx by remember { mutableStateOf(0f) }
    var activePreview by remember { mutableStateOf<KeyPreview?>(null) }
    val handlePreviewChange: (KeyPreview?, String) -> Unit = { next, ownerLabel ->
        if (next != null) {
            activePreview = next
        } else if (activePreview?.label == ownerLabel) {
            activePreview = null
        }
    }

    fun letterKeySpec(ch: Char): KeySpec {
        val raw = ch.toString()
        val display = if (upper) KeyboardLayouts.applyCase(raw, true) else raw
        return KeySpec(
            look = KeyLook.Plain,
            description = display,
            weight = 1f,
            previewLabel = display,
            onTap = { onType(raw) },
            content = { ink -> KeyText(display, 21.sp, ink) },
        )
    }

    fun accentKeySpec(): KeySpec {
        val glyph = when (accent) {
            AccentState.Off, AccentState.Tonos -> "΄"
            AccentState.Dialytika -> "¨"
            AccentState.DialytikaTonos -> "΅"
        }
        val desc = when (accent) {
            AccentState.Off -> "Accent"
            AccentState.Tonos -> "Accent: tonos on the next vowel"
            AccentState.Dialytika -> "Accent: dialytika on the next vowel"
            AccentState.DialytikaTonos -> "Accent: dialytika and tonos on the next vowel"
        }
        return KeySpec(
            look = KeyLook.Plain,
            description = desc,
            weight = 1f,
            dot = accent != AccentState.Off,
            previewLabel = glyph,
            onTap = onToggleAccent,
            content = { ink -> KeyText(glyph, 21.sp, ink) },
        )
    }

    fun bottomRowSpecs(): List<KeySpec> = buildList {
        val isSymbols = layer == KeyboardLayer.Symbols || layer == KeyboardLayer.SymbolsMore
        add(
            KeySpec(
                look = KeyLook.Special,
                description = if (isSymbols) "Letters" else "Numbers and symbols",
                weight = 1.5f,
                onTap = onToggleSymbols,
                content = { ink ->
                    KeyText(if (isSymbols) language.lettersLabel else "?123", 15.sp, ink)
                },
            ),
        )
        // `@` in email fields and `/` in web address fields on the letter pages; see
        // InputPolicy.commaKeyFor.
        val leftOfSpace = if (isSymbols) "," else commaKey
        add(
            KeySpec(
                look = KeyLook.Plain,
                description = leftOfSpace,
                weight = 1f,
                previewLabel = leftOfSpace,
                onTap = { onType(leftOfSpace) },
                content = { ink -> KeyText(leftOfSpace, 21.sp, ink) },
            ),
        )
        if (multiLanguage) {
            add(
                KeySpec(
                    look = KeyLook.Special,
                    description = "Switch to ${nextLanguage.nativeName}",
                    weight = 1f,
                    onTap = onSwitchLanguage,
                    content = { ink -> VibeIcon(VibeIcons.Globe, 19.dp, tint = ink) },
                ),
            )
        }
        add(
            KeySpec(
                look = KeyLook.Plain,
                description = if (multiLanguage) "Space, ${language.nativeName}" else "Space",
                weight = if (multiLanguage) 4.5f else 5.5f,
                onTap = onSpace,
                content = { ink ->
                    KeyText(language.nativeName, 14.sp, ink.copy(alpha = VibeAlpha.Muted))
                },
            ),
        )
        add(
            KeySpec(
                look = KeyLook.Plain,
                description = ".",
                weight = 1f,
                previewLabel = ".",
                onTap = { onType(".") },
                content = { ink -> KeyText(".", 21.sp, ink) },
            ),
        )
        add(
            KeySpec(
                look = KeyLook.Enter,
                description = if (enterIsAction) "Enter" else "New line",
                weight = 1.5f,
                onTap = onEnter,
                content = { ink -> VibeIcon(VibeIcons.Enter, 20.dp, tint = ink) },
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (showHomeBar) Modifier.height(VibeMockupHeight) else Modifier)
            .background(colors.background)
            .topDivider()
            .onGloballyPositioned { coords ->
                trayTopLeftInRoot = coords.positionInRoot()
                trayWidthPx = coords.size.width.toFloat()
            }
            .semantics { contentDescription = "${language.name} keyboard" },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(outerBottomModifier)
                .padding(top = VibeKeyboardTopPad),
        ) {
            // Top strip (44 dp tall): dictionary suggestions while writing a word, clipboard
            // controls when open, or Paste / Cut / Copy / Select all / Clipboard key when idle.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(VibeStripHeight)
                    .padding(horizontal = VibeEdgePad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    clipboardOpen -> {
                        if (canEraseRecent) {
                            EraseRecentButton(
                                onTap = onEraseRecentClick,
                                height = VibeStripButtonHeight,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ClipboardKey(
                            width = 56.dp,
                            open = true,
                            onTap = onToggleClipboard,
                            height = VibeStripButtonHeight,
                        )
                    }
                    // Password manager logins for this field (InlineAutofill.kt) win over
                    // word suggestions and the idle edit keys.
                    autofillStrip != null -> autofillStrip()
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
                                height = VibeStripButtonHeight,
                                touchPaddingEnd = if (hasCopyCut || hasSelectAll || hasClipboard) stripHalfA else 0.dp,
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (hasCopyCut) {
                            StripKey(
                                word = "Cut",
                                onTap = { onEdit!!(EditAction.Cut) },
                                height = VibeStripButtonHeight,
                                touchPaddingStart = if (hasPaste) stripHalfB else 0.dp,
                                touchPaddingEnd = stripHalfA,
                            )
                            StripKey(
                                word = "Copy",
                                onTap = { onEdit!!(EditAction.Copy) },
                                height = VibeStripButtonHeight,
                                touchPaddingStart = stripHalfB,
                                touchPaddingEnd = if (hasSelectAll || hasClipboard) stripHalfA else 0.dp,
                            )
                        }
                        if (hasSelectAll) {
                            StripKey(
                                word = "Select all",
                                onTap = { onEdit!!(EditAction.SelectAll) },
                                height = VibeStripButtonHeight,
                                touchPaddingStart = if (hasPaste || hasCopyCut) stripHalfB else 0.dp,
                                touchPaddingEnd = if (hasClipboard) stripHalfA else 0.dp,
                            )
                        }
                        if (hasClipboard) {
                            ClipboardKey(
                                width = 56.dp,
                                open = false,
                                onTap = onToggleClipboard,
                                height = VibeStripButtonHeight,
                                touchPaddingStart = if (hasPaste || hasCopyCut || hasSelectAll) stripHalfB else 0.dp,
                            )
                        }
                    }
                }
            }

            if (clipboardOpen) {
                Spacer(Modifier.height(VibeRowGap))

                // Clipboard panel (fixed 160 dp height = 3 key rows + 2 gaps) keeps its own scrolling.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VibeTheme.dimens.pageMargin)
                        .height(VibeRowsHeight)
                        .clipToBounds(),
                ) {
                    when {
                        confirmEraseRecent -> EraseClipsPanel(
                            recentCount = recentCount,
                            pinnedCount = pinnedCount,
                        )
                        clips.isEmpty() -> VibeText(
                            text = "Text you copy is kept here for one hour.",
                            style = VibeTheme.type.bodyMedium,
                            alpha = VibeAlpha.Muted,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        else -> ClipboardListPanel(
                            clips = clips,
                            formatClock = formatClock,
                            onPaste = onPasteClip,
                            onTogglePin = onTogglePin,
                        )
                    }
                }

                Spacer(Modifier.height(topHalfRowGap))

                // Bottom row keeps gap-free nearest-key routing to side and bottom edges.
                KeyHitArea(
                    Modifier
                        .fillMaxWidth()
                        .semantics { testTag = VibeKeyboardTags.KEY_AREA },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = bottomHalfRowGap)
                            .then(keyAreaBottomModifier),
                    ) {
                        VibeKeyRow(
                            specs = bottomRowSpecs(),
                            trayTopLeftInRoot = trayTopLeftInRoot,
                            onPreviewChanged = handlePreviewChange,
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(topHalfRowGap))

                // Whole key area: starts half the gap below the top strip and extends flush to
                // left, right, and bottom edges with a single nearest-key touch handler.
                KeyHitArea(
                    Modifier
                        .fillMaxWidth()
                        .semantics { testTag = VibeKeyboardTags.KEY_AREA },
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = bottomHalfRowGap)
                            .then(keyAreaBottomModifier),
                    ) {
                        Box(Modifier.fillMaxWidth().height(VibeRowsHeight).clipToBounds()) {
                            Column(verticalArrangement = Arrangement.spacedBy(VibeRowGap)) {
                                when {
                                    layer == KeyboardLayer.Symbols -> {
                                        val rows = KeyboardLayouts.SYMBOLS_ROWS
                                        VibeKeyRow(
                                            specs = rows[0].map(::letterKeySpec),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = rows[1].map(::letterKeySpec),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = buildList {
                                                add(
                                                    KeySpec(
                                                        look = KeyLook.Special,
                                                        description = "More symbols",
                                                        weight = 1.5f,
                                                        onTap = onToggleSymbolsMore,
                                                        content = { ink -> KeyText("=\\<", 15.sp, ink) },
                                                    ),
                                                )
                                                rows[2].forEach { add(letterKeySpec(it)) }
                                                add(eraseKeySpec(onDelete))
                                            },
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                    }
                                    layer == KeyboardLayer.SymbolsMore -> {
                                        val rows = KeyboardLayouts.SYMBOLS_MORE_ROWS
                                        VibeKeyRow(
                                            specs = rows[0].map(::letterKeySpec),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = rows[1].map(::letterKeySpec),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = buildList {
                                                add(
                                                    KeySpec(
                                                        look = KeyLook.Special,
                                                        description = "Numbers and symbols",
                                                        weight = 1.5f,
                                                        onTap = onToggleSymbolsMore,
                                                        content = { ink -> KeyText("?123", 15.sp, ink) },
                                                    ),
                                                )
                                                rows[2].forEach { add(letterKeySpec(it)) }
                                                add(eraseKeySpec(onDelete))
                                            },
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                    }
                                    language == KeyboardLanguage.Greek -> {
                                        val rows = language.rows
                                        VibeKeyRow(
                                            specs = rows[0].map(::letterKeySpec),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = rows[1].map(::letterKeySpec) + accentKeySpec(),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = buildList {
                                                add(shiftKeySpec(shift, onToggleShift))
                                                rows[2].forEach { add(letterKeySpec(it)) }
                                                add(eraseKeySpec(onDelete))
                                            },
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                    }
                                    else -> {
                                        val rows = language.rows
                                        VibeKeyRow(
                                            specs = rows[0].map(::letterKeySpec),
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = rows[1].map(::letterKeySpec),
                                            // AOSP rows_qwerty.xml: the 9-key row starts half a key in.
                                            edgeIndent = if (rows[1].length == 9) 0.5f else 0f,
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                        VibeKeyRow(
                                            specs = buildList {
                                                add(shiftKeySpec(shift, onToggleShift))
                                                rows[2].forEach { add(letterKeySpec(it)) }
                                                add(eraseKeySpec(onDelete))
                                            },
                                            trayTopLeftInRoot = trayTopLeftInRoot,
                                            onPreviewChanged = handlePreviewChange,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(VibeRowGap))

                        VibeKeyRow(
                            specs = bottomRowSpecs(),
                            trayTopLeftInRoot = trayTopLeftInRoot,
                            onPreviewChanged = handlePreviewChange,
                        )
                    }
                }
            }

            if (showHomeBar) {
                Spacer(Modifier.height(VibeRowGap))
                HomeBar(Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(VibeHomeBarBottomSpace))
            }
        }

        // Non-interactive key-press preview bubble rendered above the pressed typing key.
        activePreview?.let { preview ->
            KeyPreviewBubble(
                preview = preview,
                trayWidthPx = trayWidthPx,
            )
        }
    }
}

private fun shiftKeySpec(shift: ShiftState, onTap: () -> Unit): KeySpec {
    val desc = when (shift) {
        ShiftState.Off -> "Shift"
        ShiftState.Once -> "Shift on"
        ShiftState.Locked -> "Shift locked"
    }
    return KeySpec(
        look = KeyLook.Special,
        description = desc,
        weight = 1.5f,
        dot = shift != ShiftState.Off,
        onTap = onTap,
        content = { ink ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VibeIcon(VibeIcons.Shift, 20.dp, tint = ink)
                if (shift == ShiftState.Locked) {
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.size(width = 12.dp, height = 1.5.dp).background(ink))
                }
            }
        },
    )
}

private fun eraseKeySpec(onDelete: () -> Unit): KeySpec = KeySpec(
    look = KeyLook.Special,
    description = "Erase",
    weight = 1.5f,
    repeat = true,
    onTap = onDelete,
    content = { ink -> VibeIcon(VibeIcons.Backspace, 20.dp, tint = ink) },
)

/**
 * One full-width horizontal row of VibeOS v5 keys. Width after subtracting inter-key gaps is
 * distributed proportionally to `weight` (matching AOSP LatinIME fractional key widths in
 * `rows_qwerty.xml:40-51` and `row_qwerty4.xml:25-39`, without the former CSS border-box bonus
 * since Special keys no longer have an outline). First key starts at `0` and last key ends at
 * `totalWidth` so keys take all horizontal space with gap-free [KeyHitArea] touch routing.
 *
 * [edgeIndent] (in keys) sets the drawn keys in at both sides, as AOSP `rows_qwerty.xml` does for
 * the 9-key row (`keyXPos` half a key), so its keys are exactly as wide as a 10-key row's. The
 * first and last keys still own the indent for touch and accessibility, as AOSP
 * `Key.markAsLeftEdge`/`markAsRightEdge` extend their hit boxes to the keyboard edge.
 */
@Composable
private fun VibeKeyRow(
    specs: List<KeySpec>,
    trayTopLeftInRoot: Offset,
    onPreviewChanged: (KeyPreview?, String) -> Unit,
    horizontalPadding: Dp = VibeEdgePad,
    edgeIndent: Float = 0f,
) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        content = {
            specs.forEachIndexed { i, spec ->
                VibeKeyCap(
                    spec = spec,
                    trayTopLeftInRoot = trayTopLeftInRoot,
                    onPreviewChanged = onPreviewChanged,
                    edge = when {
                        edgeIndent <= 0f -> KeyEdge.None
                        i == 0 -> KeyEdge.Start
                        i == specs.lastIndex -> KeyEdge.End
                        else -> KeyEdge.None
                    },
                    edgeIndent = edgeIndent,
                )
            }
        },
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val keyHeight = VibeKeyHeight.roundToPx()
        val gapPx = VibeKeyGap.roundToPx()
        val totalGap = gapPx * (specs.size - 1).coerceAtLeast(0)
        val totalWeight = (specs.sumOf { it.weight.toDouble() }.toFloat() + 2 * edgeIndent).coerceAtLeast(1f)
        val freeSpace = (totalWidth - totalGap - 2 * edgeIndent * gapPx).coerceAtLeast(0f)

        var cursorF = edgeIndent * (freeSpace / totalWeight + gapPx)
        val xs = IntArray(specs.size)
        val ws = IntArray(specs.size)
        for (i in specs.indices) {
            val wF = freeSpace * (specs[i].weight / totalWeight)
            val startPx = if (i == 0) 0 else cursorF.roundToInt()
            val endPx = if (i == specs.lastIndex) totalWidth else (cursorF + wF).roundToInt()
            xs[i] = startPx
            ws[i] = (endPx - startPx).coerceAtLeast(0)
            cursorF += wF + gapPx
        }

        val placeables = measurables.mapIndexed { i, m ->
            m.measure(Constraints.fixed(ws[i], keyHeight))
        }
        layout(totalWidth, keyHeight) {
            placeables.forEachIndexed { i, p ->
                p.placeRelative(xs[i], 0)
            }
        }
    }
}

/** Which side of a [VibeKeyRow] with an `edgeIndent` this key's touch box extends to. */
private enum class KeyEdge { None, Start, End }

/**
 * Draws an edge key's cap at its row's key width inside its wider touch box. The box is
 * `indent * (cap + gap) + cap` wide (see [VibeKeyRow]), so `cap = (box - indent * gap) / (1 + indent)`.
 */
private fun Modifier.capInsideEdgeBox(edge: KeyEdge, indent: Float, gapPx: Int): Modifier =
    if (edge == KeyEdge.None) this else layout { measurable, constraints ->
        val box = constraints.maxWidth
        val cap = ((box - indent * gapPx) / (1f + indent)).roundToInt().coerceIn(0, box)
        val placeable = measurable.measure(Constraints.fixed(cap, constraints.maxHeight))
        layout(box, constraints.maxHeight) {
            placeable.place(if (edge == KeyEdge.Start) box - cap else 0, 0)
        }
    }

@Composable
private fun VibeKeyCap(
    spec: KeySpec,
    trayTopLeftInRoot: Offset,
    onPreviewChanged: (KeyPreview?, String) -> Unit,
    edge: KeyEdge = KeyEdge.None,
    edgeIndent: Float = 0f,
) {
    val colors = VibeTheme.colors
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(spec.onTap)
    val p = press.value
    var boundsInTray by remember { mutableStateOf<Pair<Offset, Size>?>(null) }

    val previewLabel = spec.previewLabel
    if (previewLabel != null) {
        val isPressed = p > 0.5f
        val currentPreviewChanged by rememberUpdatedState(onPreviewChanged)
        LaunchedEffect(isPressed, previewLabel) {
            if (isPressed) {
                boundsInTray?.let { (pos, size) ->
                    currentPreviewChanged(
                        KeyPreview(
                            label = previewLabel,
                            centerXInTray = pos.x + size.width * 0.5f,
                            topYInTray = pos.y,
                            keyWidthPx = size.width,
                        ),
                        previewLabel,
                    )
                }
            } else {
                currentPreviewChanged(null, previewLabel)
            }
        }
    }

    val bg = when (spec.look) {
        KeyLook.Plain -> lerp(colors.content.copy(alpha = VibeAlpha.KeyCap), colors.content, p)
        KeyLook.Special -> colors.content.copy(alpha = p)
        KeyLook.Enter -> lerp(colors.content, colors.content.copy(alpha = VibeAlpha.Muted), p)
    }
    val ink = when (spec.look) {
        KeyLook.Plain, KeyLook.Special -> lerp(colors.content, colors.onContent, p)
        KeyLook.Enter -> colors.onContent
    }

    val gapPx = with(LocalDensity.current) { VibeKeyGap.roundToPx() }
    // Touch box and accessibility node: the whole slot (for an edge key, out to the screen edge).
    Box(
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics {
                contentDescription = spec.description
                role = Role.Button
                onClick { tap(); true }
            }
            .keyHitTarget(
                press = press,
                repeat = spec.repeat,
                haptic = HapticFeedbackConstants.KEYBOARD_TAP,
                onTap = { tap() },
            ),
    ) {
        // The drawn cap, which the key preview is centred on.
        Box(
            Modifier
                .fillMaxSize()
                .capInsideEdgeBox(edge, edgeIndent, gapPx)
                .onGloballyPositioned { coords ->
                    val rootPos = coords.positionInRoot()
                    boundsInTray = Pair(
                        Offset(rootPos.x - trayTopLeftInRoot.x, rootPos.y - trayTopLeftInRoot.y),
                        Size(coords.size.width.toFloat(), coords.size.height.toFloat()),
                    )
                }
                .clip(VibeKeyShape)
                // Special keys (shift, ?123, backspace, language) have no outline: owner 2026-12-19,
                // "remove the highlighted border". Widths use pure proportional weights like AOSP.
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            spec.content(ink)
            if (spec.dot) {
                AccentDot(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp), size = 6.dp)
            }
        }
    }
}

@Composable
private fun KeyPreviewBubble(
    preview: KeyPreview,
    trayWidthPx: Float,
) {
    val colors = VibeTheme.colors
    val density = LocalDensity.current
    val bubbleHeightPx = with(density) { 52.dp.roundToPx() }
    val minBubbleWidthPx = with(density) { 46.dp.roundToPx() }
    val maxBubbleWidthPx = with(density) { 58.dp.roundToPx() }
    val bubbleWidthPx = (preview.keyWidthPx * 1.25f).roundToInt().coerceIn(minBubbleWidthPx, maxBubbleWidthPx)
    val gapAboveKeyPx = with(density) { 6.dp.roundToPx() }
    val edgeMarginPx = with(density) { 6.dp.roundToPx() }
    val maxLeft = (trayWidthPx - bubbleWidthPx - edgeMarginPx).roundToInt().coerceAtLeast(edgeMarginPx)
    val leftPx = (preview.centerXInTray - bubbleWidthPx * 0.5f).roundToInt().coerceIn(edgeMarginPx, maxLeft)
    val topPx = (preview.topYInTray - bubbleHeightPx - gapAboveKeyPx).roundToInt().coerceAtLeast(0)

    Box(
        Modifier
            .offset { IntOffset(leftPx, topPx) }
            .defaultMinSize(minWidth = with(density) { bubbleWidthPx.toDp() }, minHeight = 52.dp)
            .height(52.dp)
            .floatingSurface(VibeKeyShape)
            .clip(VibeKeyShape)
            .vibeOutline(VibeKeyShape),
        contentAlignment = Alignment.Center,
    ) {
        WithKeyCapFontScale {
            VibeTextLine(
                text = preview.label,
                style = vibeTextStyle(28.sp, FontWeight.Light, lineHeight = interNormalLineHeight(28.sp)),
                color = colors.content,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun KeyText(text: String, size: TextUnit, color: Color) {
    WithKeyCapFontScale {
        VibeTextLine(
            text = text,
            style = vibeTextStyle(size, FontWeight.Light, lineHeight = interNormalLineHeight(size)),
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun EraseRecentButton(
    onTap: () -> Unit,
    height: Dp = VibeStripButtonHeight,
) {
    val colors = VibeTheme.colors
    val press = remember { Animatable(0f) }
    val p = press.value
    Box(
        Modifier
            .height(height)
            .pressable(press, "Erase recent", onTap = onTap)
            .clip(VibeKeyShape)
            .vibeOutline(VibeKeyShape)
            .background(colors.content.copy(alpha = p))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        WithKeyCapFontScale {
            VibeTextLine(
                text = "Erase recent",
                style = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15.sp)),
                color = lerp(colors.accent, colors.onContent, p),
            )
        }
    }
}

@Composable
internal fun ClipboardKey(
    width: Dp,
    open: Boolean,
    onTap: () -> Unit,
    height: Dp = VibeStripButtonHeight,
    touchPaddingStart: Dp = 0.dp,
    touchPaddingEnd: Dp = 0.dp,
) {
    val colors = VibeTheme.colors
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)
    val p = press.value
    val ink = lerp(colors.content, colors.onContent, p)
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
            .clip(VibeKeyShape)
            .vibeOutline(VibeKeyShape)
            .background(colors.content.copy(alpha = p)),
        contentAlignment = Alignment.Center,
    ) {
        VibeIcon(VibeIcons.Copy, 18.dp, tint = ink)
        if (open) {
            AccentDot(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp), size = 6.dp)
        }
    }
}

@Composable
internal fun StripKey(
    word: String,
    onTap: () -> Unit,
    height: Dp = VibeStripButtonHeight,
    touchPaddingStart: Dp = 0.dp,
    touchPaddingEnd: Dp = 0.dp,
) {
    val colors = VibeTheme.colors
    val press = remember { Animatable(0f) }
    val p = press.value
    Box(
        Modifier
            .height(height)
            .pressable(press, word, onTap = onTap)
            .padding(start = touchPaddingStart, end = touchPaddingEnd)
            .clip(VibeKeyShape)
            .vibeOutline(VibeKeyShape)
            .background(colors.content.copy(alpha = p))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        WithKeyCapFontScale {
            VibeTextLine(
                text = word,
                style = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15.sp)),
                color = lerp(colors.content, colors.onContent, p),
            )
        }
    }
}

@Composable
internal fun PasteKey(
    clip: Clip,
    onTap: () -> Unit,
    modifier: Modifier,
    height: Dp = VibeStripButtonHeight,
    touchPaddingStart: Dp = 0.dp,
    touchPaddingEnd: Dp = 0.dp,
) {
    val colors = VibeTheme.colors
    val press = remember { Animatable(0f) }
    val p = press.value
    val ink = lerp(colors.content, colors.onContent, p)
    Row(
        modifier
            .height(height)
            .pressable(press, "Paste ${if (clip.sensitive) "hidden text" else clip.text}", onTap = onTap)
            .padding(start = touchPaddingStart, end = touchPaddingEnd)
            .clip(VibeKeyShape)
            .vibeOutline(VibeKeyShape)
            .background(colors.content.copy(alpha = p))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WithKeyCapFontScale {
            VibeTextLine(
                text = "Paste",
                style = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15.sp)),
                color = ink,
            )
            Spacer(Modifier.width(8.dp))
            VibeTextLine(
                text = preview(clip),
                style = vibeTextStyle(15.sp, FontWeight.Light, lineHeight = interNormalLineHeight(15.sp)),
                color = ink.copy(alpha = if (p > 0.5f) 1f else VibeAlpha.Muted),
            )
        }
    }
}

/**
 * 3-column VibeOS v5 suggestion strip matching CSS `S103` (`border-left: 1px` on items 1 and 2,
 * `flex: 1 1 0; box-sizing: border-box; height: 40px; padding: 0 6px`). Drawing each divider
 * inside the start edge of slots 1 and 2 keeps touch targets completely gap-free while matching
 * Chromium's exact pixel divider and text centering.
 */
@Composable
private fun WordsStrip(words: WordStrip, onWord: (String) -> Unit) {
    val slots = listOf(
        words.suggestions.getOrNull(1),
        words.suggestions.getOrNull(0),
        words.suggestions.getOrNull(2),
    )
    val dividerDp = VibeTheme.dimens.divider
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .height(VibeStripButtonHeight),
        content = {
            slots.forEachIndexed { index, word ->
                WordPlace(
                    word = word,
                    drawStartDivider = index > 0,
                    onWord = onWord,
                )
            }
        },
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val height = VibeStripButtonHeight.roundToPx()
        val divPx = dividerDp.roundToPx()
        // CSS flex: 1 1 0; box-sizing: border-box with border-left: 1px on slots 1 & 2.
        val baseWidths = intArrayOf(0, divPx, divPx)
        val freeSpace = (totalWidth - 2 * divPx).coerceAtLeast(0).toFloat()
        var cursorF = 0f
        val xs = IntArray(3)
        val ws = IntArray(3)
        for (i in 0 until 3) {
            val wF = baseWidths[i] + freeSpace / 3f
            val startPx = cursorF.roundToInt()
            val endPx = (cursorF + wF).roundToInt()
            xs[i] = startPx
            ws[i] = (endPx - startPx).coerceAtLeast(0)
            cursorF += wF
        }
        val placeables = measurables.mapIndexed { i, m ->
            m.measure(Constraints.fixed(ws[i], height))
        }
        layout(totalWidth, height) {
            placeables.forEachIndexed { i, p -> p.placeRelative(xs[i], 0) }
        }
    }
}

@Composable
private fun WordPlace(
    word: String?,
    drawStartDivider: Boolean,
    onWord: (String) -> Unit,
) {
    val colors = VibeTheme.colors
    val dividerDp = VibeTheme.dimens.divider
    val press = remember { Animatable(0f) }
    val p = press.value
    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (!word.isNullOrEmpty()) {
                    Modifier.pressable(press, "Write $word", onTap = { onWord(word) })
                } else {
                    Modifier
                },
            )
            .drawBehind {
                if (drawStartDivider) {
                    val w = dividerDp.toPx()
                    drawRect(colors.line, topLeft = Offset.Zero, size = Size(w, size.height))
                }
                if (p > 0f) {
                    val r = 10.dp.toPx()
                    val x0 = if (drawStartDivider) dividerDp.toPx() else 0f
                    drawRoundRect(
                        color = colors.content.copy(alpha = p),
                        topLeft = Offset(x0, 0f),
                        size = Size((size.width - x0).coerceAtLeast(0f), size.height),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .padding(
                start = if (drawStartDivider) dividerDp + 6.dp else 6.dp,
                end = 6.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!word.isNullOrEmpty()) {
            WithKeyCapFontScale {
                VibeTextLine(
                    text = word,
                    style = VibeTheme.type.label,
                    color = lerp(colors.content, colors.onContent, p),
                    textAlign = TextAlign.Center,
                )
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
                Divider()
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
    val colors = VibeTheme.colors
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
                    if (press.value > 0f) {
                        drawRect(colors.content.copy(alpha = VibeAlpha.Tint * press.value))
                    }
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.fillMaxWidth()) {
                VibeTextLine(
                    text = time,
                    style = vibeTextStyle(15.sp, FontWeight.Light, 20.sp, tabularNumbers = true),
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.width(Grid.Text).alignByBaseline(),
                )
                Column(Modifier.weight(1f).alignByBaseline()) {
                    VibeTextLine(
                        text = text,
                        style = VibeTheme.type.bodyMedium,
                        alpha = if (sensitive) VibeAlpha.Muted else 1f,
                    )
                    VibeTextLine(
                        text = state,
                        style = vibeTextStyle(13.sp, FontWeight.Light, 18.sp, tabularNumbers = true),
                        alpha = VibeAlpha.Muted,
                    )
                }
            }
        }
        if (!sensitive) {
            Spacer(Modifier.width(12.dp))
            VibeSwitch(
                checked = pinned,
                onCheckedChange = { onTogglePin() },
                contentDescription = if (pinned) "Unpin clip" else "Pin clip",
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
        VibeText(
            text = "$recentSentence$pinnedSentence It cannot be undone.",
            style = vibeTextStyle(17.sp, FontWeight.Light, 24.sp),
        )
        Spacer(Modifier.height(8.dp))
        VibeText(
            text = "The clipboard key keeps them.",
            style = VibeTheme.type.bodySmall,
            alpha = VibeAlpha.Muted,
        )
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
