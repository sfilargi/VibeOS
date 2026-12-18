/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class SettingsItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit,
)

/** Phone › Call settings (mockup PhoneSettings). */
@Composable
fun PhoneSettingsScreen(
    blockedSummary: String,
    onBack: () -> Unit,
    onOpenDisplayOptions: () -> Unit,
    onOpenSoundsAndVibration: () -> Unit,
    onOpenQuickResponses: () -> Unit,
    onOpenCallingAccounts: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onOpenVoicemailSettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onUnsupportedFeature: (String) -> Unit = {},
    statusMessage: String? = null,
) {
    val entries = listOf(
        SettingsItem(VibeIcons.Sliders, "Display options", "Sort order, name format, theme", onOpenDisplayOptions),
        SettingsItem(VibeIcons.Bell, "Sounds and vibration", "Ringtone, dialpad tones, vibrate for calls", onOpenSoundsAndVibration),
        SettingsItem(VibeIcons.MessageText, "Quick responses", "Replies for declining a call with a text", onOpenQuickResponses),
        SettingsItem(VibeIcons.SimCard, "Calling accounts", "SIM, Wi-Fi calling, call forwarding", onOpenCallingAccounts),
        SettingsItem(VibeIcons.Ban, "Blocked numbers", blockedSummary, onOpenBlockedNumbers),
        SettingsItem(VibeIcons.Voicemail, "Voicemail", "Notifications, greeting, transcription", onOpenVoicemailSettings),
        SettingsItem(VibeIcons.Accessibility, "Accessibility", "Real-time text, hearing aids", onOpenAccessibility),
        SettingsItem(VibeIcons.Globe, "Assisted dialing", "Add country codes when travelling") {
            onUnsupportedFeature("Assisted dialing is not configured on this device.")
        },
        SettingsItem(VibeIcons.Shield, "Caller ID and spam", "Identify callers, filter spam calls") {
            onUnsupportedFeature("Caller ID and spam lookup is not enabled.")
        },
        SettingsItem(VibeIcons.Building, "Nearby places", "Search businesses near you") {
            onUnsupportedFeature("Nearby places lookup is disabled on VibeOS.")
        },
        SettingsItem(VibeIcons.Gear, "Advanced", "Call recording, flip to silence") {
            onUnsupportedFeature("Advanced call options are not enabled on this build.")
        },
    )

    ListScreen(
        header = {
            ScreenHeader(title = "Call settings", nav = HeaderNav.back(onBack))
        },
    ) {
        if (!statusMessage.isNullOrBlank()) {
            VibeText(
                text = statusMessage,
                style = vibeTextStyle(14.sp, lineHeight = 18.sp),
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        entries.forEach { entry ->
            ListRow(
                title = entry.title,
                subtitle = entry.subtitle,
                height = 72.dp,
                leading = { IconBadge(entry.icon) },
                onClick = entry.onClick,
            )
        }
    }
}

private data class DisplayChoice(val id: String, val label: String, val detail: String? = null)

/** Phone › Call settings › Display options (mockup PhoneDisplayOptions). */
@Composable
fun PhoneDisplayOptionsScreen(
    options: PhoneDisplayOptions,
    onUpdateOptions: (PhoneDisplayOptions) -> Unit,
    onBack: () -> Unit,
) {
    val sortChoices = listOf(
        DisplayChoice(ContactSortOrder.FIRST_NAME.id, "First name"),
        DisplayChoice(ContactSortOrder.LAST_NAME.id, "Last name"),
    )
    val formatChoices = listOf(
        DisplayChoice(ContactNameFormat.FIRST_FIRST.id, "First name first", "Maya Patel"),
        DisplayChoice(ContactNameFormat.LAST_FIRST.id, "Last name first", "Patel, Maya"),
    )
    val themeChoices = listOf(
        DisplayChoice(PhoneThemeOption.SYSTEM.id, "System default"),
        DisplayChoice(PhoneThemeOption.LIGHT.id, "Light"),
        DisplayChoice(PhoneThemeOption.DARK.id, "Dark"),
    )

    ListScreen(
        header = {
            ScreenHeader(title = "Display options", nav = HeaderNav.back(onBack))
        },
    ) {
        RadioOptionGroup(
            title = "Sort by",
            choices = sortChoices,
            selectedId = options.sortBy.id,
            onSelect = { id -> onUpdateOptions(options.copy(sortBy = ContactSortOrder.fromId(id))) },
        )
        RadioOptionGroup(
            title = "Name format",
            choices = formatChoices,
            selectedId = options.nameFormat.id,
            onSelect = { id -> onUpdateOptions(options.copy(nameFormat = ContactNameFormat.fromId(id))) },
        )
        RadioOptionGroup(
            title = "Theme",
            choices = themeChoices,
            selectedId = options.theme.id,
            onSelect = { id -> onUpdateOptions(options.copy(theme = PhoneThemeOption.fromId(id))) },
        )
    }
}

@Composable
private fun RadioOptionGroup(
    title: String,
    choices: List<DisplayChoice>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    SectionLabel(title, top = 24.dp)
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        choices.forEach { choice ->
            val on = selectedId == choice.id
            ListRow(
                modifier = Modifier.selectable(
                    selected = on,
                    role = Role.RadioButton,
                    onClick = { onSelect(choice.id) },
                ),
                height = 64.dp,
                spacing = 16.dp,
                leading = { RadioCircle(on) },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    VibeText(choice.label, VibeTheme.type.body)
                    choice.detail?.let {
                        VibeText(it, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioCircle(on: Boolean) {
    Box(Modifier.size(26.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
        if (on) AccentDot(size = 10.dp)
    }
}

/** Phone › Call settings › Quick responses (mockup PhoneQuickResponses). */
@Composable
fun PhoneQuickResponsesScreen(
    responses: List<String>,
    onSaveResponses: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val safeResponses = if (responses.isEmpty()) AndroidPhoneSettingsStore.DEFAULT_QUICK_RESPONSES else responses
    val states = safeResponses.map { rememberTextFieldState(it) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    val focusManager = LocalFocusManager.current
    val textStyle = vibeTextStyle(19.sp, lineHeight = 26.sp)
    val divider = VibeTheme.dimens.divider

    fun persist() {
        onSaveResponses(states.map { it.text.toString() })
    }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Quick responses",
                nav = HeaderNav.back({
                    persist()
                    onBack()
                }),
            )
        },
    ) {
        VibeText(
            text = "Send one of these as a text when you decline a call. Tap a response to change it.",
            style = vibeTextStyle(15.sp, lineHeight = 22.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        states.forEachIndexed { index, state ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomDivider()
                    .padding(bottom = divider)
                    .heightIn(min = 72.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (editing == index) {
                    PhoneFormInput(
                        state = state,
                        label = "Quick response",
                        height = 36.dp,
                        imeAction = ImeAction.Done,
                        onImeAction = {
                            persist()
                            focusManager.clearFocus()
                        },
                        onEscape = {
                            persist()
                            focusManager.clearFocus()
                        },
                        onFocusLost = {
                            if (editing == index) {
                                persist()
                                editing = -1
                            }
                        },
                        accent = true,
                        autoFocus = true,
                    )
                } else {
                    val value = state.text.toString()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .vibeClickable(onClick = { editing = index }, label = "Edit response: $value"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VibeIcon(
                            VibeIcons.MessageText,
                            18.dp,
                            tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted),
                        )
                        VibeText(value, textStyle, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Phone › Call settings › Blocked numbers (mockup PhoneBlockedNumbers). */
@Composable
fun PhoneBlockedNumbersScreen(
    blockUnknown: Boolean,
    blockedNumbers: List<BlockedNumberEntry>,
    onToggleBlockUnknown: (Boolean) -> Unit,
    onAddBlockedNumber: (String) -> Unit,
    onUnblockNumber: (BlockedNumberEntry) -> Unit,
    onBack: () -> Unit,
    errorMessage: String? = null,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    val draft = rememberTextFieldState()
    val divider = VibeTheme.dimens.divider
    val rowText = vibeTextStyle(19.sp)

    fun submitAdd() {
        val number = draft.text.toString().trim()
        if (number.isNotEmpty()) {
            onAddBlockedNumber(number)
        }
        adding = false
        draft.clearText()
    }

    ListScreen(
        header = {
            ScreenHeader(title = "Blocked numbers", nav = HeaderNav.back(onBack))
        },
    ) {
        if (!errorMessage.isNullOrBlank()) {
            VibeText(
                text = errorMessage,
                style = vibeTextStyle(14.sp, lineHeight = 18.sp),
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        // CSS content-box: 76 content + 1 dp bottom border = 77 dp.
        ListRow(
            height = 76.dp + divider,
            trailing = {
                PhoneSwitch(
                    checked = blockUnknown,
                    onCheckedChange = onToggleBlockUnknown,
                    contentDescription = "Block unknown callers",
                )
            },
        ) {
            VibeText("Unknown", rowText)
            VibeText(
                text = if (blockUnknown) {
                    "Calls from private or unknown numbers are blocked"
                } else {
                    "Block calls from private or unknown numbers"
                },
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
        }

        SectionLabel("Blocked", top = 24.dp)
        if (adding) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp + divider)
                    .bottomDivider()
                    .padding(bottom = divider),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhoneFormInput(
                    state = draft,
                    label = "Number to block",
                    height = 36.dp,
                    modifier = Modifier.weight(1f),
                    placeholder = "Number",
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done,
                    onImeAction = { submitAdd() },
                    accent = true,
                    autoFocus = true,
                )
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Cancel",
                    onClick = {
                        adding = false
                        draft.clearText()
                    },
                    size = 44.dp,
                    iconSize = 18.dp,
                )
                PhonePillButton(
                    text = "Block",
                    onClick = { submitAdd() },
                    filled = true,
                    bordered = false,
                    height = 44.dp,
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    textStyle = vibeTextStyle(15.sp),
                    contentDescription = "Block",
                )
            }
        } else {
            ListRow(height = 72.dp, onClick = { adding = true }, leading = { IconBadge(VibeIcons.Plus) }) {
                VibeText("Add a number", rowText)
            }
        }

        blockedNumbers.forEach { entry ->
            // CSS content-box: 72 content + 1 dp bottom border = 73 dp.
            ListRow(
                height = 72.dp + divider,
                leading = { PhoneFormIconSlot(VibeIcons.Ban) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.Close,
                        contentDescription = "Unblock ${entry.number}",
                        onClick = { onUnblockNumber(entry) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                VibeText(entry.number, vibeTextStyle(19.sp, tabularNumbers = true))
            }
        }
        if (blockedNumbers.isEmpty()) {
            VibeText(
                text = "No blocked numbers",
                style = vibeTextStyle(15.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
        VibeText(
            text = "You won\u2019t get calls or texts from blocked numbers. They aren\u2019t told they\u2019re blocked.",
            style = vibeTextStyle(13.sp, lineHeight = 18.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

internal fun formatBlockedSummary(count: Int, blockUnknown: Boolean): String {
    val countPart = if (count == 1) "1 number" else "$count numbers"
    val unknownPart = if (blockUnknown) "unknown callers blocked" else "unknown callers allowed"
    return "$countPart \u00B7 $unknownPart"
}
