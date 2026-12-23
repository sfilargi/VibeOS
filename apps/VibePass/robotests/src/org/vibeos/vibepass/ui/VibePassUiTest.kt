/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.vibepass.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibePassUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun pinPrompt_typedPinIsReadOnContinue() {
        val pin = TextFieldState()
        var entered: String? = null
        compose.setContent {
            VibeTheme {
                SecurityKeyRequestScreen(Fixtures.pin, Fixtures.request, pin, onPinEntered = { entered = pin.text.toString() })
            }
        }
        compose.onNodeWithContentDescription("PIN").performTextInput("482913")
        compose.onNodeWithText("Continue").performClick()
        assertEquals("482913", entered)
    }

    @Test
    fun accountPrompt_tapPicksThatAccount() {
        var chosen = -1
        compose.setContent {
            VibeTheme {
                SecurityKeyRequestScreen(Fixtures.accounts, Fixtures.request, TextFieldState(), onAccountChosen = { chosen = it })
            }
        }
        compose.onNodeWithText("work@example.com").performClick()
        assertEquals(1, chosen)
    }

    @Test
    fun closeButton_saysCancelWhileWaitingAndCloseAfterAnError() {
        var closed = 0
        var state by mutableStateOf(Fixtures.waiting)
        compose.setContent {
            VibeTheme { SecurityKeyRequestScreen(state, Fixtures.request, TextFieldState(), onClose = { closed++ }) }
        }
        compose.onNodeWithContentDescription("Cancel").performClick()
        state = Fixtures.error
        compose.onNodeWithContentDescription("Close").performClick()
        assertEquals(2, closed)
    }

    @Test
    fun nfcOff_offersNfcSettings() {
        var opened = false
        compose.setContent {
            VibeTheme {
                SecurityKeyRequestScreen(Fixtures.nfcOff, Fixtures.request, TextFieldState(), onOpenNfcSettings = { opened = true })
            }
        }
        compose.onNodeWithText("NFC settings").performClick()
        assertEquals(true, opened)
    }

    @Test
    fun settings_rowsOpenNfcAndProviderSettings() {
        var nfc = 0
        var provider = 0
        compose.setContent {
            VibeTheme {
                VibePassSettingsScreen(
                    Fixtures.settings, NfcState.OFF,
                    onOpenNfcSettings = { nfc++ }, onOpenProviderSettings = { provider++ },
                )
            }
        }
        compose.onNodeWithText("Off. Turn it on to use a security key.").assertIsDisplayed()
        compose.onNodeWithText("Off. Turn it on to use a security key.").performClick()
        compose.onNodeWithText("Passwords & passkeys").performClick()
        assertEquals(1, nfc)
        assertEquals(1, provider)
    }
}
