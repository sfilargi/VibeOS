package com.vibeos.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/** One day of the screen-time chart: bar height from the mockup; null = a day still to come. */
private data class SetWellbeingDay(val label: String, val barHeight: Dp?, val today: Boolean = false)

private val Week = listOf(
    SetWellbeingDay("S", 62.dp),
    SetWellbeingDay("M", 76.dp),
    SetWellbeingDay("T", 53.dp),
    SetWellbeingDay("W", 88.dp),
    SetWellbeingDay("T", 65.dp, today = true),
    SetWellbeingDay("F", null),
    SetWellbeingDay("S", null),
)

/** Days to come: a 4 tall stub at 0.3. */
private val FutureBarHeight = 4.dp
private const val FutureBarAlpha = 0.3f

/** Settings › Digital wellbeing (mockup SetWellbeing). */
@Composable
fun SetWellbeingScreen(nav: Navigator) {
    var showIcon by rememberSaveable { mutableStateOf(false) }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Digital wellbeing",
                nav = HeaderNav.back({ nav.back(Route.SetMain) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsBSummary(value = "2 h 14 min", caption = "Screen time today · 46 unlocks") {
            ScreenTimeChart()
        }

        SectionLabel("Ways to disconnect", top = 20.dp)
        ListRow(title = "Dashboard", subtitle = "App timers and usage", leading = { IconBadge(VibeIcons.Grid) }, onClick = {})
        ListRow(
            title = "Bedtime mode",
            subtitle = "On · 10:30 PM – 6:30 AM",
            leading = { IconBadge(VibeIcons.Bed) },
            onClick = { nav.go(Route.ClockBedtime) },
        )
        ListRow(title = "Focus mode", subtitle = "Pause distracting apps", leading = { IconBadge(VibeIcons.Hourglass) }, onClick = {})

        SectionLabel("Reduce interruptions")
        ListRow(
            title = "Manage notifications",
            leading = { IconBadge(VibeIcons.Bell) },
            onClick = { nav.go(Route.SetAppNotifications) },
        )
        ListRow(
            title = "Do Not Disturb",
            subtitle = "Off",
            leading = { IconBadge(VibeIcons.Moon) },
            onClick = { nav.go(Route.SetDND) },
        )
        SwitchRow(
            title = "Show icon in the app list",
            checked = showIcon,
            onCheckedChange = { showIcon = it },
        )
        ListRow(
            title = "Parental controls",
            subtitle = "Add content restrictions",
            leading = { IconBadge(VibeIcons.Users) },
            onClick = {},
        )
    }
}

/**
 * The week's screen time: 132 dp of content plus 16 dp top padding, with 4 dp side padding.
 * Seven columns 14 apart, bars
 * bottom-aligned, outlined (radius 8), today filled cream, days to come a faint stub.
 * Decorative: the summary above says it in words.
 */
@Composable
private fun ScreenTimeChart() {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, start = 4.dp, end = 4.dp)
            .height(132.dp)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Week.forEach { day ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(day.barHeight ?: FutureBarHeight)
                        .alpha(if (day.barHeight == null) FutureBarAlpha else 1f)
                        .vibeOutline(shape)
                        .then(if (day.today) Modifier.background(colors.content, shape) else Modifier),
                )
                VibeText(
                    text = day.label,
                    style = VibeTheme.type.caption,
                    alpha = if (day.today) 1f else VibeAlpha.Muted,
                )
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun SetWellbeingPreview() = PreviewFrame { SetWellbeingScreen(PreviewNavigator) }
