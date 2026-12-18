/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlin.math.ceil
import kotlin.math.min

private val Keys = listOf(
    "C", "(", ")", "÷",
    "7", "8", "9", "×",
    "4", "5", "6", "−",
    "1", "2", "3", "+",
    "0", ".", "⌫", "=",
)

private val KeyLabels = mapOf(
    "⌫" to "Delete",
    "÷" to "Divide",
    "×" to "Multiply",
    "−" to "Minus",
    "+" to "Plus",
    "=" to "Equals",
    "C" to "Clear",
)

private const val Operators = "÷×−+="
private const val Functions = "C()⌫"
private const val DigitOutlineAlpha = 0.45f

private val DisplayTop = 140.dp
private val DisplayHeight = 220.dp
private val DisplayGap = 10.dp
private val PreviewMinHeight = 30.dp
private val KeypadTop = 400.dp
private val KeypadGap = 14.dp
private val KeySize = 76.dp

/**
 * VibeOS v5 Calculator screen (mockup `Calculator.dc.html`).
 */
@Composable
fun CalculatorScreen(
    state: CalculatorState,
    onPress: (String) -> Unit = {},
    onHome: () -> Unit = {},
) {
    val dimens = VibeTheme.dimens
    val view = LocalView.current

    VibeScreen {
        // Display: right-aligned, sitting on the bottom of a 220 dp box starting at 140 dp.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = DisplayTop, start = dimens.pageMargin, end = dimens.pageMargin)
                .height(DisplayHeight),
            verticalArrangement = Arrangement.spacedBy(DisplayGap, Alignment.Bottom),
            horizontalAlignment = Alignment.End,
        ) {
            val exprText = state.displayExpression
            VibeText(
                text = exprText,
                style = vibeTextStyle(
                    size = expressionFontSize(exprText),
                    weight = FontWeight.ExtraLight,
                    lineHeight = 1.1.em,
                    tabularNumbers = true,
                ),
                textAlign = TextAlign.End,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            val warning = state.warning
            if (warning != null) {
                VibeText(
                    text = warning,
                    style = vibeTextStyle(24.sp, tabularNumbers = true),
                    color = VibeTheme.colors.accent,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .heightIn(min = PreviewMinHeight)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            } else {
                VibeText(
                    text = state.preview,
                    style = vibeTextStyle(24.sp, tabularNumbers = true),
                    alpha = VibeAlpha.Muted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.heightIn(min = PreviewMinHeight),
                )
            }
        }

        // Keys: 4 columns, 14 dp gap, each 76 dp round key centred in its cell.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = KeypadTop, start = dimens.pageMargin, end = dimens.pageMargin),
            verticalArrangement = Arrangement.spacedBy(KeypadGap),
        ) {
            Keys.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KeypadGap),
                ) {
                    row.forEach { key ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            CalcKey(
                                key = key,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onPress(key)
                                },
                            )
                        }
                    }
                }
            }
        }

        ScreenHeader(
            title = "Calculator",
            nav = HeaderNav.home(onHome),
        )
    }
}

private fun expressionFontSize(text: String): TextUnit = when {
    text.length <= 16 -> 56.sp
    text.length <= 28 -> 42.sp
    text.length <= 48 -> 32.sp
    else -> 24.sp
}

/**
 * 76 dp circular key: `=` filled cream; operators and `C ( ) ⌫` outlined cream;
 * digits and `.` outlined at 0.45 cream using CSS-snapped border width (`snapBorderWidth`).
 */
@Composable
private fun CalcKey(key: String, onClick: () -> Unit) {
    val colors = VibeTheme.colors
    val equals = key == "="
    val strong = key in Operators || key in Functions
    val label = KeyLabels[key] ?: key

    if (equals || strong) {
        CircleButton(
            onClick = onClick,
            contentDescription = label,
            size = KeySize,
            filled = equals,
            outlined = !equals,
        ) {
            VibeText(
                text = key,
                style = vibeTextStyle(28.sp),
                color = if (equals) colors.onContent else colors.content,
            )
        }
    } else {
        val outlineColor = colors.content.copy(alpha = DigitOutlineAlpha)
        val outlineWidth = VibeTheme.dimens.outline
        Box(
            modifier = Modifier
                .size(KeySize)
                .clip(CircleShape)
                .cssCircleOutline(outlineColor, outlineWidth)
                .vibeClickable(onClick, label = label),
            contentAlignment = Alignment.Center,
        ) {
            VibeText(
                text = key,
                style = vibeTextStyle(28.sp),
                color = colors.content,
            )
        }
    }
}

/**
 * Draws a circular outline behind content with CSS Values 4 snapped border width
 * (`1.5 dp` -> `4 px` at 3x), matching `Modifier.vibeOutline` for translucent digit rings.
 */
private fun Modifier.cssCircleOutline(color: Color, width: Dp): Modifier = drawWithCache {
    val w = min(snapBorderWidth(width.toPx()), ceil(size.minDimension / 2f))
    val radius = (size.minDimension - w) / 2f
    onDrawBehind {
        drawCircle(color = color, radius = radius, style = Stroke(w))
    }
}
