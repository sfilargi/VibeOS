/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.drawCenteredText
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow

/*
 * Maps: a street plan, a search, a place, and the way there.
 *  - The map is a surface, as Camera's viewfinder is: a window from margin to margin, square corners,
 *    under the header band, so it keeps clear of the screen's corners and the camera hole and no
 *    control is ever laid over it. On it only what belongs to a map: streets, water, a scale, the route,
 *    the marked place and, when the person has switched it on, their position.
 *  - North is always up. The map never turns by itself, so it reads the same every time (rule 3).
 *  - Moving closer and further is a pair of equal buttons above the footer, Wider and Closer, as Home
 *    reaches Controls and the Ledger: a visible way, not a pinch to discover. The map follows the
 *    finger like paper on a table, which is shown by what it is.
 *  - Your position is on or off, so it is the system's toggle, under the map, off unless switched on.
 *    On, it is shown on the map by the system's light, orange because it is on; nothing is kept.
 *    Directions use it only while they run, and Close or Stop ends that.
 *  - Search answers what was typed, nearest the middle of the map first: one rule, said on the page.
 *    No "popular nearby", no guesses at what was meant, no places the phone puts forward.
 *  - A place is a thing: Header(null, back), then its Name. Saving it is on or off, so a toggle.
 *    Route is its one forward act. A place on the map cannot be deleted, so the footer's left is empty.
 *  - A route is a thing too. The ways there are offered quickest first, as a Choice: the person picks
 *    one, the phone does not. Leaving the route never changes it: the phone says so and asks.
 */

/** The map with your position off: no light on the map, and the toggle says the phone does not look. */
@Composable
fun MapsMapMockup() = MockScreen(status = "20:10") {
    Header("Maps")
    Spacer(Modifier.height(16.dp))
    Field("Search places", Modifier.fillMaxWidth(), search = true)
    Spacer(Modifier.height(16.dp))
    MapWindow(Whole, Modifier.weight(1f), scale = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Your position", "Off. The phone does not look for where you are.", on = false)
    Hairline()
    Spacer(Modifier.height(16.dp))
    ZoomPair()
    MapsFooter()
}

/** Your position on: the toggle uncovers its light, and the same light marks you on the map. */
@Composable
fun MapsPositionMockup() = MockScreen(status = "20:10") {
    Header("Maps")
    Spacer(Modifier.height(16.dp))
    Field("Search places", Modifier.fillMaxWidth(), search = true)
    Spacer(Modifier.height(16.dp))
    MapWindow(Whole, Modifier.weight(1f), position = Home, scale = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Your position", "Shown by the light on the map. Never kept.", on = true)
    Hairline()
    Spacer(Modifier.height(16.dp))
    ZoomPair()
    MapsFooter()
}

/** Search, nothing typed yet: the field in the map's field's place, the saved places beneath, by letter. */
@Composable
fun MapsSearchMockup() = MockScreen(status = "20:11") {
    Header("Search", back = "Maps")
    Spacer(Modifier.height(16.dp))
    SearchField(null)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Saved")
        PlaceRow("Brick Lane 91", "London E1 6QL")
        Hairline()
        PlaceRow("Fournier Street 14", "London E1 6QL")
        Hairline()
        PlaceRow("London Fields Lido", "London E8 3EU")
    }
    Footer { Label("3 saved", size = 15.sp, color = Rams.QuietInk) }
}

/** What was typed, answered in one visible order: nearest the middle of the map first. */
@Composable
fun MapsResultsMockup() = MockScreen(status = "20:11") {
    Header("Search", back = "Maps")
    Spacer(Modifier.height(16.dp))
    SearchField("brick")
    Spacer(Modifier.height(16.dp))
    Label("Nearest the middle of the map first.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(12.dp))
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        PlaceRow("Brick Lane", "Street, London E1  ·  0.3 km")
        Hairline()
        PlaceRow("Brick Lane 91", "London E1 6QL  ·  0.4 km")
        Hairline()
        PlaceRow("Brick Lane Market", "London E1 6HR  ·  0.6 km")
        Hairline()
        PlaceRow("Brickfield Gardens", "London E3 3PW  ·  2.3 km")
        Hairline()
        PlaceRow("Brick Court", "London EC4Y 9BY  ·  4.9 km")
    }
    Footer { Label("5 places", size = 15.sp, color = Rams.QuietInk) }
}

/** Nothing found: said once, where the list would start. No guess at what was meant. */
@Composable
fun MapsNoResultsMockup() = MockScreen(status = "20:11") {
    Header("Search", back = "Maps")
    Spacer(Modifier.height(16.dp))
    SearchField("brik lane")
    Spacer(Modifier.height(28.dp))
    Label("No places called “brik lane”.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
}

/** A place: its name, where it is, the map around it, and Route as its one act. */
@Composable
fun MapsPlaceMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Search")
    Name("Brick Lane 91")
    Spacer(Modifier.height(8.dp))
    Label("London E1 6QL", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    MapWindow(AroundPlace, Modifier.weight(1f), position = Home, mark = Place)
    Spacer(Modifier.height(16.dp))
    Hairline()
    Detail("0.8 km", "From your position, in a straight line")
    Hairline()
    SwitchRow("Saved", "Listed under Search until you switch it off", on = true)
    Hairline()
    Spacer(Modifier.height(16.dp))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Route")
    }
}

/** A new route: the shared form. From and To are written; how you go is a choice of one. */
@Composable
fun MapsRouteNewMockup() = MockScreen(status = "20:12") {
    Header("New route", back = "Brick Lane 91", close = false)
    Spacer(Modifier.height(16.dp))
    FormField("From", "Your position")
    FormField("To", "Brick Lane 91, London E1 6QL")
    Choice("By", listOf("On foot", "Bicycle", "Car", "Transit"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Spacer(Modifier.height(12.dp))
    BackNote("Back leaves the map as it was.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Show routes")
    }
}

/**
 * A route: a thing, named To its place. The ways there, quickest first, as a Choice; the chosen one in
 * ink on the map, the other in the quiet ink. Its directions as a list. Start is the forward act.
 */
@Composable
fun MapsRouteMockup() = MockScreen(status = "20:13") {
    Header(null, back = "New route")
    Name("To Brick Lane 91")
    Spacer(Modifier.height(8.dp))
    Label("On foot from your position  ·  1.1 km", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    MapWindow(WholeRoute, Modifier.height(200.dp), position = Home, route = RouteA, other = RouteB, mark = Place)
    Spacer(Modifier.height(20.dp))
    Choice("Routes, quickest first", listOf("14 min", "18 min"), chosen = 0)
    Spacer(Modifier.height(20.dp))
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        Detail("North on Vallance Road", "450 m")
        Hairline()
        Detail("Right onto Bethnal Green Road", "430 m")
        Hairline()
        Detail("Left onto Brick Lane", "220 m")
        Hairline()
        Detail("Brick Lane 91", "On the right")
    }
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Start")
    }
}

/**
 * The directions running: the distance to the next turn is the one large figure, Light, as the timer's
 * time is; the turn in words beneath. The map follows. What is left at the footer's left; Stop in
 * Start's place. Leaving would end them, so the quiet line says once what Close does, as Camera does.
 */
@Composable
fun MapsGoingMockup() = MockScreen(status = "20:14") {
    Header(null)
    Name("To Brick Lane 91")
    Spacer(Modifier.height(8.dp))
    Label("On foot  ·  arrives about 20:24", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(24.dp))
    Distance("Next turn in", "120", "Right onto Bethnal Green Road")
    Spacer(Modifier.height(16.dp))
    MapWindow(Walking, Modifier.weight(1f), position = OnRoute, route = RouteA, mark = Place)
    Spacer(Modifier.height(16.dp))
    Label("Close ends the directions and stops using your position.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Footer {
        Label("770 m left", size = 15.sp, color = Rams.QuietInk, tabular = true)
        Spacer(Modifier.weight(1f))
        HairlineButton("Stop", onClick = {}, Modifier.width(Grid.Button))
    }
}

/**
 * Off the route: the figure keeps its place and says how far off. The route stays as it was; the phone
 * does not choose a new one. New route waits above the footer, a lone act at the left, as Snooze does.
 */
@Composable
fun MapsOffRouteMockup() = MockScreen(status = "20:16") {
    Header(null)
    Name("To Brick Lane 91")
    Spacer(Modifier.height(8.dp))
    Label("On foot  ·  arrives about 20:27", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(24.dp))
    Distance("Off the route by", "120", "The route stays until you ask for a new one.")
    Spacer(Modifier.height(16.dp))
    MapWindow(Strayed, Modifier.weight(1f), position = OffRoute, route = RouteA, mark = Place)
    Spacer(Modifier.height(16.dp))
    Label("Close ends the directions and stops using your position.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    PairRow({ HairlineButton("New route", onClick = {}, Modifier.width(Grid.Button)) }, {})
    Footer {
        Label("900 m left", size = 15.sp, color = Rams.QuietInk, tabular = true)
        Spacer(Modifier.weight(1f))
        HairlineButton("Stop", onClick = {}, Modifier.width(Grid.Button))
    }
}

/* Private parts. */

/** Wider and Closer: the map's scale, a pair of equal buttons above the footer. */
@Composable
private fun ZoomPair() = PairRow(
    { HairlineButton("Wider", onClick = {}, Modifier.width(Grid.Button)) },
    { HairlineButton("Closer", onClick = {}, Modifier.width(Grid.Button)) },
)

/** The map's footer: nothing to count; Route, the forward act, opens the form with To empty. */
@Composable
private fun MapsFooter() = Footer {
    Spacer(Modifier.weight(1f))
    ForwardButton("Route")
}

/** Parts' search field holding what was typed; empty, it is Parts' Field with its example. */
@Composable
private fun SearchField(typed: String?) {
    if (typed == null) {
        Field("Search places", Modifier.fillMaxWidth(), search = true)
        return
    }
    Row(
        Modifier.fillMaxWidth().height(Grid.Band).clip(RoundedCornerShape(Grid.Corner)).background(Rams.LightTone),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) { Magnifier(Modifier.offset(x = 12.dp)) }
        Label(typed, size = 17.sp)
    }
}

@Composable
private fun Magnifier(modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = 1.5.dp.toPx()
        val r = 6.5.dp.toPx()
        val c = Offset(8.5.dp.toPx(), 8.5.dp.toPx())
        drawCircle(Rams.QuietInk, r, c, style = Stroke(w))
        drawLine(Rams.QuietInk, Offset(c.x + r * 0.72f, c.y + r * 0.72f), Offset(18.dp.toPx(), 18.dp.toPx()), w, StrokeCap.Round)
    }
}

/** A place in a list: the name, then where it is beneath. 62dp, no tile, so it starts at the margin. */
@Composable
private fun PlaceRow(name: String, line: String) {
    Column(Modifier.fillMaxWidth().height(62.dp), verticalArrangement = Arrangement.Center) {
        Label(name, size = 17.sp)
        Label(line, size = 13.sp, color = Rams.QuietInk, tabular = true)
    }
}

/** A value with its kind beneath, as People's detail and Phone's number: one 62dp row. */
@Composable
private fun Detail(value: String, kind: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = true)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

/**
 * A running distance, set as the timer's time: a quiet line, the figure in Light 88sp with its unit
 * beneath as Clock sets "minutes", then the turn in words. The figure moves 4dp left so its ink meets the margin.
 */
@Composable
private fun Distance(label: String, metres: String, words: String) {
    Label(label, size = 15.sp, color = Rams.QuietInk)
    Column(Modifier.offset(x = (-4).dp)) {
        Label(metres, size = 88.sp, weight = FontWeight.Light, tabular = true)
        Label("metres", Modifier.padding(start = 4.dp), size = 13.sp, color = Rams.QuietInk)
    }
    Spacer(Modifier.height(12.dp))
    Label(words, size = 17.sp)
}

/* The map: one drawn city, seen through windows. One unit is one metre; north is up. */

/** What a window shows: the point at its middle and how many metres it spans across. */
private class View(val cx: Float, val cy: Float, val across: Float)

private val Whole = View(500f, 690f, 1000f)
private val AroundPlace = View(560f, 700f, 900f)
private val WholeRoute = View(630f, 730f, 1500f)
private val Walking = View(420f, 620f, 640f)
private val Strayed = View(520f, 720f, 840f)

private val Home = Offset(330f, 1050f)
private val Place = Offset(760f, 380f)
private val OnRoute = Offset(330f, 720f)
private val OffRoute = Offset(450f, 850f)

/** The quickest way: north on Vallance Road, right on Bethnal Green Road, left on Brick Lane. */
private val RouteA = listOf(Home, Offset(330f, 600f), Offset(760f, 600f), Place)

/** The other way, by the streets further east. */
private val RouteB = listOf(Home, Offset(330f, 850f), Offset(930f, 850f), Offset(930f, 380f), Place)

private class Street(val a: Offset, val b: Offset, val width: Float)

private const val Major = 34f
private const val Named = 24f
private const val Minor = 14f

private val Streets = listOf(
    // East to west.
    Street(Offset(-1000f, 300f), Offset(2000f, 300f), Named), // Columbia Road
    Street(Offset(-1000f, 600f), Offset(2000f, 600f), Major), // Bethnal Green Road
    Street(Offset(-1000f, 850f), Offset(2000f, 850f), Minor),
    Street(Offset(-1000f, 1150f), Offset(2000f, 1150f), Major), // Whitechapel Road
    Street(Offset(-1000f, 1400f), Offset(2000f, 1400f), Minor),
    // North to south.
    Street(Offset(-150f, 210f), Offset(-150f, 2000f), Minor),
    Street(Offset(120f, 210f), Offset(120f, 2000f), Minor),
    Street(Offset(330f, -400f), Offset(330f, 2000f), Named), // Vallance Road
    Street(Offset(560f, 210f), Offset(560f, 2000f), Minor),
    Street(Offset(760f, 210f), Offset(760f, 2000f), Named), // Brick Lane
    Street(Offset(930f, 210f), Offset(930f, 2000f), Minor),
    Street(Offset(1150f, 210f), Offset(1150f, 2000f), Minor),
    // Hackney Road, across.
    Street(Offset(-400f, 590f), Offset(1500f, -50f), Major),
)

/** Street names: along the street. One that a route runs over is left out while the route is shown. */
private class StreetName(val text: String, val at: Offset, val upright: Boolean, val underRoute: Boolean = false)

private val StreetNames = listOf(
    StreetName("Bethnal Green Road", Offset(240f, 600f), false, underRoute = true),
    StreetName("Whitechapel Road", Offset(560f, 1150f), false),
    StreetName("Columbia Road", Offset(560f, 300f), false),
    StreetName("Vallance Road", Offset(330f, 725f), true, underRoute = true),
    StreetName("Brick Lane", Offset(760f, 1000f), true),
    StreetName("Brick Lane", Offset(760f, 490f), true, underRoute = true),
)

/** The canal: one smooth band of water across the north of the plan. */
private val Canal = listOf(
    Offset(-1000f, 170f), Offset(-300f, 120f), Offset(250f, 175f), Offset(650f, 110f), Offset(1100f, 160f), Offset(2000f, 100f),
)

/** Blocks one flat grey, streets the paper, water a quiet cool grey: three tones, nothing more. */
private val Blocks: Color get() = lerp(Rams.Paper, Rams.Ink, 0.15f)
private val Water = Color(0xFFBFC6CA)

/**
 * A window on the map, margin to margin, square corners. On it: the plan, then the other way in the
 * quiet ink, the route in ink, the place marked in ink, your position as the light; the scale if asked.
 */
@Composable
private fun MapWindow(
    view: View,
    modifier: Modifier,
    position: Offset? = null,
    route: List<Offset>? = null,
    other: List<Offset>? = null,
    mark: Offset? = null,
    scale: Boolean = false,
) {
    Canvas(modifier.fillMaxWidth().clipToBounds()) {
        val k = size.width / view.across
        fun p(o: Offset) = Offset((o.x - view.cx) * k + size.width / 2f, (o.y - view.cy) * k + size.height / 2f)

        drawRect(Blocks)
        val canal = Path().apply {
            val pts = Canal.map(::p)
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.lastIndex) {
                val mid = (pts[i] + pts[i + 1]) / 2f
                quadraticTo(pts[i].x, pts[i].y, mid.x, mid.y)
            }
            lineTo(pts.last().x, pts.last().y)
        }
        drawPath(canal, Water, style = Stroke(60f * k, join = StrokeJoin.Round))
        Streets.forEach { drawLine(Rams.Paper, p(it.a), p(it.b), it.width * k) }
        StreetNames.filter { route == null || !it.underRoute }.forEach { n ->
            val c = p(n.at)
            val text = 12.sp.toPx()
            val base = c.y + text * 0.35f
            if (n.upright) rotate(-90f, c) { drawCenteredText(n.text, c.x, base, text, Rams.QuietInk) }
            else drawCenteredText(n.text, c.x, base, text, Rams.QuietInk)
        }
        if (other != null) drawWay(other.map(::p), Rams.QuietInk, 2.dp)
        if (route != null) drawWay(route.map(::p), Rams.Ink, 4.dp)
        if (mark != null) {
            drawCircle(Rams.Paper, 8.dp.toPx(), p(mark))
            drawCircle(Rams.Ink, 6.dp.toPx(), p(mark))
        }
        if (position != null) {
            drawCircle(Rams.Paper, 6.dp.toPx(), p(position))
            drawCircle(Rams.Orange, 4.dp.toPx(), p(position))
        }
        if (scale) drawScaleBar(200f * k)
    }
}

private fun DrawScope.drawWay(points: List<Offset>, color: Color, width: Dp) {
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(path, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** The scale, as printed in a map's corner: 200 m as a ruled line with end ticks, in ink. */
private fun DrawScope.drawScaleBar(length: Float) {
    val x = 12.dp.toPx()
    val y = size.height - 14.dp.toPx()
    val w = 1.5.dp.toPx()
    val tick = 5.dp.toPx()
    drawLine(Rams.Ink, Offset(x, y), Offset(x + length, y), w)
    drawLine(Rams.Ink, Offset(x, y - tick), Offset(x, y + w / 2f), w)
    drawLine(Rams.Ink, Offset(x + length, y - tick), Offset(x + length, y + w / 2f), w)
    drawCenteredText("200 m", x + length / 2f, y - 6.dp.toPx(), 12.sp.toPx(), Rams.Ink)
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val mapsMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "maps-map" to { MapsMapMockup() },
    "maps-position" to { MapsPositionMockup() },
    "maps-search" to { MapsSearchMockup() },
    "maps-results" to { MapsResultsMockup() },
    "maps-no-results" to { MapsNoResultsMockup() },
    "maps-place" to { MapsPlaceMockup() },
    "maps-route-new" to { MapsRouteNewMockup() },
    "maps-route" to { MapsRouteMockup() },
    "maps-going" to { MapsGoingMockup() },
    "maps-off-route" to { MapsOffRouteMockup() },
)
