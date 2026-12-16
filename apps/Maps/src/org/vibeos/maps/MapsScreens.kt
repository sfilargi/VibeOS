/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow

/**
 * Main map screen (`maps-map` when [positionOn] is false; `maps-position` when true).
 */
@Composable
fun ColumnScope.MapsMapContent(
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
    Header("Maps", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Field(
        placeholder = "Search places",
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Search places",
                onClick = onOpenSearch,
            ),
        search = true,
    )
    Spacer(Modifier.height(16.dp))
    mapContent(Modifier.weight(1f))
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow(
        title = "Your position",
        state = if (positionOn) {
            "Shown by the light on the map. Never kept."
        } else {
            "Off. The phone does not look for where you are."
        },
        on = positionOn,
        onToggle = onTogglePosition,
    )
    Hairline()
    Spacer(Modifier.height(16.dp))
    PairRow(
        left = { HairlineButton("Wider", onClick = onWider, Modifier.width(Grid.Button)) },
        right = { HairlineButton("Closer", onClick = onCloser, Modifier.width(Grid.Button)) },
    )
    Footer {
        if (showOfflineMapsAction) {
            HairlineButton("Offline maps", onClick = onOpenOfflineMaps, Modifier.width(Grid.Button))
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("Route", onClick = onOpenRoute)
    }
}

/**
 * Search screen (`maps-search`, `maps-results`, and `maps-no-results`).
 * Empty query lists Saved places alphabetically; typed query answers strictly nearest
 * the middle of the map first with zero typo guessing.
 */
@Composable
fun ColumnScope.MapsSearchContent(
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
    Header("Search", back = "Maps", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    Field(
        value = query,
        onValueChange = onQueryChange,
        placeholder = "Search places",
        modifier = Modifier.fillMaxWidth(),
        search = true,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            results.firstOrNull()?.let { onSelectPlace(it.place) }
        }),
        contentDescription = "Search places",
    )

    val trimmed = query.trim()
    when {
        trimmed.isEmpty() -> {
            val listMod = if (scrollable) {
                Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
            } else {
                Modifier.weight(1f).clipToBounds()
            }
            Column(listMod) {
                Section("Saved")
                if (savedPlaces.isEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Label("No saved places.", size = 17.sp, color = Rams.QuietInk)
                } else {
                    savedPlaces.forEachIndexed { idx, place ->
                        MapPlaceRow(
                            name = place.name,
                            line = place.subtitle,
                            onClick = { onSelectPlace(place) },
                        )
                        if (idx < savedPlaces.lastIndex) Hairline()
                    }
                }
                if (offlineMapsSubtitle != null) {
                    Spacer(Modifier.height(16.dp))
                    Hairline()
                    PageRow(
                        title = "Offline maps",
                        state = offlineMapsSubtitle,
                        onClick = onOpenOfflineMaps,
                    )
                    Hairline()
                }
            }
            Footer {
                if (savedPlaces.isNotEmpty()) {
                    Label(GeoMath.formatSavedCount(savedPlaces.size), size = 15.sp, color = Rams.QuietInk)
                }
            }
        }
        results.isEmpty() -> {
            Spacer(Modifier.height(28.dp))
            Label("No places called “$trimmed”.", size = 17.sp, color = Rams.QuietInk)
            Spacer(Modifier.weight(1f))
        }
        else -> {
            Spacer(Modifier.height(16.dp))
            Label("Nearest the middle of the map first.", size = 15.sp, color = Rams.QuietInk)
            Spacer(Modifier.height(12.dp))
            Hairline()
            val listMod = if (scrollable) {
                Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
            } else {
                Modifier.weight(1f).clipToBounds()
            }
            Column(listMod) {
                results.forEachIndexed { idx, item ->
                    val distText = GeoMath.formatDistance(item.distanceFromMapCenterMeters)
                    val line = if (item.place.subtitle.isNotEmpty()) {
                        "${item.place.subtitle}  ·  $distText"
                    } else {
                        distText
                    }
                    MapPlaceRow(
                        name = item.place.name,
                        line = line,
                        onClick = { onSelectPlace(item.place) },
                    )
                    if (idx < results.lastIndex) Hairline()
                }
            }
            Footer {
                Label(GeoMath.formatPlaceCount(results.size), size = 15.sp, color = Rams.QuietInk)
            }
        }
    }
}

/**
 * Opened place screen (`maps-place`): Thing header (`Header(null, back)` + `Name`).
 */
@Composable
fun ColumnScope.MapsPlaceContent(
    place: MapPlace,
    straightLineDistance: String,
    distanceKind: String,
    mapContent: @Composable (Modifier) -> Unit,
    backLabel: String = "Search",
    onToggleSaved: ((Boolean) -> Unit)? = null,
    onRoute: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header(null, back = backLabel, onBack = onBack)
    Name(place.name)
    Spacer(Modifier.height(8.dp))
    Label(place.subtitle, size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    mapContent(Modifier.weight(1f))
    Spacer(Modifier.height(16.dp))
    Hairline()
    MapDetailRow(straightLineDistance, distanceKind)
    Hairline()
    SwitchRow(
        title = "Saved",
        state = if (place.saved) {
            "Listed under Search until you switch it off"
        } else {
            "Off. Not listed under Search."
        },
        on = place.saved,
        onToggle = onToggleSaved,
    )
    Hairline()
    Spacer(Modifier.height(16.dp))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Route", onClick = onRoute)
    }
}

/**
 * New route form (`maps-route-new`).
 */
@Composable
fun ColumnScope.MapsRouteNewContent(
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
    Header("New route", back = backLabel, close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))
    FormField(
        label = "From",
        text = fromText,
        onTextChange = onFromChange,
        example = "Your position",
        singleLine = true,
    )
    FormField(
        label = "To",
        text = toText,
        onTextChange = onToChange,
        example = "Place or street",
        singleLine = true,
    )
    Choice(
        label = "By",
        options = TravelMode.entries.map { it.label },
        chosen = mode.ordinal,
        onChoose = { idx -> onModeChange(TravelMode.entries[idx]) },
    )
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(12.dp))
    BackNote("Back leaves the map as it was.")
    if (errorMessage != null) {
        Spacer(Modifier.height(12.dp))
        Label(errorMessage, size = 15.sp, color = Rams.Red)
    }
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Show routes",
            onClick = onShowRoutes,
            enabled = toText.isNotBlank() && !busy,
        )
    }
}

/**
 * Candidate routes screen (`maps-route`): Thing named "To <place>".
 * Offers candidate routes quickest-first as a Choice; active route in Ink, alternate in QuietInk.
 */
@Composable
fun ColumnScope.MapsRouteContent(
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
    val active = routes.getOrElse(chosenIndex) { routes.first() }
    Header(null, back = "New route", onBack = onBack)
    Name("To $destinationName")
    Spacer(Modifier.height(8.dp))
    Label(
        text = "${active.mode.label} from $fromSummary  ·  ${GeoMath.formatDistance(active.distanceMeters)}",
        size = 14.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    mapContent(Modifier.height(200.dp))
    Spacer(Modifier.height(20.dp))
    Choice(
        label = "Routes, quickest first",
        options = routes.map { it.durationLabel() },
        chosen = chosenIndex.coerceIn(0, routes.lastIndex.coerceAtLeast(0)),
        onChoose = onChooseRoute,
    )
    Spacer(Modifier.height(20.dp))
    Hairline()
    val listMod = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }
    Column(listMod) {
        active.steps.forEachIndexed { idx, step ->
            MapDetailRow(step.instruction, step.detail)
            if (idx < active.steps.lastIndex) Hairline()
        }
    }
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Start", onClick = onStart)
    }
}

/**
 * Live directions screen (`maps-going` when [progress.onRoute] is true,
 * `maps-off-route` when false). Never auto-reroutes when off route.
 */
@Composable
fun ColumnScope.MapsGoingContent(
    destinationName: String,
    mode: TravelMode,
    etaText: String,
    progress: NavigationProgress,
    mapContent: @Composable (Modifier) -> Unit,
    onRequestNewRoute: () -> Unit = {},
    onStop: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header(null, onClose = onClose)
    Name("To $destinationName")
    Spacer(Modifier.height(8.dp))
    Label(
        text = "${mode.label}  ·  arrives about $etaText",
        size = 14.sp,
        color = Rams.QuietInk,
        tabular = true,
    )
    Spacer(Modifier.height(24.dp))
    if (progress.onRoute) {
        MapDistanceReadout(
            label = "Next turn in",
            metres = GeoMath.formatMetresFigure(progress.nextTurnMeters),
            words = progress.nextTurnInstruction,
        )
    } else {
        MapDistanceReadout(
            label = "Off the route by",
            metres = GeoMath.formatMetresFigure(progress.offRouteMeters),
            words = "The route stays until you ask for a new one.",
        )
    }
    Spacer(Modifier.height(16.dp))
    mapContent(Modifier.weight(1f))
    Spacer(Modifier.height(16.dp))
    Label("Close ends the directions and stops using your position.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    if (!progress.onRoute) {
        PairRow(
            left = { HairlineButton("New route", onClick = onRequestNewRoute, Modifier.width(Grid.Button)) },
            right = {},
        )
    }
    Footer {
        Label(
            text = "${GeoMath.formatDistance(progress.remainingMeters)} left",
            size = 15.sp,
            color = Rams.QuietInk,
            tabular = true,
        )
        Spacer(Modifier.weight(1f))
        HairlineButton("Stop", onClick = onStop, Modifier.width(Grid.Button))
    }
}

@Composable
internal fun MapPlaceRow(
    name: String,
    line: String,
    onClick: (() -> Unit)? = null,
) {
    val mod = Modifier
        .fillMaxWidth()
        .height(Grid.Row)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
            } else {
                Modifier
            },
        )
    Column(mod, verticalArrangement = Arrangement.Center) {
        Label(name, size = 17.sp, maxLines = 1, ellipsis = true)
        Label(line, size = 13.sp, color = Rams.QuietInk, tabular = true, maxLines = 1, ellipsis = true)
    }
}

@Composable
internal fun MapDetailRow(value: String, kind: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = Grid.Row).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = true)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

@Composable
internal fun MapDistanceReadout(label: String, metres: String, words: String) {
    Label(label, size = 15.sp, color = Rams.QuietInk)
    Column(Modifier.offset(x = (-4).dp)) {
        Label(metres, size = 88.sp, weight = FontWeight.Light, tabular = true)
        Label("metres", Modifier.padding(start = 4.dp), size = 13.sp, color = Rams.QuietInk)
    }
    Spacer(Modifier.height(12.dp))
    Label(words, size = 17.sp)
}
