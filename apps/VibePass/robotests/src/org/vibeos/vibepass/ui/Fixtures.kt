/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.vibepass.ui

/** The app's English strings (res/values/strings.xml), as the activities resolve them. */
internal object Fixtures {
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

    val logins = listOf(
        LoginRow("1", "Amazon", "alex@example.com", hasPasskey = true),
        LoginRow("2", "Bank", "alex"),
        LoginRow("3", "example.org", ""),
    )
    val codes = listOf(
        CodeRow("1", "Amazon", "alex@example.com", "287082", 21, counterBased = false),
        CodeRow("4", "GitHub", "alex", "94287082", 4, counterBased = false),
        CodeRow("5", "Steam", "alex", "7W6CJ", 12, counterBased = false),
        CodeRow("6", "VPN", "alex", "359152", 0, counterBased = true),
        CodeRow("7", "Old setup", "", "", 0, counterBased = false, unreadable = true),
    )
    val item = ItemUi(
        id = "1",
        title = "Amazon",
        username = "alex@example.com",
        password = "correct-horse-battery",
        code = codes[0],
        links = listOf(
            LinkRow("https://www.amazon.com", LinkKind.WEBSITE),
            LinkRow("com.amazon.mShop.android.shopping", LinkKind.APP_CONFIRMED),
            LinkRow("com.amazon.avod.thirdpartyclient", LinkKind.APP_UNCONFIRMED),
        ),
        notes = "Prime renews in March.",
        history = listOf(HistoryRow("old-password-1", "Dec 1, 2026, 10:00 AM")),
    )
    val itemWithPasskeys = ItemUi(
        id = "8",
        title = "GitHub",
        username = "alex",
        password = "",
        code = null,
        links = listOf(LinkRow("https://github.com", LinkKind.WEBSITE)),
        notes = "",
        history = emptyList(),
        passkeys = listOf(
            PasskeyRow("cred1", "github.com", "", "ES256", postQuantum = false),
            PasskeyRow("cred2", "pq.example.org", "work@example.org", "ML-DSA-65", postQuantum = true),
        ),
    )
    val generator = GeneratorUi(value = "Xk7pQ2rW9mTz4bVn")
    val passphrase = GeneratorUi(passphrase = true, words = 4, value = "abacus-zoology-thimble-verdict")
    val settings = VaultSettingsUi(autofillOn = true, lockMinutes = 15, lockOnScreenOff = true, nfc = NfcState.ON)

    val importReview = ImportUi.Review(
        logins = 212, codes = 18, passkeys = 3,
        skipped = listOf(
            SkippedRow(org.vibeos.vibepass.R.plurals.import_skip_notes, 4),
            SkippedRow(org.vibeos.vibepass.R.plurals.import_skip_cards, 2),
            SkippedRow(org.vibeos.vibepass.R.plurals.import_skip_passkeys, 1),
        ),
    )
}
