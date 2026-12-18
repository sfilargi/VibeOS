package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/** A favorite: name and, if the mockup links it, the screen it opens. */
private data class Favorite(val name: String, val opens: Route? = null)

private val Favorites = listOf(
    Favorite("Mom", Route.PhoneContactDetails),
    Favorite("Maya"),
    Favorite("Priya"),
    Favorite("Leo"),
)

/** A frequent contact: name and which number. */
private data class Frequent(val name: String, val number: String)

private val Frequents = listOf(
    Frequent("Jonas", "Mobile"),
    Frequent("Sam", "Mobile"),
    Frequent("Ben", "Work"),
)

/** Favorites grid: three columns. */
private const val GridColumns = 3

/** Phone › Favorites (mockup PhoneFavorites). */
@Composable
fun PhoneFavoritesScreen(nav: Navigator) {
    PhoneTabsScreen(nav, Route.PhoneFavorites) {
        SectionLabel("Favorites", top = 8.dp)
        FavoritesGrid(nav)
        SectionLabel("Frequents", top = 32.dp)
        Frequents.forEach { f ->
            ListRow(
                title = f.name,
                subtitle = f.number,
                height = 72.dp,
                leading = { InitialBadge(f.name.take(1)) },
                trailing = {
                    CircleIconButton(VibeIcons.Message, "Message ${f.name}", {}, size = 44.dp, iconSize = 18.dp)
                    CircleIconButton(VibeIcons.Phone, "Call ${f.name}", { nav.go(Route.PhoneInCall) }, size = 44.dp, iconSize = 18.dp)
                },
            )
        }
    }
}

/** The favorites followed by the dashed "Add" tile, three to a row, 24 between rows. */
@Composable
private fun FavoritesGrid(nav: Navigator) {
    val tiles = Favorites.size + 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        (0 until tiles).chunked(GridColumns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { i ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        val favorite = Favorites.getOrNull(i)
                        if (favorite != null) {
                            FavoriteTile(favorite, onClick = favorite.opens?.let { r -> { nav.go(r) } } ?: {})
                        } else {
                            AddTile()
                        }
                    }
                }
                repeat(GridColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FavoriteTile(favorite: Favorite, onClick: () -> Unit) {
    Column(
        modifier = Modifier.vibeClickable(onClick, label = favorite.name),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InitialBadge(favorite.name.take(1), size = 80.dp)
        VibeText(favorite.name, VibeTheme.type.bodySmall)
    }
}

@Composable
private fun AddTile() {
    Column(
        modifier = Modifier.vibeClickable(onClick = {}),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(80.dp).dashedCircleOutline(), contentAlignment = Alignment.Center) {
            VibeIcon(VibeIcons.Plus, 26.dp)
        }
        VibeText("Add", VibeTheme.type.bodySmall, alpha = VibeAlpha.Muted)
    }
}

@VibeScreenPreview
@Composable
private fun PhoneFavoritesPreview() = PreviewFrame { PhoneFavoritesScreen(PreviewNavigator) }
