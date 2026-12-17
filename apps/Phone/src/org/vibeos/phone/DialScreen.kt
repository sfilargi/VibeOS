/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams

/**
 * Dial pad screen (`phone-dial-empty` and `phone-dial`).
 *
 * Uses RamsDesignSystem's unified 5-row round-ended Keypad (`starHash = true, erase = true`),
 * centred 40sp Light tabular number display, live ContactsContract.PhoneLookup line beneath
 * ("Name  ·  Kind" or "Not in People"), and Call at footer right (QuietInk outline when empty,
 * filled green `main = true` once dialable digits are entered).
 */
@Composable
fun ColumnScope.PhoneDialContent(
    displayNumber: String,
    lookupState: DialLookupState,
    onDigit: (String) -> Unit,
    onErase: () -> Unit,
    onCall: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    errorMessage: String? = null,
) {
    val canCall = PhoneFormatting.extractDialableNumber(displayNumber).isNotEmpty()

    Header("Dial", back = "Phone", onBack = onBack, onClose = onClose)
    DialDisplay(
        number = displayNumber,
        who = PhoneFormatting.formatDialLookupLine(lookupState),
    )
    if (!errorMessage.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        Label(
            text = errorMessage,
            modifier = Modifier.fillMaxWidth(),
            size = 14.sp,
            color = Rams.Red,
            align = TextAlign.Center,
        )
    }
    Spacer(Modifier.weight(1f))
    Keypad(
        starHash = true,
        erase = true,
        eraseEnabled = displayNumber.isNotEmpty(),
        onDigit = onDigit,
        onErase = onErase,
    )
    Footer {
        Spacer(Modifier.weight(1f))
        if (canCall) {
            HairlineButton("Call", onClick = onCall, color = Rams.Green, main = true)
        } else {
            HairlineButton("Call", onClick = {}, color = Rams.QuietInk, enabled = false)
        }
    }
}

@Composable
private fun DialDisplay(number: String, who: String) {
    Spacer(Modifier.height(132.dp))
    Label(
        text = number,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        size = 40.sp,
        weight = FontWeight.Light,
        align = TextAlign.Center,
        tabular = true,
        maxLines = 1,
    )
    Spacer(Modifier.height(12.dp))
    Label(
        text = who,
        modifier = Modifier.fillMaxWidth(),
        size = 15.sp,
        color = Rams.QuietInk,
        align = TextAlign.Center,
        maxLines = 1,
    )
}
