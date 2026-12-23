/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Owner 2026-12-22: Bitwarden in the keyboard. When the password manager answers with chips for
 * the focused field ([InlineAutofill]), the strip shows them (behind a key icon) instead of word
 * suggestions; with no chips the strip is unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class InlineAutofillStripTest {
    @get:Rule
    val rule = createComposeRule()

    private val words = WordStrip(typed = "pass", known = true, suggestions = listOf("pass", "password", "passing"))

    @Test
    fun passwordManagerChipsReplaceWordSuggestions() {
        rule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = {},
                    onDelete = {},
                    onEnter = {},
                    words = words,
                    autofillStrip = {
                        AutofillStrip(emptyList())
                        VibeText("chip", VibeTheme.type.body, modifier = Modifier.semantics { contentDescription = "Bitwarden chip" })
                    },
                )
            }
        }
        rule.onNodeWithContentDescription("Saved passwords").assertIsDisplayed()
        rule.onNodeWithContentDescription("Bitwarden chip").assertIsDisplayed()
        // Word suggestions are single nodes labelled "Write <word>" (pressable()).
        rule.onNodeWithContentDescription("Write password").assertDoesNotExist()
    }

    @Test
    fun withoutChipsTheWordSuggestionsStay() {
        rule.setContent {
            VibeTheme {
                VibeImeKeyboard(onText = {}, onDelete = {}, onEnter = {}, words = words)
            }
        }
        rule.onNodeWithContentDescription("Write password").assertIsDisplayed()
        rule.onNodeWithContentDescription("Saved passwords").assertDoesNotExist()
    }
}
