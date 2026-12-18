package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/*
 * Pieces shared by several phone screens: the text input (contact form, quick responses,
 * blocked numbers), the contact editor (edit / new contact), the round action under a
 * contact's name (call details, contact details) and the bare 44 icon slot.
 */

/** A list of strings that survives configuration changes and process death. */
@Composable
internal fun rememberPhoneFormStrings(initial: List<String>): SnapshotStateList<String> =
    rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { initial.toMutableStateList() }

/**
 * The mockups' text input: 19 sp Light cream text on black, a 1.5 underline below the
 * [height] tall text box (CSS content-box: the line adds to the height). The line is cream and
 * turns orange while the field has focus; [accent] keeps it orange (fields that only exist
 * while editing). [placeholder] is drawn at 0.5. Cream cursor.
 */
@Composable
internal fun PhoneFormInput(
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
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
    UnderlineTextField(
        state = state,
        placeholder = placeholder,
        height = height,
        modifier = modifier
            .focusRequester(focusRequester)
            .onFocusChanged {
                if (focused && !it.isFocused) onFocusLost?.invoke()
                focused = it.isFocused
            }
            .onPreviewKeyEvent {
                if (onEscape != null && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    onEscape(); true
                } else {
                    false
                }
            },
        style = vibeTextStyle(19.sp),
        accent = accent,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
        contentDescription = label,
    )
}

/** One field of the contact form: [key] in the saved values, its label, keyboard and type tag. */
internal data class PhoneFormField(
    val key: String,
    val label: String,
    val keyboardType: KeyboardType = KeyboardType.Text,
    val tag: String? = null,
)

/** The eight fields of the edit / new contact form, in order. */
internal val PhoneFormContactFields = listOf(
    PhoneFormField("first", "First name"),
    PhoneFormField("last", "Last name"),
    PhoneFormField("company", "Company"),
    PhoneFormField("phone", "Phone", KeyboardType.Phone, "Mobile"),
    PhoneFormField("email", "Email", KeyboardType.Email, "Home"),
    PhoneFormField("address", "Address", KeyboardType.Text, "Home"),
    PhoneFormField("birthday", "Birthday"),
    PhoneFormField("notes", "Notes"),
)

/** One saved state per field of [PhoneFormContactFields], filled from [initial] (by field key). */
@Composable
internal fun rememberPhoneFormContact(initial: Map<String, String>): List<TextFieldState> =
    PhoneFormContactFields.map { rememberTextFieldState(initial[it.key].orEmpty()) }

private data class PhoneFormAddRow(val title: String, val subtitle: String? = null)

private val PhoneFormAddRows = listOf(
    PhoneFormAddRow("Add phone"),
    PhoneFormAddRow("Add email"),
    PhoneFormAddRow("More fields", "Nickname, website, relationship, label"),
)

/**
 * The contact editor under the header: photo circle (initial of the first name, or the
 * add-person glyph when it is empty) with its picture link, the eight fields, and the
 * "Add …" rows. [dashedPhoto]: the new-contact circle is dashed.
 */
@Composable
internal fun PhoneFormContactEditor(
    values: List<TextFieldState>,
    pictureLabel: String,
    dashedPhoto: Boolean,
) {
    val first = values[0].text.toString().trim()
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
                .then(if (dashedPhoto) Modifier.dashedCircleOutline() else Modifier.vibeOutline(CircleShape)),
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
                .vibeClickable(onClick = {})
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            VibeText(pictureLabel, vibeTextStyle(15.sp).copy(textDecoration = TextDecoration.Underline))
        }
    }

    val last = PhoneFormContactFields.lastIndex
    PhoneFormContactFields.forEachIndexed { i, field ->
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
                VibeText(field.label, vibeTextStyle(13.sp, lineHeight = 18.sp), alpha = VibeAlpha.Muted)
                PhoneFormInput(
                    state = values[i],
                    label = field.label,
                    height = 34.dp,
                    keyboardType = field.keyboardType,
                    imeAction = if (i < last) ImeAction.Next else ImeAction.Done,
                )
            }
            field.tag?.let { tag ->
                PillButton(
                    text = tag,
                    onClick = {},
                    height = 36.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    textStyle = vibeTextStyle(14.sp),
                    contentDescription = "${field.label} type, $tag",
                )
            }
        }
    }

    PhoneFormAddRows.forEach { row ->
        ListRow(
            title = row.title,
            subtitle = row.subtitle,
            height = 72.dp,
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = {},
        )
    }
}

/** Round action under a contact's name: 56 outlined circle with a 22 icon, 13 sp label, 72 wide. */
@Composable
internal fun PhoneFormActionItem(icon: ImageVector, label: String, onClick: () -> Unit) {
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

/** Bare 44 slot with a 20 icon at 0.8, leading a row that is not a control (history, blocked). */
@Composable
internal fun PhoneFormIconSlot(icon: ImageVector) {
    Box(Modifier.size(VibeTheme.dimens.badge), contentAlignment = Alignment.Center) {
        VibeIcon(icon, 20.dp, tint = VibeTheme.colors.content.copy(alpha = VibeAlpha.Quiet))
    }
}
