// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/** NFC state shown on the settings screen. */
enum class NfcState { ON, OFF, MISSING }

/** Text of the settings screen (resolved from resources by the activity, so the screen stays a pure function). */
data class SettingsText(
    val title: String,
    val intro: String,
    val nfcSection: String,
    val nfcTitle: String,
    val nfcOn: String,
    val nfcOff: String,
    val nfcMissing: String,
    val providerSection: String,
    val providerTitle: String,
    val providerSubtitle: String,
)

/**
 * Provider settings screen (`android:settingsActivity` in res/xml/provider.xml, opened from
 * Settings > Passwords & passkeys): what VibePass does, the NFC state and the provider settings.
 */
@Composable
fun VibePassSettingsScreen(
    text: SettingsText,
    nfc: NfcState,
    onBack: () -> Unit = {},
    onOpenNfcSettings: () -> Unit = {},
    onOpenProviderSettings: () -> Unit = {},
) {
    ListScreen(
        header = { ScreenHeader(title = text.title, nav = HeaderNav.back(onBack)) },
    ) {
        VibeText(
            text = text.intro,
            style = VibeTheme.type.body,
            alpha = VibeAlpha.Quiet,
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 4.dp, bottom = 24.dp),
        )
        SectionLabel(text.nfcSection)
        ListRow(
            title = text.nfcTitle,
            subtitle = when (nfc) {
                NfcState.ON -> text.nfcOn
                NfcState.OFF -> text.nfcOff
                NfcState.MISSING -> text.nfcMissing
            },
            onClick = if (nfc == NfcState.MISSING) null else onOpenNfcSettings,
            leading = { IconBadge(VibeIcons.Nfc) },
        )
        SectionLabel(text.providerSection)
        ListRow(
            title = text.providerTitle,
            subtitle = text.providerSubtitle,
            onClick = onOpenProviderSettings,
            leading = { IconBadge(VibeIcons.Key) },
        )
    }
}

/** What the request screen is asking the user, besides holding the key against the phone. */
sealed interface RequestPrompt {
    /** Security-key PIN entry; [message] says why (first ask, wrong PIN, too short, attempts left). */
    data class Pin(val message: String) : RequestPrompt

    /** Several discoverable credentials on the key: pick one. */
    data class Account(val labels: List<String>) : RequestPrompt
}

/** State of the security-key request screen. */
data class RequestUi(
    val heading: String = "",
    val status: String = "",
    val isError: Boolean = false,
    val showNfcSettings: Boolean = false,
    val prompt: RequestPrompt? = null,
)

/** Fixed labels of the request screen. */
data class RequestText(
    val title: String,
    val cancel: String,
    val close: String,
    val nfcSettings: String,
    val pinHint: String,
    val pinContinue: String,
)

/**
 * One Credential Manager request (create or sign in with a security key) as a v5 screen: the request,
 * the live status ("Hold your security key…"), and the PIN or account choice inline. Everything stays in
 * this one window, so FLAG_SECURE on the activity covers the PIN (no separate dialog windows).
 */
@Composable
fun SecurityKeyRequestScreen(
    state: RequestUi,
    text: RequestText,
    pin: TextFieldState,
    onClose: () -> Unit = {},
    onOpenNfcSettings: () -> Unit = {},
    onPinEntered: () -> Unit = {},
    onAccountChosen: (Int) -> Unit = {},
) {
    val colors = VibeTheme.colors
    val type = VibeTheme.type
    val prompt = state.prompt
    val closeLabel = if (state.isError) text.close else text.cancel
    ListScreen(
        modifier = Modifier.imePadding(),
        header = {
            ScreenHeader(
                title = text.title,
                nav = HeaderNav.close(onClose, label = closeLabel),
                titleStyle = type.titleMedium,
            )
        },
        bottomPadding = 120.dp,
        overlay = {
            if (prompt is RequestPrompt.Pin) {
                BottomFloating(alignment = Alignment.BottomEnd) {
                    PillButton(text = text.pinContinue, onClick = onPinEntered, filled = true)
                }
            } else if (state.showNfcSettings) {
                BottomFloating(alignment = Alignment.BottomEnd) {
                    PillButton(text = text.nfcSettings, onClick = onOpenNfcSettings, filled = true)
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconBadge(VibeIcons.Key, size = 64.dp, iconSize = 28.dp)
            VibeText(text = state.heading, style = type.titleMedium)
            VibeText(
                text = state.status,
                style = type.bodyLarge,
                color = if (state.isError) colors.accent else colors.content,
                alpha = if (state.isError) 1f else VibeAlpha.Quiet,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        when (prompt) {
            is RequestPrompt.Pin -> PinPrompt(prompt, text, pin, onPinEntered)
            is RequestPrompt.Account -> prompt.labels.forEachIndexed { i, label ->
                ListRow(
                    title = label,
                    onClick = { onAccountChosen(i) },
                    leading = { IconBadge(VibeIcons.User) },
                )
            }
            null -> Unit
        }
    }
}

@Composable
private fun PinPrompt(prompt: RequestPrompt.Pin, text: RequestText, pin: TextFieldState, onPinEntered: () -> Unit) {
    val colors = VibeTheme.colors
    val type = VibeTheme.type
    val focus = remember { FocusRequester() }
    VibeText(
        text = prompt.message,
        style = type.bodyMedium,
        alpha = VibeAlpha.Muted,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    BasicSecureTextField(
        state = pin,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .bottomDivider()
            .focusRequester(focus)
            .semantics { contentDescription = text.pinHint },
        textStyle = type.titleMedium.merge(color = colors.content),
        textObfuscationMode = TextObfuscationMode.RevealLastTyped,
        cursorBrush = SolidColor(colors.content),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        onKeyboardAction = { onPinEntered() },
        decorator = { field ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (pin.text.isEmpty()) VibeTextLine(text.pinHint, type.titleMedium, alpha = VibeAlpha.Placeholder)
                field()
            }
        },
    )
    LaunchedEffect(prompt) { focus.requestFocus() }
}
