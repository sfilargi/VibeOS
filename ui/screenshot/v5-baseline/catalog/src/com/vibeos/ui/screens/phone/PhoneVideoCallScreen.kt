package com.vibeos.ui.screens.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import kotlinx.coroutines.delay

/** Opacity of the call status line (CSS opacity 0.85). */
private const val StatusAlpha = 0.85f

private val SelfViewShape = RoundedCornerShape(20.dp)

/** Phone › Video call, full-screen remote video with self view and call controls (mockup PhoneVideoCall). */
@Composable
fun PhoneVideoCallScreen(nav: Navigator) {
    val colors = VibeTheme.colors
    var secs by rememberSaveable { mutableIntStateOf(18) }
    var mute by rememberSaveable { mutableStateOf(false) }
    var cam by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            secs++
        }
    }

    VibeScreen {
        // Remote video (placeholder tile filling the frame).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.content.copy(alpha = VibeAlpha.Tint))
                .border(VibeTheme.dimens.outline, colors.line)
                .clearAndSetSemantics {
                    contentDescription = "Mom on video"
                    role = Role.Image
                },
            contentAlignment = Alignment.Center,
        ) {
            InitialBadge("M", size = 140.dp, style = vibeTextStyle(56.sp, FontWeight.ExtraLight, 1.em))
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 48.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VibeText("Mom", vibeTextStyle(34.sp, FontWeight.ExtraLight))
            VibeText(
                text = "Video call · ${clock(secs)}",
                style = vibeTextStyle(15.sp, tabularNumbers = true),
                alpha = StatusAlpha,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        // Self view.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 140.dp, end = 24.dp)
                .size(width = 112.dp, height = 150.dp)
                .clip(SelfViewShape)
                .background(colors.background)
                .vibeOutline(SelfViewShape),
            contentAlignment = Alignment.Center,
        ) {
            if (cam) {
                VibeIcon(VibeIcons.Video, 22.dp)
            } else {
                VibeText(
                    text = "You",
                    style = VibeTheme.type.meta,
                    alpha = VibeAlpha.Quiet,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "Your camera"
                        role = Role.Image
                    },
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallToggle(VibeIcons.MicOff, "Mute", mute) { mute = it }
            CallToggle(VibeIcons.Video, "Camera off", cam) { cam = it }
            CallCircle(Modifier.vibeClickable(onClick = {}, label = "Flip camera")) {
                VibeIcon(VibeIcons.RotateCw, 24.dp)
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .vibeClickable(onClick = { nav.go(Route.PhoneRecents) }, label = "End call"),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(VibeIcons.PhoneOff, 28.dp, tint = colors.onContent)
            }
        }
    }
}

/** mm:ss of the call. */
private fun clock(secs: Int): String = "%02d:%02d".format(secs / 60, secs % 60)

/** 64 outlined circle on black (it sits over the video). */
@Composable
private fun CallCircle(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(VibeTheme.colors.background)
            .vibeOutline(CircleShape)
            .then(modifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** On/off call control: same glyph either way, the orange dot 8 above the inner bottom edge when on. */
@Composable
private fun CallToggle(icon: ImageVector, label: String, on: Boolean, onToggle: (Boolean) -> Unit) {
    CallCircle(
        Modifier
            .toggleable(value = on, role = Role.Button, onValueChange = onToggle)
            .semantics { contentDescription = label },
    ) {
        VibeIcon(icon, 24.dp)
        if (on) {
            AccentDot(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp + VibeTheme.dimens.outline),
                size = 7.dp,
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhoneVideoCallPreview() = PreviewFrame { PhoneVideoCallScreen(PreviewNavigator) }
