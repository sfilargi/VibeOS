/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.FieldLabel
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.Written

/*
 * Browser: opens the address the person gives, shows the page, and keeps only what the person keeps.
 *  - Browser is a place: its header says "Browser". The Address field comes first because it belongs
 *    to the whole place (it opens a page; it filters nothing, so it has no magnifier). Under it the
 *    choice of one, Pages or Bookmarks, as Mail's mailboxes. Open is the forward act; it waits in the
 *    quiet ink until an address is written, as Send does. Browser has no search of its own and no
 *    start page of sites: what is typed goes only to the address opened.
 *  - A web page is a thing opened: Header(null, back, close), then its Name. The name is the address's
 *    host, never the title the site gives itself, because only the address says truly who is speaking.
 *    The rest of the address and whether the connection is private are its state line. Not private is
 *    a warning, so it is said in red.
 *  - The page itself is someone else's: drawn on the site's own white sheet, in the site's own type,
 *    margin to margin with square corners, as Maps' window and Photos' pictures. Nothing of Browser is
 *    laid over it, and nothing of the site is laid over Browser.
 *  - Back is one key with one meaning, the screen you came from: the page before, while there is one,
 *    then Browser. There is no second arrow anywhere. Close is the cross's own meaning, "close this
 *    layer": it closes the page, which is forgotten; Pages returns to the list and leaves it open.
 *  - Browser keeps no history and no cookies unless the person turns them on for a site. What a site
 *    may do is asked once, in plain words, with two equal answers in the row above the footer (neither
 *    lit, neither red: Browser does not lean). The answer is then shown as a toggle under This site.
 *  - Bookmarked or not is on or off, so it is the toggle, as Maps' Saved. A bookmark is a thing: its
 *    page shows the full address before anything is sent to the site; Open is its act. Delete, Put
 *    back and Erase as in People and Photos.
 */

/** Browser: the address, the open pages. The count at the footer's left; Open waits at the right. */
@Composable
fun BrowserPagesMockup() = MockScreen(status = "20:10") {
    Header("Browser")
    AddressField(null)
    Choice(null, listOf("Pages", "Bookmarks"), chosen = 0)
    Spacer(Modifier.height(16.dp))
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        Entry("cityarchive.example", "The buried river")
        Hairline()
        Entry("trains.example", "Cambridge, Monday 14 December")
        Hairline()
        Entry("ryebread.example", "Rye bread with seeds")
        Hairline()
        Spacer(Modifier.height(16.dp))
        Label("Close on a page forgets it. Browser keeps no history.", size = 15.sp, color = Rams.QuietInk)
    }
    Footer {
        Label("3 open pages", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        HairlineButton("Open", onClick = {}, color = Rams.QuietInk)
    }
}

/** An address written: Open is ready, so it turns from the quiet ink to the ink. */
@Composable
fun BrowserAddressMockup() = MockScreen(status = "20:11") {
    Header("Browser")
    AddressField("cityarchive.example/walks")
    Choice(null, listOf("Pages", "Bookmarks"), chosen = 0)
    Spacer(Modifier.height(16.dp))
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        Entry("cityarchive.example", "The buried river")
        Hairline()
        Entry("trains.example", "Cambridge, Monday 14 December")
        Hairline()
        Entry("ryebread.example", "Rye bread with seeds")
        Hairline()
        Spacer(Modifier.height(16.dp))
        Label("Close on a page forgets it. Browser keeps no history.", size = 15.sp, color = Rams.QuietInk)
    }
    Footer {
        Label("3 open pages", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        HairlineButton("Open", onClick = {})
    }
}

/** No open pages: one quiet sentence where the list would start; the footer's left stays empty. */
@Composable
fun BrowserEmptyMockup() = MockScreen(status = "20:10") {
    Header("Browser")
    AddressField(null)
    Choice(null, listOf("Pages", "Bookmarks"), chosen = 0)
    Spacer(Modifier.height(28.dp))
    Label("No open pages.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Open", onClick = {}, color = Rams.QuietInk)
    }
}

/** Bookmarks: by their names under their letters, as People; the address beneath; Deleted at the end. */
@Composable
fun BrowserBookmarksMockup() = MockScreen(status = "20:12") {
    Header("Browser")
    AddressField(null)
    Choice(null, listOf("Pages", "Bookmarks"), chosen = 1)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("A")
        Entry("Along the Fleet", "cityarchive.example/walks/along-the-fleet")
        Section("C")
        Entry("Cambridge trains", "trains.example/kings-cross/cambridge")
        Section("R")
        Entry("Rye bread with seeds", "ryebread.example/seeded-rye")
        Section("T")
        Entry("The buried river", "cityarchive.example/rivers/the-buried-river")
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow("Deleted", "3 bookmarks, kept until you erase them")
    }
    Footer {
        Label("4 bookmarks", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        HairlineButton("Open", onClick = {}, color = Rams.QuietInk)
    }
}

/**
 * A page: its host as its name, the rest of the address and the connection beneath. The site's sheet,
 * then what Browser holds about it: Bookmark, and This site. Pages and Reload as a pair; Share forward.
 */
@Composable
fun BrowserPageMockup() = MockScreen(status = "20:14") {
    Header(null, back = "Browser", close = true)
    PageHead("cityarchive.example", "/rivers/the-buried-river")
    Sheet(Modifier.weight(1f)) { Article() }
    Spacer(Modifier.height(16.dp))
    PageRows(bookmarked = true, site = "Nothing allowed. It forgets you when its pages close")
    PageFooter()
}

/**
 * The site asks, once: the question in plain words where This site's rows stand, the same height, so
 * nothing moves. Two equal answers in the pair's place, neither lit, neither red. The page waits.
 */
@Composable
fun BrowserPageAskMockup() = MockScreen(status = "20:16") {
    Header(null, back = "cityarchive.example", close = true)
    PageHead("cityarchive.example", "/walks/along-the-fleet")
    Sheet(Modifier.weight(1f)) { Walk() }
    Spacer(Modifier.height(16.dp))
    Column(Modifier.fillMaxWidth().height(125.dp)) {
        Hairline()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Label("cityarchive.example asks for your position.", size = 17.sp)
            Spacer(Modifier.height(4.dp))
            Label(
                "If you allow it, it is used only while its pages are open. Your answer stays under This site.",
                size = 15.sp,
                color = Rams.QuietInk,
            )
        }
        Hairline()
    }
    Spacer(Modifier.height(16.dp))
    PairRow(
        { HairlineButton("Refuse", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Allow", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Share")
    }
}

/** A connection that is not private: the warning in red, in the state line, before anything is typed. */
@Composable
fun BrowserPageNotPrivateMockup() = MockScreen(status = "20:18") {
    Header(null, back = "Browser", close = true)
    PageHead("station-wifi.example", "/sign-in", secure = false)
    Sheet(Modifier.weight(1f)) { SignIn() }
    Spacer(Modifier.height(16.dp))
    PageRows(bookmarked = false, site = "Nothing allowed. It forgets you when its pages close")
    PageFooter()
}

/** Not reached: Browser says so in its own voice where the site's sheet would be. Nothing else moves. */
@Composable
fun BrowserPageUnreachableMockup() = MockScreen(status = "20:20") {
    Header(null, back = "Browser", close = true)
    Name("trains.example")
    Spacer(Modifier.height(8.dp))
    Label("/kings-cross/cambridge", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f)) {
        Spacer(Modifier.height(12.dp))
        Label("The page could not be reached. The phone has no internet connection.", size = 17.sp, color = Rams.QuietInk)
    }
    Spacer(Modifier.height(16.dp))
    PageRows(bookmarked = true, site = "Nothing allowed. It forgets you when its pages close")
    PageFooter()
}

/** This site: what it may do, each the system's toggle, its answer and when beneath. Asked once, changed here. */
@Composable
fun BrowserSiteMockup() = MockScreen(status = "20:17") {
    Header("This site", back = "cityarchive.example")
    Spacer(Modifier.height(16.dp))
    Label("What cityarchive.example may do on this phone. It asks once; you change it here.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Your position", "Allowed today. Used only while its pages are open", on = true)
    Hairline()
    SwitchRow("Camera", "Not allowed. It has not asked", on = false)
    Hairline()
    SwitchRow("Microphone", "Not allowed. It has not asked", on = false)
    Hairline()
    SwitchRow("Notifications", "Refused today. It cannot reach you", on = false)
    Hairline()
    SwitchRow("Cookies", "Not kept. It forgets you when its pages close", on = false)
    Hairline()
    Spacer(Modifier.weight(1f))
}

/** Share: a copy of the address, to a fixed list in a fixed order, as Photos. The page stays open. */
@Composable
fun BrowserShareMockup() = MockScreen(status = "20:15") {
    Header("Share", back = "cityarchive.example")
    Spacer(Modifier.height(16.dp))
    Label(
        "A copy of the address cityarchive.example/rivers/the-buried-river. The page stays open here.",
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    Hairline()
    PageRow("In Messages", "To a person, in a new message")
    Hairline()
    PageRow("In Mail", "In a new mail")
    Hairline()
    PageRow("In Notes", "In a new note")
    Hairline()
    Spacer(Modifier.weight(1f))
}

/**
 * A bookmark: the person's own thing, so its name is the person's (the page's title when it was kept).
 * The full address is shown before anything is sent. Delete at the left; Open, its one act, at the right.
 */
@Composable
fun BrowserBookmarkMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Browser")
    Name("The buried river")
    Spacer(Modifier.height(8.dp))
    Label("Bookmark  ·  Kept since 9 Dec", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
    Detail("cityarchive.example/rivers/the-buried-river", "Address")
    Hairline()
    PageRow("Edit", "Name and address")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Open")
    }
}

/** Deleted: the bookmarks deleted, newest first, each with when. Erasing is a page row, a second step. */
@Composable
fun BrowserDeletedMockup() = MockScreen(status = "20:13") {
    Header("Deleted", back = "Browser")
    Spacer(Modifier.height(16.dp))
    Detail("Weather, London", "weather.example/london  ·  Deleted today at 19:40")
    Hairline()
    Detail("Bus times", "buses.example/route/26  ·  Deleted 10 Dec")
    Hairline()
    Detail("Hotel Adler", "hotel-adler.example  ·  Deleted 2 Dec")
    Section("Erase")
    PageRow("Erase deleted bookmarks", "All 3, for good")
    Spacer(Modifier.weight(1f))
}

/** A deleted bookmark: its page as it was, with no Open. Put back is the forward act, as in People. */
@Composable
fun BrowserDeletedBookmarkMockup() = MockScreen(status = "20:13") {
    Header(null, back = "Deleted")
    Name("Weather, London")
    Spacer(Modifier.height(8.dp))
    Label("Deleted today at 19:40. Kept here until erased.", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
    Detail("weather.example/london", "Address")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/** Erasing, the second step: the loss in plain words, the red act at the footer's left, Back keeps them. */
@Composable
fun BrowserEraseMockup() = MockScreen(status = "20:13") {
    Header("Erase", back = "Deleted")
    Spacer(Modifier.height(16.dp))
    Label(
        "The 3 bookmarks in Deleted are erased from this phone. It cannot be undone. The pages stay on the web, at their addresses.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    BackNote("Back keeps them in Deleted.")
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase 3 bookmarks", onClick = {}, color = Rams.Red, main = true) }
}

/* Private parts: Browser's own. */

/** The Address field, as a form's field: its label above, an example when empty, the cursor when written. */
@Composable
private fun AddressField(typed: String?) {
    Spacer(Modifier.height(16.dp))
    FieldLabel("Address")
    if (typed == null) {
        Written(null, Modifier.fillMaxWidth(), example = "cityarchive.example")
    } else {
        Row(
            Modifier.fillMaxWidth().height(Grid.Band).clip(RoundedCornerShape(Grid.Corner)).background(Rams.LightTone)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(typed, size = 17.sp)
            Box(Modifier.width(2.dp).height(22.dp).background(Rams.Ink))
        }
    }
    Spacer(Modifier.height(20.dp))
}

/** A page or a bookmark in a list: 62dp, from the margin; the name, then what it is beneath, quiet. */
@Composable
private fun Entry(title: String, sub: String) {
    Column(Modifier.fillMaxWidth().height(62.dp), verticalArrangement = Arrangement.Center) {
        Label(title, size = 17.sp, maxLines = 1)
        Label(sub, size = 13.sp, color = Rams.QuietInk, maxLines = 1, ellipsis = true)
    }
}

/** The head of a page: the host as its name; the rest of the address and the connection beneath. */
@Composable
private fun PageHead(host: String, path: String, secure: Boolean = true) {
    Name(host)
    Spacer(Modifier.height(8.dp))
    if (secure) {
        Label("$path  ·  Private connection", size = 14.sp, color = Rams.QuietInk)
    } else {
        BasicText(
            buildAnnotatedString {
                append("$path  ·  ")
                withStyle(SpanStyle(color = Rams.Red)) { append("Not private: what you type can be read on the way") }
            },
            style = TextStyle(fontSize = 14.sp, color = Rams.QuietInk),
        )
    }
    Spacer(Modifier.height(16.dp))
}

/** What Browser holds about the page, under the sheet: Bookmark (on or off) and This site. 125dp. */
@Composable
private fun PageRows(bookmarked: Boolean, site: String) {
    Hairline()
    SwitchRow("Bookmark", if (bookmarked) "Kept in Bookmarks" else "Not kept", on = bookmarked)
    Hairline()
    PageRow("This site", site)
    Hairline()
    Spacer(Modifier.height(16.dp))
}

/** A page's pair and footer: Pages returns to the list and leaves the page open; Reload; Share forward. */
@Composable
private fun PageFooter() {
    PairRow(
        { HairlineButton("Pages", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Reload", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Share")
    }
}

/** A detail: the value, then its kind beneath, quiet. People's detail row. */
@Composable
private fun Detail(value: String, kind: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp)
        Label(kind, size = 13.sp, color = Rams.QuietInk, tabular = true)
    }
}

/* The site's sheet: someone else's page, drawn as a plain stand-in in the site's own white and type. */

private val SiteWhite = Color(0xFFFFFFFF)
private val SiteInk = Color(0xFF1C1C1C)
private val SiteGrey = Color(0xFF7A7A7A)
private val SiteLine = Color(0xFFDADADA)
private val SiteTone1 = Color(0xFFE4E4E2)
private val SiteTone2 = Color(0xFFC6C6C4)
private val SiteTone3 = Color(0xFF9A9A98)

/** The sheet: margin to margin, square corners, clipped where the screen ends it. */
@Composable
private fun Sheet(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clipToBounds().background(SiteWhite).padding(start = 16.dp, top = 16.dp, end = 16.dp), content = content)
}

@Composable
private fun SiteText(
    text: String,
    size: TextUnit,
    bold: Boolean = false,
    color: Color = SiteInk,
    serif: Boolean = true,
    lineHeight: TextUnit = TextUnit.Unspecified,
) = BasicText(
    text,
    style = TextStyle(
        fontFamily = if (serif) FontFamily.Serif else FontFamily.SansSerif,
        fontSize = size,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = color,
        lineHeight = lineHeight,
    ),
)

/** The site's own heading bar: its mark, its name, its sections. */
@Composable
private fun Masthead(name: String, sections: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp).background(SiteInk))
        Spacer(Modifier.width(8.dp))
        SiteText(name, 15.sp, bold = true)
        Spacer(Modifier.weight(1f))
        SiteText(sections, 12.sp, color = SiteGrey, serif = false)
    }
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(SiteLine))
    Spacer(Modifier.height(14.dp))
}

/** An article: title, byline, a picture stand-in, paragraphs with an underlined link. */
@Composable
private fun Article() {
    Masthead("City Archive", "Rivers   Streets   Walks")
    SiteText("The buried river", 26.sp, bold = true)
    Spacer(Modifier.height(4.dp))
    SiteText("Ruth Okafor  ·  12 December 2026", 12.sp, color = SiteGrey, serif = false)
    Spacer(Modifier.height(12.dp))
    Canvas(Modifier.fillMaxWidth().height(132.dp)) {
        val w = size.width
        val h = size.height
        drawRect(SiteTone1)
        drawRect(SiteTone2, Offset(w * 0.06f, h * 0.18f), Size(w * 0.16f, h * 0.46f))
        drawRect(SiteTone2, Offset(w * 0.26f, h * 0.08f), Size(w * 0.12f, h * 0.56f))
        drawRect(SiteTone2, Offset(w * 0.70f, h * 0.22f), Size(w * 0.22f, h * 0.42f))
        drawPath(
            Path().apply {
                moveTo(0f, h * 0.78f); cubicTo(w * 0.3f, h * 0.62f, w * 0.6f, h * 0.92f, w, h * 0.70f)
                lineTo(w, h); lineTo(0f, h); close()
            },
            SiteTone3,
        )
    }
    Spacer(Modifier.height(4.dp))
    SiteText("The Fleet near Ray Street, from an engraving of 1844.", 11.sp, color = SiteGrey, serif = false)
    Spacer(Modifier.height(12.dp))
    BasicText(
        buildAnnotatedString {
            append("The Fleet still runs beneath Farringdon Road. It has been a sewer since 1870, and only after heavy rain can it be heard through the grating outside the ")
            withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append("Coach and Horses") }
            append(". Its course can be walked in an afternoon, from the ponds on the Heath to the Thames at Blackfriars.")
        },
        style = TextStyle(fontFamily = FontFamily.Serif, fontSize = 15.sp, color = SiteInk, lineHeight = 22.sp),
    )
    Spacer(Modifier.height(12.dp))
    SiteText(
        "In 1846 the river burst its culvert after a storm and carried away three houses on Clerkenwell Road. The parish built the brick tunnel that still holds it.",
        15.sp,
        lineHeight = 22.sp,
    )
}

/** A walk: a map stand-in, the site's own button, the first steps. */
@Composable
private fun Walk() {
    Masthead("City Archive", "Rivers   Streets   Walks")
    SiteText("Along the Fleet", 26.sp, bold = true)
    Spacer(Modifier.height(4.dp))
    SiteText("3 km, from Hampstead Heath to Blackfriars", 12.sp, color = SiteGrey, serif = false)
    Spacer(Modifier.height(12.dp))
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val w = size.width
        val h = size.height
        drawRect(SiteTone1)
        for (i in 1..4) drawLine(SiteWhite, Offset(0f, h * i / 5f), Offset(w, h * i / 5f + h * 0.08f), 6.dp.toPx())
        for (i in 1..3) drawLine(SiteWhite, Offset(w * i / 4f, 0f), Offset(w * i / 4f - w * 0.05f, h), 6.dp.toPx())
        drawPath(
            Path().apply {
                moveTo(w * 0.12f, h * 0.05f); cubicTo(w * 0.3f, h * 0.4f, w * 0.55f, h * 0.3f, w * 0.62f, h * 0.6f)
                cubicTo(w * 0.68f, h * 0.85f, w * 0.8f, h * 0.9f, w * 0.88f, h * 0.98f)
            },
            SiteTone3,
            style = Stroke(4.dp.toPx()),
        )
    }
    Spacer(Modifier.height(12.dp))
    Box(Modifier.border(1.dp, SiteInk).padding(horizontal = 12.dp, vertical = 8.dp)) {
        SiteText("Show me on the map", 13.sp, serif = false)
    }
    Spacer(Modifier.height(12.dp))
    SiteText("1. Start at the ponds below Parliament Hill, where the river rises.", 15.sp, lineHeight = 22.sp)
    Spacer(Modifier.height(6.dp))
    SiteText("2. Follow Fleet Road down to Camden, keeping the railway on your left.", 15.sp, lineHeight = 22.sp)
    Spacer(Modifier.height(6.dp))
    SiteText("3. At King's Cross, cross Pancras Road and walk south along King's Cross Road.", 15.sp, lineHeight = 22.sp)
}

/** A sign-in page of a station's Wi-Fi: the site's own outlined fields and dark button. */
@Composable
private fun SignIn() {
    Masthead("Station Wi-Fi", "Help")
    SiteText("Free Wi-Fi", 26.sp, bold = true)
    Spacer(Modifier.height(8.dp))
    SiteText("Sign in with your email address to use the Wi-Fi for 60 minutes.", 15.sp, lineHeight = 22.sp)
    Spacer(Modifier.height(16.dp))
    listOf("Email", "Password").forEach {
        SiteText(it, 13.sp, serif = false)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(40.dp).border(1.dp, SiteTone3))
        Spacer(Modifier.height(12.dp))
    }
    Spacer(Modifier.height(4.dp))
    Box(Modifier.background(SiteInk).padding(horizontal = 20.dp, vertical = 10.dp)) {
        SiteText("Connect", 14.sp, color = SiteWhite, serif = false, bold = true)
    }
    Spacer(Modifier.height(16.dp))
    SiteText("By connecting you accept the terms of use.", 12.sp, color = SiteGrey, serif = false)
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val browserMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "browser-pages" to { BrowserPagesMockup() },
    "browser-address" to { BrowserAddressMockup() },
    "browser-empty" to { BrowserEmptyMockup() },
    "browser-bookmarks" to { BrowserBookmarksMockup() },
    "browser-page" to { BrowserPageMockup() },
    "browser-page-ask" to { BrowserPageAskMockup() },
    "browser-page-not-private" to { BrowserPageNotPrivateMockup() },
    "browser-page-unreachable" to { BrowserPageUnreachableMockup() },
    "browser-site" to { BrowserSiteMockup() },
    "browser-share" to { BrowserShareMockup() },
    "browser-bookmark" to { BrowserBookmarkMockup() },
    "browser-deleted" to { BrowserDeletedMockup() },
    "browser-deleted-bookmark" to { BrowserDeletedBookmarkMockup() },
    "browser-erase" to { BrowserEraseMockup() },
)
