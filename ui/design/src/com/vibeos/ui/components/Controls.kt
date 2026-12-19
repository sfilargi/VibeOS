package com.vibeos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * On/off switch: 60 x 36 outlined track, 27 cream knob. Off: knob at the start, nothing else.
 * On: knob at the end and the orange dot centred in the free space.
 */
@Composable
fun VibeSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .size(width = 60.dp, height = 36.dp)
            .clip(shape)
            .vibeOutline(shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            // CSS border-box: snapped 1.5 border (4 px at 3x) + 3 padding (9 px) = 13 px.
            .padding(cssBorderInset() + 3.dp),
        horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AccentDot() }
        }
        Box(Modifier.size(27.dp).background(VibeTheme.colors.content, CircleShape))
    }
}

/**
 * Bottom bar that floats 48 above the bottom edge, inside the margins, 60 tall, with the
 * black halo. Holds [SegmentedTabs] and, in some screens, a round button beside them (12 apart).
 */
@Composable
fun BottomBar(
    modifier: Modifier = Modifier,
    blur: Dp = HaloSize.Default.blur,
    spread: Dp = HaloSize.Default.spread,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .floatingSurface(shape = shape, blur = blur, spread = spread),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalFloatingOverlay provides false) {
            content()
        }
    }
}

/**
 * The app's sections as one outlined pill (60 tall, 4.5 inset, 2 between items); the current
 * section is a filled cream pill with black text. 15 sp labels, 13 sp when there are five.
 */
@Composable
fun RowScope.SegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = if (items.size > 4) VibeTheme.type.meta else VibeTheme.type.bodySmall.copy(lineHeight = TextStyle.Default.lineHeight),
) {
    val shape = RoundedCornerShape(30.dp)
    val colors = VibeTheme.colors
    Row(
        modifier = modifier
            .weight(1f)
            .height(60.dp)
            .vibeOutline(shape)
            // CSS border-box: 1.5 border + 4.5 padding
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val pill = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(pill)
                    .then(if (selected) Modifier.background(colors.content) else Modifier)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                VibeTextLine(label, textStyle, color = if (selected) colors.onContent else colors.content)
            }
        }
    }
}

/**
 * Dashed 1.5 outline around a circle (the "Add" placeholders). Dashes are spread evenly
 * around the circumference.
 */
@Composable
fun Modifier.dashedCircleOutline(width: Dp = VibeTheme.dimens.outline, dash: Dp = 4.5.dp): Modifier {
    val color = VibeTheme.colors.content
    return drawBehind {
        val w = width.toPx()
        val r = (size.minDimension - w) / 2
        val circumference = (2 * PI * r).toFloat()
        val count = (circumference / (dash.toPx() * 2)).roundToInt().coerceAtLeast(1)
        val segment = circumference / count
        drawCircle(
            color = color,
            radius = r,
            style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(segment / 2, segment / 2))),
        )
    }
}
