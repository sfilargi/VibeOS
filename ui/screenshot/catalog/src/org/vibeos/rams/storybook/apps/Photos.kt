/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Section

/*
 * Photos. The photos and videos on this phone, in the order they were taken, newest first, grouped
 * by day as Notes and Mail group theirs. Nothing is made by the phone: no memories, no albums it
 * assembled, no "on this day", no faces it found, no edits it suggests.
 *  - The grid: four columns of 88dp squares (two tiles), 8dp apart, the gap between equal buttons.
 *    Square corners, as Camera's viewfinder: a photo is a print, not a control.
 *  - Nothing is drawn over a picture (Camera's rule). What the grid says about a picture sits in one
 *    caption line under it: the time it was taken, as every list starts with its time; "Video" after
 *    it where it is one, as Messages says "Automated"; and, while choosing, the light at the right end.
 *  - A photo's page is the page of a thing: its name is when it was taken, its state line how. The
 *    photo is shown whole, margin to margin, at its own shape. No swiping: Earlier and Later are a pair
 *    above the footer, as Calendar's months, time running left to right.
 *  - Delete is one step, to Deleted (a page row at the end of the grid); Put back returns it; Erase
 *    takes two steps. Exactly as People.
 *  - Share opens a fixed page of where a copy can go. No people suggested, no ranked targets.
 */

/** The grid: days as section labels, newest first. The count at the footer's left, Select at its right. */
@Composable
fun PhotosGridMockup() = MockScreen(status = "20:10") {
    Header("Photos")
    Column(Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())) {
        Day("Today", today)
        Day("Yesterday", yesterday)
        Day("Friday 11 December", friday)
    }
    Spacer(Modifier.height(8.dp))
    Footer {
        Label("248 photos, 6 videos", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("Select")
    }
}

/** The end of the grid, scrolled down: after the oldest day, Deleted, the one row that opens a page. */
@Composable
fun PhotosGridEndMockup() = MockScreen(status = "20:10") {
    Header("Photos")
    Column(Modifier.weight(1f).clipToBounds()) {
        Day("Saturday 10 October", october10)
        Day("Sunday 4 October", october4)
        Spacer(Modifier.height(16.dp))
        Hairline()
        PageRow("Deleted", "7 photos, kept for 30 days")
    }
    Spacer(Modifier.height(8.dp))
    Footer {
        Label("248 photos, 6 videos", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("Select")
    }
}

/** No photos: said once, where the grid would start. Nothing to choose, so the footer is empty. */
@Composable
fun PhotosEmptyMockup() = MockScreen(status = "20:10") {
    Header("Photos")
    Spacer(Modifier.height(28.dp))
    Label("No photos.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
}

/**
 * A photo: the page of a thing. Its name is when it was taken; the state line says how and its size.
 * Shown whole. Earlier and Later step through the photos; Delete at the left, Share at the right.
 */
@Composable
fun PhotosPhotoMockup() = MockScreen(status = "20:11") {
    Header(null, back = "Photos")
    Picture("Yesterday at 18:12", "Main lens  ·  3.1 MB", Pic(1, aspect = 4f / 3f))
    Spacer(Modifier.weight(1f))
    Steps(later = true)
    ThingFooter()
}

/**
 * The newest photo, opened from Camera's Photos key: Back returns to Camera. There is nothing later,
 * so Later's place stays empty and Earlier keeps its own.
 */
@Composable
fun PhotosLatestMockup() = MockScreen(status = "20:10") {
    Header(null, back = "Camera")
    Picture("Today at 20:09", "Main lens  ·  2.8 MB", Pic(14, aspect = 3f / 4f))
    Spacer(Modifier.weight(1f))
    Steps(later = false)
    ThingFooter()
}

/**
 * A video: the same page. It opens still, on its first frame; it plays only when Play is touched,
 * a command under the frame. Its length is in the state line, once.
 */
@Composable
fun PhotosVideoMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Photos")
    Picture("Yesterday at 17:40", "Video  ·  0:42  ·  48 MB", Pic(10, aspect = 16f / 9f))
    Spacer(Modifier.height(16.dp))
    HairlineButton("Play", onClick = {}, Modifier.width(Grid.Button))
    Spacer(Modifier.weight(1f))
    Steps(later = true)
    ThingFooter()
}

/**
 * Choosing several: a place of its own, reached by Select. Every picture shows its light at the
 * right of its caption; the chosen ones are lit. Delete, red, at the left, says how many; Share at the right.
 */
@Composable
fun PhotosSelectMockup() = MockScreen(status = "20:13") {
    Header("Select", back = "Photos")
    Column(Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())) {
        Day("Today", today, choosing = true)
        Day("Yesterday", yesterday, choosing = true)
        Day("Friday 11 December", friday, choosing = true)
    }
    Spacer(Modifier.height(8.dp))
    Footer {
        HairlineButton("Delete 3", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Share")
    }
}

/**
 * Share: where a copy goes, a fixed list in a fixed order. The photo stays here. No people the phone
 * picked, no apps ranked by use: the person chooses in the app they choose.
 */
@Composable
fun PhotosShareMockup() = MockScreen(status = "20:11") {
    Header("Share", back = "Photos")
    Spacer(Modifier.height(16.dp))
    Label("A copy of 1 photo, 3.1 MB. The photo stays here.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Hairline()
    PageRow("In Messages", "To a person, in a new message")
    Hairline()
    PageRow("In Mail", "As an attachment to a new mail")
    Hairline()
    PageRow("In Files", "A copy in a folder you choose")
    Hairline()
    Spacer(Modifier.weight(1f))
}

/**
 * Deleted: the pictures deleted, grouped by the day they were deleted. A picture opens its page, to
 * put it back. Erasing is the page row at the end: a second step, never a single touch. As People.
 */
@Composable
fun PhotosDeletedMockup() = MockScreen(status = "20:15") {
    Header("Deleted", back = "Photos")
    Day("Deleted today", deletedToday)
    Day("Deleted Wednesday 9 December", deletedEarlier)
    Section("Erase")
    PageRow("Erase deleted photos", "All 7, for good")
    Spacer(Modifier.weight(1f))
}

/** A deleted photo: its page as it was, with one act, Put back, as a deleted person's page. */
@Composable
fun PhotosDeletedPhotoMockup() = MockScreen(status = "20:15") {
    Header(null, back = "Deleted")
    Picture("Today at 12:31", "Deleted today at 20:14. Kept here for 30 days.", Pic(11, aspect = 3f / 4f))
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/** Erasing, the second step: the loss in plain words, the red act at the footer's left, Back keeps them. */
@Composable
fun PhotosEraseMockup() = MockScreen(status = "20:15") {
    Header("Erase", back = "Deleted")
    Spacer(Modifier.height(16.dp))
    Label(
        "The 7 photos in Deleted are erased from this phone. It cannot be undone. " +
            "Copies you shared stay where you sent them.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase 7 photos", onClick = {}, color = Rams.Red, main = true) }
}

/* Sample pictures: a scene, mirrored or not, the time taken, whether it is a video, whether chosen. */

private class Pic(
    val scene: Int,
    val flip: Boolean = false,
    val time: String = "",
    val video: Boolean = false,
    val chosen: Boolean = false,
    val aspect: Float = 1f,
)

private val today = listOf(
    Pic(14, time = "20:09"), Pic(4, time = "19:30", chosen = true), Pic(2, true, "16:05"),
    Pic(7, time = "14:48", chosen = true), Pic(1, true, "12:02"),
)
private val yesterday = listOf(
    Pic(1, time = "18:12"), Pic(10, time = "17:40", video = true), Pic(0, true, "17:02", chosen = true),
    Pic(5, time = "15:20"), Pic(8, true, "13:11"), Pic(3, time = "11:46"), Pic(9, true, "09:05"),
)
private val friday = listOf(Pic(6, time = "21:14"), Pic(13, time = "19:50"), Pic(12, true, "08:03"), Pic(2, time = "07:55"))
private val october10 = listOf(Pic(8, time = "16:40"), Pic(1, true, "16:12"), Pic(5, true, "15:03"), Pic(0, time = "11:20"), Pic(13, true, "10:02"))
private val october4 = listOf(Pic(3, true, "18:30"), Pic(9, time = "18:05"), Pic(12, time = "12:44"))
private val deletedToday = listOf(Pic(11, time = "13 Dec"), Pic(3, time = "10 Dec"), Pic(12, time = "10 Dec"))
private val deletedEarlier = listOf(Pic(7, true, "8 Dec"), Pic(2, time = "6 Dec"), Pic(10, true, "6 Dec"), Pic(5, time = "2 Dec"))

/* Private parts. */

/** A day: its section label, then rows of four pictures, each with its caption line. */
@Composable
private fun Day(label: String, pics: List<Pic>, choosing: Boolean = false) {
    Section(label)
    Spacer(Modifier.height(8.dp))
    pics.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { Cell(it, choosing, Modifier.weight(1f)) }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** One picture in the grid: the square, then its caption, the time, "Video", and while choosing the light. */
@Composable
private fun Cell(pic: Pic, choosing: Boolean, modifier: Modifier) = Column(modifier) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) { picture(pic.scene, pic.flip) }
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(pic.time, size = 13.sp, color = Rams.QuietInk, tabular = true)
        if (pic.video) {
            Spacer(Modifier.width(6.dp))
            Label("Video", size = 13.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        if (choosing) Light(on = pic.chosen)
    }
}

/** A picture's page: its name, its state line, then the picture whole, margin to margin. */
@Composable
private fun Picture(name: String, state: String, pic: Pic) {
    Name(name)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Canvas(Modifier.fillMaxWidth().aspectRatio(pic.aspect).clipToBounds()) { picture(pic.scene, pic.flip) }
}

/** Earlier and Later: the pair above the footer. At the newest picture Later's place stays empty. */
@Composable
private fun Steps(later: Boolean) = PairRow(
    { HairlineButton("Earlier", onClick = {}, Modifier.width(Grid.Button)) },
    { if (later) HairlineButton("Later", onClick = {}, Modifier.width(Grid.Button)) },
)

/** A picture's footer: Delete, red, at the left (one step, to Deleted); Share at the right. */
@Composable
private fun ThingFooter() = Footer {
    HairlineButton("Delete", onClick = {}, color = Rams.Red)
    Spacer(Modifier.weight(1f))
    ForwardButton("Share")
}

/* Stand-in pictures: flat greys between the paper and the ink, as Camera's viewfinder. */

private fun tone(t: Float): Color = lerp(Rams.Paper, Rams.Ink, t)

/** One of fifteen scenes, mirrored when [flip], cropped to whatever shape it is drawn in. */
private fun DrawScope.picture(scene: Int, flip: Boolean) = clipRect {
    scale(if (flip) -1f else 1f, 1f) {
        val w = size.width
        val h = size.height
        val m = minOf(w, h)
        when (scene % 15) {
            0 -> { // Hills under a pale sun.
                drawRect(tone(0.14f))
                drawCircle(tone(0.04f), m * 0.10f, Offset(w * 0.72f, h * 0.26f))
                drawOval(tone(0.42f), Offset(-w * 0.35f, h * 0.58f), Size(w * 1.2f, h * 0.8f))
                drawOval(tone(0.58f), Offset(w * 0.35f, h * 0.70f), Size(w * 1.0f, h * 0.7f))
            }
            1 -> { // The sea, a boat on the horizon, a strip of beach.
                drawRect(tone(0.16f))
                drawRect(tone(0.44f), Offset(0f, h * 0.52f), Size(w, h * 0.48f))
                drawRect(tone(0.56f), Offset(0f, h * 0.70f), Size(w, h * 0.12f))
                drawRect(tone(0.26f), Offset(0f, h * 0.82f), Size(w, h * 0.18f))
                val boat = Path().apply {
                    moveTo(w * 0.28f, h * 0.52f); lineTo(w * 0.34f, h * 0.38f); lineTo(w * 0.34f, h * 0.52f); close()
                }
                drawPath(boat, tone(0.72f))
            }
            2 -> { // A person against a wall.
                drawRect(tone(0.24f))
                drawOval(tone(0.66f), Offset(w * 0.16f, h * 0.68f), Size(w * 0.68f, h * 0.6f))
                drawRect(tone(0.44f), Offset(w * 0.44f, h * 0.52f), Size(w * 0.12f, h * 0.2f))
                drawCircle(tone(0.80f), m * 0.20f, Offset(w * 0.5f, h * 0.38f))
                drawCircle(tone(0.44f), m * 0.17f, Offset(w * 0.5f, h * 0.42f))
            }
            3 -> { // A house front, its windows and door.
                drawRect(tone(0.12f))
                drawRect(tone(0.36f), Offset(w * 0.12f, h * 0.22f), Size(w * 0.76f, h * 0.78f))
                for (r in 0..2) for (c in 0..2) {
                    drawRect(tone(0.70f), Offset(w * (0.2f + c * 0.22f), h * (0.30f + r * 0.18f)), Size(w * 0.14f, h * 0.11f))
                }
                drawRect(tone(0.80f), Offset(w * 0.42f, h * 0.84f), Size(w * 0.16f, h * 0.16f))
            }
            4 -> { // A cup and a plate on a table.
                drawRect(tone(0.30f))
                drawRect(tone(0.18f), Offset(0f, h * 0.62f), Size(w, h * 0.38f))
                drawOval(tone(0.06f), Offset(w * 0.18f, h * 0.70f), Size(w * 0.5f, h * 0.14f))
                drawRect(tone(0.62f), Offset(w * 0.34f, h * 0.48f), Size(w * 0.18f, h * 0.26f))
                drawCircle(tone(0.62f), m * 0.06f, Offset(w * 0.55f, h * 0.58f), style = Stroke(m * 0.025f))
            }
            5 -> { // A tree in a field.
                drawRect(tone(0.10f))
                drawRect(tone(0.38f), Offset(0f, h * 0.72f), Size(w, h * 0.28f))
                drawRect(tone(0.70f), Offset(w * 0.47f, h * 0.45f), Size(w * 0.06f, h * 0.3f))
                drawCircle(tone(0.56f), m * 0.24f, Offset(w * 0.5f, h * 0.40f))
            }
            6 -> { // A window at night, from inside.
                drawRect(tone(0.76f))
                drawRect(tone(0.20f), Offset(w * 0.28f, h * 0.14f), Size(w * 0.46f, h * 0.48f))
                drawRect(tone(0.76f), Offset(w * 0.50f, h * 0.14f), Size(w * 0.02f, h * 0.48f))
                drawRect(tone(0.76f), Offset(w * 0.28f, h * 0.36f), Size(w * 0.46f, h * 0.02f))
                drawRect(tone(0.60f), Offset(0f, h * 0.80f), Size(w, h * 0.2f))
            }
            7 -> { // A street running away between buildings.
                drawRect(tone(0.12f))
                drawPath(Path().apply { moveTo(0f, 0f); lineTo(w * 0.38f, h * 0.36f); lineTo(w * 0.38f, h * 0.66f); lineTo(0f, h); close() }, tone(0.46f))
                drawPath(Path().apply { moveTo(w, h * 0.1f); lineTo(w * 0.60f, h * 0.40f); lineTo(w * 0.60f, h * 0.66f); lineTo(w, h); close() }, tone(0.32f))
                drawPath(Path().apply { moveTo(w * 0.38f, h * 0.66f); lineTo(w * 0.60f, h * 0.66f); lineTo(w, h); lineTo(0f, h); close() }, tone(0.64f))
            }
            8 -> { // Mountains with snow.
                drawRect(tone(0.08f))
                drawPath(Path().apply { moveTo(-w * 0.1f, h); lineTo(w * 0.36f, h * 0.30f); lineTo(w * 0.82f, h); close() }, tone(0.50f))
                drawPath(Path().apply { moveTo(w * 0.30f, h); lineTo(w * 0.72f, h * 0.44f); lineTo(w * 1.1f, h); close() }, tone(0.66f))
                drawPath(Path().apply { moveTo(w * 0.29f, h * 0.41f); lineTo(w * 0.36f, h * 0.30f); lineTo(w * 0.43f, h * 0.41f); close() }, tone(0.02f))
            }
            9 -> { // A town at night under the moon.
                drawRect(tone(0.82f))
                drawCircle(tone(0.10f), m * 0.08f, Offset(w * 0.24f, h * 0.24f))
                listOf(0f to 0.58f, 0.22f to 0.46f, 0.42f to 0.62f, 0.62f to 0.40f, 0.82f to 0.54f).forEach { (x, top) ->
                    drawRect(tone(0.92f), Offset(w * x, h * top), Size(w * 0.2f, h * (1f - top)))
                    drawRect(tone(0.40f), Offset(w * (x + 0.06f), h * (top + 0.1f)), Size(w * 0.04f, h * 0.04f))
                }
            }
            10 -> { // A bicycle by a wall.
                drawRect(tone(0.20f))
                drawRect(tone(0.34f), Offset(0f, h * 0.78f), Size(w, h * 0.22f))
                val wheel = Stroke(m * 0.03f)
                drawCircle(tone(0.78f), m * 0.16f, Offset(w * 0.30f, h * 0.66f), style = wheel)
                drawCircle(tone(0.78f), m * 0.16f, Offset(w * 0.70f, h * 0.66f), style = wheel)
                drawPath(Path().apply { moveTo(w * 0.30f, h * 0.66f); lineTo(w * 0.46f, h * 0.44f); lineTo(w * 0.62f, h * 0.44f); lineTo(w * 0.70f, h * 0.66f); moveTo(w * 0.46f, h * 0.44f); lineTo(w * 0.52f, h * 0.66f); lineTo(w * 0.62f, h * 0.44f) }, tone(0.78f), style = wheel)
            }
            11 -> { // A page of notes on a desk, photographed to keep.
                drawRect(tone(0.48f))
                drawRect(tone(0.04f), Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.78f))
                for (i in 0..6) drawRect(tone(0.40f), Offset(w * 0.26f, h * (0.22f + i * 0.09f)), Size(w * (if (i % 3 == 2) 0.30f else 0.48f), h * 0.018f))
            }
            12 -> { // Flowers in a vase.
                drawRect(tone(0.16f))
                drawRect(tone(0.50f), Offset(w * 0.40f, h * 0.58f), Size(w * 0.20f, h * 0.34f))
                drawRect(tone(0.30f), Offset(0f, h * 0.92f), Size(w, h * 0.08f))
                listOf(0.32f to 0.36f, 0.50f to 0.28f, 0.66f to 0.38f, 0.44f to 0.46f).forEachIndexed { i, (x, y) ->
                    drawCircle(tone(if (i % 2 == 0) 0.62f else 0.38f), m * 0.09f, Offset(w * x, h * y))
                }
            }
            13 -> { // A bridge over a river.
                drawRect(tone(0.12f))
                drawRect(tone(0.40f), Offset(0f, h * 0.62f), Size(w, h * 0.38f))
                drawArc(tone(0.70f), 180f, 180f, false, Offset(w * 0.1f, h * 0.36f), Size(w * 0.8f, h * 0.5f), style = Stroke(m * 0.05f))
                drawRect(tone(0.70f), Offset(0f, h * 0.58f), Size(w, h * 0.04f))
            }
            else -> { // A room: window, table, a radio.
                drawRect(tone(0.30f))
                drawRect(tone(0.10f), Offset(w * 0.08f, h * 0.10f), Size(w * 0.40f, h * 0.42f))
                drawRect(tone(0.30f), Offset(w * 0.275f, h * 0.10f), Size(w * 0.025f, h * 0.42f))
                drawRect(tone(0.48f), Offset(0f, h * 0.70f), Size(w, h * 0.30f))
                drawRect(tone(0.14f), Offset(w * 0.50f, h * 0.555f), Size(w * 0.40f, h * 0.145f))
                drawCircle(tone(0.55f), w * 0.04f, Offset(w * 0.81f, h * 0.63f))
                drawRect(tone(0.72f), Offset(w * 0.18f, h * 0.62f), Size(w * 0.11f, h * 0.08f))
            }
        }
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val photosMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "photos-grid" to { PhotosGridMockup() },
    "photos-grid-end" to { PhotosGridEndMockup() },
    "photos-empty" to { PhotosEmptyMockup() },
    "photos-photo" to { PhotosPhotoMockup() },
    "photos-latest" to { PhotosLatestMockup() },
    "photos-video" to { PhotosVideoMockup() },
    "photos-select" to { PhotosSelectMockup() },
    "photos-share" to { PhotosShareMockup() },
    "photos-deleted" to { PhotosDeletedMockup() },
    "photos-deleted-photo" to { PhotosDeletedPhotoMockup() },
    "photos-erase" to { PhotosEraseMockup() },
)
