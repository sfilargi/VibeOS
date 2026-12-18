package com.vibeos.ui.screens.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private class AttachOption(val icon: ImageVector, val label: String)

private val AttachOptions = listOf(
    AttachOption(VibeIcons.Image, "Gallery"),
    AttachOption(VibeIcons.Camera, "Camera"),
    AttachOption(VibeIcons.File, "Files"),
    AttachOption(VibeIcons.MapPin, "Location"),
    AttachOption(VibeIcons.User, "Contact"),
    AttachOption(VibeIcons.Clock, "Schedule send"),
    AttachOption(VibeIcons.Smile, "Stickers"),
    AttachOption(VibeIcons.Mic, "Voice"),
)

private const val AttachColumns = 4
private val SheetRadius = 28.dp
private val SheetTitleStyle = vibeTextStyle(26.sp, FontWeight.ExtraLight)

/** Messages › conversation with the Attach sheet open (mockup MsgAttach). */
@Composable
fun MsgAttachScreen(nav: Navigator) {
    val colors = VibeTheme.colors
    val d = VibeTheme.dimens

    VibeScreen {
        // The thread behind the sheet, at opacity .35 (the header stays at full strength).
        ThreadColumn(items = MomThread, bottomPadding = 330.dp, modifier = Modifier.alpha(VibeAlpha.Line))
        MomConversationHeader(nav)

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(colors.background, RoundedCornerShape(topStart = SheetRadius, topEnd = SheetRadius))
                .topEdgeOutline(SheetRadius)
                .semantics { paneTitle = "Attach" }
                // border-box: the 1.5 top border is inside the 16 top padding's box.
                .padding(start = d.pageMargin, end = d.pageMargin, top = 16.dp + d.outline, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeText("Attach", SheetTitleStyle, Modifier.semantics { heading() })
                CircleIconButton(VibeIcons.Close, "Close", { nav.back(Route.MsgConversation) })
            }
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                AttachOptions.chunked(AttachColumns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { option ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                CircleAction(option.icon, option.label, onClick = {}, circleSize = 60.dp, iconSize = 24.dp)
                            }
                        }
                    }
                }
            }
            // Home bar at the foot of the sheet (no top margin here, unlike the keyboard's).
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 108.dp, height = 4.dp)
                    .background(colors.content.copy(alpha = VibeAlpha.Faint), RoundedCornerShape(2.dp)),
            )
        }
    }
}

/**
 * The sheet's `border-top: 1.5px` with 28 top corners: a cream line along the top edge that
 * follows both rounded corners down to where they meet the sides.
 */
@Composable
private fun Modifier.topEdgeOutline(radius: Dp): Modifier {
    val color = VibeTheme.colors.content
    val width = VibeTheme.dimens.outline
    return drawBehind {
        val w = width.toPx()
        val r = radius.toPx()
        val half = w / 2
        val edge = Path().apply {
            moveTo(half, r)
            arcTo(Rect(half, half, 2 * r - half, 2 * r - half), 180f, 90f, false)
            lineTo(size.width - r, half)
            arcTo(Rect(size.width - 2 * r + half, half, size.width - half, 2 * r - half), 270f, 90f, false)
        }
        drawPath(edge, color, style = Stroke(w))
    }
}

@VibeScreenPreview
@Composable
private fun MsgAttachPreview() = PreviewFrame { MsgAttachScreen(PreviewNavigator) }
