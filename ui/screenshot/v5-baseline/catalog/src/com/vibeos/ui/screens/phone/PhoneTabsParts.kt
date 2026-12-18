package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/** The four sections of Phone, in tab order. */
private val PhoneTabsSections = listOf(
    "Favorites" to Route.PhoneFavorites,
    "Recents" to Route.PhoneRecents,
    "Contacts" to Route.PhoneContacts,
    "Voicemail" to Route.PhoneVoicemail,
)

/** The contacts that search and the dialpad look numbers up in: name and mobile number. */
internal val PhoneTabsPeople = listOf(
    "Alex" to "+1 555 0117",
    "Ben" to "+1 555 0123",
    "Jonas" to "+1 555 0131",
    "Leo" to "+1 555 0148",
    "Maya" to "+1 555 0156",
    "Mom" to "+1 555 0142",
    "Nina" to "+1 555 0163",
    "Omar" to "+1 555 0170",
    "Priya" to "+1 555 0175",
    "Rosa" to "+1 555 0182",
    "Sam" to "+1 555 0189",
    "Tom" to "+1 555 0194",
)

/** The twelve dial keys, row by row: the digit and the letters printed under it. */
internal val PhoneTabsDialKeys = listOf(
    "1" to "", "2" to "ABC", "3" to "DEF",
    "4" to "GHI", "5" to "JKL", "6" to "MNO",
    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
    "*" to "", "0" to "+", "#" to "",
)

/** The letter in a caller's badge: the first letter of the name, "#" for a bare number. */
internal fun phoneTabsInitial(name: String): String = if (name.startsWith("+")) "#" else name.take(1)

/**
 * Frame of the four Phone sections: the "Phone" header (Home, Search, Call settings), the list
 * (room for the bar and the dialpad button), the floating dialpad button and the section tabs.
 */
@Composable
internal fun PhoneTabsScreen(
    nav: Navigator,
    current: Route,
    content: @Composable ColumnScope.() -> Unit,
) {
    val d = VibeTheme.dimens
    ListScreen(
        header = {
            ScreenHeader(title = "Phone", nav = HeaderNav.home { nav.back(Route.Home) }) {
                CircleIconButton(VibeIcons.Search, "Search contacts and numbers", { nav.go(Route.PhoneSearch) })
                CircleIconButton(VibeIcons.MoreVertical, "Call settings", { nav.go(Route.PhoneSettings) })
            }
        },
        bottomPadding = 210.dp,
        overlay = {
            BottomFloating {
                BottomBar(Modifier.semantics { contentDescription = "Phone sections" }) {
                    SegmentedTabs(
                        items = PhoneTabsSections.map { it.first },
                        selectedIndex = PhoneTabsSections.indexOfFirst { it.second == current },
                        onSelect = { i ->
                            val to = PhoneTabsSections[i].second
                            if (to != current) nav.switchTo(to)
                        },
                    )
                }
            }
            FloatingCircleButton(
                icon = VibeIcons.Dialpad,
                contentDescription = "Open dialpad",
                onClick = { nav.go(Route.PhoneDialpad) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = 132.dp),
            )
        },
        content = content,
    )
}

/**
 * Row title followed by the orange "new" dot, 10 apart. [dotLabel] is what talkback says for
 * the dot (the mockups' visually hidden ", new").
 */
@Composable
internal fun PhoneTabsTitleWithDot(
    text: String,
    dot: Boolean,
    modifier: Modifier = Modifier,
    dotLabel: String? = null,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowTitle(text, Modifier.weight(1f, fill = false))
        if (dot) {
            AccentDot(if (dotLabel != null) Modifier.semantics { contentDescription = dotLabel } else Modifier)
        }
    }
}
