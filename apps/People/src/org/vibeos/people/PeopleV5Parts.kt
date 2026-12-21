/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Shared VibeOS v5 building blocks for VibePeople, ported from the v5 handover
 * (`PhoneFormParts.kt`, `PhoneTabsParts.kt`) with exact CSS border-box / content-box
 * insets using [cssBorderInset] (`4 px` at 3x for `1.5 dp`).
 */

/** Letter shown inside a contact initial badge ("#" for blank or numeric names). */
internal fun personInitial(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "#"
    val first = trimmed.first()
    return if (first == '+' || first in '0'..'9') "#" else first.uppercase()
}

/**
 * Local variant of `SegmentedTabs` using `cssBorderInset() + 4.5.dp` (`4 px + 13.5 px` at 3x)
 * and Blink's Inter normal line height for 15 sp tab labels (CSS `border: 1.5px; padding: 4.5px;
 * box-sizing: border-box` in `PhoneContacts.dc.html:55`).
 * Listed for `v5-design` follow-up.
 */
@Composable
internal fun RowScope.PeopleSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(30.dp)
    val colors = VibeTheme.colors
    val inset = cssBorderInset() + 4.5.dp
    val textStyle = VibeTheme.type.bodySmall.copy(lineHeight = interNormalLineHeight(15.sp))
    Row(
        modifier = modifier
            .weight(1f)
            .height(60.dp)
            .vibeOutline(shape)
            .padding(inset),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val pill = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(pill)
                    .then(if (selected) Modifier.background(colors.content) else Modifier)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                VibeTextLine(label, textStyle, color = if (selected) colors.onContent else colors.content)
            }
        }
    }
}

/**
 * Local variant of `UnderlineTextField` matching CSS `<input style="height: H; border-bottom: 1.5px solid ...">`
 * with snapped [cssBorderInset] (`4 px` at 3x) so 8 stacked fields in Edit/New contact do not
 * accumulate `+8 px` vertical drift (`PhoneEditContact.dc.html:29`, `MomDetails.dc.html:34`).
 * Listed for `v5-design` follow-up.
 */
@Composable
internal fun PeopleUnderlineInput(
    state: TextFieldState,
    label: String,
    height: Dp,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    onEscape: (() -> Unit)? = null,
    onFocusLost: (() -> Unit)? = null,
    accent: Boolean = false,
    autoFocus: Boolean = false,
) {
    val colors = VibeTheme.colors
    val borderWidth = cssBorderInset()
    val interaction = remember { MutableInteractionSource() }
    val interactionFocused by interaction.collectIsFocusedAsState()
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
    VibeTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier
            .fillMaxWidth()
            .height(height + borderWidth)
            .bottomDivider(
                color = if (accent || focused || interactionFocused) colors.accent else colors.content,
                width = borderWidth,
            )
            .padding(bottom = borderWidth)
            .focusRequester(focusRequester)
            .onFocusChanged {
                if (focused && !it.isFocused) onFocusLost?.invoke()
                focused = it.isFocused
            }
            .onPreviewKeyEvent {
                if (onEscape != null && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    onEscape()
                    true
                } else {
                    false
                }
            },
        style = vibeTextStyle(19.sp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
        interactionSource = interaction,
        contentDescription = label,
    )
}

/** Round action under a contact's name: 56 dp outlined circle, 22 dp icon, 13 sp label, 72 dp wide. */
@Composable
internal fun PeopleActionItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(72.dp)
            .vibeClickable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .vibeOutline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(icon, 22.dp)
        }
        VibeText(label, VibeTheme.type.meta)
    }
}

/** Type cycling sequences for the contact editor pills. */
private val PhoneKinds = listOf("Mobile", "Home", "Work", "Main", "Other")
private val EmailKinds = listOf("Home", "Work", "Other")
private val AddressKinds = listOf("Home", "Work", "Other")

private fun nextKind(current: String, options: List<String>): String {
    val idx = options.indexOfFirst { it.equals(current, ignoreCase = true) }
    return options[(idx + 1) % options.size]
}

/** Mutable holder for the contact form fields (preserves existing Data IDs for in-place updates). */
internal class EditableEntry(
    val id: Long,
    val isPrimary: Boolean,
    val valueState: TextFieldState,
    initialKind: String,
) {
    var kind by mutableStateOf(initialKind)
}

internal class ContactEditorState(
    val personId: Long?,
    val rawContactId: Long?,
    val originalName: String?,
    val firstName: TextFieldState,
    val lastName: TextFieldState,
    val company: TextFieldState,
    val phones: androidx.compose.runtime.snapshots.SnapshotStateList<EditableEntry>,
    val emails: androidx.compose.runtime.snapshots.SnapshotStateList<EditableEntry>,
    val addresses: androidx.compose.runtime.snapshots.SnapshotStateList<EditableEntry>,
    val birthday: TextFieldState,
    val notes: TextFieldState,
) {
    fun toDraft(): PersonDraft {
        val first = firstName.text.toString().trim()
        val last = lastName.text.toString().trim()
        val fullName = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
        return PersonDraft(
            personId = personId,
            rawContactId = rawContactId,
            originalName = originalName,
            name = fullName,
            firstName = first,
            lastName = last,
            company = company.text.toString().trim(),
            birthday = birthday.text.toString().trim(),
            phones = phones.map {
                LabeledValue(
                    id = it.id,
                    value = it.valueState.text.toString(),
                    kind = it.kind,
                    isPrimary = it.isPrimary,
                )
            },
            emails = emails.map {
                LabeledValue(
                    id = it.id,
                    value = it.valueState.text.toString(),
                    kind = it.kind,
                )
            },
            addresses = addresses.map {
                LabeledValue(
                    id = it.id,
                    value = it.valueState.text.toString(),
                    kind = it.kind,
                )
            },
            note = notes.text.toString(),
        )
    }

    fun addPhone() {
        phones.add(EditableEntry(id = 0L, isPrimary = false, valueState = TextFieldState(""), initialKind = "Mobile"))
    }

    fun addEmail() {
        emails.add(EditableEntry(id = 0L, isPrimary = false, valueState = TextFieldState(""), initialKind = "Home"))
    }
}

@Composable
internal fun rememberContactEditorState(draft: PersonDraft): ContactEditorState {
    val firstState = rememberTextFieldState(draft.firstName)
    val lastState = rememberTextFieldState(draft.lastName)
    val companyState = rememberTextFieldState(draft.company)
    val birthdayState = rememberTextFieldState(draft.birthday)
    val notesState = rememberTextFieldState(draft.note)

    return remember(draft.personId, draft.rawContactId, draft.originalName) {
        val phoneEntries = (draft.phones.ifEmpty { listOf(LabeledValue(value = "", kind = "Mobile")) })
            .map {
                EditableEntry(
                    id = it.id,
                    isPrimary = it.isPrimary,
                    valueState = TextFieldState(it.value),
                    initialKind = it.kind.ifBlank { "Mobile" },
                )
            }
        val emailEntries = (draft.emails.ifEmpty { listOf(LabeledValue(value = "", kind = "Home")) })
            .map {
                EditableEntry(
                    id = it.id,
                    isPrimary = false,
                    valueState = TextFieldState(it.value),
                    initialKind = it.kind.ifBlank { "Home" },
                )
            }
        val addressEntries = (draft.addresses.ifEmpty { listOf(LabeledValue(value = "", kind = "Home")) })
            .map {
                EditableEntry(
                    id = it.id,
                    isPrimary = false,
                    valueState = TextFieldState(it.value),
                    initialKind = it.kind.ifBlank { "Home" },
                )
            }
        ContactEditorState(
            personId = draft.personId,
            rawContactId = draft.rawContactId,
            originalName = draft.originalName,
            firstName = firstState,
            lastName = lastState,
            company = companyState,
            phones = mutableStateListOf<EditableEntry>().apply { addAll(phoneEntries) },
            emails = mutableStateListOf<EditableEntry>().apply { addAll(emailEntries) },
            addresses = mutableStateListOf<EditableEntry>().apply { addAll(addressEntries) },
            birthday = birthdayState,
            notes = notesState,
        )
    }
}

/**
 * Contact editor body matching `PhoneEditContact.dc.html` and `PhoneNewContact.dc.html`:
 * 96 dp photo circle (initial or add-person glyph), underlined picture button, the 8 core
 * underline fields (with cycleable type pills and support for dynamically added phone/email rows),
 * and the 3 "Add ..." rows.
 */
@Composable
internal fun PeopleContactFormBody(
    editor: ContactEditorState,
    pictureLabel: String,
    dashedPhoto: Boolean,
    statusMessage: String? = null,
    onPictureClick: () -> Unit = {},
    onMoreFieldsClick: () -> Unit = {},
) {
    val first = editor.firstName.text.toString().trim()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .then(
                    if (dashedPhoto) {
                        Modifier.dashedCircleOutline(width = cssBorderInset())
                    } else {
                        Modifier.vibeOutline(CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (first.isNotEmpty()) {
                VibeText(first.first().uppercase(), vibeTextStyle(38.sp, FontWeight.ExtraLight))
            } else {
                VibeIcon(VibeIcons.UserPlus, 30.dp)
            }
        }
        Box(
            modifier = Modifier
                .height(36.dp)
                .vibeClickable(onClick = onPictureClick)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            VibeText(pictureLabel, vibeTextStyle(15.sp).copy(textDecoration = TextDecoration.Underline))
        }
    }

    if (!statusMessage.isNullOrBlank()) {
        VibeText(
            text = statusMessage,
            style = vibeTextStyle(14.sp, lineHeight = 18.sp),
            color = VibeTheme.colors.accent,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }

    ContactFormFieldRow(
        label = "First name",
        state = editor.firstName,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Next,
    )
    ContactFormFieldRow(
        label = "Last name",
        state = editor.lastName,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Next,
    )
    ContactFormFieldRow(
        label = "Company",
        state = editor.company,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Next,
    )
    editor.phones.forEach { entry ->
        ContactFormFieldRow(
            label = "Phone",
            state = entry.valueState,
            keyboardType = KeyboardType.Phone,
            imeAction = ImeAction.Next,
            tag = entry.kind,
            onTagClick = { entry.kind = nextKind(entry.kind, PhoneKinds) },
        )
    }
    editor.emails.forEach { entry ->
        ContactFormFieldRow(
            label = "Email",
            state = entry.valueState,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
            tag = entry.kind,
            onTagClick = { entry.kind = nextKind(entry.kind, EmailKinds) },
        )
    }
    editor.addresses.forEach { entry ->
        ContactFormFieldRow(
            label = "Address",
            state = entry.valueState,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            tag = entry.kind,
            onTagClick = { entry.kind = nextKind(entry.kind, AddressKinds) },
        )
    }
    ContactFormFieldRow(
        label = "Birthday",
        state = editor.birthday,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Next,
    )
    ContactFormFieldRow(
        label = "Notes",
        state = editor.notes,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Done,
    )

    ListRow(
        title = "Add phone",
        height = 72.dp,
        leading = { IconBadge(VibeIcons.Plus) },
        onClick = { editor.addPhone() },
    )
    ListRow(
        title = "Add email",
        height = 72.dp,
        leading = { IconBadge(VibeIcons.Plus) },
        onClick = { editor.addEmail() },
    )
    ListRow(
        title = "More fields",
        subtitle = "Nickname, website, relationship, label",
        height = 72.dp,
        leading = { IconBadge(VibeIcons.Plus) },
        onClick = onMoreFieldsClick,
    )
}

@Composable
private fun ContactFormFieldRow(
    label: String,
    state: TextFieldState,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    tag: String? = null,
    onTagClick: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText(label, vibeTextStyle(13.sp, lineHeight = 18.sp), alpha = VibeAlpha.Muted)
            PeopleUnderlineInput(
                state = state,
                label = label,
                height = 34.dp,
                keyboardType = keyboardType,
                imeAction = imeAction,
            )
        }
        if (tag != null) {
            PillButton(
                text = tag,
                onClick = onTagClick,
                height = 36.dp,
                contentPadding = PaddingValues(horizontal = 14.dp),
                textStyle = vibeTextStyle(14.sp),
                contentDescription = "$label type, $tag",
            )
        }
    }
}
