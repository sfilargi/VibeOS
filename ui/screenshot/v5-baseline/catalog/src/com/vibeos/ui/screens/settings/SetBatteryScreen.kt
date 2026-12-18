package com.vibeos.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** Charge level shown in the summary, percent. */
private const val BatteryPercent = 82

/** Settings › Battery (mockup SetBattery). */
@Composable
fun SetBatteryScreen(nav: Navigator) {
    var saver by rememberSaveable { mutableStateOf(false) }
    var adaptive by rememberSaveable { mutableStateOf(true) }
    var percent by rememberSaveable { mutableStateOf(true) }
    var charging by rememberSaveable { mutableStateOf(true) }

    ListScreen(
        header = {
            ScreenHeader(title = "Battery", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SettingsASummary(
            value = "$BatteryPercent%",
            caption = "About 1 day left · until about 7 PM tomorrow",
        ) { BatteryBar(BatteryPercent / 100f) }
        SettingsAEntryRow(
            SettingsAEntry(
                VibeIcons.BatteryHalf,
                "Battery usage",
                "Since last full charge: Messages 18%, Phone 11%",
                Route.SetBatteryUsage,
            ),
            nav,
        )
        SwitchRow(
            title = "Battery Saver",
            subtitle = "Turns on automatically at 15%",
            checked = saver,
            onCheckedChange = { saver = it },
            leading = { IconBadge(VibeIcons.Moon) },
        )
        SwitchRow(
            title = "Adaptive Battery",
            subtitle = "Limit battery for apps you don’t use often",
            checked = adaptive,
            onCheckedChange = { adaptive = it },
            leading = { IconBadge(VibeIcons.Refresh) },
        )
        SwitchRow(
            title = "Battery percentage",
            subtitle = "Show in the status bar",
            checked = percent,
            onCheckedChange = { percent = it },
            leading = { IconBadge(VibeIcons.Info) },
        )
        SwitchRow(
            title = "Adaptive charging",
            subtitle = "Finish charging just before you wake up",
            checked = charging,
            onCheckedChange = { charging = it },
            leading = { IconBadge(VibeIcons.Clock) },
        )
    }
}

/**
 * Charge bar: 28 tall outlined capsule (radius 14, 1.5 outline, 4 padding) holding a cream
 * fill of [fraction] of the inner width (radius 10). Decorative: the number above says it.
 */
@Composable
private fun BatteryBar(fraction: Float) {
    val outline = VibeTheme.dimens.outline
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .vibeOutline(RoundedCornerShape(14.dp))
            .padding(outline + 4.dp),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(VibeTheme.colors.content, RoundedCornerShape(10.dp)),
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetBatteryPreview() = PreviewFrame { SetBatteryScreen(PreviewNavigator) }
