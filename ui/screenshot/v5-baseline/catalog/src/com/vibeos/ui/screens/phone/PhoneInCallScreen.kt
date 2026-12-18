package com.vibeos.ui.screens.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay

/** The call has been running 42 s when the screen opens. */
private const val StartSeconds = 42

/** The tones line keeps the last 14 keys. */
private const val ToneLimit = 14

/**
 * One control of the in-call grid. [on] is its toggle state (orange dot when on);
 * null = a plain action (Add call).
 */
private class CallControl(val label: String, val icon: ImageVector, val on: Boolean?, val onClick: () -> Unit)

/** Phone › In call (mockup PhoneInCall). */
@Composable
fun PhoneInCallScreen(nav: Navigator) {
    var seconds by rememberSaveable { mutableIntStateOf(StartSeconds) }
    var mute by rememberSaveable { mutableStateOf(false) }
    var speaker by rememberSaveable { mutableStateOf(false) }
    var hold by rememberSaveable { mutableStateOf(false) }
    var keypad by rememberSaveable { mutableStateOf(false) }
    var video by rememberSaveable { mutableStateOf(false) }
    var tones by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (!hold) seconds += 1
        }
    }

    val clock = (seconds / 60).toString().padStart(2, '0') + ":" + (seconds % 60).toString().padStart(2, '0')
    val status = if (hold) "On hold" else "Mobile · $clock"
    val controls = listOf(
        CallControl("Mute", VibeIcons.MicOff, mute) { mute = !mute },
        CallControl("Keypad", VibeIcons.Dialpad, keypad) { keypad = !keypad },
        CallControl("Speaker", VibeIcons.Volume, speaker) { speaker = !speaker },
        CallControl("Add call", VibeIcons.UserPlus, null) { nav.go(Route.PhoneDialpad) },
        CallControl("Hold", VibeIcons.Pause, hold) { hold = !hold },
        CallControl("Video", VibeIcons.Video, video) { video = !video },
    )
    val colors = VibeTheme.colors

    VibeScreen {
        // Caller and call state.
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 88.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialBadge("M", size = 96.dp)
            VibeText(
                text = "Mom",
                style = vibeTextStyle(40.sp, FontWeight.ExtraLight, 48.sp),
                modifier = Modifier.semantics { heading() },
            )
            VibeText(
                text = status,
                style = vibeTextStyle(16.sp, FontWeight.Light, tabularNumbers = true),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (!keypad) {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 376.dp, start = 40.dp, end = 40.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                controls.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { c ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { CallControlButton(c) }
                        }
                    }
                }
            }
        } else {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 340.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                VibeTextLine(
                    text = tones,
                    style = vibeTextStyle(26.sp, FontWeight.ExtraLight, letterSpacing = 2.sp),
                    modifier = Modifier
                        .height(32.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                Column(Modifier.width(264.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PhoneTabsDialKeys.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { (key, _) ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    CircleButton(onClick = { tones = (tones + key).takeLast(ToneLimit) }, contentDescription = null, size = 64.dp) {
                                        VibeText(key, vibeTextStyle(24.sp, FontWeight.Light))
                                    }
                                }
                            }
                        }
                    }
                }
                PillButton(
                    text = "Hide keypad",
                    onClick = { keypad = false },
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    textStyle = vibeTextStyle(14.sp, FontWeight.Light),
                )
            }
        }

        // End call: the one orange control, centred (left 166 = (412 − 80) / 2).
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 768.dp)
                .size(80.dp)
                .clip(CircleShape)
                .background(colors.accent)
                .vibeClickable({ nav.go(Route.PhoneRecents) }, label = "End call"),
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(VibeIcons.PhoneOff, 30.dp, tint = colors.onContent)
        }
    }
}

/**
 * 96 wide control: 72 outlined circle with a 24 icon (and the 7 orange dot 9 above its inner
 * bottom edge when on), the 13 sp label 8 under it.
 */
@Composable
private fun CallControlButton(control: CallControl) {
    val on = control.on
    Column(
        modifier = Modifier
            .width(96.dp)
            .then(
                if (on != null) {
                    Modifier.toggleable(value = on, role = Role.Button, onValueChange = { control.onClick() })
                } else {
                    Modifier.vibeClickable(control.onClick)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(72.dp).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
            VibeIcon(control.icon, 24.dp)
            if (on == true) {
                // CSS bottom: 9px is measured inside the 1.5 border.
                AccentDot(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 9.dp + VibeTheme.dimens.outline),
                    size = 7.dp,
                )
            }
        }
        VibeText(control.label, vibeTextStyle(13.sp, FontWeight.Light))
    }
}

@VibeScreenPreview
@Composable
private fun PhoneInCallPreview() = PreviewFrame { PhoneInCallScreen(PreviewNavigator) }
