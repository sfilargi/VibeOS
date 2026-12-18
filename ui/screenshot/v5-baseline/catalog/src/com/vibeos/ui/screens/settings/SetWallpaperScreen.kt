package com.vibeos.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibePalette
import com.vibeos.ui.theme.VibeTheme

/**
 * An accent colour the user can pick. These are content (the choices on offer), not theme
 * inks, so they are listed here as the mockup's script gives them.
 */
private data class WallpaperSwatch(val name: String, val color: Color)

private val wallpaperSwatches = listOf(
    WallpaperSwatch("Cream", VibePalette.Cream),
    WallpaperSwatch("Sand", Color(0xFFE2CFAE)),
    WallpaperSwatch("Clay", Color(0xFFC9A27E)),
    WallpaperSwatch("Stone", Color(0xFFB8B4AA)),
    WallpaperSwatch("Paper", Color(0xFFFFFFFF)),
)

/** Settings › Wallpaper and style (mockup SetWallpaper). */
@Composable
fun SetWallpaperScreen(nav: Navigator) {
    var themed by rememberSaveable { mutableStateOf(true) }
    var swipeUnlock by rememberSaveable { mutableStateOf(true) }
    var picked by rememberSaveable { mutableIntStateOf(0) }

    ListScreen(
        header = {
            ScreenHeader(title = "Wallpaper and style", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SettingsAEntryRow(SettingsAEntry(VibeIcons.Image, "Change wallpaper", "Solid black"), nav)

        SectionLabel("Color", top = 24.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 16.dp)
                .semantics { contentDescription = "Accent colors" }
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            wallpaperSwatches.forEachIndexed { i, swatch ->
                SwatchButton(swatch, selected = i == picked, onPick = { picked = i })
            }
        }

        SwitchRow(
            title = "Themed icons",
            subtitle = "Draw app icons as outlines",
            checked = themed,
            onCheckedChange = { themed = it },
        )
        SettingsAValueRow("App grid", "4 × 4")
        SettingsAValueRow("Lock screen clock", "Large, thin")
        SettingsAEntryRow(SettingsAEntry(VibeIcons.Flashlight, "Lock screen shortcuts", "Torch and camera"), nav)
        SwitchRow(
            title = "Swipe to unlock",
            subtitle = "Use the unlock slider when there’s no PIN",
            checked = swipeUnlock,
            onCheckedChange = { swipeUnlock = it },
        )
    }
}

/**
 * One colour choice: 56 outlined ring, 4 inside it the colour disc; the chosen one carries the
 * 10 orange dot with a 2 black ring around it.
 */
@Composable
private fun SwatchButton(swatch: WallpaperSwatch, selected: Boolean, onPick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .vibeOutline(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = swatch.name }
            .padding(VibeTheme.dimens.outline + 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(swatch.color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(VibeTheme.colors.background, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AccentDot(size = 10.dp)
                }
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun SetWallpaperPreview() = PreviewFrame { SetWallpaperScreen(PreviewNavigator) }
