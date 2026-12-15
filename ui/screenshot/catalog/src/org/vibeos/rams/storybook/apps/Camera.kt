/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PairRow

/*
 * Camera, after the Nizo super-8 cameras: a window on what the lens sees, and the controls on the
 * housing around it, each in one place and labelled in words. Nothing is ever drawn over the image.
 *  - The viewfinder is the photo itself: 3:4, margin to margin, square corners, so what is seen is
 *    exactly what is taken. It hangs from the grid like every other surface and sits far from the
 *    screen's corners and the camera hole. In Video the 9:16 frame is marked by veiling what will not
 *    be recorded; the window itself never moves.
 *  - Taking is the screen's one forward act, at the footer's right: Take photo, or Record. Record and
 *    Stop are one function (the run key) and share that place, as Start and Stop do in Clock.
 *  - Photo or Video, and which lens, are choices of one: rows of equal light buttons, as in Settings.
 *    The lenses are named, not zoomed: the phone never fakes a lens it does not have.
 *  - The light is the Lock screen's Torch in the Lock screen's place: a light button at the left of
 *    the row above the footer. In Photo it fires as Flash, in Video it stays on as Torch. It is on or
 *    off, never "Auto": the person decides, not the camera.
 *  - The footer's left is the camera's counter, as on a Nizo: how much room is left, in the quiet ink.
 *  - Photos opens the Photos app at the newest photo. Camera keeps no second album and no Delete:
 *    one function, one place.
 */

/** Photo, the lens that came on, Flash off. The counter at the left, Take photo at the right. */
@Composable
fun CameraPhotoMockup() = MockScreen(status = "20:10") {
    CameraTop(Scene.Room)
    Modes(video = false)
    Lenses(chosen = 0)
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.Off, photos = true)
    CameraFooter("4,200 photos left", "Take photo")
}

/** Flash on: its light uncovered, nothing else changes. It fires only because the person lit it. */
@Composable
fun CameraFlashMockup() = MockScreen(status = "20:10") {
    CameraTop(Scene.Room)
    Modes(video = false)
    Lenses(chosen = 0)
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.On, photos = true)
    CameraFooter("4,200 photos left", "Take photo")
}

/** The front lens: it has no flash, so the flash's place stays empty and nothing else moves. */
@Composable
fun CameraFrontMockup() = MockScreen(status = "20:10") {
    CameraTop(Scene.Face)
    Modes(video = false)
    Lenses(chosen = 2)
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.None, photos = true)
    CameraFooter("4,200 photos left", "Take photo")
}

/** Video: the 9:16 frame shown by veiling the sides; the light is the Torch; Record in Take photo's place. */
@Composable
fun CameraVideoMockup() = MockScreen(status = "20:12") {
    CameraTop(Scene.Room, video = true)
    Modes(video = true)
    Lenses(chosen = 0)
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.Off, photos = true, word = "Torch")
    CameraFooter("1 h 50 min left", "Record")
}

/**
 * Recording: the choices that cannot change while it runs give way to one line, the orange light
 * and the time recorded, set as Clock's ringing line is. Stop in Record's place. Leaving would end
 * the recording, so the quiet line says once what Close does, as Back does on a form.
 */
@Composable
fun CameraRecordingMockup() = MockScreen(status = "20:13") {
    CameraTop(Scene.Room, video = true)
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(Grid.Text)) { Light(on = true) }
        Label("Recording  00:42", size = 17.sp, tabular = true)
    }
    Spacer(Modifier.height(4.dp))
    Label("Close stops the recording and keeps it.", Modifier.padding(start = Grid.Text), size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.On, photos = false, word = "Torch")
    CameraFooter("1 h 49 min left", "Stop")
}

/**
 * Opened from Lock, without the PIN: the same camera in the same places. Close returns to Lock.
 * What is on the phone stays locked, so Photos is absent and one quiet line says why.
 */
@Composable
fun CameraLockedMockup() = MockScreen(status = "20:39") {
    CameraTop(Scene.Room)
    Modes(video = false)
    Lenses(chosen = 0)
    CameraLine("Unlock to see the photos you take.")
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.Off, photos = false)
    CameraFooter("4,200 photos left", "Take photo")
}

/**
 * No room left: the counter is the one warning, in red, in its own place. Take photo waits in the
 * quiet ink, as Send does with nothing written. The line says where room is made.
 */
@Composable
fun CameraFullMockup() = MockScreen(status = "20:10") {
    CameraTop(Scene.Room)
    Modes(video = false)
    Lenses(chosen = 0)
    CameraLine("Make room in Photos or Files.")
    Spacer(Modifier.weight(1f))
    CameraPair(light = LightState.Off, photos = true)
    CameraFooter("No room left", "Take photo", full = true)
}

/* Private parts. */

private enum class Scene { Room, Face }

private enum class LightState { On, Off, None }

/** The header and the viewfinder: the window, 16dp under the header band, margin to margin. */
@Composable
private fun CameraTop(scene: Scene, video: Boolean = false) {
    Header("Camera")
    Spacer(Modifier.height(16.dp))
    Viewfinder(scene, video)
    Spacer(Modifier.height(16.dp))
}

/** Photo or Video: a choice of one, as Settings' Choice, without a label because the words say it. */
@Composable
private fun Modes(video: Boolean) {
    Choice(listOf("Photo", "Video"), chosen = if (video) 1 else 0)
    Spacer(Modifier.height(8.dp))
}

/** The lenses the phone has, by name: the main lens, the wide lens, the front lens. */
@Composable
private fun Lenses(chosen: Int) = Choice(listOf("Main", "Wide", "Front"), chosen)

/** A row of equal light buttons; the chosen one shows the orange light. Settings' Choice, unlabelled. */
@Composable
private fun Choice(options: List<String>, chosen: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, option -> LightButton(option, on = i == chosen, Modifier.weight(1f)) }
    }
}

/** One quiet sentence under the choices, from the margin: the camera's one place for a word. */
@Composable
private fun CameraLine(text: String) {
    Spacer(Modifier.height(16.dp))
    Label(text, size = 15.sp, color = Rams.QuietInk)
}

/**
 * The row above the footer: the light at the left, as Torch on Lock; Photos at the right, as Camera
 * on Lock. Where the lens has no light its place stays empty.
 */
@Composable
private fun CameraPair(light: LightState, photos: Boolean, word: String = "Flash") = PairRow(
    {
        if (light == LightState.None) Spacer(Modifier.width(Grid.Button))
        else LightButton(word, on = light == LightState.On, Modifier.width(Grid.Button))
    },
    { if (photos) HairlineButton("Photos", onClick = {}, Modifier.width(Grid.Button)) },
)

/** The counter at the left, the run key at the right. */
@Composable
private fun CameraFooter(counter: String, act: String, full: Boolean = false) = Footer {
    Label(counter, size = 15.sp, color = if (full) Rams.Red else Rams.QuietInk, tabular = true)
    Spacer(Modifier.weight(1f))
    // One width for every word the run key says, so it never changes size and sits under Photos.
    HairlineButton(act, onClick = {}, Modifier.width(Grid.Button), color = if (full) Rams.QuietInk else Rams.Ink)
}

/**
 * The viewfinder: a stand-in image in flat greys, 3:4, square corners because the photo has them.
 * In Video the sides outside the 9:16 frame are veiled with the paper, so the frame shows without a line.
 */
@Composable
private fun Viewfinder(scene: Scene, video: Boolean) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clipToBounds()) {
        when (scene) {
            Scene.Room -> drawRoom()
            Scene.Face -> drawFace()
        }
        if (video) {
            val frame = size.height * 9f / 16f
            val side = (size.width - frame) / 2f
            val veil = Rams.Paper.copy(alpha = 0.78f)
            drawRect(veil, Offset.Zero, Size(side, size.height))
            drawRect(veil, Offset(size.width - side, 0f), Size(side, size.height))
        }
    }
}

/** A grey between the paper and the ink. */
private fun tone(t: Float): Color = lerp(Rams.Paper, Rams.Ink, t)

/** A room: a wall, a window, a table, a radio on it and a cup. */
private fun DrawScope.drawRoom() {
    val w = size.width
    val h = size.height
    drawRect(tone(0.30f))
    // The window, with its bars, and the light it throws.
    drawRect(tone(0.10f), Offset(w * 0.08f, h * 0.10f), Size(w * 0.40f, h * 0.42f))
    drawRect(tone(0.30f), Offset(w * 0.275f, h * 0.10f), Size(w * 0.025f, h * 0.42f))
    drawRect(tone(0.30f), Offset(w * 0.08f, h * 0.30f), Size(w * 0.40f, h * 0.018f))
    drawRect(tone(0.22f), Offset(w * 0.06f, h * 0.52f), Size(w * 0.44f, h * 0.02f))
    // A picture on the wall.
    drawRect(tone(0.40f), Offset(w * 0.62f, h * 0.18f), Size(w * 0.22f, h * 0.20f))
    drawRect(tone(0.24f), Offset(w * 0.64f, h * 0.20f), Size(w * 0.18f, h * 0.16f))
    // The table: its top and its front edge.
    drawRect(tone(0.48f), Offset(0f, h * 0.70f), Size(w, h * 0.30f))
    drawRect(tone(0.60f), Offset(0f, h * 0.70f), Size(w, h * 0.018f))
    // A radio: a pale box, its grille and its dial.
    val rx = w * 0.50f
    val ry = h * 0.555f
    val rw = w * 0.40f
    val rh = h * 0.145f
    drawRoundRect(tone(0.14f), Offset(rx, ry), Size(rw, rh), CornerRadius(w * 0.012f))
    for (i in 0..6) {
        val y = ry + rh * (0.18f + i * 0.11f)
        drawRect(tone(0.42f), Offset(rx + rw * 0.07f, y), Size(rw * 0.46f, h * 0.006f))
    }
    drawCircle(tone(0.55f), rw * 0.10f, Offset(rx + rw * 0.78f, ry + rh * 0.52f))
    drawCircle(tone(0.20f), rw * 0.035f, Offset(rx + rw * 0.78f, ry + rh * 0.52f))
    // A cup.
    drawRect(tone(0.72f), Offset(w * 0.18f, h * 0.62f), Size(w * 0.11f, h * 0.08f))
    drawOval(tone(0.60f), Offset(w * 0.18f, h * 0.61f), Size(w * 0.11f, h * 0.022f))
}

/** A face towards the front lens: head and shoulders against a wall and a door frame. */
private fun DrawScope.drawFace() {
    val w = size.width
    val h = size.height
    drawRect(tone(0.22f))
    drawRect(tone(0.32f), Offset(w * 0.74f, 0f), Size(w * 0.26f, h))
    drawRect(tone(0.40f), Offset(w * 0.74f, 0f), Size(w * 0.02f, h))
    // Shoulders, the neck, the hair behind the head, then the face, in two mid greys.
    val body = tone(0.56f)
    drawRoundRect(body, Offset(w * 0.12f, h * 0.72f), Size(w * 0.76f, h * 0.40f), CornerRadius(w * 0.20f))
    drawRect(body, Offset(w * 0.44f, h * 0.56f), Size(w * 0.12f, h * 0.18f))
    drawOval(tone(0.72f), Offset(w * 0.31f, h * 0.20f), Size(w * 0.38f, h * 0.34f))
    drawOval(body, Offset(w * 0.34f, h * 0.26f), Size(w * 0.32f, h * 0.33f))
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val cameraMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "camera-photo" to { CameraPhotoMockup() },
    "camera-flash" to { CameraFlashMockup() },
    "camera-front" to { CameraFrontMockup() },
    "camera-video" to { CameraVideoMockup() },
    "camera-recording" to { CameraRecordingMockup() },
    "camera-locked" to { CameraLockedMockup() },
    "camera-full" to { CameraFullMockup() },
)
