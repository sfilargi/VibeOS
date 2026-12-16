/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Key
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Motion
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.hairline

/* A column is (376 - 3 x 9) / 4 = 87.25 dp; a wide key is two columns and the gap between: 183.5 dp. */
private const val One = 87.25f
private const val Wide = 183.5f

/**
 * Production Calculator screen inside [RamsScreen].
 */
@Composable
fun CalculatorScreen(
    state: CalculatorState,
    onDigit: (Char) -> Unit,
    onDecimalPoint: () -> Unit,
    onOperator: (Operator) -> Unit,
    onErase: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit,
    onClose: () -> Unit,
) {
    RamsScreen {
        CalculatorContent(
            state = state,
            onDigit = onDigit,
            onDecimalPoint = onDecimalPoint,
            onOperator = onOperator,
            onErase = onErase,
            onClear = onClear,
            onEquals = onEquals,
            onClose = onClose,
        )
    }
}

/**
 * Calculator page content (usable inside [RamsScreen] or [org.vibeos.rams.design.MockScreen]).
 */
@Composable
fun ColumnScope.CalculatorContent(
    state: CalculatorState,
    onDigit: (Char) -> Unit = {},
    onDecimalPoint: () -> Unit = {},
    onOperator: (Operator) -> Unit = {},
    onErase: () -> Unit = {},
    onClear: () -> Unit = {},
    onEquals: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Calculator", onClose = onClose)
    Spacer(Modifier.weight(1f))
    CalculatorDisplay(
        sum = state.sumLine,
        figure = state.figureLine,
        typed = state.isTyped,
        warning = state.warning,
    )
    CalculatorPad(
        clearActive = state.canClear,
        eraseEnabled = state.canErase,
        equalsReady = state.equalsReady,
        onDigit = onDigit,
        onDecimalPoint = onDecimalPoint,
        onOperator = onOperator,
        onErase = onErase,
        onClear = onClear,
        onEquals = onEquals,
    )
    Footer {}
}

/**
 * The display, ending at the right margin: the sum given so far (Regular 28 sp, quiet) and the
 * figure in hand (Light 64 sp, stepping down gracefully only for very long results). Both lines
 * keep their fixed heights when empty so nothing moves from state to state.
 */
@Composable
private fun CalculatorDisplay(
    sum: String?,
    figure: String?,
    typed: Boolean,
    warning: String?,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics {
                if (sum != null) {
                    contentDescription = "Expression $sum"
                }
            },
        contentAlignment = Alignment.BottomEnd,
    ) {
        if (sum != null) {
            Label(
                text = sum,
                size = sumFontSize(sum),
                color = Rams.QuietInk,
                tabular = true,
                maxLines = 1,
                ellipsis = true,
            )
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = when {
                    warning != null -> warning
                    figure != null -> figure
                    else -> "0"
                }
            },
        contentAlignment = Alignment.BottomEnd,
    ) {
        if (figure != null) {
            Label(
                text = figure,
                modifier = Modifier.horizontalScroll(
                    state = rememberScrollState(),
                    reverseScrolling = true,
                ),
                size = figureFontSize(figure),
                weight = FontWeight.Light,
                color = if (typed) Rams.Ink else Rams.QuietInk,
                align = TextAlign.End,
                tabular = true,
                maxLines = 1,
            )
        }
        if (warning != null) {
            Label(
                text = warning,
                modifier = Modifier.height(30.dp),
                size = 15.sp,
                color = Rams.Red,
            )
        }
    }
    Spacer(Modifier.height(20.dp))
}

private fun figureFontSize(text: String): TextUnit = when {
    text.length <= 10 -> 64.sp
    text.length <= 13 -> 52.sp
    text.length <= 16 -> 42.sp
    else -> 34.sp
}

private fun sumFontSize(text: String): TextUnit = when {
    text.length <= 22 -> 28.sp
    text.length <= 30 -> 22.sp
    else -> 18.sp
}

/**
 * The Braun ET 66 key grid: four columns between the margins, five rows of 68 dp round-ended
 * keys 9 dp apart, ending 24 dp above the footer.
 */
@Composable
private fun CalculatorPad(
    clearActive: Boolean,
    eraseEnabled: Boolean,
    equalsReady: Boolean,
    onDigit: (Char) -> Unit,
    onDecimalPoint: () -> Unit,
    onOperator: (Operator) -> Unit,
    onErase: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit,
) {
    PadRow {
        ClearKey(active = clearActive, modifier = Modifier.weight(Wide), onClick = onClear)
        Key(
            text = "Erase",
            modifier = Modifier.weight(One),
            command = true,
            enabled = eraseEnabled,
            contentDescription = "Erase",
            onClick = onErase,
        )
        OperatorKey(Operator.DIVIDE, onOperator)
    }
    PadRow {
        DigitKey('7', onDigit)
        DigitKey('8', onDigit)
        DigitKey('9', onDigit)
        OperatorKey(Operator.MULTIPLY, onOperator)
    }
    PadRow {
        DigitKey('4', onDigit)
        DigitKey('5', onDigit)
        DigitKey('6', onDigit)
        OperatorKey(Operator.SUBTRACT, onOperator)
    }
    PadRow {
        DigitKey('1', onDigit)
        DigitKey('2', onDigit)
        DigitKey('3', onDigit)
        OperatorKey(Operator.ADD, onOperator)
    }
    PadRow {
        Key(
            text = "0",
            modifier = Modifier.weight(Wide),
            contentDescription = "0",
            onClick = { onDigit('0') },
        )
        PointKey(onClick = onDecimalPoint)
        EqualsKey(ready = equalsReady, onClick = onEquals)
    }
    // 9 dp after last row + 15 dp = 24 dp clearance above Footer.
    Spacer(Modifier.height(15.dp))
}

@Composable
private fun PadRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(Grid.Key),
        horizontalArrangement = Arrangement.spacedBy(Grid.KeyGap),
        content = content,
    )
    Spacer(Modifier.height(Grid.KeyGap))
}

@Composable
private fun RowScope.DigitKey(digit: Char, onDigit: (Char) -> Unit) {
    val text = digit.toString()
    Key(
        text = text,
        modifier = Modifier.weight(One),
        contentDescription = text,
        onClick = { onDigit(digit) },
    )
}

/**
 * Clear: outlined in [Rams.QuietInk] when empty; [Rams.LightTone] body with [Rams.RedWordOnTone]
 * (#A33015, 5.06:1 contrast on LightTone) when active.
 */
@Composable
private fun ClearKey(
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val spec: AnimationSpec<Float> = if (pressed && active) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed && active) 1f else 0f, spec, label = "clear")

    val shape = RoundedCornerShape(Grid.KeyCorner)
    val baseInk = if (active) Rams.RedWordOnTone else Rams.QuietInk
    val fg = lerp(baseInk, Rams.Paper, p)
    val bgModifier = if (!active) {
        Modifier.border(hairline(), Rams.QuietInk, shape)
    } else {
        Modifier.background(lerp(Rams.LightTone, Rams.Ink, p))
    }

    Box(
        modifier
            .height(Grid.Key)
            .clip(shape)
            .then(bgModifier)
            .semantics { contentDescription = "Clear" }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                role = Role.Button,
            ) {
                view.performHapticFeedback(Haptics.tick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Label("Clear", size = 17.sp, weight = FontWeight.Medium, color = fg, maxLines = 1)
    }
}

@Composable
private fun RowScope.OperatorKey(operator: Operator, onOperator: (Operator) -> Unit) {
    SignKey(
        sign = operator.symbol,
        fill = Rams.DarkTone,
        ink = Rams.Ink,
        description = operator.spokenName,
        onClick = { onOperator(operator) },
    )
}

@Composable
private fun RowScope.EqualsKey(ready: Boolean, onClick: () -> Unit) {
    SignKey(
        sign = "=",
        fill = if (ready) Rams.Orange else Rams.DarkTone,
        ink = if (ready) Rams.OnOrange else Rams.Ink,
        description = "Equals",
        enabled = ready,
        onClick = onClick,
    )
}

/**
 * Decimal point: typing key ([Rams.LightTone]) set in Medium 40 sp so the mark reads clearly.
 */
@Composable
private fun RowScope.PointKey(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val spec: AnimationSpec<Float> = if (pressed) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed) 1f else 0f, spec, label = "point")

    val shape = RoundedCornerShape(Grid.KeyCorner)
    Box(
        Modifier
            .weight(One)
            .height(Grid.Key)
            .clip(shape)
            .background(lerp(Rams.LightTone, Rams.Ink, p))
            .semantics { contentDescription = "Decimal point" }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                view.performHapticFeedback(Haptics.tick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Label(".", size = 40.sp, weight = FontWeight.Medium, color = lerp(Rams.Ink, Rams.Paper, p))
    }
}

@Composable
private fun RowScope.SignKey(
    sign: String,
    fill: Color,
    ink: Color,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val spec: AnimationSpec<Float> = if (pressed && enabled) Motion.press() else Motion.release()
    val p by animateFloatAsState(if (pressed && enabled) 1f else 0f, spec, label = "sign")

    val shape = RoundedCornerShape(Grid.KeyCorner)
    Box(
        Modifier
            .weight(One)
            .height(Grid.Key)
            .clip(shape)
            .background(lerp(fill, Rams.Ink, p))
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                view.performHapticFeedback(Haptics.tick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Label(sign, size = 32.sp, weight = FontWeight.Light, color = lerp(ink, Rams.Paper, p))
    }
}
