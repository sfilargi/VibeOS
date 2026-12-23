/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets

/**
 * The one VibeOS PIN entry screen, shared by every PIN screen: the lock screen PIN and SIM
 * PIN/PUK bouncers (SystemUI) and Settings' choose/confirm PIN (which Setup opens too).
 * Owner 2026-12-22: "the pin unlock screen. it has to look like the iphone. numpad, on the left
 * of 0 backspace, on the right of 0 'ok'/'enter'/'=>' ... top left the 'back' button", and
 * "all screens should reuse that screen".
 *
 * Geometry is the v5 lock screen PIN (`Pin.dc.html`): back button top left, message at 196 dp,
 * dots at 250 dp, optional action pill at 276 dp, 280 dp keypad at 328 dp. The bottom of the
 * screen is left to the caller (the lock screen's emergency swipe track, Settings' options).
 */
object PinPadTags {
    const val DOTS = "vibe_pin_dots"
    const val ENTER = "vibe_pin_enter"
    const val BACKSPACE = "vibe_pin_backspace"
}

/** Digit on a PIN key: 28 sp, Light (300), line-height 1 (`Pin.dc.html:33`). */
val PinKeyDigitStyle = vibeTextStyle(28.sp, FontWeight.Light, 1.em)

/**
 * The PIN screen body, composed inside a full-screen [Box] ([VibeScreen] or the bouncer frame).
 *
 * @param title optional title next to the back button (SIM stages, Settings); the lock
 *   screen PIN has none.
 * @param onBack shows the top-left back button when non-null.
 * @param context optional line under the header (SIM card name), at 128 dp.
 * @param message the status line above the dots (prompt, error, lockout), at 196 dp.
 * @param action optional pill under the dots (SIM "Disable eSIM"), at 276 dp.
 * @param canEnter whether the Enter key is live (enough digits, not checking).
 * @param enterLabel what the Enter key does, spoken by TalkBack ("Unlock", "Next").
 */
@Composable
fun BoxScope.PinEntryLayout(
    digitCount: Int,
    enabled: Boolean,
    canEnter: Boolean,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onBack: (() -> Unit)?,
    title: String? = null,
    enterLabel: String = "Enter",
    enterTestTag: String = PinPadTags.ENTER,
    dotsTestTag: String = PinPadTags.DOTS,
    context: (@Composable (Modifier) -> Unit)? = null,
    message: (@Composable (Modifier) -> Unit)? = null,
    action: (@Composable (Modifier) -> Unit)? = null,
) {
    val d = VibeTheme.dimens

    if (onBack != null || title != null) {
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(top = d.headerTop, start = d.pageMargin, end = d.pageMargin),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                CircleIconButton(
                    icon = VibeIcons.ArrowLeft,
                    contentDescription = "Back",
                    onClick = onBack,
                    iconSize = 22.dp,
                )
            }
            if (title != null) {
                VibeText(text = title, style = VibeTheme.type.titleMedium, maxLines = 1)
            }
        }
    }

    context?.invoke(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(top = 128.dp, start = d.pageMargin, end = d.pageMargin),
    )

    message?.invoke(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(top = 196.dp),
    )

    // Entered digits: 14 dp dots, 20 dp apart, centred at top 250 dp (`Pin.dc.html:25`).
    PinDots(
        count = digitCount,
        testTag = dotsTestTag,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(top = 250.dp),
    )

    action?.invoke(
        Modifier
            .align(Alignment.TopCenter)
            .padding(top = 276.dp),
    )

    PinKeypad(
        enabled = enabled,
        canEnter = canEnter,
        onDigit = onDigit,
        onBackspace = onBackspace,
        onEnter = onEnter,
        enterLabel = enterLabel,
        enterTestTag = enterTestTag,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 328.dp),
    )
}

/**
 * `280 dp` keypad, 3 columns `32 dp` apart, rows `20 dp` apart: 1–9, then Backspace, 0, Enter
 * (iPhone-style bottom row, owner 2026-12-22).
 */
@Composable
fun PinKeypad(
    enabled: Boolean,
    canEnter: Boolean,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    modifier: Modifier = Modifier,
    enterLabel: String = "Enter",
    enterTestTag: String = PinPadTags.ENTER,
) {
    Column(
        modifier = modifier.width(280.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        for (rowStart in listOf(1, 4, 7)) {
            PinKeyRow {
                for (digit in rowStart until rowStart + 3) {
                    PinDigitKey(digit, enabled, onDigit)
                }
            }
        }
        PinKeyRow {
            PinKeyButton(
                label = "Backspace",
                enabled = enabled,
                onClick = onBackspace,
                modifier = Modifier.semantics { testTag = PinPadTags.BACKSPACE },
            ) {
                VibeIcon(VibeIcons.Backspace, 24.dp)
            }
            PinDigitKey(0, enabled, onDigit)
            PinKeyButton(
                label = enterLabel,
                enabled = enabled && canEnter,
                onClick = onEnter,
                modifier = Modifier.semantics { testTag = enterTestTag },
            ) {
                VibeIcon(VibeIcons.ArrowRight, 24.dp)
            }
        }
    }
}

@Composable
private fun PinKeyRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 3 × 72 dp keys + 2 × 32 dp gaps = the 280 dp keypad width.
        content()
    }
}

@Composable
private fun PinDigitKey(digit: Int, enabled: Boolean, onDigit: (Int) -> Unit) {
    PinKeyButton(label = digit.toString(), enabled = enabled, onClick = { onDigit(digit) }) {
        VibeText(digit.toString(), PinKeyDigitStyle)
    }
}

/**
 * The status line above the dots: centred `15 sp`, orange accent for errors and lockout, muted
 * cream for prompts. One style for every PIN screen.
 */
@Composable
fun PinMessage(
    text: String,
    isAlert: Boolean,
    modifier: Modifier = Modifier,
) {
    if (text.isEmpty()) return
    VibeText(
        text = text,
        style = VibeTheme.type.bodySmall,
        color = if (isAlert) VibeTheme.colors.accent else VibeTheme.colors.content,
        alpha = if (isAlert) 1f else VibeAlpha.Muted,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VibeTheme.dimens.pageMargin)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * Centred `14 dp` cream PIN dots (`20 dp` apart), matching `Pin.dc.html:25-29`.
 * Digits themselves are never rendered or exposed via accessibility text.
 */
@Composable
fun PinDots(
    count: Int,
    modifier: Modifier = Modifier,
    testTag: String = PinPadTags.DOTS,
) {
    val spoken = if (count == 1) "1 digit entered" else "$count digits entered"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
            .semantics {
                this.testTag = testTag
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) {
            Box(
                Modifier
                    .size(14.dp)
                    .background(VibeTheme.colors.content, CircleShape),
            )
        }
    }
}

/**
 * `72 dp` outlined round key matching `Pin.dc.html:33`. While pressed it takes the quiet
 * cream tint (`VibeAlpha.Tint`). Disabled keys dim (lockout, checking, Enter before enough
 * digits).
 */
@Composable
fun PinKeyButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .size(72.dp)
            .alpha(if (enabled) 1f else VibeAlpha.Muted)
            .clip(CircleShape)
            .then(
                if (pressed && enabled) {
                    Modifier.background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Tint))
                } else {
                    Modifier
                },
            )
            .vibeOutline(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
        content = content,
    )
}
