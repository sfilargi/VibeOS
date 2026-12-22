/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingCircleButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import java.time.ZoneId
import com.vibeos.ui.components.HaloSize

private val HomeTimeStyle = vibeTextStyle(84.sp, FontWeight.ExtraLight, 1.em, (-2).sp, tabularNumbers = true)
private val HomePeriodStyle = vibeTextStyle(22.sp)
private val CityTimeStyle = vibeTextStyle(36.sp, FontWeight.ExtraLight, tabularNumbers = true)
private val CityPeriodStyle = vibeTextStyle(14.sp)
private val EmptyCityStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)

/** Display model for one world clock city row on `ClockWorld`. */
data class WorldCityTimeModel(
    val name: String,
    val time: String,
    val period: String,
    val detail: String,
)

/** Display model for one searchable city row on `ClockAddCity`. */
data class AddCityRowModel(
    val name: String,
    val zoneSubtitle: String,
    val picked: Boolean,
)

/**
 * Clock › Clock: home time and world clock (mockup `ClockWorld.dc.html`).
 */
@Composable
fun ClockWorldV5Screen(
    homeTime: String,
    homePeriod: String,
    homeDateAndCity: String,
    cities: List<WorldCityTimeModel>,
    onAddCity: () -> Unit = {},
    onSelectTab: (ClockTab) -> Unit = {},
    onHome: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    val nameStyle = ClockNameStyle.withCssNormalLineHeight()
    val captionStyle = ClockCaptionStyle.withCssNormalLineHeight()
    val cityTimeStyle = CityTimeStyle.withCssNormalLineHeight()
    val cityPeriodStyle = CityPeriodStyle.withCssNormalLineHeight()
    val homePeriodStyle = HomePeriodStyle.withCssNormalLineHeight()

    ListScreen(
        header = { ClockHeader(onHome = onHome, onSettings = onSettings) },
        bottomPadding = 210.dp,
        overlay = {
            // BottomBar is z-index: 3, Add-city FAB is z-index: 4 in ClockWorld.dc.html.
            ClockTabs(ClockTab.World, onSelectTab)
            FloatingCircleButton(
                icon = VibeIcons.Globe,
                contentDescription = "Add city",
                onClick = onAddCity,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = d.pageMargin, bottom = 132.dp),
            )
        },
    ) {
        // Home time: padding 8 / 28, hairline under it (outside the padding).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 8.dp, bottom = 28.dp + d.divider),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TimeWithPeriod(homeTime, homePeriod, HomeTimeStyle, periodStyle = homePeriodStyle, gap = 8.dp)
            VibeText(homeDateAndCity, VibeTheme.type.label, alpha = VibeAlpha.Muted)
        }
        SectionLabel("World clock", top = 20.dp)
        if (cities.isEmpty()) {
            VibeText(
                text = "No cities added",
                style = VibeTheme.type.body,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 12.dp),
            )
        } else {
            cities.forEach { city ->
                // 88 rows (content-box, so the hairline is under the 88).
                ListRow(
                    height = 88.dp + d.divider,
                    trailing = {
                        TimeWithPeriod(
                            time = city.time,
                            period = city.period,
                            timeStyle = cityTimeStyle,
                            periodStyle = cityPeriodStyle,
                            gap = 5.dp,
                        )
                    },
                ) {
                    VibeText(city.name, nameStyle)
                    VibeText(city.detail, captionStyle, alpha = VibeAlpha.Muted)
                }
            }
        }
    }
}

/** Computes real live [WorldCityTimeModel] entries for [selectedCityNames] at [nowMillis]. */
fun computeWorldCityTimes(
    selectedCityNames: List<String>,
    nowMillis: Long,
    homeZone: ZoneId,
): List<WorldCityTimeModel> {
    val byName = WORLD_CITY_CATALOG.associateBy { it.name }
    return selectedCityNames.mapNotNull { cityName ->
        val entry = byName[cityName] ?: return@mapNotNull null
        val zone = ZoneId.of(entry.zoneId)
        val (time, period) = AlarmSchedule.formatTime12h(nowMillis, zone)
        val detail = AlarmSchedule.formatWorldCityDetail(nowMillis, homeZone, zone)
        WorldCityTimeModel(entry.name, time, period, detail)
    }
}

/**
 * Clock › Add city: search and pick world-clock cities (mockup `ClockAddCity.dc.html`).
 */
@Composable
fun ClockAddCityV5Screen(
    rows: List<AddCityRowModel>,
    query: TextFieldState = rememberTextFieldState(),
    onToggleCity: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val nameStyle = ClockNameStyle.withCssNormalLineHeight()
    val captionStyle = ClockCaptionStyle.withCssNormalLineHeight()

    val q = query.text.toString().trim().lowercase()
    val filtered = rows
        .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.zoneSubtitle.lowercase().contains(q) }
        .take(12)

    ListScreen(
        header = {
            CitySearchHeader(
                query = query,
                onBack = onBack,
            )
        },
    ) {
        filtered.forEach { row ->
            ListRow(
                modifier = Modifier.semantics {
                    contentDescription = (if (row.picked) "Remove " else "Add ") + row.name
                },
                height = 72.dp,
                onClick = { onToggleCity(row.name) },
                trailing = {
                    Box(
                        Modifier
                            .size(26.dp)
                            .vibeOutline(CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (row.picked) AccentDot(size = 10.dp)
                    }
                },
            ) {
                VibeText(row.name, nameStyle)
                VibeText(row.zoneSubtitle, captionStyle, alpha = VibeAlpha.Muted)
            }
        }
        if (filtered.isEmpty()) {
            VibeText(
                text = "No cities match",
                style = EmptyCityStyle,
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

/**
 * Header with search field in place of title (S143: 12 between Back and field).
 * Field: 48 tall outlined pill, CSS border-box 18 / 4 padding, search icon, input, 40 clear button.
 */
@Composable
private fun CitySearchHeader(query: TextFieldState, onBack: () -> Unit) {
    val d = VibeTheme.dimens
    val colors = VibeTheme.colors
    val nav = HeaderNav.back(onBack)
    val field = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo(blur = HaloSize.Header.blur, spread = HaloSize.Header.spread)
            .background(colors.background)
            .windowInsetsPadding(vibeTopExtraInsets())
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
                .padding(start = borderInset + 18.dp, end = borderInset + 4.dp),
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
