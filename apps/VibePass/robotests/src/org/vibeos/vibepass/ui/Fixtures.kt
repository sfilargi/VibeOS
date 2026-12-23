/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.vibepass.ui

/** The app's English strings (res/values/strings.xml), as the activities resolve them. */
internal object Fixtures {
    val settings = SettingsText(
        title = "VibePass",
        intro = "VibePass lets browsers and apps sign in with a FIDO2 security key over NFC. When a site asks " +
            "for a passkey or security key, choose \"Security key (NFC)\" and hold the key against the back of the phone.",
        nfcSection = "NFC",
        nfcTitle = "NFC",
        nfcOn = "On",
        nfcOff = "Off. Turn it on to use a security key.",
        nfcMissing = "Not available on this phone",
        providerSection = "Passkeys",
        providerTitle = "Passwords & passkeys",
        providerSubtitle = "Turn VibePass on or off for sign-ins",
    )
    val request = RequestText(
        title = "Security key",
        cancel = "Cancel",
        close = "Close",
        nfcSettings = "NFC settings",
        pinHint = "PIN",
        pinContinue = "Continue",
    )
    val waiting = RequestUi(
        heading = "Sign in to webauthn.io",
        status = "Hold your security key against the back of the phone.",
    )
    val pin = waiting.copy(
        status = "Talking to the security key… keep it in place.",
        prompt = RequestPrompt.Pin("Enter the PIN of your security key. Attempts left: 8. You can keep the key against the phone."),
    )
    val accounts = waiting.copy(
        status = "Choose an account",
        prompt = RequestPrompt.Account(listOf("Alex (alex)", "work@example.com")),
    )
    val nfcOff = waiting.copy(status = "NFC is off. Turn it on to use a security key.", showNfcSettings = true)
    val error = waiting.copy(
        status = "Error: com.example.app is not linked to example.com (Digital Asset Links).",
        isError = true,
    )
}
