/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calculator

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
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
    fun fullInteractiveCalculationParenthesesAndDivideByZeroRecovery() {
        var state by mutableStateOf(CalculatorState())
        var wentHome = false

        composeRule.setContent {
            VibeTheme {
                CalculatorScreen(
                    state = state,
                    onPress = { key -> state = CalculatorEngine.press(state, key) },
                    onHome = { wentHome = true },
                )
            }
        }

        fun clickKey(description: String) {
            composeRule.onNode(hasContentDescription(description) and hasClickAction()).performClick()
        }

        // Initial empty state displays "0" and header title "Calculator".
        composeRule.onNodeWithText("Calculator").assertIsDisplayed()

        // Enter mockup expression 12×(3+4) -> shows live preview "= 84".
        clickKey("1")
        clickKey("2")
        clickKey("Multiply")
        clickKey("(")
        clickKey("3")
        clickKey("Plus")
        clickKey("4")
        clickKey(")")

        composeRule.onNodeWithText("12×(3+4)").assertIsDisplayed()
        composeRule.onNodeWithText("= 84").assertIsDisplayed()

        // Press '=' -> commits result "84".
        clickKey("Equals")
        composeRule.onNodeWithText("84").assertIsDisplayed()

        // Divide by 0 -> shows "Cannot divide by 0."
        clickKey("Divide")
        clickKey("0")
        clickKey("Equals")
        composeRule.onNodeWithText("Cannot divide by 0.").assertIsDisplayed()

        // Delete removes '0' and clears warning, allowing recovery via "4" then '=' -> "21".
        clickKey("Delete")
        clickKey("4")
        composeRule.onNodeWithText("= 21").assertIsDisplayed()
        clickKey("Equals")
        composeRule.onNodeWithText("21").assertIsDisplayed()

        // Clear resets back to empty ("0").
        clickKey("Clear")
        composeRule.onNodeWithText("21").assertDoesNotExist()

        // Header Home button invokes callback.
        clickKey("Home")
        assertTrue(wentHome)
    }
}
