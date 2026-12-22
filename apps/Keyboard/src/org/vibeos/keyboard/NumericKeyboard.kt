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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import org.vibeos.design.KeyHitArea
import org.vibeos.design.keyHitTarget

private enum class NumericKeyLook { Digit, Special, Enter }

/**
 * VibeOS v5 numeric and phone input surface for [VibeImeService] when `EditorInfo.inputType` is
 * `TYPE_CLASS_NUMBER` ([InputMode.Number]) or `TYPE_CLASS_PHONE` ([InputMode.Phone]).
 *
 * Built on the VibeOS v5 keyboard palette and key language (`#000000` surface with `topDivider`,
 * `10%` cream tinted digit keys, `Erase` key with `VibeIcons.Backspace` (no outline, like the letter keyboards' special keys), filled cream
 * `Enter` key with black `VibeIcons.Enter`):
 * - Row 4 uses its empty slots left and right of `0` only where the field allows them:
 *   `.` (decimal number) or `+` (phone) left of `0`, and `-` (signed number or phone) right of `0`.
 * - Row 5 holds `Enter` at the left and press-and-hold repeating `Erase` at the right.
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
    val colors = VibeTheme.colors
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val showStrip = clipboardEnabled
    val metrics = InputPolicy.numericLayoutMetrics(screenHeightDp = screenHeightDp, showStrip = showStrip)

    // Pad by all bottom system bars (navigationBars + IME captionBar) matching CTS MockIme
    // (MockIme.java:1084-1120) and WindowInsets.Type.systemBars(), keeping metrics.bottomMinDp as
    // the lower bound. Both modifiers run in the layout phase (WindowInsetsPadding.kt:474-514):
    // outerBottomModifier applies and consumes systemBars outside KeyHitArea so taps on the IME
    // nav bar never route to keys, and keyAreaBottomModifier pads only the unconsumed remainder
    // (max(bottomMinDp - systemBottom, 0)) inside KeyHitArea.
    val systemBottomInsets = WindowInsets.systemBars.only(WindowInsetsSides.Bottom)
    val outerBottomModifier = if (bottomClearance == null) {
        Modifier.windowInsetsPadding(systemBottomInsets)
    } else {
        Modifier.consumeWindowInsets(systemBottomInsets)
    }
    val keyAreaBottomModifier = if (bottomClearance != null) {
        Modifier.padding(bottom = bottomClearance)
    } else {
        Modifier.windowInsetsPadding(WindowInsets(bottom = metrics.bottomMinDp.dp))
    }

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
    val stripGapPx = with(density) { VibeKeyGap.roundToPx() }
    val stripHalfGapA = with(density) { (stripGapPx / 2).toDp() }
    val stripHalfGapB = with(density) { (stripGapPx - stripGapPx / 2).toDp() }
    val horizontalMargin = VibeEdgePad
    val clipboardMargin = VibeTheme.dimens.pageMargin

    Column(
        modifier
            .fillMaxWidth()
            .background(colors.background)
            .topDivider()
            .then(outerBottomModifier),
    ) {
        if (showStrip) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = horizontalMargin,
                        end = horizontalMargin,
                        top = metrics.topPaddingDp.dp,
                    )
                    .height(stripHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val stripBtnHeight = (stripHeight - 4.dp).coerceAtLeast(32.dp)
                if (clipboardOpen) {
                    if (canEraseRecent) {
                        EraseRecentButton(
                            onTap = onEraseRecentClick,
                            height = stripBtnHeight,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    ClipboardKey(
                        width = 56.dp,
                        open = true,
                        onTap = onToggleClipboard,
                        height = stripBtnHeight,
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
                            height = stripBtnHeight,
                            touchPaddingEnd = stripHalfGapA,
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (hasCopyCut) {
                        StripKey(
                            word = "Cut",
                            onTap = { onEdit!!(EditAction.Cut) },
                            height = stripBtnHeight,
                            touchPaddingStart = if (hasPaste) stripHalfGapB else 0.dp,
                            touchPaddingEnd = stripHalfGapA,
                        )
                        StripKey(
                            word = "Copy",
                            onTap = { onEdit!!(EditAction.Copy) },
                            height = stripBtnHeight,
                            touchPaddingStart = stripHalfGapB,
                            touchPaddingEnd = stripHalfGapA,
                        )
                    }
                    if (hasSelectAll) {
                        StripKey(
                            word = "Select all",
                            onTap = { onEdit!!(EditAction.SelectAll) },
                            height = stripBtnHeight,
                            touchPaddingStart = if (hasPaste || hasCopyCut) stripHalfGapB else 0.dp,
                            touchPaddingEnd = stripHalfGapA,
                        )
                    }
                    ClipboardKey(
                        width = 56.dp,
                        open = false,
                        onTap = onToggleClipboard,
                        height = stripBtnHeight,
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
                    .padding(start = clipboardMargin, end = clipboardMargin)
                    .then(keyAreaBottomModifier)
                    .height(padAreaHeight)
                    .clipToBounds(),
            ) {
                Box(Modifier.fillMaxSize()) {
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
            }
        } else {
            if (showStrip) {
                Spacer(Modifier.height(topHalfRowGap))
            }
            val keyAreaTopPad = if (showStrip) bottomHalfRowGap else metrics.topPaddingDp.dp
            KeyHitArea(
                Modifier
                    .fillMaxWidth()
                    .semantics { testTag = VibeKeyboardTags.KEY_AREA },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = horizontalMargin,
                            end = horizontalMargin,
                            top = keyAreaTopPad,
                        )
                        .then(keyAreaBottomModifier)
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
                                horizontalArrangement = Arrangement.spacedBy(VibeKeyGap),
                            ) {
                                row.forEach { symbol ->
                                    if (symbol == null) {
                                        Spacer(Modifier.weight(1f))
                                    } else {
                                        NumericKey(
                                            modifier = Modifier.weight(1f),
                                            height = keyHeight,
                                            look = NumericKeyLook.Digit,
                                            description = symbolDescription(symbol),
                                            onTap = { onDigit(symbol) },
                                        ) { ink ->
                                            WithKeyCapFontScale {
                                                VibeTextLine(
                                                    text = symbol,
                                                    style = vibeTextStyle(
                                                        size = metrics.digitSp.sp,
                                                        weight = FontWeight.ExtraLight,
                                                        lineHeight = interNormalLineHeight(metrics.digitSp.sp),
                                                        tabularNumbers = true,
                                                    ),
                                                    color = ink,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Row 5: Enter (filled cream when acting, outlined otherwise) at left,
                        // spacer middle, repeating Erase (Backspace, no outline) at right.
                        Row(
                            Modifier.fillMaxWidth().height(keyHeight),
                            horizontalArrangement = Arrangement.spacedBy(VibeKeyGap),
                        ) {
                            NumericKey(
                                modifier = Modifier.weight(1f),
                                height = keyHeight,
                                look = if (enterIsAction) NumericKeyLook.Enter else NumericKeyLook.Special,
                                description = if (enterIsAction) "Enter" else "New line",
                                onTap = onEnter,
                            ) { ink ->
                                VibeIcon(VibeIcons.Enter, 20.dp, tint = ink)
                            }
                            Spacer(Modifier.weight(1f))
                            NumericKey(
                                modifier = Modifier.weight(1f),
                                height = keyHeight,
                                look = NumericKeyLook.Special,
                                description = "Erase",
                                repeat = true,
                                onTap = onErase,
                            ) { ink ->
                                VibeIcon(VibeIcons.Backspace, 20.dp, tint = ink)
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
    look: NumericKeyLook,
    description: String,
    modifier: Modifier = Modifier,
    repeat: Boolean = false,
    onTap: () -> Unit,
    content: @Composable (ink: Color) -> Unit,
) {
    val colors = VibeTheme.colors
    val press = remember { Animatable(0f) }
    val tap by rememberUpdatedState(onTap)
    val p = press.value

    val bg = when (look) {
        NumericKeyLook.Digit -> lerp(colors.content.copy(alpha = VibeAlpha.KeyCap), colors.content, p)
        NumericKeyLook.Special -> colors.content.copy(alpha = p)
        NumericKeyLook.Enter -> lerp(colors.content, colors.content.copy(alpha = VibeAlpha.Muted), p)
    }
    val ink = when (look) {
        NumericKeyLook.Digit, NumericKeyLook.Special -> lerp(colors.content, colors.onContent, p)
        NumericKeyLook.Enter -> colors.onContent
    }

    Box(
        modifier
            .height(height)
            .clip(VibeKeyShape)
            // No outline on Erase or a non-action Enter, as on the letter keyboards (owner
            // 2026-12-19: "no outline on shift, ?123, backspace").
            .background(bg)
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
        content(ink)
    }
}
