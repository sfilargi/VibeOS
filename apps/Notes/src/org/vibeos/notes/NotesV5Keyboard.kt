/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HomeBar
import com.vibeos.ui.components.KeyboardLanguage
import com.vibeos.ui.components.KeyboardMode
import com.vibeos.ui.components.KeyboardState
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.roundToInt

private enum class NotesKeyLook { Plain, Special, Enter }

private class NotesKeySpec(
    val look: NotesKeyLook,
    val label: String,
    val weight: Float,
    val dot: Boolean = false,
    val onClick: () -> Unit,
    val content: @Composable () -> Unit,
)

private val NotesKeyLayouts = mapOf(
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

private val KeyNormalAlignment = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Bottom,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Local variant of `com.vibeos.ui.components.VibeKeyboard` whose key rows follow CSS Flexbox §9.2.3
 * (`flex: w 1 0` with `box-sizing: border-box`): bordered (`Special`) keys start at
 * `2 * snapBorderWidth(outline)` base width before remaining free space is distributed by weight,
 * and suggestion dividers subtract `1 dp` each between the 3 slots.
 *
 * Adapted from `vendor/vibeos/apps/Messages/src/org/vibeos/messages/MessagesV5Parts.kt:624-849`
 * and `vendor/vibeos/ui/design/src/com/vibeos/ui/components/Keyboard.kt:202-377`.
 * Listed in `v5-notes-report.md` for `v5-design` upstreaming into `VibeKeyboard`.
 */
@Composable
internal fun NotesVibeKeyboard(
    state: KeyboardState,
    modifier: Modifier = Modifier,
    enterLabel: String = "Enter",
    onEnter: (() -> Unit)? = null,
) {
    val colors = VibeTheme.colors
    val greek = state.language == KeyboardLanguage.Greek
    val letters = state.mode == KeyboardMode.Letters
    val layout = when (state.mode) {
        KeyboardMode.Letters -> if (greek) NotesKeyLayouts.getValue("el") else NotesKeyLayouts.getValue("en")
        KeyboardMode.Symbols -> NotesKeyLayouts.getValue("sym")
        KeyboardMode.MoreSymbols -> NotesKeyLayouts.getValue("sym2")
    }
    val upper = state.shift && letters

    fun letterSpec(ch: String): NotesKeySpec =
        if (ch == "΄") {
            NotesKeySpec(NotesKeyLook.Plain, "Accent", 1f, dot = state.accent, onClick = state::toggleAccent) {
                NotesKeyText("΄", 21.sp)
            }
        } else {
            val label = if (upper) ch.uppercase() else ch
            NotesKeySpec(NotesKeyLook.Plain, label, 1f, onClick = { state.type(ch) }) {
                NotesKeyText(label, 21.sp)
            }
        }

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
        val suggestionStyle = vibeTextStyle(
            size = 16.sp,
            weight = FontWeight.Light,
            lineHeight = interNormalLineHeight(16.sp),
        ).copy(lineHeightStyle = KeyNormalAlignment)

        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.suggestions.forEachIndexed { i, word ->
                if (i > 0) {
                    Spacer(
                        Modifier
                            .width(VibeTheme.dimens.divider)
                            .height(40.dp)
                            .background(colors.line),
                    )
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .vibeClickable(onClick = { state.pick(word) })
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VibeTextLine(word, suggestionStyle, textAlign = TextAlign.Center)
                }
            }
        }

        layout.take(2).forEachIndexed { r, keys ->
            NotesKeyRow(
                specs = keys.map(::letterSpec),
                horizontalPadding = if (r == 1 && keys.size == 9) 26.dp else 6.dp,
            )
        }

        val row3 = buildList {
            if (letters) {
                add(
                    NotesKeySpec(
                        look = NotesKeyLook.Special,
                        label = if (state.capsLock) "Caps lock on" else "Shift",
                        weight = 1.5f,
                        dot = state.shift,
                        onClick = { state.pressShift() },
                    ) { VibeIcon(VibeIcons.Shift, 20.dp) },
                )
            } else {
                add(
                    NotesKeySpec(
                        look = NotesKeyLook.Special,
                        label = "More symbols",
                        weight = 1.5f,
                        onClick = state::toggleMoreSymbols,
                    ) { NotesKeyText(if (state.mode == KeyboardMode.Symbols) "=\\<" else "?123", 15.sp) },
                )
            }
            layout[2].forEach { add(letterSpec(it)) }
            add(
                NotesKeySpec(
                    look = NotesKeyLook.Special,
                    label = "Delete",
                    weight = 1.5f,
                    onClick = state::backspace,
                ) { VibeIcon(VibeIcons.Backspace, 20.dp) },
            )
        }
        NotesKeyRow(specs = row3)

        val row4 = listOf(
            NotesKeySpec(
                look = NotesKeyLook.Special,
                label = if (letters) "Symbols" else "Letters",
                weight = 1.5f,
                onClick = state::toggleSymbols,
            ) { NotesKeyText(if (letters) "?123" else state.language.lettersKey, 15.sp) },
            NotesKeySpec(NotesKeyLook.Plain, ",", 1f, onClick = { state.type(",") }) { NotesKeyText(",", 21.sp) },
            NotesKeySpec(
                look = NotesKeyLook.Special,
                label = if (greek) "Switch to English" else "Switch to Greek",
                weight = 1f,
                onClick = state::switchLanguage,
            ) { VibeIcon(VibeIcons.Globe, 19.dp) },
            NotesKeySpec(NotesKeyLook.Plain, "Space", 4.5f, onClick = state::space) {
                NotesKeyText(state.language.spaceLabel, 14.sp, alpha = VibeAlpha.Muted)
            },
            NotesKeySpec(NotesKeyLook.Plain, ".", 1f, onClick = { state.type(".") }) { NotesKeyText(".", 21.sp) },
            NotesKeySpec(
                look = NotesKeyLook.Enter,
                label = enterLabel,
                weight = 1.5f,
                onClick = onEnter ?: state::newLine,
            ) { VibeIcon(VibeIcons.Enter, 20.dp, tint = colors.onContent) },
        )
        NotesKeyRow(specs = row4)

        HomeBar(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun NotesKeyRow(
    specs: List<NotesKeySpec>,
    horizontalPadding: Dp = 6.dp,
) {
    val colors = VibeTheme.colors
    val outlineDp = VibeTheme.dimens.outline
    val shape = RoundedCornerShape(10.dp)
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        content = {
            specs.forEach { spec ->
                Box(
                    Modifier
                        .clip(shape)
                        .then(
                            when (spec.look) {
                                NotesKeyLook.Plain -> Modifier.background(colors.content.copy(alpha = VibeAlpha.KeyCap))
                                // No outline on shift, ?123, backspace and language (owner, 2026-12-19).
                                NotesKeyLook.Special -> Modifier
                                NotesKeyLook.Enter -> Modifier.background(colors.content)
                            },
                        )
                        .vibeClickable(spec.onClick, label = spec.label),
                    contentAlignment = Alignment.Center,
                ) {
                    spec.content()
                    if (spec.dot) {
                        AccentDot(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp), size = 6.dp)
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val keyHeight = 48.dp.roundToPx()
        val gapPx = 6.dp.roundToPx()
        val borderPx = snapBorderWidth(outlineDp.toPx())
        val baseWidths = FloatArray(specs.size) { i ->
            if (specs[i].look == NotesKeyLook.Special) 2f * borderPx else 0f
        }
        val totalGap = gapPx * (specs.size - 1).coerceAtLeast(0)
        val totalBase = baseWidths.sum()
        val totalWeight = specs.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val freeSpace = (totalWidth - totalGap - totalBase).coerceAtLeast(0f)

        var cursorF = 0f
        val xs = IntArray(specs.size)
        val ws = IntArray(specs.size)
        for (i in specs.indices) {
            val wF = baseWidths[i] + freeSpace * (specs[i].weight / totalWeight)
            val startPx = cursorF.roundToInt()
            val endPx = (cursorF + wF).roundToInt()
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

@Composable
private fun NotesKeyText(text: String, size: TextUnit, alpha: Float = 1f) {
    val style = vibeTextStyle(
        size = size,
        weight = FontWeight.Light,
        lineHeight = interNormalLineHeight(size),
    ).copy(lineHeightStyle = KeyNormalAlignment)
    VibeTextLine(text, style, alpha = alpha, textAlign = TextAlign.Center)
}
