/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * The v5 chat bubble, one element for every app that shows messages (owner 2026-12-18:
 * "make bubbles a generic element"). Mockups MsgConversation, MsgAttach and Mom:
 * `max-width: 272px; box-sizing: border-box; padding: 11px 16px` (Mom: 12px 16px),
 * corners `20px 20px 20px 6px` received / `20px 20px 6px 20px` sent, received outlined,
 * sent filled cream with black ink, text 16 px Light / 22 px.
 *
 * The received outline is the faint v5 line colour, not full cream (owner 2026-12-18: bubble
 * borders fainter, everywhere there are bubbles).
 */
object BubbleDefaults {
    val MaxWidth: Dp = 272.dp
    val IncomingShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
    val OutgoingShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
    val TextStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp)
    val HorizontalPadding: Dp = 16.dp
    val VerticalPadding: Dp = 11.dp
}

/**
 * A chat bubble around [content], which gets the ink colour to draw in. [verticalPadding] is
 * the mockup's CSS padding; with `box-sizing: border-box` the received bubble's border sits
 * inside it, so the outline width is added as the CSS layout does.
 */
@Composable
fun MessageBubble(
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = BubbleDefaults.VerticalPadding,
    content: @Composable (ink: Color) -> Unit,
) {
    val colors = VibeTheme.colors
    val inset = if (outgoing) 0.dp else cssBorderInset()
    Box(
        modifier
            .widthIn(max = BubbleDefaults.MaxWidth)
            .then(
                if (outgoing) {
                    Modifier.background(colors.content, BubbleDefaults.OutgoingShape)
                } else {
                    Modifier.vibeOutline(BubbleDefaults.IncomingShape, color = colors.line)
                },
            )
            .padding(
                horizontal = BubbleDefaults.HorizontalPadding + inset,
                vertical = verticalPadding + inset,
            ),
    ) {
        content(if (outgoing) colors.onContent else colors.content)
    }
}

/** A chat bubble holding just [text]. */
@Composable
fun MessageBubble(
    text: String,
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = BubbleDefaults.VerticalPadding,
) {
    MessageBubble(outgoing = outgoing, modifier = modifier, verticalPadding = verticalPadding) { ink ->
        VibeText(text, BubbleDefaults.TextStyle, color = ink)
    }
}
