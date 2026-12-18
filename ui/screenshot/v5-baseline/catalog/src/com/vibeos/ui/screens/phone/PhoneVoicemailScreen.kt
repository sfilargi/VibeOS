package com.vibeos.ui.screens.phone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

/** Length of Maya's voicemail, in seconds. */
private const val VoicemailLength = 32f

/** Playback advances and seeks in quarter seconds. */
private const val PlaybackStep = 0.25f
private const val PlaybackTickMillis = 250L

/** The transcript is printed a little quieter than row titles (CSS opacity 0.85). */
private const val TranscriptAlpha = 0.85f

/** The ruler's scale: 0–32 s from x = 12, 292 wide; a tick every 2 s, long every 8 s. */
private val RulerStart = 12.dp
private val RulerWidth = 292.dp
private const val RulerTicks = 16
private val RulerLabels = listOf(0, 8, 16, 24, 32)

/** An older voicemail: who, when · length, and whether it is new. */
private data class Voicemail(val name: String, val detail: String, val isNew: Boolean = false)

private val OlderVoicemails = listOf(
    Voicemail("Leo", "Yesterday · 5:31 PM · 0:18", isNew = true),
    Voicemail("Mom", "Monday · 9:40 AM · 0:45"),
    Voicemail("+1 555 0109", "Dec 10 · 0:12"),
)

/** Phone › Voicemail (mockup PhoneVoicemail). */
@Composable
fun PhoneVoicemailScreen(nav: Navigator) {
    var playing by rememberSaveable { mutableStateOf(false) }
    var position by rememberSaveable { mutableFloatStateOf(0f) }
    var speaker by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(playing) {
        while (playing) {
            delay(PlaybackTickMillis)
            val next = min(VoicemailLength, position + PlaybackStep)
            position = next
            if (next >= VoicemailLength) playing = false
        }
    }

    PhoneTabsScreen(nav, Route.PhoneVoicemail) {
        // The open voicemail: header row, transcript, ruler, controls.
        Column(
            Modifier
                .fillMaxWidth()
                .bottomDivider(),
        ) {
            ListRow(height = 72.dp, divider = false, leading = { InitialBadge("M") }) {
                PhoneTabsTitleWithDot("Maya", dot = true, dotLabel = "new")
                RowSubtitle("Today · 2:06 PM · 0:32")
            }
            VibeText(
                text = "“Hi, it’s Maya. Call me back when you can, it’s about Saturday.”",
                style = vibeTextStyle(16.sp, FontWeight.Light, 24.sp),
                alpha = TranscriptAlpha,
            )
            PlaybackRuler(
                position = position,
                onSeek = { position = it },
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = if (playing) VibeIcons.Pause else VibeIcons.Play,
                    contentDescription = if (playing) "Pause" else "Play",
                    onClick = {
                        if (playing) {
                            playing = false
                        } else {
                            if (position >= VoicemailLength) position = 0f
                            playing = true
                        }
                    },
                    size = 56.dp,
                    iconSize = 22.dp,
                    filled = true,
                )
                CircleButton(
                    onClick = { speaker = !speaker },
                    contentDescription = "Speaker",
                    modifier = Modifier.semantics { toggleableState = ToggleableState(speaker) },
                ) {
                    VibeIcon(VibeIcons.Volume, 20.dp)
                    if (speaker) {
                        // CSS bottom: 5px is measured inside the 1.5 border.
                        AccentDot(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 5.dp + VibeTheme.dimens.outline),
                            size = 6.dp,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                CircleIconButton(VibeIcons.Phone, "Call back Maya", { nav.go(Route.PhoneInCall) })
                CircleIconButton(VibeIcons.Message, "Message Maya", {})
                CircleIconButton(VibeIcons.Trash, "Delete voicemail", {})
            }
        }

        OlderVoicemails.forEach { v ->
            ListRow(
                height = 72.dp,
                leading = { InitialBadge(phoneTabsInitial(v.name)) },
                trailing = {
                    CircleIconButton(VibeIcons.Play, "Play voicemail from ${v.name}", {}, size = 44.dp, iconSize = 18.dp)
                },
            ) {
                PhoneTabsTitleWithDot(v.name, dot = v.isNew, dotLabel = "new")
                RowSubtitle(v.detail)
            }
        }

        VibeText(
            text = "Voicemails are transcribed on this phone.",
            style = vibeTextStyle(13.sp, FontWeight.Light, 18.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

/**
 * The precision playback ruler (56 tall): quiet fill up to the position, 17 printed ticks
 * bottom-aligned on y = 52 (20 / 13 / 7), the second marks over the long ticks and the orange
 * needle (2 x 33 stem from 22, 16 x 5 foot at 52). Tap or drag to seek.
 */
@Composable
private fun PlaybackRuler(position: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    val colors = VibeTheme.colors
    val seek by rememberUpdatedState(onSeek)
    fun xAt(seconds: Float): Dp = RulerStart + RulerWidth * (seconds / VoicemailLength)
    fun secondsAt(px: Float, density: Float): Float {
        val raw = (px / density - RulerStart.value) / RulerWidth.value * VoicemailLength
        return ((raw / PlaybackStep).roundToInt() * PlaybackStep).coerceIn(0f, VoicemailLength)
    }
    val x = xAt(position)
    val elapsed = position.toInt()

    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics {
                contentDescription = "Playback position"
                stateDescription = "0:" + elapsed.toString().padStart(2, '0') + " of 0:32"
                progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..VoicemailLength)
                setProgress { target ->
                    seek(target.coerceIn(0f, VoicemailLength))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { seek(secondsAt(it.x, density)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    seek(secondsAt(change.position.x, density))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = colors.content.copy(alpha = VibeAlpha.Tint),
                topLeft = Offset(11.dp.toPx(), 28.dp.toPx()),
                size = Size((x - 11.dp).toPx().coerceAtLeast(0f), 26.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            for (i in 0..RulerTicks) {
                val h = when {
                    i % 4 == 0 -> 20.dp
                    i % 2 == 0 -> 13.dp
                    else -> 7.dp
                }
                drawRect(
                    color = colors.content,
                    topLeft = Offset(xAt(i * VoicemailLength / RulerTicks).toPx(), (52.dp - h).toPx()),
                    size = Size(1.dp.toPx(), h.toPx()),
                )
            }
        }
        RulerLabels.forEach { s ->
            VibeText(
                text = "0:" + s.toString().padStart(2, '0'),
                style = VibeTheme.type.scale,
                alpha = VibeAlpha.Soft,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .offset(x = xAt(s.toFloat()) - 16.dp, y = 2.dp)
                    .width(32.dp),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 8.dp).toPx(), 52.dp.toPx()),
                size = Size(16.dp.toPx(), 5.dp.toPx()),
                cornerRadius = CornerRadius(2.5.dp.toPx()),
            )
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset((x - 1.dp).toPx(), 22.dp.toPx()),
                size = Size(2.dp.toPx(), 33.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneVoicemailPreview() = PreviewFrame { PhoneVoicemailScreen(PreviewNavigator) }
