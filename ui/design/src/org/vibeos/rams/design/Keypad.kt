/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/**
 * Legacy keypad key re-pointed to VibeOS v5 dark keycaps (10% cream for digits,
 * 1.5 dp cream outline for command keys).
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeKeyboard / CircleButton")
@Composable
fun Key(
    text: String,
    modifier: Modifier = Modifier,
    command: Boolean = false,
    height: Dp = Grid.Key,
    enabled: Boolean = true,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val interactive = onClick != null && enabled
    val shape = RoundedCornerShape(50)
    val baseBg = if (command) VibeTheme.colors.background else VibeTheme.colors.content.copy(alpha = VibeAlpha.KeyCap)
    val outlineModifier = if (command) Modifier.vibeOutline(shape) else Modifier

    if (LocalKeyHitArea.current != null) {
        val press = remember { Animatable(0f) }
        val tap by rememberUpdatedState(onClick)
        val p = press.value
        val bg = lerp(baseBg, Rams.Ink, p)
        val fg = lerp(Rams.Ink, Rams.Paper, p)

        Box(
            modifier
                .height(height)
                .clip(shape)
                .background(bg)
                .then(outlineModifier)
                .semantics(mergeDescendants = true) {
                    if (contentDescription != null) {
                        this.contentDescription = contentDescription
                    }
                    if (onClick != null) {
                        role = Role.Button
                        if (!enabled) {
                            disabled()
                        }
                        onClick {
                            if (enabled) {
                                view.performHapticFeedback(Haptics.tick)
                                tap?.invoke()
                                true
                            } else {
                                false
                            }
                        }
                    }
                }
                .keyHitTarget(
                    press = press,
                    enabled = interactive,
                    haptic = Haptics.tick,
                    onTap = { tap?.invoke() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (command) {
                Label(text, size = 17.sp, weight = FontWeight.Medium, color = fg, maxLines = 1)
            } else {
                Label(text, size = 32.sp, weight = FontWeight.Light, color = fg, maxLines = 1)
            }
        }
        return
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val spec: AnimationSpec<Float> = if (pressed && interactive) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed && interactive) 1f else 0f, spec, label = "key")

    val bg = lerp(baseBg, Rams.Ink, p)
    val fg = lerp(Rams.Ink, Rams.Paper, p)

    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
        ) {
            view.performHapticFeedback(Haptics.tick)
            onClick()
        }
    } else {
        Modifier
    }

    Box(
        modifier
            .height(height)
            .clip(shape)
            .background(bg)
            .then(outlineModifier)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .then(clickModifier),
        contentAlignment = Alignment.Center,
    ) {
        if (command) {
            Label(text, size = 17.sp, weight = FontWeight.Medium, color = fg, maxLines = 1)
        } else {
            Label(text, size = 32.sp, weight = FontWeight.Light, color = fg, maxLines = 1)
        }
    }
}

/**
 * The unified five-row RamsOS keypad used on every digit-entry screen (PIN, dial pad, alarm,
 * timer, date/time): five rows of 68 dp round keys spaced 9 dp apart, ending 24 dp above [Footer].
 *
 * Unused slots (`*` / `#` when [starHash] is false, `Erase` when [erase] is false) stay empty
 * spacers so no key ever shifts position between screens. Touch input is routed over the entire
 * keypad area via [KeyHitArea] so inter-key gaps and outer edges never drop taps.
 */
@Deprecated("Replaced by VibeOS v5 dialpad / PIN keypads")
@Composable
fun Keypad(
    starHash: Boolean = false,
    erase: Boolean = true,
    eraseEnabled: Boolean = erase,
    onDigit: ((String) -> Unit)? = null,
    onErase: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val rows = KeypadSpec.rows(starHash = starHash, erase = erase)
    KeyHitArea(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            rows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(Grid.Key),
                    horizontalArrangement = Arrangement.spacedBy(Grid.KeyGap),
                ) {
                    row.forEach { label ->
                        if (label.isEmpty()) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val isErase = label.length > 1
                            val desc = when (label) {
                                "*" -> "Star"
                                "#" -> "Hash"
                                else -> label
                            }
                            Key(
                                text = label,
                                modifier = Modifier.weight(1f),
                                command = isErase,
                                enabled = if (isErase) eraseEnabled else true,
                                contentDescription = desc,
                                onClick = when {
                                    isErase -> onErase
                                    else -> onDigit?.let { cb -> { cb(label) } }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Grid.KeyGap))
            }
            // 9 dp from last row + 15 dp = 24 dp total clearance above the footer band.
            Spacer(Modifier.height(15.dp))
        }
    }
}

/**
 * Large right-filling figure display (Light 88 sp tabular, shifted -4 dp left so its ink meets
 * the margin, as [Face] sets its clock). Used for Clock alarm/timer/stopwatch and Calendar times.
 *
 * Groups before `groups.size - typed` have not yet been reached and stay in [Rams.QuietInk]
 * so the right-to-left entry rule is always visible.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeText(VibeTheme.type.displayLarge)")
@Composable
fun LargeFigure(
    groups: List<String>,
    modifier: Modifier = Modifier,
    units: List<String>? = null,
    typed: Int = groups.size,
    separator: String = ":",
) {
    Row(modifier.offset(x = (-4).dp)) {
        groups.forEachIndexed { index, group ->
            val ink: Color = if (index < groups.size - typed) Rams.QuietInk else Rams.Ink
            Column {
                Label(group, size = 88.sp, weight = FontWeight.Light, color = ink, tabular = true)
                if (units != null && index < units.size) {
                    Label(
                        text = units[index],
                        modifier = Modifier.padding(start = 4.dp),
                        size = 13.sp,
                        color = Rams.QuietInk,
                    )
                }
            }
            if (index < groups.lastIndex) {
                Label(separator, size = 88.sp, weight = FontWeight.Light, color = ink)
            }
        }
    }
}
