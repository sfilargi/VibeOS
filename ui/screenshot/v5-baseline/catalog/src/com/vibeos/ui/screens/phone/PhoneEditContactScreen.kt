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

/** Mom's saved details, by [PhoneFormContactFields] key. */
private val EditContactInitial = mapOf(
    "first" to "Mom",
    "phone" to "+1 555 0142",
    "email" to "mom@example.com",
    "address" to "12 Elm Street",
    "birthday" to "March 14",
)

/** Phone › Edit contact (Mom), editable form (mockup PhoneEditContact). */
@Composable
fun PhoneEditContactScreen(nav: Navigator) {
    val values = rememberPhoneFormContact(EditContactInitial)

    ListScreen(
        header = {
            ScreenHeader(
                title = "Edit contact",
                nav = HeaderNav.close({ nav.back(Route.PhoneContactDetails) }, label = "Cancel"),
            ) {
                PillButton("Save", onClick = { nav.back(Route.PhoneContactDetails) }, filled = true)
            }
        },
    ) {
        PhoneFormContactEditor(values, pictureLabel = "Change picture", dashedPhoto = false)
    }
}

@VibeScreenPreview
@Composable
private fun PhoneEditContactPreview() = PreviewFrame { PhoneEditContactScreen(PreviewNavigator) }
