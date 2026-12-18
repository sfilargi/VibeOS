package com.vibeos.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** What used the battery since the last full charge, in percent of the charge. */
private data class SetBatteryUsageShare(val name: String, val percent: Int)

private val Usage = listOf(
    SetBatteryUsageShare("Messages", 18),
    SetBatteryUsageShare("Phone", 11),
    SetBatteryUsageShare("Display", 9),
    SetBatteryUsageShare("Music", 7),
    SetBatteryUsageShare("Calendar", 5),
    SetBatteryUsageShare("Mail", 4),
    SetBatteryUsageShare("Clock", 2),
    SetBatteryUsageShare("System", 6),
)

/** The bars are drawn on a 0–20% scale: 18% fills 90% of the track (as in the mockup). */
private const val BarScalePercent = 20f

/** Settings › Battery › Battery usage (mockup SetBatteryUsage). */
@Composable
fun SetBatteryUsageScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Battery usage",
                nav = HeaderNav.back({ nav.back(Route.SetBattery) }),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsBSummary(value = "82%", caption = "Since last full charge at 7:40 AM · 9 hours ago")
        SectionLabel("By app", top = 20.dp)
        Usage.forEach { UsageRow(it) }
    }
}

/**
 * One app's share: name (17 sp) and percent (15 sp, Soft, tabular) on a line, then a 12 tall
 * outlined track (radius 6, 4 inset) with the share as a cream line. 14 above and below,
 * hairline at the bottom.
 */
@Composable
private fun UsageRow(share: SetBatteryUsageShare) {
    val d = VibeTheme.dimens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(top = 14.dp, bottom = 14.dp + d.divider),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            VibeTextLine(share.name, VibeTheme.type.bodyMedium, Modifier.weight(1f))
            VibeTextLine(
                text = "${share.percent}%",
                style = vibeTextStyle(15.sp, tabularNumbers = true),
                alpha = VibeAlpha.Soft,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .vibeOutline(RoundedCornerShape(6.dp))
                .padding(d.outline + 4.dp)
                .clearAndSetSemantics {},
        ) {
            Box(
                Modifier
                    .fillMaxWidth(share.percent / BarScalePercent)
                    .fillMaxHeight()
                    .background(VibeTheme.colors.content, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun SetBatteryUsagePreview() = PreviewFrame { SetBatteryUsageScreen(PreviewNavigator) }
