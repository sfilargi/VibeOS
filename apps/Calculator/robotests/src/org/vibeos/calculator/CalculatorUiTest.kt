/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CalculatorUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun fullInteractiveCalculationAndDivideByZeroRecovery() {
        var state by mutableStateOf(CalculatorState())
        var closed = false

        composeRule.setContent {
            CalculatorScreen(
                state = state,
                onDigit = { state = CalculatorEngine.digit(state, it) },
                onDecimalPoint = { state = CalculatorEngine.decimalPoint(state) },
                onOperator = { state = CalculatorEngine.operator(state, it) },
                onErase = { state = CalculatorEngine.erase(state) },
                onClear = { state = CalculatorEngine.clear() },
                onEquals = { state = CalculatorEngine.equals(state) },
                onClose = { closed = true },
            )
        }

        fun clickKey(description: String) {
            composeRule.onNode(hasContentDescription(description) and hasClickAction()).performClick()
        }

        // Initial empty state: Clear and Equals are disabled
        composeRule.onNodeWithContentDescription("Clear").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Equals").assertIsNotEnabled()

        // Type 2485.60 -> displays "2 485.60", Clear enabled, Equals still disabled
        for (ch in listOf("2", "4", "8", "5")) {
            clickKey(ch)
        }
        clickKey("Decimal point")
        clickKey("6")
        clickKey("0")

        composeRule.onNodeWithText("2 485.60").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Clear").assertIsEnabled()
        composeRule.onNodeWithContentDescription("Equals").assertIsNotEnabled()

        // Divide by 4 -> Equals becomes enabled
        clickKey("Divide")
        composeRule.onNodeWithContentDescription("Equals").assertIsNotEnabled()
        clickKey("4")
        composeRule.onNodeWithContentDescription("Equals").assertIsEnabled()

        // Press '=' -> shows "2 485.60 ÷ 4 =" and "621.4"
        clickKey("Equals")
        composeRule.onNodeWithText("2 485.60 ÷ 4 =").assertIsDisplayed()
        composeRule.onNodeWithText("621.4").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Equals").assertIsNotEnabled()

        // Divide by 0 -> shows "Cannot divide by 0."
        clickKey("Divide")
        clickKey("0")
        clickKey("Equals")
        composeRule.onNodeWithText("Cannot divide by 0.").assertIsDisplayed()

        // Clear resets back to empty
        clickKey("Clear")
        composeRule.onNodeWithContentDescription("Clear").assertIsNotEnabled()

        // Close button invokes callback
        clickKey("Close")
        assertTrue(closed)
    }
}
