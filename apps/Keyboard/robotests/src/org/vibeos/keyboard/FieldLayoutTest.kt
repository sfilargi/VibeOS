/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Owner 2026-12-22: email fields get `@` and web address fields `/` left of space (as Gboard and
 * AOSP LatinIME key_comma.xml; no `.com` key), and the dollar is the currency key on `?123`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class FieldLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val typed = mutableListOf<String>()

    private fun show(commaKey: String) {
        rule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = { typed += it },
                    onDelete = {},
                    onEnter = {},
                    commaKey = commaKey,
                )
            }
        }
    }

    @Test
    fun emailFieldHasAtLeftOfSpaceAndTheSymbolPagesKeepTheComma() {
        show(InputPolicy.commaKeyFor(InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        rule.onNodeWithContentDescription(",").assertDoesNotExist()
        rule.onNodeWithContentDescription("@").performClick()
        rule.onNodeWithContentDescription("Numbers and symbols").performClick()
        rule.onNodeWithContentDescription(",").performClick()
        assertEquals(listOf("@", ","), typed)
    }

    @Test
    fun webAddressFieldHasSlashLeftOfSpace() {
        show(InputPolicy.commaKeyFor(InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_URI))
        rule.onNodeWithContentDescription(",").assertDoesNotExist()
        rule.onNodeWithContentDescription("@").assertDoesNotExist()
        rule.onNodeWithContentDescription("/").performClick()
        assertEquals(listOf("/"), typed)
    }

    @Test
    fun plainTextKeepsTheCommaAndTheDollarIsOnTheFirstSymbolsPage() {
        show(InputPolicy.commaKeyFor(InputPolicy.TYPE_CLASS_TEXT))
        rule.onNodeWithContentDescription(",").assertIsDisplayed()
        rule.onNodeWithContentDescription("Numbers and symbols").performClick()
        rule.onNodeWithContentDescription("\$").assertIsDisplayed()
        rule.onNodeWithContentDescription("€").assertDoesNotExist()
        rule.onNodeWithContentDescription("More symbols").performClick()
        rule.onNodeWithContentDescription("€").assertIsDisplayed()
    }
}
