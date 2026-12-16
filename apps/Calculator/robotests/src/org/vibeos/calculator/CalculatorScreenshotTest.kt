/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CalculatorScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun enter(input: String): CalculatorState {
        var s = CalculatorState()
        for (ch in input) {
            s = when (ch) {
                in '0'..'9' -> CalculatorEngine.digit(s, ch)
                '.' -> CalculatorEngine.decimalPoint(s)
                '+' -> CalculatorEngine.operator(s, Operator.ADD)
                '-', '−' -> CalculatorEngine.operator(s, Operator.SUBTRACT)
                '*', '×' -> CalculatorEngine.operator(s, Operator.MULTIPLY)
                '/', '÷' -> CalculatorEngine.operator(s, Operator.DIVIDE)
                '=' -> CalculatorEngine.equals(s)
                ' ' -> s
                else -> error("Unexpected token '$ch'")
            }
        }
        return s
    }

    @Test
    fun emptyMatchesStorybookGolden() {
        val state = CalculatorState()
        screenshotRule.assertMatchesReferenceComposable(
            name = "calculator-empty",
            expectedContent = StorybookScreens.getValue("calculator-empty"),
            actualContent = { MockScreen(status = "20:14") { CalculatorContent(state = state) } },
        )
    }

    @Test
    fun figureMatchesStorybookGolden() {
        val state = enter("2485.60")
        screenshotRule.assertMatchesReferenceComposable(
            name = "calculator-figure",
            expectedContent = StorybookScreens.getValue("calculator-figure"),
            actualContent = { MockScreen(status = "20:14") { CalculatorContent(state = state) } },
        )
    }

    @Test
    fun sumMatchesStorybookGolden() {
        val state = enter("2485.60 ÷ 4")
        screenshotRule.assertMatchesReferenceComposable(
            name = "calculator-sum",
            expectedContent = StorybookScreens.getValue("calculator-sum"),
            actualContent = { MockScreen(status = "20:14") { CalculatorContent(state = state) } },
        )
    }

    @Test
    fun resultMatchesStorybookGolden() {
        val state = enter("2485.60 ÷ 4 =")
        screenshotRule.assertMatchesReferenceComposable(
            name = "calculator-result",
            expectedContent = StorybookScreens.getValue("calculator-result"),
            actualContent = { MockScreen(status = "20:14") { CalculatorContent(state = state) } },
        )
    }

    @Test
    fun errorMatchesStorybookGolden() {
        val state = enter("2485.60 ÷ 0 =")
        screenshotRule.assertMatchesReferenceComposable(
            name = "calculator-error",
            expectedContent = StorybookScreens.getValue("calculator-error"),
            actualContent = { MockScreen(status = "20:15") { CalculatorContent(state = state) } },
        )
    }
}
