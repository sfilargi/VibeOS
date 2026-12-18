package com.vibeos.ui.screens.earlier

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** What the round button beside a filled-in field does. [aboutValue]: named by the value, not the person. */
private enum class FieldAction(val icon: ImageVector, val verb: String, val aboutValue: Boolean = false) {
    Call(VibeIcons.Phone, "Call"),
    Email(VibeIcons.Mail, "Email"),
    Directions(VibeIcons.MapPin, "Directions to", aboutValue = true),
}

private data class ContactField(
    val label: String,
    val initial: String,
    val keyboard: KeyboardType = KeyboardType.Text,
    val action: FieldAction? = null,
)

/** Name first: the header shows it. */
private val ContactFields = listOf(
    ContactField("Name", "Mom"),
    ContactField("Mobile", "+1 555 0142", KeyboardType.Phone, FieldAction.Call),
    ContactField("Work", "", KeyboardType.Phone, FieldAction.Call),
    ContactField("Email", "mom@example.com", KeyboardType.Email, FieldAction.Email),
    ContactField("Address", "12 Elm Street", action = FieldAction.Directions),
    ContactField("Birthday", "March 14"),
)

/** Field label: 13 / 18, 300 (Muted). */
private val FieldLabelStyle = vibeTextStyle(13.sp, FontWeight.Light, 18.sp)

/** An empty field's "Add …" prompt (opacity .45). */
private const val EmptyValueAlpha = 0.45f

/** The input line: 30 tall plus its 1.5 bottom border (content-box input). */
private val InputHeight = 30.dp

/** Mom – contact details, each field edited in place (mockup MomDetails). */
@Composable
fun MomDetailsScreen(nav: Navigator) {
    // One state per field (the list never changes size, so each keeps its place).
    val values = ContactFields.map { rememberTextFieldState(it.initial) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var favorite by rememberSaveable { mutableStateOf(true) }
    val name = values[0].text.toString()

    ListScreen(
        header = { ScreenHeader(name.ifEmpty { "Contact" }, HeaderNav.back({ nav.back(Route.Mom) })) },
        // The fields at the top, "Delete contact" at the bottom with at least 48 above it.
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            ContactFields.forEachIndexed { index, field ->
                FieldRow(
                    field = field,
                    state = values[index],
                    contactName = name,
                    editing = editing == index,
                    onEdit = { editing = index },
                    onDone = { if (editing == index) editing = null },
                )
            }
            SwitchRow(
                title = "Favorite",
                subtitle = if (favorite) "Shown in Favorites" else "Not in Favorites",
                checked = favorite,
                onCheckedChange = { favorite = it },
            )
        }
        ListRow(
            modifier = Modifier.padding(top = 48.dp),
            height = 64.dp,
            onClick = {},
            trailing = { IconBadge(VibeIcons.Trash) },
        ) {
            RowTitle("Delete contact", style = vibeTextStyle(19.sp, FontWeight.Light))
        }
    }
}

/** 76 row: label over value (tap to edit), and Call / Email / Directions when it has a value. */
@Composable
private fun FieldRow(
    field: ContactField,
    state: TextFieldState,
    contactName: String,
    editing: Boolean,
    onEdit: () -> Unit,
    onDone: () -> Unit,
) {
    val value = state.text.toString()
    val action = field.action?.takeIf { value.isNotEmpty() && !editing }
    ListRow(
        height = 76.dp,
        trailing = if (action != null) {
            {
                CircleIconButton(
                    icon = action.icon,
                    contentDescription = "${action.verb} ${if (action.aboutValue) value else contactName}",
                    onClick = {},
                    size = 44.dp,
                    iconSize = 18.dp,
                )
            }
        } else {
            null
        },
    ) {
        if (editing) {
            FieldEditor(field, state, onDone)
        } else {
            FieldReader(field, value, onEdit)
        }
    }
}

@Composable
private fun FieldReader(field: ContactField, value: String, onEdit: () -> Unit) {
    val prompt = "Add " + field.label.lowercase()
    val editLabel = "Edit " + field.label.lowercase() + if (value.isNotEmpty()) ", $value" else ""
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .vibeClickable(onEdit)
            .clearAndSetSemantics { contentDescription = editLabel },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        VibeText(field.label, FieldLabelStyle, alpha = VibeAlpha.Muted)
        VibeTextLine(
            text = value.ifEmpty { prompt },
            style = VibeTheme.type.body,
            alpha = if (value.isNotEmpty()) 1f else EmptyValueAlpha,
        )
    }
}

/** Label over an input with a 1.5 underline, orange while focused; leaving it ends editing. */
@Composable
private fun FieldEditor(field: ContactField, state: TextFieldState, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        VibeText(field.label, FieldLabelStyle, alpha = VibeAlpha.Muted)
        UnderlineTextField(
            state = state,
            placeholder = "Add " + field.label.lowercase(),
            height = InputHeight,
            modifier = Modifier
                .focusRequester(focus)
                .onFocusChanged {
                    if (focused && !it.isFocused) onDone()
                    focused = it.isFocused
                }
                .onKeyEvent {
                    if (it.key == Key.Escape) {
                        onDone(); true
                    } else {
                        false
                    }
                },
            keyboardOptions = KeyboardOptions(keyboardType = field.keyboard, imeAction = ImeAction.Done),
            onKeyboardAction = { onDone() },
            contentDescription = field.label,
        )
    }
}

@VibeScreenPreview
@Composable
private fun MomDetailsPreview() = PreviewFrame { MomDetailsScreen(PreviewNavigator) }
