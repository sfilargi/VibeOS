/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeTheme

/**
 * Legacy button re-pointed to VibeOS v5 pill styling (black with 1.5 dp cream outline,
 * or filled cream with black ink for main acts).
 */
@Deprecated("Replaced by com.vibeos.ui.components.PillButton")
@Composable
fun HairlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Rams.Ink,
    trailing: String? = null,
    main: Boolean = false,
    enabled: Boolean = (color != Rams.QuietInk),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val resolved = ButtonSpec.resolve(
        colorArgb = color.toArgb().toLong() and 0xFFFFFFFFL,
        main = main,
        enabled = enabled,
    )
    val canPress = !resolved.idle
    val spec: AnimationSpec<Float> = if (pressed && canPress) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed && canPress) 1f else 0f, spec, label = "button")

    val shape = RoundedCornerShape(50)
    val body = if (resolved.filled) Color(resolved.bodyArgb) else VibeTheme.colors.background
    val word = Color(resolved.wordArgb)
    val pressBg = if (resolved.filled) {
        lerp(body, VibeTheme.colors.content, p * 0.25f)
    } else {
        lerp(body, word, p)
    }
    val ink = if (resolved.filled) word else lerp(word, VibeTheme.colors.background, p)

    Row(
        modifier
            .clip(shape)
            .background(pressBg)
            .then(
                if (resolved.outlined) {
                    Modifier.border(VibeTheme.dimens.outline, Rams.QuietInk, shape)
                } else if (!resolved.filled) {
                    Modifier.vibeOutline(shape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = canPress,
                role = Role.Button,
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
            .height(Grid.Band)
            .defaultMinSize(minWidth = Grid.Button)
            .padding(horizontal = 16.dp),
        horizontalArrangement = if (trailing == null) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text.startsWith("← ")) {
            Arrow(ink)
            Spacer(Modifier.size(10.dp))
            Label(text.removePrefix("← "), color = ink, maxLines = 1)
        } else {
            Label(text, color = ink, maxLines = 1)
        }
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            val trailingInk = if (resolved.filled) Rams.Paper else lerp(Rams.QuietInk, Rams.Paper, p)
            when (trailing) {
                "↑" -> Arrow(trailingInk, degrees = 90f)
                "→" -> Arrow(trailingInk, degrees = 180f)
                "←" -> Arrow(trailingInk)
                else -> Label(trailing, color = trailingInk, maxLines = 1)
            }
        }
    }
}

/**
 * The screen's one forward act, fixed at [Grid.Button] (183.5 dp) width, at the footer's right.
 */
@Deprecated("Replaced by com.vibeos.ui.components.PillButton")
@Composable
fun ForwardButton(
    text: String,
    arrow: String? = null,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    color: Color = Rams.Ink,
    main: Boolean = false,
    enabled: Boolean = (color != Rams.QuietInk),
) {
    HairlineButton(
        text = text,
        onClick = onClick,
        modifier = modifier.width(Grid.Button),
        color = color,
        trailing = arrow,
        main = main,
        enabled = enabled,
    )
}

/**
 * An indicator light (8 dp).
 *  - Lit: a 5 dp [Rams.Orange] lamp inside an 8 dp [Rams.Ink] socket ([Lamp]).
 *  - Unlit: the same 8 dp socket empty, a 1.5 dp [ringColor] ring.
 */
@Deprecated("Replaced by com.vibeos.ui.components.AccentDot")
@Composable
fun Light(
    on: Boolean,
    modifier: Modifier = Modifier,
    ringColor: Color = Rams.Ink,
) {
    if (on) {
        Lamp(modifier)
    } else {
        Box(modifier.size(Grid.Light).border(Grid.MarkStroke, ringColor, CircleShape))
    }
}

/** Legacy lit indicator lamp re-pointed to v5 [AccentDot]. */
@Deprecated("Replaced by com.vibeos.ui.components.AccentDot")
@Composable
fun Lamp(modifier: Modifier = Modifier) {
    AccentDot(modifier = modifier, size = Grid.Light)
}

/**
 * A button with an indicator light before its word (e.g. Torch, Flash, weekday keys, Choice options).
 * Only the lamp changes between off (empty ring) and on (orange lamp in ink socket).
 * Under the finger it inverts to [Rams.Ink] in 0ms and returns in 120ms ease-out.
 */
@Deprecated("Replaced by com.vibeos.ui.components.Chip / PillButton")
@Composable
fun LightButton(
    text: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Switch,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val interactive = onClick != null && enabled
    val spec: AnimationSpec<Float> = if (pressed && interactive) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed && interactive) 1f else 0f, spec, label = "lightButton")

    val shape = RoundedCornerShape(50)
    val bg = lerp(VibeTheme.colors.background, Rams.Ink, p)
    val ink = lerp(Rams.Ink, VibeTheme.colors.background, p)

    val interactionModifier = when {
        onClick == null -> Modifier.semantics {
            this.role = role
            if (role == Role.RadioButton) {
                selected = on
            } else {
                toggleableState = ToggleableState(on)
            }
        }
        role == Role.RadioButton -> Modifier.selectable(
            selected = on,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.RadioButton,
        ) {
            view.performHapticFeedback(Haptics.click)
            onClick()
        }
        role == Role.Switch -> Modifier.toggleable(
            value = on,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Switch,
        ) {
            view.performHapticFeedback(Haptics.click)
            onClick()
        }
        else -> Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
        ) {
            view.performHapticFeedback(Haptics.click)
            onClick()
        }
    }

    Row(
        modifier
            .height(Grid.Band)
            .clip(shape)
            .background(bg)
            .vibeOutline(shape)
            .then(interactionModifier),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Light(on = on, ringColor = ink)
        Spacer(Modifier.width(8.dp))
        Label(text, color = ink, maxLines = 1)
    }
}

/**
 * The back key at the header's left on every screen: a 48 dp round key with a drawn arrow,
 * twin of [CloseKey]. Spoken to screen readers as `"Back to $destination"`.
 */
@Deprecated("Replaced by com.vibeos.ui.components.CircleIconButton / HeaderNav.back")
@Composable
fun BackKey(
    destination: String,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) = HeaderKey("Back to $destination", onClick, modifier) { Arrow(it) }

/**
 * The close key at the header's right on every screen: a 48 dp round key with a drawn cross,
 * twin of [BackKey].
 */
@Deprecated("Replaced by com.vibeos.ui.components.CircleIconButton / HeaderNav.close")
@Composable
fun CloseKey(
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    description: String = "Close",
) = HeaderKey(description, onClick, modifier) { Cross(it) }

@Composable
private fun HeaderKey(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier,
    mark: @Composable (Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val spec: AnimationSpec<Float> = if (pressed) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed) 1f else 0f, spec, label = "headerKey")
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .size(Grid.Band)
            .clip(shape)
            .background(lerp(Rams.Paper, Rams.Ink, p))
            .vibeOutline(shape)
            .semantics { contentDescription = description }
            .clickable(interaction, indication = null, role = Role.Button) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        mark(lerp(Rams.Ink, Rams.Paper, p))
    }
}

/** A cross of the arrow's stroke, 12 dp across: the close key's mark. */
@Deprecated("Replaced by com.vibeos.ui.components.VibeIcon(VibeIcons.Close)")
@Composable
fun Cross(ink: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(12.dp)) {
        val w = Grid.MarkStroke.toPx()
        val e = w / 2f
        drawLine(ink, Offset(e, e), Offset(size.width - e, size.height - e), w, StrokeCap.Round)
        drawLine(ink, Offset(size.width - e, e), Offset(e, size.height - e), w, StrokeCap.Round)
    }
}

/** An arrow pointing left, rotated by [degrees] clockwise: 90 points up, 180 points right. */
@Deprecated("Replaced by com.vibeos.ui.components.VibeIcon(VibeIcons.ArrowLeft)")
@Composable
fun Arrow(ink: Color, degrees: Float = 0f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 14.dp, height = 12.dp).graphicsLayer { rotationZ = degrees }) {
        val w = Grid.MarkStroke.toPx()
        val mid = size.height / 2f
        drawLine(ink, Offset(w / 2f, mid), Offset(size.width, mid), w, StrokeCap.Round)
        drawLine(ink, Offset(w / 2f, mid), Offset(size.height / 2f, w / 2f), w, StrokeCap.Round)
        drawLine(ink, Offset(w / 2f, mid), Offset(size.height / 2f, size.height - w / 2f), w, StrokeCap.Round)
    }
}
