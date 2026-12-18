package com.vibeos.ui.screens.phone

import androidx.compose.runtime.Composable
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Phone › New contact, empty form (mockup PhoneNewContact). */
@Composable
fun PhoneNewContactScreen(nav: Navigator) {
    val values = rememberPhoneFormContact(emptyMap())

    ListScreen(
        header = {
            ScreenHeader(
                title = "New contact",
                nav = HeaderNav.close({ nav.back(Route.PhoneContacts) }, label = "Cancel"),
            ) {
                PillButton("Save", onClick = { nav.back(Route.PhoneContacts) }, filled = true)
            }
        },
    ) {
        PhoneFormContactEditor(values, pictureLabel = "Add picture", dashedPhoto = true)
    }
}

@VibeScreenPreview
@Composable
private fun PhoneNewContactPreview() = PreviewFrame { PhoneNewContactScreen(PreviewNavigator) }
