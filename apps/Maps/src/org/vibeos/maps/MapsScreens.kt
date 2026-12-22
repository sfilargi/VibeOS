/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import com.vibeos.ui.components.HaloSize

private val SearchTriggerShape = RoundedCornerShape(26.dp)
private val SearchHeaderFieldShape = RoundedCornerShape(24.dp)
private val RouteChoiceShape = RoundedCornerShape(24.dp)
private val DetailTitleStyle = vibeTextStyle(34.sp, FontWeight.ExtraLight, 40.sp)
private val GoingFigureStyle = vibeTextStyle(72.sp, FontWeight.ExtraLight, 1.em, (-2).sp, tabularNumbers = true)
private val EmptyStateStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)
private val TabularBodyStyle = vibeTextStyle(19.sp, FontWeight.Light, 24.sp, tabularNumbers = true)
private val TabularBodySmallStyle = vibeTextStyle(15.sp, FontWeight.Light, 20.sp, tabularNumbers = true)
private val TabularSupportingStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp, tabularNumbers = true)

/**
 * Main map screen (`maps-map` when [positionOn] is false; `maps-position` when true).
 *
 * Follows VibeOS v5 patterns: `SetMain` header + pill search trigger, `NotesList`/`MailRead`
 * rounded outlined map card, `SetNetwork` `SwitchRow` with `IconBadge`, and `MailRead` bottom pills.
 */
@Composable
fun MapsMapContent(
    positionOn: Boolean,
    mapContent: @Composable (Modifier) -> Unit,
    onOpenSearch: () -> Unit = {},
    onTogglePosition: ((Boolean) -> Unit)? = null,
    onWider: () -> Unit = {},
    onCloser: () -> Unit = {},
    onOpenRoute: () -> Unit = {},
    onClose: () -> Unit = {},
    showOfflineMapsAction: Boolean = false,
    onOpenOfflineMaps: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    VibeScreen {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = "Maps", nav = HeaderNav.home(onClose)) {
                CircleIconButton(VibeIcons.Download, "Offline maps", onOpenOfflineMaps)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, top = 8.dp, bottom = d.floatingBottom),
            ) {
                MapsSearchTrigger(onClick = onOpenSearch)
                Spacer(Modifier.height(16.dp))
                mapContent(Modifier.weight(1f))
                Spacer(Modifier.height(12.dp))
                MapsSwitchRow(
                    title = "Your position",
                    subtitle = if (positionOn) {
                        "Shown by the light on the map. Never kept."
                    } else {
                        "Off. The phone does not look for where you are."
                    },
                    checked = positionOn,
                    onCheckedChange = { onTogglePosition?.invoke(it) },
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(d.gap),
                ) {
                    PillButton("Wider", onClick = onWider, modifier = Modifier.weight(1f))
                    PillButton("Closer", onClick = onCloser, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(d.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showOfflineMapsAction) {
                        PillButton("Offline maps", onClick = onOpenOfflineMaps, icon = VibeIcons.Download)
                    }
                    Spacer(Modifier.weight(1f))
                    PillButton("Route", onClick = onOpenRoute, filled = true)
                }
            }
        }
    }
}

/**
 * Search screen (`maps-search`, `maps-results`, and `maps-no-results`).
 * Empty query lists Saved places alphabetically; typed query answers strictly nearest
 * the middle of the map first with zero typo guessing.
 *
 * Follows VibeOS v5 patterns: `ClockAddCity` / `MsgSearch` inline search header,
 * `SetMain` / `SetNetwork` `ListScreen` + `SectionLabel` + `ListRow` + `RowValue`.
 */
@Composable
fun MapsSearchContent(
    query: String,
    savedPlaces: List<MapPlace>,
    results: List<SearchResultItem>,
    onQueryChange: (String) -> Unit = {},
    onSelectPlace: (MapPlace) -> Unit = {},
    onBack: () -> Unit = {},
    offlineMapsSubtitle: String? = null,
    onOpenOfflineMaps: () -> Unit = {},
    scrollable: Boolean = true,
) {
    val fieldState = rememberSyncedTextFieldState(query, onQueryChange)
    val trimmed = query.trim()

    ListScreen(
        header = {
            MapsSearchHeader(
                state = fieldState,
                onBack = onBack,
                onSearch = { results.firstOrNull()?.let { onSelectPlace(it.place) } },
            )
        },
        scrollState = rememberScrollState(),
    ) {
        when {
            trimmed.isEmpty() -> {
                SectionLabel("Saved", top = 8.dp)
                if (savedPlaces.isEmpty()) {
                    VibeText(
                        text = "No saved places.",
                        style = EmptyStateStyle,
                        modifier = Modifier.padding(top = 12.dp),
                        alpha = VibeAlpha.Muted,
                    )
                } else {
                    savedPlaces.forEach { place ->
                        ListRow(
                            title = place.name,
                            subtitle = place.subtitle.ifEmpty { null },
                            onClick = { onSelectPlace(place) },
                            leading = { IconBadge(VibeIcons.Star) },
                        )
                    }
                    VibeText(
                        text = GeoMath.formatSavedCount(savedPlaces.size),
                        style = VibeTheme.type.meta,
                        modifier = Modifier.padding(top = 14.dp),
                        alpha = VibeAlpha.Muted,
                    )
                }
                if (offlineMapsSubtitle != null) {
                    SectionLabel("Offline maps", top = 28.dp)
                    ListRow(
                        title = "Offline maps",
                        subtitle = offlineMapsSubtitle,
                        onClick = onOpenOfflineMaps,
                        leading = { IconBadge(VibeIcons.Download) },
                    )
                }
            }
            results.isEmpty() -> {
                VibeText(
                    text = "No places called “$trimmed”.",
                    style = EmptyStateStyle,
                    modifier = Modifier.padding(top = 24.dp),
                    alpha = VibeAlpha.Muted,
                )
            }
            else -> {
                SectionLabel("Nearest the middle of the map first", top = 8.dp)
                results.forEach { item ->
                    val distText = GeoMath.formatDistance(item.distanceFromMapCenterMeters)
                    ListRow(
                        title = item.place.name,
                        subtitle = item.place.subtitle.ifEmpty { null },
                        onClick = { onSelectPlace(item.place) },
                        leading = { IconBadge(VibeIcons.MapPin) },
                        trailing = { RowValue(distText) },
                    )
                }
                VibeText(
                    text = GeoMath.formatPlaceCount(results.size),
                    style = VibeTheme.type.meta,
                    modifier = Modifier.padding(top = 14.dp),
                    alpha = VibeAlpha.Muted,
                )
            }
        }
        // Keep parameter referenced so non-scrolling preview callers remain source-compatible.
        if (!scrollable) Spacer(Modifier.height(0.dp))
    }
}

/**
 * Opened place screen (`maps-place`).
 *
 * Follows VibeOS v5 patterns: `CalEvent` header + 34 sp ExtraLight detail title block +
 * `IconBadge` detail rows, `SetNetwork` `SwitchRow`, and `MailRead` filled bottom `PillButton`.
 */
@Composable
fun MapsPlaceContent(
    place: MapPlace,
    straightLineDistance: String,
    distanceKind: String,
    mapContent: @Composable (Modifier) -> Unit,
    backLabel: String = "Search",
    onToggleSaved: ((Boolean) -> Unit)? = null,
    onRoute: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    VibeScreen {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack, label = backLabel))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, bottom = d.floatingBottom),
            ) {
                VibeText(
                    text = place.name,
                    style = DetailTitleStyle,
                    modifier = Modifier.semantics { heading() },
                )
                if (place.subtitle.isNotEmpty()) {
                    VibeText(
                        text = place.subtitle,
                        style = VibeTheme.type.label,
                        modifier = Modifier.padding(top = 4.dp),
                        alpha = VibeAlpha.Muted,
                    )
                }
                Spacer(Modifier.height(16.dp))
                mapContent(Modifier.weight(1f))
                Spacer(Modifier.height(12.dp))
                ListRow(leading = { IconBadge(VibeIcons.MapPin) }) {
                    RowTitle(straightLineDistance, style = TabularBodyStyle)
                    RowSubtitle(distanceKind)
                }
                MapsSwitchRow(
                    title = "Saved",
                    subtitle = if (place.saved) {
                        "Listed under Search until you switch it off"
                    } else {
                        "Off. Not listed under Search."
                    },
                    checked = place.saved,
                    onCheckedChange = { onToggleSaved?.invoke(it) },
                )
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    PillButton("Route", onClick = onRoute, filled = true)
                }
            }
        }
    }
}

/**
 * New route form (`maps-route-new`).
 *
 * Follows VibeOS v5 patterns: `CalNewEvent` `ScreenHeader` + `UnderlineTextField` inputs,
 * `MailInbox` / `MsgSearch` `Chip` selector for travel mode, and `MailRead` bottom `PillButton`.
 */
@Composable
fun MapsRouteNewContent(
    backLabel: String,
    fromText: String,
    toText: String,
    mode: TravelMode,
    errorMessage: String? = null,
    busy: Boolean = false,
    onFromChange: (String) -> Unit = {},
    onToChange: (String) -> Unit = {},
    onModeChange: (TravelMode) -> Unit = {},
    onShowRoutes: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    val fromState = rememberSyncedTextFieldState(fromText, onFromChange)
    val toState = rememberSyncedTextFieldState(toText, onToChange)
    val canSubmit = toText.isNotBlank() && !busy

    VibeScreen {
        Column(Modifier.fillMaxSize().imePadding()) {
            ScreenHeader(
                title = "New route",
                nav = HeaderNav.back(onBack, label = backLabel),
                titleStyle = VibeTheme.type.titleMedium,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = d.pageMargin)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                SectionLabel("From", top = 8.dp, bottom = 4.dp)
                UnderlineTextField(
                    state = fromState,
                    placeholder = "Your position",
                    height = 48.dp,
                    style = VibeTheme.type.body,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    contentDescription = "From",
                )
                SectionLabel("To", top = 20.dp, bottom = 4.dp)
                UnderlineTextField(
                    state = toState,
                    placeholder = "Place or street",
                    height = 48.dp,
                    style = VibeTheme.type.body,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = KeyboardActionHandler { if (canSubmit) onShowRoutes() },
                    contentDescription = "To",
                )
                SectionLabel("By", top = 24.dp, bottom = 12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TravelMode.entries.forEach { entry ->
                        Chip(
                            text = entry.label,
                            onClick = { onModeChange(entry) },
                            selected = entry == mode,
                        )
                    }
                }
                VibeText(
                    text = "Back leaves the map as it was.",
                    style = VibeTheme.type.supporting,
                    modifier = Modifier.padding(top = 24.dp),
                    alpha = VibeAlpha.Muted,
                )
                if (errorMessage != null) {
                    Row(
                        modifier = Modifier.padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentDot()
                        VibeText(
                            text = errorMessage,
                            style = VibeTheme.type.bodySmall,
                            color = VibeTheme.colors.accent,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, top = 12.dp, bottom = d.floatingBottom),
                horizontalArrangement = Arrangement.End,
            ) {
                PillButton(
                    text = if (busy) "Finding routes…" else "Show routes",
                    onClick = if (canSubmit) onShowRoutes else null,
                    filled = canSubmit,
                    modifier = if (canSubmit) Modifier else Modifier.alpha(VibeAlpha.Faint),
                )
            }
        }
    }
}

/**
 * Candidate routes screen (`maps-route`): titled "To <place>".
 * Offers candidate routes quickest-first as equal-width v5 choice pills; active route in cream,
 * alternate route in half cream.
 *
 * Follows VibeOS v5 patterns: `CalEvent` header + `RsvpOption` pill selector, `MailRead`
 * rounded map preview + filled bottom `PillButton`, and `SetNetwork` turn-by-turn `ListRow`s.
 */
@Composable
fun MapsRouteContent(
    destinationName: String,
    fromSummary: String,
    routes: List<RouteOption>,
    chosenIndex: Int,
    mapContent: @Composable (Modifier) -> Unit,
    onChooseRoute: (Int) -> Unit = {},
    onStart: () -> Unit = {},
    onBack: () -> Unit = {},
    scrollable: Boolean = true,
) {
    val d = VibeTheme.dimens
    val active = routes.getOrElse(chosenIndex) { routes.first() }
    val safeChosen = chosenIndex.coerceIn(0, routes.lastIndex.coerceAtLeast(0))

    VibeScreen {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "To $destinationName",
                nav = HeaderNav.back(onBack, label = "New route"),
                titleStyle = VibeTheme.type.titleMedium,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, bottom = d.floatingBottom),
            ) {
                VibeText(
                    text = "${active.mode.label} from $fromSummary  ·  ${GeoMath.formatDistance(active.distanceMeters)}",
                    style = TabularSupportingStyle,
                    alpha = VibeAlpha.Muted,
                )
                Spacer(Modifier.height(14.dp))
                mapContent(Modifier.height(210.dp))
                SectionLabel("Routes, quickest first", top = 16.dp, bottom = 10.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    routes.forEachIndexed { idx, option ->
                        RouteChoicePill(
                            label = option.durationLabel(),
                            selected = idx == safeChosen,
                            onSelect = { onChooseRoute(idx) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Divider()
                val stepsMod = if (scrollable) {
                    Modifier.weight(1f).verticalScroll(rememberScrollState())
                } else {
                    Modifier.weight(1f)
                }
                Column(stepsMod) {
                    active.steps.forEach { step ->
                        ListRow(height = 68.dp) {
                            RowTitle(step.instruction)
                            RowSubtitle(step.detail, style = TabularSupportingStyle)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    PillButton("Start", onClick = onStart, filled = true)
                }
            }
        }
    }
}

/**
 * Live directions screen (`maps-going` when [progress.onRoute] is true,
 * `maps-off-route` when false). Never auto-reroutes when off route.
 *
 * Follows VibeOS v5 patterns: `ClockTimer` large ExtraLight tabular countdown + baseline unit +
 * orange `AccentDot` live indicator, and `MailRead` bottom `PillButton` actions.
 */
@Composable
fun MapsGoingContent(
    destinationName: String,
    mode: TravelMode,
    etaText: String,
    progress: NavigationProgress,
    mapContent: @Composable (Modifier) -> Unit,
    onRequestNewRoute: () -> Unit = {},
    onStop: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val d = VibeTheme.dimens
    VibeScreen {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "To $destinationName",
                nav = HeaderNav.close(onClose),
                titleStyle = VibeTheme.type.titleMedium,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, bottom = d.floatingBottom),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccentDot(size = 8.dp)
                    VibeText(
                        text = "${mode.label}  ·  arrives about $etaText",
                        style = TabularSupportingStyle,
                        alpha = VibeAlpha.Muted,
                    )
                }
                Spacer(Modifier.height(18.dp))
                if (progress.onRoute) {
                    MapDistanceReadout(
                        label = "Next turn in",
                        metres = GeoMath.formatMetresFigure(progress.nextTurnMeters),
                        words = progress.nextTurnInstruction,
                        offRoute = false,
                    )
                } else {
                    MapDistanceReadout(
                        label = "Off the route by",
                        metres = GeoMath.formatMetresFigure(progress.offRouteMeters),
                        words = "The route stays until you ask for a new one.",
                        offRoute = true,
                    )
                }
                Spacer(Modifier.height(16.dp))
                mapContent(Modifier.weight(1f))
                Spacer(Modifier.height(12.dp))
                VibeText(
                    text = "Close ends the directions and stops using your position.",
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
                Spacer(Modifier.height(14.dp))
                if (!progress.onRoute) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        PillButton("New route", onClick = onRequestNewRoute, filled = true)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText(
                        text = "${GeoMath.formatDistance(progress.remainingMeters)} left",
                        style = TabularBodySmallStyle,
                        alpha = VibeAlpha.Muted,
                    )
                    Spacer(Modifier.weight(1f))
                    PillButton("Stop", onClick = onStop)
                }
            }
        }
    }
}

/**
 * Switch row matching `SetWifi` / `SetNetwork` `SwitchRow` while allowing full 2-line privacy
 * descriptions without truncation on `424 dp` screens.
 */
@Composable
private fun MapsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListRow(
        height = 84.dp,
        trailing = { VibeSwitch(checked, onCheckedChange, contentDescription = title) },
    ) {
        RowTitle(title)
        VibeText(
            text = subtitle,
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
            maxLines = 2,
        )
    }
}

/** "Search places": 52 tall outlined pill matching `SetMain` SearchButton. */
@Composable
private fun MapsSearchTrigger(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(SearchTriggerShape)
            .vibeOutline(SearchTriggerShape)
            .vibeClickable(onClick = onClick, label = "Search places")
            .padding(horizontal = 20.dp + cssBorderInset()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp)
        VibeText("Search places", VibeTheme.type.label, alpha = VibeAlpha.Muted)
    }
}

/** Inline search header matching `ClockAddCity` / `MsgSearch`: back button + 48 tall pill field. */
@Composable
private fun MapsSearchHeader(
    state: TextFieldState,
    onBack: () -> Unit,
    onSearch: () -> Unit,
) {
    val d = VibeTheme.dimens
    val border = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo(blur = HaloSize.Header.blur, spread = HaloSize.Header.spread)
            .background(VibeTheme.colors.background)
            .windowInsetsPadding(vibeTopExtraInsets())
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back to Maps", onBack)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .vibeOutline(SearchHeaderFieldShape)
                .padding(start = 18.dp + border, end = 4.dp + border),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            VibeTextField(
                state = state,
                placeholder = "Search places",
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = KeyboardActionHandler { onSearch() },
                contentDescription = "Search places",
            )
            if (state.text.isNotEmpty()) {
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Clear search",
                    onClick = { state.clearText() },
                    size = 40.dp,
                    iconSize = 18.dp,
                    outlined = false,
                )
            }
        }
    }
}

/** Equal-width route option pill matching `CalEvent` `RsvpOption` (48 tall, filled cream when chosen). */
@Composable
private fun RowScope.RouteChoicePill(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = VibeTheme.colors
    Box(
        modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .clip(RouteChoiceShape)
            .then(if (selected) Modifier.background(colors.content) else Modifier)
            .vibeOutline(RouteChoiceShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) {
        VibeTextLine(
            text = label,
            style = VibeTheme.type.label.copy(fontFeatureSettings = "tnum"),
            color = if (selected) colors.onContent else colors.content,
        )
    }
}

@Composable
internal fun MapDistanceReadout(
    label: String,
    metres: String,
    words: String,
    offRoute: Boolean = false,
) {
    VibeText(
        text = label,
        style = VibeTheme.type.bodySmall,
        color = if (offRoute) VibeTheme.colors.accent else VibeTheme.colors.content,
        alpha = if (offRoute) 1f else VibeAlpha.Muted,
    )
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VibeText(metres, GoingFigureStyle, Modifier.alignByBaseline())
        VibeText("metres", VibeTheme.type.bodySmall, Modifier.alignByBaseline(), alpha = VibeAlpha.Muted)
    }
    Spacer(Modifier.height(8.dp))
    VibeText(words, VibeTheme.type.body)
}

@Composable
private fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(initialText = value)
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != value) onValueChange(current)
        }
    }
    return state
}
