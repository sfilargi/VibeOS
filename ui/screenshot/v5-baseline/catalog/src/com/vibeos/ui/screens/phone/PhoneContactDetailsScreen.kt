package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** A round action: [route] null = a button with no destination yet. */
private data class ContactDetailsAction(val icon: ImageVector, val label: String, val route: Route? = null)

private val ContactDetailsActions = listOf(
    ContactDetailsAction(VibeIcons.Phone, "Call", Route.PhoneInCall),
    ContactDetailsAction(VibeIcons.Message, "Text", Route.MsgConversation),
    ContactDetailsAction(VibeIcons.Video, "Video", Route.PhoneVideoCall),
    ContactDetailsAction(VibeIcons.Mail, "Email", Route.MailCompose),
)

private data class ContactDetailsInfo(val value: String, val kind: String, val actions: List<ContactDetailsAction> = emptyList())

private val ContactDetailsInfoRows = listOf(
    ContactDetailsInfo(
        "+1 555 0142", "Mobile",
        listOf(
            ContactDetailsAction(VibeIcons.Video, "Video call Mom", Route.PhoneVideoCall),
            ContactDetailsAction(VibeIcons.Message, "Text Mom", Route.MsgConversation),
        ),
    ),
    ContactDetailsInfo("mom@example.com", "Home", listOf(ContactDetailsAction(VibeIcons.Mail, "Email Mom", Route.MailCompose))),
    ContactDetailsInfo("12 Elm Street", "Home", listOf(ContactDetailsAction(VibeIcons.MapPin, "Directions to 12 Elm Street"))),
    ContactDetailsInfo("March 14", "Birthday"),
)

private val ContactDetailsMore = listOf(
    ContactDetailsAction(VibeIcons.Share, "Share contact"),
    ContactDetailsAction(VibeIcons.Shield, "Add to emergency contacts"),
    ContactDetailsAction(VibeIcons.Clock, "Call history", Route.PhoneRecents),
    ContactDetailsAction(VibeIcons.Ban, "Block numbers"),
    ContactDetailsAction(VibeIcons.Trash, "Delete contact"),
)

/** Phone › Contact details of Mom: actions, contact info, more (mockup PhoneContactDetails). */
@Composable
fun PhoneContactDetailsScreen(nav: Navigator) {
    var fav by rememberSaveable { mutableStateOf(true) }
    val go: (Route?) -> Unit = { route -> route?.let { nav.go(it) } }

    ListScreen(
        header = {
            // No title: the name is printed large under the header.
            ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.PhoneContacts) })) {
                CircleButton(
                    onClick = null,
                    contentDescription = "Favorite",
                    modifier = Modifier.toggleable(value = fav, role = Role.Button, onValueChange = { fav = it }),
                ) {
                    VibeIcon(if (fav) VibeIcons.StarFilled else VibeIcons.Star, 20.dp)
                }
                CircleIconButton(VibeIcons.Pen, "Edit contact", onClick = { nav.go(Route.PhoneEditContact) })
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialBadge("M", size = 112.dp, style = vibeTextStyle(44.sp, FontWeight.ExtraLight, 1.em))
            VibeText("Mom", vibeTextStyle(38.sp, FontWeight.ExtraLight, 46.sp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        ) {
            ContactDetailsActions.forEach { action ->
                PhoneFormActionItem(action.icon, action.label) { go(action.route) }
            }
        }

        SectionLabel("Contact info", top = 20.dp)
        ContactDetailsInfoRows.forEach { info ->
            ListRow(
                height = 72.dp,
                trailing = {
                    info.actions.forEach { action ->
                        CircleIconButton(
                            icon = action.icon,
                            contentDescription = action.label,
                            onClick = { go(action.route) },
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                    }
                },
            ) {
                RowTitle(info.value)
                RowSubtitle(info.kind)
            }
        }

        SectionLabel("More")
        ContactDetailsMore.forEach { action ->
            ListRow(
                title = action.label,
                leading = { IconBadge(action.icon) },
                onClick = { go(action.route) },
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneContactDetailsPreview() = PreviewFrame { PhoneContactDetailsScreen(PreviewNavigator) }
