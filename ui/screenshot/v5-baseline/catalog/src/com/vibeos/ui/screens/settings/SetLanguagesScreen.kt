package com.vibeos.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** A system language in order of preference: its own name and region. */
private data class SetLanguagesEntry(val name: String, val region: String)

private val SystemLanguages = listOf(
    SetLanguagesEntry("English", "United States"),
    SetLanguagesEntry("Ελληνικά", "Ελλάδα"),
)

/** Settings › System › Languages (mockup SetLanguages). */
@Composable
fun SetLanguagesScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Languages",
                nav = HeaderNav.back({ nav.back(Route.SetSystem) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("System languages", top = 8.dp)
        SystemLanguages.forEachIndexed { i, language ->
            ListRow(
                title = language.name,
                subtitle = language.region,
                leading = { RankNumber(i + 1) },
                trailing = { DragHandle() },
            )
        }
        ListRow(title = "Add a language", leading = { IconBadge(VibeIcons.Plus) }, onClick = {})
        SettingsBFootnote("Drag a language to change its order. Apps use the first one they support.")

        SectionLabel("Apps")
        ListRow(
            title = "App languages",
            subtitle = "Choose a language for each app",
            leading = { IconBadge(VibeIcons.Grid) },
            onClick = {},
        )

        SectionLabel("Speech")
        ListRow(title = "Voice input", subtitle = "English (US)", leading = { IconBadge(VibeIcons.Mic) }, onClick = {})
        ListRow(title = "Text-to-speech output", subtitle = "Rate 1.0", leading = { IconBadge(VibeIcons.Volume) }, onClick = {})

        SectionLabel("Regional preferences")
        SettingsBValueRow(title = "Temperature", value = "Fahrenheit")
        SettingsBValueRow(title = "First day of week", value = "Sunday")
        SettingsBValueRow(title = "Numbers", value = "1,234.56")
    }
}

/** The language's place in the order: 28 wide, 22 sp ExtraLight, Muted. */
@Composable
private fun RankNumber(rank: Int) {
    VibeText(
        text = rank.toString(),
        style = vibeTextStyle(22.sp, FontWeight.ExtraLight),
        alpha = VibeAlpha.Muted,
        modifier = Modifier.width(28.dp),
    )
}

/** Drag grip: three 18 x 1.5 bars, 4 apart, Muted. */
@Composable
private fun DragHandle() {
    val bar = VibeTheme.colors.content.copy(alpha = VibeAlpha.Muted)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) {
            Box(Modifier.size(width = 18.dp, height = 1.5.dp).background(bar))
        }
    }
}

@VibeScreenPreview
@Composable
private fun SetLanguagesPreview() = PreviewFrame { SetLanguagesScreen(PreviewNavigator) }
