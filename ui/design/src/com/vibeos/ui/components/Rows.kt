package com.vibeos.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.CssNormalLineHeight
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** A 1 dp hairline at the bottom edge, like the mockups' `border-bottom: 1px solid rgba(cream, .35)`. */
@Composable
fun Modifier.bottomDivider(color: Color = VibeTheme.colors.line, width: Dp = VibeTheme.dimens.divider): Modifier =
    drawBehind {
        val w = width.toPx()
        drawLine(color, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
    }

/** A 1 dp hairline at the top edge. */
@Composable
fun Modifier.topDivider(color: Color = VibeTheme.colors.line, width: Dp = VibeTheme.dimens.divider): Modifier =
    drawBehind {
        val w = width.toPx()
        drawLine(color, Offset(0f, w / 2), Offset(size.width, w / 2), w)
    }

/** Standalone full-width hairline. */
@Composable
fun Divider(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(VibeTheme.dimens.divider).background(VibeTheme.colors.line))
}

/**
 * One list row: fixed [height] (76 with a subtitle, 72 without; 64 / 84 / 92 in some lists),
 * optional [leading] badge, the text [content] (fills the width), optional [trailing] controls,
 * 12 apart, hairline at the bottom. The 1 dp divider is inside the height, as in the mockups.
 */
@Composable
fun ListRow(
    modifier: Modifier = Modifier,
    height: Dp = 76.dp,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    divider: Boolean = true,
    spacing: Dp = VibeTheme.dimens.gap,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(if (divider) Modifier.bottomDivider() else Modifier)
            .vibeClickable(onClick, role)
            .padding(bottom = if (divider) VibeTheme.dimens.divider else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
        trailing?.invoke(this)
    }
}

/** Primary line of a list row: 19 / 24. */
@Composable
fun RowTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = VibeTheme.type.body) =
    VibeText(text, style, modifier)

/** Secondary line of a list row: 14 / 18 at Muted, one line with ellipsis. */
@Composable
fun RowSubtitle(text: String, modifier: Modifier = Modifier, style: TextStyle = VibeTheme.type.supporting) =
    VibeTextLine(text, style, modifier, alpha = VibeAlpha.Muted)

/** The most common row: [title] with an optional [subtitle]. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    height: Dp = if (subtitle != null) 76.dp else 72.dp,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    divider: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    ListRow(modifier, height, onClick, role, divider, leading = leading, trailing = trailing) {
        RowTitle(title)
        if (subtitle != null) RowSubtitle(subtitle)
    }
}

/** Row whose trailing control is a [VibeSwitch]; tapping anywhere on the row flips it. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    height: Dp = if (subtitle != null) 76.dp else 72.dp,
    leading: (@Composable () -> Unit)? = null,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        height = height,
        leading = leading,
        trailing = { VibeSwitch(checked, onCheckedChange, contentDescription = title) },
    )
}

/** Trailing value at the end of a row (e.g. "Chime"): 15 sp, CSS normal line height, Muted, tabular. */
@Composable
fun RowValue(text: String, modifier: Modifier = Modifier) =
    VibeTextLine(
        text = text,
        style = VibeTheme.type.bodySmall.copy(
            lineHeight = interNormalLineHeight(VibeTheme.type.bodySmall.fontSize),
            lineHeightStyle = CssNormalLineHeight,
            fontFeatureSettings = "tnum",
        ),
        modifier = modifier,
        alpha = VibeAlpha.Muted,
    )

/** Leading round badge with a line icon (44, 18 icon). Decorative. */
@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = VibeTheme.dimens.badge,
    iconSize: Dp = 18.dp,
) {
    Box(modifier.size(size).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
        VibeIcon(icon, iconSize)
    }
}

/** Leading round badge with a person's initial (44 → 18 sp; 80 → 32 sp; 96 → 38 sp; all ExtraLight). */
@Composable
fun InitialBadge(
    initial: String,
    modifier: Modifier = Modifier,
    size: Dp = VibeTheme.dimens.badge,
    style: TextStyle = initialStyleFor(size),
) {
    Box(modifier.size(size).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
        VibeText(initial, style)
    }
}

private fun initialStyleFor(size: Dp): TextStyle {
    val fontSize = when {
        size >= 96.dp -> 38.sp
        size >= 80.dp -> 32.sp
        size >= 72.dp -> 28.sp
        size >= 56.dp -> 22.sp
        else -> 18.sp
    }
    return vibeTextStyle(fontSize, FontWeight.ExtraLight, 1.em)
}
/**
 * Section header inside a list: 13 / 18, +0.4, Muted. [top] padding varies by context in the
 * mockups (28 between groups, 20 after a control block, 8 first on a page).
 */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    top: Dp = 28.dp,
    bottom: Dp = 8.dp,
) {
    VibeText(
        text = text,
        style = VibeTheme.type.section,
        alpha = VibeAlpha.Muted,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = top, bottom = bottom)
            .semantics { heading() },
    )
}

/** The orange "unread / live" dot (8; 6 / 7 / 10 in places). */
@Composable
fun AccentDot(modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier.size(size).background(VibeTheme.colors.accent, CircleShape))
}
