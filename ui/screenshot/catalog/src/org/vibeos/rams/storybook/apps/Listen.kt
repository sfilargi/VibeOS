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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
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
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Scale
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow

/*
 * Listen: music and podcasts, after the Braun T 1000, the TP 1 and the audio 1. A shelf of what the
 * person owns, and one instrument to play it. Nothing is offered, ranked or played unasked.
 *  - Music and Podcasts are a choice of one, as Mail's mailboxes: Settings' row of light buttons.
 *  - Music is what lies in the Music folder in Files, as albums ordered by their names as written,
 *    under their letters, as People orders names. A cover is the album's own picture, so it keeps a
 *    picture's square corners: it must not look like an app's rounded tile (rule 5).
 *  - Podcasts arrive, so they are Mail's TimeRow, grouped by day, the orange light for new at the
 *    right of the name line, "2 new" at the footer's left. Only podcasts the person added by their
 *    address are there; Listen has no directory, no charts, no "for you".
 *  - Opening a thing never makes a sound. A track or an episode opens its page, which is the player;
 *    it plays only when Play is touched. Play and Pause are one function, the run key, and share the
 *    footer's right at one width, as Start and Stop do in Clock.
 *  - The position is an instrument, as the T 1000 tunes a station: a scale in minutes with its fill
 *    and the orange needle, set by moving the needle. Its figures are the scale, so there is no
 *    "2:31 / 5:47" beside it (rule 4). Media is the system's media volume, the same scale in the same
 *    words as in Controls, so the hand finds it here too.
 *  - What plays next is said, never guessed: an album plays on only if its "Play on" toggle is on,
 *    and stops at its last track; an episode always stops at its end. The state line says which.
 *  - "In the player" sits beside the name of what is loaded, where Mail says "Automated". The Player
 *    key, alone at the left of the row above the footer, returns to it from the library.
 *  - Delete and Erase as in every app: Delete keeps the album or the episode in Deleted, the page row
 *    at the end of each list; Put back returns it; Erase is a second page.
 */

/** Music: the albums under their letters, the cover at the margin, the name on the text column. */
@Composable
fun ListenMusicMockup() = MockScreen(status = "20:10") {
    Header("Listen")
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Music", "Podcasts"), chosen = 0)
    Spacer(Modifier.height(8.dp))
    Field("Search music", Modifier.fillMaxWidth(), search = true)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("A")
        Album(Cover.Rain, "After the Rain", "Mira Solberg  ·  2021")
        Album(Cover.Arbour, "Arbour", "Field Hours  ·  2016", line = false)
        Section("B")
        Album(Cover.BlueHour, "Blue Hour Studies", "Tomas Ek  ·  2018", line = false)
        Section("F")
        Album(Cover.FieldNotes, "Field Notes", "Lena Hartmann Trio  ·  2019", loaded = true, line = false)
        Section("L")
        Album(Cover.LowLight, "Low Light", "Ana Prado  ·  2020", line = false)
    }
    PlayerPair()
    Footer {
        Label("38 albums", size = 15.sp, color = Rams.QuietInk)
    }
}

/** Podcasts: the episodes as they arrived, Mail's rows; Deleted at the end of the list. New podcast at the right. */
@Composable
fun ListenPodcastsMockup() = MockScreen(status = "20:10") {
    Header("Listen")
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Music", "Podcasts"), chosen = 1)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Today")
        Episode("06:00", "Slow Radio Notes", "The sound of snow", new = true)
        RowLine()
        Episode("05:30", "Workshop Hour", "Joinery without screws", new = true)
        Section("Yesterday")
        Episode("18:00", "City Archive", "The buried river", loaded = true)
        Section("This week")
        Episode("9 Dec", "Long Read Aloud", "A house in winter, part 2")
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow("Deleted", "3, kept until you erase them")
    }
    PlayerPair()
    Footer {
        Label("2 new", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New podcast")
    }
}

/**
 * Nothing to play: said once where the list would start, with where music comes from. Nothing is
 * loaded, so the Player key's place stays empty; the footer is empty too.
 */
@Composable
fun ListenEmptyMockup() = MockScreen(status = "20:10") {
    Header("Listen")
    Spacer(Modifier.height(16.dp))
    Choice(null, listOf("Music", "Podcasts"), chosen = 0)
    Spacer(Modifier.height(28.dp))
    Label("No music in the Music folder of Files.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {}
}

/**
 * An album: a thing, so its name is the page's first line. "Play on" is the person's rule for what
 * follows a track, the system's toggle, its meaning in words beneath. The tracks in their order, each
 * with its length at the right. Delete at the left; Play, from the first track, at the right.
 */
@Composable
fun ListenAlbumMockup() = MockScreen(status = "20:10") {
    Header(null, back = "Listen")
    Name("Field Notes")
    Spacer(Modifier.height(8.dp))
    Label("Lena Hartmann Trio  ·  2019  ·  8 tracks, 42 min", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow("Play on", "Plays to the last track, then stops", on = true)
    Hairline()
    Column(Modifier.weight(1f).clipToBounds()) {
        Track("Morning Light", "4:12")
        Hairline()
        Track("Paper Boats", "5:03")
        Hairline()
        Track("Northern Window", "5:47", loaded = true)
        Hairline()
        Track("Slow Tide", "6:20")
        Hairline()
        Track("Small Hours", "3:58")
        Hairline()
        Track("Linen", "4:41")
        Hairline()
        Track("Long Shadow", "7:05")
        Hairline()
        Track("Home Again", "4:30")
    }
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        RunKey("Play")
    }
}

/**
 * A track playing: its page is the player. The cover, the position on its scale in minutes, the
 * Media scale as in Controls. Previous and Next stay within the album the person chose. Pause in
 * Play's place. The state line says what happens at the end.
 */
@Composable
fun ListenPlayingMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Field Notes")
    Name("Northern Window")
    Spacer(Modifier.height(8.dp))
    Label("Lena Hartmann Trio  ·  Track 3 of 8  ·  Stops after track 8", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(20.dp))
    CoverImage(Cover.FieldNotes)
    Spacer(Modifier.height(20.dp))
    Position(length = 347, at = 151, minor = 30, major = 60)
    Spacer(Modifier.height(8.dp))
    Scale("Media", 33)
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("Previous", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("Next", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        RunKey("Pause")
    }
}

/**
 * An episode, opened: silent, at the place it was left (31 minutes in), waiting for Play. It stops at
 * its end; nothing follows. Skipping is in fixed steps either way, the same both ways. Delete at the left.
 */
@Composable
fun ListenEpisodeMockup() = MockScreen(status = "20:14") {
    Header(null, back = "Listen")
    Name("The buried river")
    Spacer(Modifier.height(8.dp))
    Label("City Archive  ·  Yesterday at 18:00  ·  Stops at its end", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(20.dp))
    CoverImage(Cover.River)
    Spacer(Modifier.height(20.dp))
    Position(length = 3480, at = 1860, minor = 300, major = 600)
    Spacer(Modifier.height(8.dp))
    Scale("Media", 33)
    Spacer(Modifier.weight(1f))
    PairRow(
        { HairlineButton("−15 s", onClick = {}, Modifier.width(Grid.Button)) },
        { HairlineButton("+15 s", onClick = {}, Modifier.width(Grid.Button)) },
    )
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        RunKey("Play")
    }
}

/**
 * A new podcast: the person gives its address; Listen has no directory to pick from. When Listen asks
 * for new episodes is said once, in a quiet line. Save waits in the quiet ink until there is an address.
 */
@Composable
fun ListenNewPodcastMockup() = MockScreen(status = "20:16") {
    Header("New podcast", back = "Listen", close = false)
    Spacer(Modifier.height(16.dp))
    FormField("Address", null, example = "cityarchive.example/feed")
    Label(
        "Listen asks this address for new episodes when you open Podcasts, and at no other time.",
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(12.dp))
    BackNote("Back leaves Listen as it was.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
    }
}

/** Deleted: albums and episodes, newest first, each with when. Erasing is a page row, a second step. */
@Composable
fun ListenDeletedMockup() = MockScreen(status = "20:18") {
    Header("Deleted", back = "Listen")
    Spacer(Modifier.height(16.dp))
    Detail("Winter tides", "Episode, Slow Radio Notes  ·  Deleted today at 19:40")
    Hairline()
    Detail("Early Songs", "Album, Tomas Ek  ·  Deleted 10 Dec")
    Hairline()
    Detail("Glue and clamps", "Episode, Workshop Hour  ·  Deleted 2 Dec")
    Section("Erase")
    PageRow("Erase deleted", "All 3, from this phone, for good")
    Spacer(Modifier.weight(1f))
}

/** A deleted episode: its page as it was, with no player. Put back is the forward act, as in Mail and People. */
@Composable
fun ListenDeletedEpisodeMockup() = MockScreen(status = "20:18") {
    Header(null, back = "Deleted")
    Name("Winter tides")
    Spacer(Modifier.height(8.dp))
    Label("Slow Radio Notes  ·  Deleted today, kept until erased", size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(20.dp))
    CoverImage(Cover.Snow)
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/* Private parts. */

/** The Player key: alone, pair width, at the left of the row above the footer. It opens what is loaded. */
@Composable
private fun PlayerPair() = PairRow({ HairlineButton("Player", onClick = {}, Modifier.width(Grid.Button)) }, {})

/** The run key: Play and Pause share one place at one width, so it never moves or changes size. */
@Composable
private fun RunKey(word: String) = HairlineButton(word, onClick = {}, Modifier.width(Grid.Button))

/** The quiet words beside a name that say it is loaded, where Mail says "Automated". */
@Composable
private fun InThePlayer() {
    Spacer(Modifier.width(8.dp))
    Label("In the player", size = 13.sp, color = Rams.QuietInk)
}

/** An album: the cover at the margin, square as a picture is; its name and artist on the text column. 64dp. */
@Composable
private fun Album(cover: Cover, title: String, sub: String, loaded: Boolean = false, line: Boolean = true) {
    Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(Grid.Tile)) { drawCover(cover) }
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(title, size = 17.sp)
                if (loaded) InThePlayer()
            }
            Label(sub, size = 13.sp, color = Rams.QuietInk, tabular = true)
        }
    }
    if (line) RowLine()
}

/** An episode in the list: Mail's row, the podcast where Mail has the sender, the episode where it has the subject. */
@Composable
private fun Episode(time: String, podcast: String, title: String, new: Boolean = false, loaded: Boolean = false) =
    TimeRow(time) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(podcast, size = 17.sp, weight = FontWeight.Medium)
            if (loaded) InThePlayer()
            Spacer(Modifier.weight(1f))
            if (new) Light(on = true)
        }
        Spacer(Modifier.height(2.dp))
        Label(title, size = 15.sp, maxLines = 2, ellipsis = true)
    }

/** A track: its name, its length at the right edge in the quiet ink. 62dp; the loaded one says so beneath. */
@Composable
private fun Track(title: String, length: String, loaded: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, size = 17.sp)
            if (loaded) Label("In the player", size = 13.sp, color = Rams.QuietInk)
        }
        Label(length, size = 15.sp, color = Rams.QuietInk, tabular = true)
    }
}

/** A deleted thing: its name, then what it is and when it went, quiet. People's detail row. */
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

/**
 * The position: a scale in minutes, as the T 1000 marks its bands. Short ticks every [minor] seconds,
 * long ticks with their minute every [major], a long tick at the end. The fill is what has been heard;
 * the orange needle is the place. Drawn as the system's scale is, so the two read as one family.
 */
@Composable
private fun Position(length: Int, at: Int, minor: Int, major: Int) {
    Label("Position", size = 17.sp)
    Spacer(Modifier.height(6.dp))
    Canvas(Modifier.fillMaxWidth().height(48.dp)) { drawPosition(length, at, minor, major) }
}

private fun DrawScope.drawPosition(length: Int, at: Int, minor: Int, major: Int) {
    val pad = 8.dp.toPx()
    val w = size.width - 2 * pad
    val base = 12.dp.toPx()
    fun x(t: Int) = pad + w * t / length
    drawLine(Rams.QuietInk, Offset(pad, base), Offset(pad + w, base), 1f)
    for (t in 0..length step minor) {
        val long = t % major == 0
        drawLine(Rams.QuietInk, Offset(x(t), base), Offset(x(t), base + (if (long) 10.dp else 5.dp).toPx()), 1f)
        if (long) drawCenteredText((t / 60).toString(), x(t), base + 28.dp.toPx(), 11.sp.toPx(), Rams.QuietInk)
    }
    drawLine(Rams.QuietInk, Offset(x(length), base), Offset(x(length), base + 10.dp.toPx()), 1f)
    val vx = x(at)
    drawLine(Rams.Ink, Offset(pad, base), Offset(vx, base), 2.dp.toPx())
    drawLine(Rams.Orange, Offset(vx, 0f), Offset(vx, base + 14.dp.toPx()), 2.dp.toPx())
    drawRect(Rams.Orange, Offset(vx - 4.dp.toPx(), 0f), Size(8.dp.toPx(), 5.dp.toPx()))
}

/** The cover on a thing's page: margin to margin, square, square corners, as a picture is. */
@Composable
private fun CoverImage(cover: Cover) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) { drawCover(cover) }
}

private enum class Cover { Rain, Arbour, BlueHour, FieldNotes, LowLight, River, Snow }

private val G1 = Color(0xFFD9D9D7)
private val G2 = Color(0xFFC2C2C0)
private val G3 = Color(0xFFA3A3A1)
private val G4 = Color(0xFF7E7E7C)
private val G5 = Color(0xFF555554)

/** Stand-in covers in flat greys and plain shapes, drawn on a unit square. */
private fun DrawScope.drawCover(cover: Cover) {
    val s = size.width
    fun o(x: Float, y: Float) = Offset(x * s, y * s)
    fun z(w: Float, h: Float) = Size(w * s, h * s)
    when (cover) {
        Cover.Rain -> {
            drawRect(G1)
            for (i in 0 until 7) drawRect(G3, o(0.12f + i * 0.12f, 0.1f + (i % 3) * 0.08f), z(0.02f, 0.55f))
            drawRect(G4, o(0f, 0.8f), z(1f, 0.2f))
        }
        Cover.Arbour -> {
            drawRect(G3)
            drawCircle(G1, 0.3f * s, o(0.5f, 0.4f))
            drawRect(G5, o(0.47f, 0.55f), z(0.06f, 0.45f))
        }
        Cover.BlueHour -> {
            drawRect(G5)
            drawRect(G4, o(0f, 0.62f), z(1f, 0.38f))
            drawCircle(G1, 0.08f * s, o(0.7f, 0.3f))
        }
        Cover.FieldNotes -> {
            drawRect(G2)
            drawRect(G3, o(0f, 0.64f), z(1f, 0.36f))
            drawRect(G1, o(0.18f, 0.16f), z(0.22f, 0.48f))
            drawCircle(G5, 0.07f * s, o(0.72f, 0.3f))
        }
        Cover.LowLight -> {
            drawRect(G5)
            drawPath(Path().apply { moveTo(0.1f * s, 0.85f * s); lineTo(0.5f * s, 0.25f * s); lineTo(0.9f * s, 0.85f * s); close() }, G3)
        }
        Cover.River -> {
            drawRect(G2)
            drawPath(
                Path().apply { moveTo(0f, 0.7f * s); lineTo(s, 0.45f * s); lineTo(s, 0.62f * s); lineTo(0f, 0.87f * s); close() },
                G4,
            )
            drawRect(G3, o(0.12f, 0.22f), z(0.16f, 0.32f))
            drawRect(G3, o(0.34f, 0.14f), z(0.12f, 0.36f))
            drawRect(G3, o(0.62f, 0.2f), z(0.2f, 0.2f))
        }
        Cover.Snow -> {
            drawRect(G1)
            for (i in 0 until 5) for (j in 0 until 5) drawCircle(G2, 0.025f * s, o(0.14f + i * 0.18f + (j % 2) * 0.06f, 0.12f + j * 0.15f))
            drawRect(G3, o(0f, 0.84f), z(1f, 0.16f))
        }
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val listenMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "listen-music" to { ListenMusicMockup() },
    "listen-podcasts" to { ListenPodcastsMockup() },
    "listen-empty" to { ListenEmptyMockup() },
    "listen-album" to { ListenAlbumMockup() },
    "listen-playing" to { ListenPlayingMockup() },
    "listen-episode" to { ListenEpisodeMockup() },
    "listen-new-podcast" to { ListenNewPodcastMockup() },
    "listen-deleted" to { ListenDeletedMockup() },
    "listen-deleted-episode" to { ListenDeletedEpisodeMockup() },
)
