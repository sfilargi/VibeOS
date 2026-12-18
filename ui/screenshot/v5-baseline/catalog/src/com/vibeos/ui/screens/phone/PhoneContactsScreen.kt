package com.vibeos.ui.screens.phone

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** A contact: name and, if the mockup links it, the screen it opens. */
private data class Contact(val name: String, val opens: Route? = null)

private val Contacts = listOf(
    Contact("Alex"),
    Contact("Ben"),
    Contact("Jonas"),
    Contact("Leo"),
    Contact("Maya"),
    Contact("Mom", Route.PhoneContactDetails),
    Contact("Nina"),
    Contact("Omar"),
    Contact("Priya"),
    Contact("Rosa"),
    Contact("Sam"),
    Contact("Tom"),
)

/** Phone › Contacts (mockup PhoneContacts). */
@Composable
fun PhoneContactsScreen(nav: Navigator) {
    PhoneTabsScreen(nav, Route.PhoneContacts) {
        ListRow(
            title = "Create new contact",
            height = 72.dp,
            leading = { IconBadge(VibeIcons.UserPlus) },
            onClick = { nav.go(Route.PhoneNewContact) },
        )
        Contacts.groupBy { it.name.take(1) }.forEach { (letter, contacts) ->
            SectionLabel(letter, top = 20.dp)
            contacts.forEach { c ->
                ListRow(
                    title = c.name,
                    subtitle = "Mobile",
                    height = 72.dp,
                    modifier = Modifier.semantics { contentDescription = "${c.name}, mobile" },
                    leading = { InitialBadge(c.name.take(1)) },
                    onClick = c.opens?.let { r -> { nav.go(r) } } ?: {},
                )
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneContactsPreview() = PreviewFrame { PhoneContactsScreen(PreviewNavigator) }
