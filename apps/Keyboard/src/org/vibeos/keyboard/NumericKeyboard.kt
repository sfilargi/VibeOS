/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Device
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.KeyHitArea
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.keyHitTarget

private enum class NumericKeyTone { Digit, Command, Act }

/**
 * Numeric and phone input surface for [RamsImeService] when `EditorInfo.inputType` is
 * `TYPE_CLASS_NUMBER` ([InputMode.Number]) or `TYPE_CLASS_PHONE` ([InputMode.Phone]).
 *
 * Follows the settled RamsOS keypad geometry on the warm-grey [Rams.KeyboardTray] plate:
 * - Row 4 uses its empty slots left and right of `0` only where the field allows them:
 *   `.` (decimal number) or `+` (phone) left of `0`, and `-` (signed number or phone) right of `0`.
 * - Row 5 holds `Enter` at the left (orange when [enterIsAction] is true, dark otherwise) and
 *   press-and-hold repeating `Erase` at the right.
 * - Non-password fields ([clipboardEnabled] == true) carry the same top Paste / edit / Clipboard
 *   strip and inline clipboard panel as the letter keyboard.
 * - In landscape (`screenHeightDp < 500`), key height and padding scale down via
 *   [InputPolicy.numericLayoutMetrics] so the input field stays visible above the keypad.
 */
@Composable
fun NumericKeyboard(
    inputMode: InputMode = InputMode.Number,
    allowDecimal: Boolean = false,
    allowSigned: Boolean = false,
    enterIsAction: Boolean = true,
    onDigit: (String) -> Unit,
    onErase: () -> Unit,
    onEnter: () -> Unit = {},
    clipboardEnabled: Boolean = false,
    clipboardOpen: Boolean = false,
    freshClip: Clip? = null,
    clips: List<Clip> = emptyList(),
    confirmEraseRecent: Boolean = false,
    hasSelection: Boolean = false,
    hasText: Boolean = false,
    allowCopyCut: Boolean = true,
    onEdit: ((EditAction) -> Unit)? = null,
    onPasteFresh: (Clip) -> Unit = {},
    onToggleClipboard: () -> Unit = {},
    onPasteClip: (Clip) -> Unit = {},
    onTogglePin: (Clip) -> Unit = {},
    onEraseRecentClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    bottomClearance: Dp? = null,
    formatClock: (Long) -> String = ::defaultClock,
) {
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val showStrip = clipboardEnabled
    val metrics = InputPolicy.numericLayoutMetrics(screenHeightDp = screenHeightDp, showStrip = showStrip)

    // Pad by all bottom system bars (navigationBars + IME captionBar) matching CTS MockIme
    // (MockIme.java:1084-1120) and WindowInsets.Type.systemBars(), keeping metrics.bottomMinDp as
    // the lower bound. System-bar clearance sits outside KeyHitArea so taps on the IME nav bar
    // never route to keys.
    val systemBottomInsets = WindowInsets.systemBars.only(WindowInsetsSides.Bottom)
    val systemBottom = systemBottomInsets.asPaddingValues().calculateBottomPadding()
    val outerBottom = if (bottomClearance != null) 0.dp else systemBottom
    val keyAreaBottom = bottomClearance ?: (metrics.bottomMinDp.dp - systemBottom).coerceAtLeast(0.dp)
    val trayShape = RoundedCornerShape(topStart = Device.Corner, topEnd = Device.Corner)

    val keyHeight = metrics.keyHeightDp.dp
    val rowGap = metrics.rowGapDp.dp
    val stripHeight = metrics.stripHeightDp.dp
    val padAreaHeight = keyHeight * 5 + rowGap * 4

    val row4Left = InputPolicy.numericRow4Left(inputMode, allowDecimal)
    val row4Right = InputPolicy.numericRow4Right(inputMode, allowSigned)

    val recentCount = clips.count { !it.pinned }
    val pinnedCount = clips.count { it.pinned }
    val canEraseRecent = recentCount > 0

    val density = LocalDensity.current
    val rowGapPx = with(density) { rowGap.roundToPx() }
    val topHalfRowGap = with(density) { (rowGapPx / 2).toDp() }
    val bottomHalfRowGap = with(density) { (rowGapPx - rowGapPx / 2).toDp() }
    val stripGapPx = with(density) { Grid.KeyboardGap.roundToPx() }
    val stripHalfGapA = with(density) { (stripGapPx / 2).toDp() }
    val stripHalfGapB = with(density) { (stripGapPx - stripGapPx / 2).toDp() }

    Column(
        modifier
            .fillMaxWidth()
            .clip(trayShape)
            .background(Rams.KeyboardTray)
            .consumeWindowInsets(systemBottomInsets)
            .padding(bottom = outerBottom),
    ) {
        if (showStrip) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Grid.Margin,
                        end = Grid.Margin,
                        top = metrics.topPaddingDp.dp,
                    )
                    .height(stripHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (clipboardOpen) {
                    if (canEraseRecent) {
                        HairlineButton(
                            text = "Erase recent",
                            onClick = onEraseRecentClick,
                            color = Rams.Red,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    ClipboardKey(
                        width = 60.dp,
                        open = true,
                        onTap = onToggleClipboard,
                        height = stripHeight,
                    )
                } else {
                    val hasPaste = freshClip != null
                    val hasCopyCut = hasSelection && allowCopyCut && onEdit != null
                    val hasSelectAll = onEdit != null && hasText
                    if (hasPaste) {
                        PasteKey(
                            clip = freshClip!!,
                            onTap = { onPasteFresh(freshClip) },
                            modifier = Modifier.weight(1f),
                            height = stripHeight,
                            touchPaddingEnd = stripHalfGapA,
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (hasCopyCut) {
                        StripKey(
                            word = "Cut",
                            onTap = { onEdit!!(EditAction.Cut) },
                            height = stripHeight,
                            touchPaddingStart = if (hasPaste) stripHalfGapB else 0.dp,
                            touchPaddingEnd = stripHalfGapA,
                        )
                        StripKey(
                            word = "Copy",
                            onTap = { onEdit!!(EditAction.Copy) },
                            height = stripHeight,
                            touchPaddingStart = stripHalfGapB,
                            touchPaddingEnd = stripHalfGapA,
                        )
                    }
                    if (hasSelectAll) {
                        StripKey(
                            word = "Select all",
                            onTap = { onEdit!!(EditAction.SelectAll) },
                            height = stripHeight,
                            touchPaddingStart = if (hasPaste || hasCopyCut) stripHalfGapB else 0.dp,
                            touchPaddingEnd = stripHalfGapA,
                        )
                    }
                    ClipboardKey(
                        width = 60.dp,
                        open = false,
                        onTap = onToggleClipboard,
                        height = stripHeight,
                        touchPaddingStart = if (hasPaste || hasCopyCut || hasSelectAll) stripHalfGapB else 0.dp,
                    )
                }
            }
        }

        if (clipboardOpen && clipboardEnabled) {
            if (showStrip) {
                Spacer(Modifier.height(rowGap))
            } else {
                Spacer(Modifier.height(metrics.topPaddingDp.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = Grid.Margin, end = Grid.Margin, bottom = keyAreaBottom)
                    .height(padAreaHeight)
                    .clipToBounds(),
            ) {
                Box(Modifier.fillMaxSize()) {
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
        } else {
            if (showStrip) {
                Spacer(Modifier.height(topHalfRowGap))
            }
            val keyAreaTopPad = if (showStrip) bottomHalfRowGap else metrics.topPaddingDp.dp
            KeyHitArea(
                Modifier
                    .fillMaxWidth()
                    .semantics { testTag = RamsKeyboardTags.KEY_AREA },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = Grid.Margin,
                            end = Grid.Margin,
                            top = keyAreaTopPad,
                            bottom = keyAreaBottom,
                        )
                        .height(padAreaHeight)
                        .clipToBounds(),
                ) {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(rowGap),
                    ) {
                        val digitRows = listOf(
                            listOf("1", "2", "3"),
                            listOf("4", "5", "6"),
                            listOf("7", "8", "9"),
                            listOf(row4Left, "0", row4Right),
                        )
                        digitRows.forEach { row ->
                            Row(
                                Modifier.fillMaxWidth().height(keyHeight),
                                horizontalArrangement = Arrangement.spacedBy(Grid.KeyGap),
                            ) {
                                row.forEach { symbol ->
                                    if (symbol == null) {
                                        Spacer(Modifier.weight(1f))
                                    } else {
                                        NumericKey(
                                            modifier = Modifier.weight(1f),
                                            height = keyHeight,
                                            tone = NumericKeyTone.Digit,
                                            description = symbolDescription(symbol),
                                            onTap = { onDigit(symbol) },
                                        ) { ink ->
                                            WithKeyCapFontScale {
                                                Label(
                                                    text = symbol,
                                                    size = metrics.digitSp.sp,
                                                    weight = FontWeight.Light,
                                                    color = ink,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Row 5: Enter (orange when acting) at left, spacer middle, repeating Erase at right.
                        Row(
                            Modifier.fillMaxWidth().height(keyHeight),
                            horizontalArrangement = Arrangement.spacedBy(Grid.KeyGap),
                        ) {
                            NumericKey(
                                modifier = Modifier.weight(1f),
                                height = keyHeight,
                                tone = if (enterIsAction) NumericKeyTone.Act else NumericKeyTone.Command,
                                description = if (enterIsAction) "Enter" else "New line",
                                onTap = onEnter,
                            ) { ink ->
                                Mark(EnterMark, ink)
                            }
                            Spacer(Modifier.weight(1f))
                            NumericKey(
                                modifier = Modifier.weight(1f),
                                height = keyHeight,
                                tone = NumericKeyTone.Command,
                                description = "Erase",
                                repeat = true,
                                onTap = onErase,
                            ) { ink ->
                                WithKeyCapFontScale {
                                    Label(
                                        text = "Erase",
                                        size = metrics.commandSp.sp,
                                        weight = FontWeight.Medium,
                                        color = ink,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun symbolDescription(symbol: String): String = when (symbol) {
    "." -> "Decimal point"
    "-" -> "Minus"
    "+" -> "Plus"
    else -> symbol
}

@Composable
private fun NumericKey(
    height: Dp,
    tone: NumericKeyTone,
    description: String,
    modifier: Modifier = Modifier,
    repeat: Boolean = false,
    onTap: () -> Unit,
    content: @Composable (ink: Color) -> Unit,
) {
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)

    val baseBg = when (tone) {
        NumericKeyTone.Digit -> Rams.Paper
        NumericKeyTone.Command -> Rams.DarkTone
        NumericKeyTone.Act -> Rams.Orange
    }
    val baseInk = if (tone == NumericKeyTone.Act) Rams.OnOrange else Rams.Ink
    val p = press.value
    val shape = RoundedCornerShape(50)

    Box(
        modifier
            .height(height)
            .clip(shape)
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
