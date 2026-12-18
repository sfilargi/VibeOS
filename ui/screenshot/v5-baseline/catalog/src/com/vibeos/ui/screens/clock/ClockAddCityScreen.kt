package com.vibeos.ui.screens.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val AllCities = listOf(
    "Amsterdam" to "Netherlands · GMT+1",
    "Athens" to "Greece · GMT+2",
    "Auckland" to "New Zealand · GMT+13",
    "Berlin" to "Germany · GMT+1",
    "Buenos Aires" to "Argentina · GMT−3",
    "Cairo" to "Egypt · GMT+2",
    "Chicago" to "United States · GMT−6",
    "Dubai" to "United Arab Emirates · GMT+4",
    "Hong Kong" to "China · GMT+8",
    "Lisbon" to "Portugal · GMT",
    "London" to "United Kingdom · GMT",
    "Mexico City" to "Mexico · GMT−6",
    "Mumbai" to "India · GMT+5:30",
    "New York" to "United States · GMT−5",
    "Paris" to "France · GMT+1",
    "Seoul" to "South Korea · GMT+9",
    "Sydney" to "Australia · GMT+11",
    "Thessaloniki" to "Greece · GMT+2",
    "Tokyo" to "Japan · GMT+9",
    "Toronto" to "Canada · GMT−5",
)

private val EmptyStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)

/** Clock › Add city: search and pick the world-clock cities (mockup ClockAddCity). */
@Composable
fun ClockAddCityScreen(nav: Navigator) {
    val query = rememberTextFieldState()
    var added by rememberSaveable { mutableStateOf(listOf("Athens", "London", "New York", "Tokyo")) }

    val q = query.text.toString().trim().lowercase()
    val list = AllCities
        .filter { (city, zone) -> q.isEmpty() || city.lowercase().contains(q) || zone.lowercase().contains(q) }
        .take(12)

    ListScreen(
        header = {
            SearchHeader(
                query = query,
                onBack = { nav.back(Route.ClockWorld) },
            )
        },
    ) {
        list.forEach { (city, zone) ->
            val picked = city in added
            ListRow(
                modifier = Modifier.semantics { contentDescription = (if (picked) "Remove " else "Add ") + city },
                height = 72.dp,
                onClick = { added = if (picked) added - city else added + city },
                trailing = {
                    Box(Modifier.size(26.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
                        if (picked) AccentDot(size = 10.dp)
                    }
                },
            ) {
                VibeText(city, ClockNameStyle)
                VibeText(zone, ClockCaptionStyle, alpha = VibeAlpha.Muted)
            }
        }
        if (list.isEmpty()) {
            VibeText("No cities match", EmptyStyle, alpha = VibeAlpha.Muted, modifier = Modifier.padding(top = 24.dp))
        }
    }
}

/**
 * Header with the search field in place of the title (S143: 12 between Back and the field).
 * The field: 48 tall outlined pill, 18 / 4 padding, search icon, input, 40 round clear button.
 */
@Composable
private fun SearchHeader(query: TextFieldState, onBack: () -> Unit) {
    val d = VibeTheme.dimens
    val colors = VibeTheme.colors
    val nav = HeaderNav.back(onBack)
    val field = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo()
            .background(colors.background)
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(nav.icon, nav.contentDescription, nav.onClick)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .vibeOutline(field)
                .padding(start = 18.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            VibeTextField(
                state = query,
                placeholder = "Search for a city",
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = { query.clearText() },
                size = 40.dp,
                iconSize = 18.dp,
                outlined = false,
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun ClockAddCityPreview() = PreviewFrame { ClockAddCityScreen(PreviewNavigator) }
