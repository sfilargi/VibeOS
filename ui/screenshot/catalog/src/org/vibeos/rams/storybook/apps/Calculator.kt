/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.hairline
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Key
import org.vibeos.rams.design.MockScreen

/*
 * Calculator. One screen, its states drawn one by one.
 *  - Its own keys, laid out as calculators have been since the ET 66: four columns, 7 8 9 on top,
 *    the operators down the right in the order ÷ × − +, and = in the bottom-right corner, the key
 *    pressed most, where the hand expects it. No gaps: every cell is a key.
 *        Clear      Erase  ÷
 *        7    8     9      ×
 *        4    5     6      −
 *        1    2     3      +
 *        0          .      =
 *    The phone's shared keypad (PIN, dial, alarm) is for typing figures; a calculator is its own
 *    instrument, so it keeps its own, familiar order.
 *  - One tone for one function, after the ET 66: figures and the point LightTone; operators and Erase
 *    DarkTone; = orange, as the ET 66's = is coloured, when there is a sum to work, DarkTone when not.
 *  - Clear loses the whole sum, so it is drawn as every red act is: paper, a red hairline, the word in
 *    red. It waits in the quiet ink while there is nothing to lose, so nothing appears or moves.
 *  - Nothing leaves this screen: the footer is empty.
 *  - The display ends at the right margin, the one place figures with place value line up. Nothing is
 *    worked out before = is pressed, and what was typed is shown as typed (184.60 stays 184.60).
 *  - No memory, no %, no ±, no history: less, but better. % has no one meaning between calculators.
 */

/** Nothing typed: the display reads 0 in the quiet ink, as Clock's figures not yet typed. Clear waits in the quiet ink. */
@Composable
fun CalculatorEmptyMockup() = MockScreen(status = "20:14") {
    Header("Calculator")
    Spacer(Modifier.weight(1f))
    Display(sum = null, figure = "0", typed = false)
    CalculatorPad(clear = false, ready = false)
    Footer {}
}

/** A figure typed: no sum yet, so = has nothing to work; Clear turns red, since there is something to lose. */
@Composable
fun CalculatorFigureMockup() = MockScreen(status = "20:14") {
    Header("Calculator")
    Spacer(Modifier.weight(1f))
    Display(sum = null, figure = "2 485.60")
    CalculatorPad(clear = true, ready = false)
    Footer {}
}

/** A sum being built: the sum so far above, the figure in hand below; = is orange, ready to act. */
@Composable
fun CalculatorSumMockup() = MockScreen(status = "20:14") {
    Header("Calculator")
    Spacer(Modifier.weight(1f))
    Display(sum = "2 485.60 ÷", figure = "4")
    CalculatorPad(clear = true, ready = true)
    Footer {}
}

/** The result: the whole sum, closed by =, above; the result in the large figure. = goes back to grey. */
@Composable
fun CalculatorResultMockup() = MockScreen(status = "20:14") {
    Header("Calculator")
    Spacer(Modifier.weight(1f))
    Display(sum = "2 485.60 ÷ 4 =", figure = "621.4")
    CalculatorPad(clear = true, ready = false)
    Footer {}
}

/** No result: said once, in red, in the result's place, as the PIN pad says a wrong PIN. */
@Composable
fun CalculatorErrorMockup() = MockScreen(status = "20:15") {
    Header("Calculator")
    Spacer(Modifier.weight(1f))
    Display(sum = "2 485.60 ÷ 0 =", figure = null, warning = "Cannot divide by 0.")
    CalculatorPad(clear = true, ready = false)
    Footer {}
}

/* Private parts. */

/**
 * The display, ending at the right margin: the sum given so far (Regular 28sp, quiet) and the figure
 * in hand (Light 64sp: eight figures with their spaces and point fit the width). Both lines keep their
 * height when empty, so nothing moves from state to state.
 */
@Composable
private fun Display(sum: String?, figure: String?, typed: Boolean = true, warning: String? = null) {
    Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.BottomEnd) {
        if (sum != null) Label(sum, size = 28.sp, color = Rams.QuietInk, tabular = true, maxLines = 1)
    }
    Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.BottomEnd) {
        if (figure != null) {
            Label(
                figure,
                size = 64.sp,
                weight = FontWeight.Light,
                color = if (typed) Rams.Ink else Rams.QuietInk,
                align = TextAlign.End,
                tabular = true,
                maxLines = 1,
            )
        }
        if (warning != null) Label(warning, Modifier.height(30.dp), size = 15.sp, color = Rams.Red)
    }
    Spacer(Modifier.height(20.dp))
}

/**
 * The calculator's keys: four columns between the margins, five rows of 68dp keys 9dp apart, the last
 * 24dp above the footer as every pad ends. A wide key spans two columns and the gap between them.
 */
@Composable
private fun CalculatorPad(clear: Boolean, ready: Boolean) {
    PadRow { Clear(clear, Modifier.weight(Wide)); Key("Erase", Modifier.weight(One), command = true); Operator("÷") }
    PadRow { Figure("7"); Figure("8"); Figure("9"); Operator("×") }
    PadRow { Figure("4"); Figure("5"); Figure("6"); Operator("−") }
    PadRow { Figure("1"); Figure("2"); Figure("3"); Operator("+") }
    PadRow { Key("0", Modifier.weight(Wide)); Point(); Equals(ready) }
    Spacer(Modifier.height(15.dp))
}

/* A column is (376 - 3 x 9) / 4 = 87.25dp; a wide key is two columns and the gap between: 183.5dp. */
private const val One = 87.25f
private const val Wide = 183.5f

@Composable
private fun RowScope.Figure(figure: String) = Key(figure, Modifier.weight(One))

/** Clear, the red act: paper, a red hairline, the word in red; in the quiet ink while there is nothing to lose. */
@Composable
private fun Clear(active: Boolean, modifier: Modifier) {
    // A grey key with a red word, as every side act that destroys: the pad's act is =, the one key
    // with a colour body. With nothing to clear, only its outline, as a button that cannot act.
    val filled = false
    val ink = if (active) Rams.Red else Rams.QuietInk
    val shape = RoundedCornerShape(Grid.KeyCorner)
    Box(
        modifier.height(68.dp).clip(shape).then(
            when { !active -> Modifier.border(hairline(), ink, shape); filled -> Modifier.background(Rams.Red); else -> Modifier.background(Rams.LightTone) }
        ),
        contentAlignment = Alignment.Center,
    ) {
        Label("Clear", size = 17.sp, weight = FontWeight.Medium, color = ink)
    }
}

@Composable
private fun PadRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(68.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), content = content)
    Spacer(Modifier.height(9.dp))
}

/** An operator: a command key (DarkTone), its sign drawn as the figures are, Light 32sp. */
@Composable
private fun RowScope.Operator(sign: String) = SignKey(sign, Rams.DarkTone, Rams.Ink)

/** =: orange when there is a sum to work, as the ET 66 colours its = key; otherwise a command key like the others. */
@Composable
private fun RowScope.Equals(ready: Boolean) =
    if (ready) SignKey("=", Rams.Orange, Rams.OnOrange) else SignKey("=", Rams.DarkTone, Rams.Ink)

/**
 * The point: a figure, so a typing key (LightTone). At the figures' Light weight it is a speck, so it
 * is set in Medium, the weight a mark this small needs to be found.
 */
@Composable
private fun RowScope.Point() {
    Box(
        Modifier.weight(One).height(68.dp).clip(RoundedCornerShape(Grid.KeyCorner)).background(Rams.LightTone),
        contentAlignment = Alignment.Center,
    ) {
        Label(".", size = 40.sp, weight = FontWeight.Medium)
    }
}

/** The shared key's form (68dp, 6dp corners) with a sign in place of a word. */
@Composable
private fun RowScope.SignKey(sign: String, fill: Color, ink: Color) {
    Box(
        Modifier.weight(One).height(68.dp).clip(RoundedCornerShape(Grid.KeyCorner)).background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Label(sign, size = 32.sp, weight = FontWeight.Light, color = ink)
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val calculatorMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "calculator-empty" to { CalculatorEmptyMockup() },
    "calculator-figure" to { CalculatorFigureMockup() },
    "calculator-sum" to { CalculatorSumMockup() },
    "calculator-result" to { CalculatorResultMockup() },
    "calculator-error" to { CalculatorErrorMockup() },
)
