package com.vibeos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * The 1.5 dp cream outline every control wears: the CSS `border`, drawn inside the bounds and
 * painted *behind* the content, as CSS paints a box's border beneath its children (a badge or
 * knob that overlaps the border covers it). `Modifier.border` paints it over the content
 * instead; apart from that order this draws the same ring, inner corner radii = the outer ones
 * less the width (as in CSS). The width is snapped the way CSS snaps a border width (CSS Values
 * and Units 4, "snap as a border width", https://drafts.csswg.org/css-values-4/#snap-a-length-as-a-border-width,
 * as Chromium renders the mockups): a whole number of device pixels stays, less than one device
 * pixel becomes one, more than one is rounded down. 1.5 dp at 3x is 4 px, not 5.
 */
/** CSS Values 4 "snap as a border width", in device pixels. */
fun snapBorderWidth(px: Float): Float = when {
    px <= 0f -> 0f
    px < 1f -> 1f
    else -> floor(px)
}

/**
 * CSS Values 4 "snap as a border width" expressed in [Dp], matching [Modifier.vibeOutline] so
 * `box-sizing: border-box` inner padding starts immediately inside the snapped border (4 device
 * px at 3x for 1.5 dp, rather than `1.5.dp` rounding to 5 px).
 */
@Composable
fun cssBorderInset(width: Dp = VibeTheme.dimens.outline): Dp {
    val density = LocalDensity.current
    return with(density) { snapBorderWidth(width.toPx()).toDp() }
}

@Composable
fun Modifier.vibeOutline(
    shape: Shape,
    width: Dp = VibeTheme.dimens.outline,
    color: Color = VibeTheme.colors.content,
): Modifier {
    return drawWithCache {
        val w = min(snapBorderWidth(width.toPx()), ceil(size.minDimension / 2))
        val half = w / 2
        val inset = Size(size.width - w, size.height - w)
        when (val outline = shape.createOutline(size, layoutDirection, this)) {
            is Outline.Rectangle -> onDrawBehind {
                drawRect(color, topLeft = Offset(half, half), size = inset, style = Stroke(w))
            }
            is Outline.Rounded -> {
                val rr = outline.roundRect
                if (rr.isSimple) {
                    // A stroke centred half the width in: outer radius r, inner r − w.
                    val r = rr.topLeftCornerRadius
                    val centre = CornerRadius((r.x - half).coerceAtLeast(0f), (r.y - half).coerceAtLeast(0f))
                    onDrawBehind {
                        drawRoundRect(color, topLeft = Offset(half, half), size = inset, cornerRadius = centre, style = Stroke(w))
                    }
                } else {
                    val ring = roundRectRing(rr, w)
                    onDrawBehind { drawPath(ring, color) }
                }
            }
            is Outline.Generic -> {
                val inner = Path().apply {
                    addOutline(shape.createOutline(Size(size.width - 2 * w, size.height - 2 * w), layoutDirection, this@drawWithCache))
                    translate(Offset(w, w))
                }
                val ring = Path.combine(PathOperation.Difference, outline.path, inner)
                onDrawBehind { drawPath(ring, color) }
            }
        }
    }
}

/** The band between [outer] and the same rounded rect inset by [w] (radii shrunk by [w]). */
private fun roundRectRing(outer: RoundRect, w: Float): Path {
    fun CornerRadius.shrink() = CornerRadius((x - w).coerceAtLeast(0f), (y - w).coerceAtLeast(0f))
    val inner = RoundRect(
        left = outer.left + w,
        top = outer.top + w,
        right = outer.right - w,
        bottom = outer.bottom - w,
        topLeftCornerRadius = outer.topLeftCornerRadius.shrink(),
        topRightCornerRadius = outer.topRightCornerRadius.shrink(),
        bottomRightCornerRadius = outer.bottomRightCornerRadius.shrink(),
        bottomLeftCornerRadius = outer.bottomLeftCornerRadius.shrink(),
    )
    return Path.combine(
        PathOperation.Difference,
        Path().apply { addRoundRect(outer) },
        Path().apply { addRoundRect(inner) },
    )
}

/** A clickable area that announces itself as [role] with an optional [label] for talkback. */
fun Modifier.vibeClickable(
    onClick: (() -> Unit)?,
    role: Role = Role.Button,
    label: String? = null,
): Modifier {
    val clickable = if (onClick != null) clickable(role = role, onClick = onClick) else this
    return if (label != null) clickable.semantics { contentDescription = label } else clickable
}

/**
 * Round button: outlined cream ring on opaque black (default) or a filled cream disc ([filled]).
 * Header buttons are 48; row actions 44 or 40; big actions 56 / 64 / 72.
 * When [floating] is true (inherited from [LocalFloatingOverlay] inside [BottomFloating]), adds
 * the mockups' black halo around the circle so scrolling content fades cleanly beneath it.
 */
@Composable
fun CircleButton(
    onClick: (() -> Unit)?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = VibeTheme.dimens.button,
    filled: Boolean = false,
    outlined: Boolean = !filled,
    floating: Boolean = LocalFloatingOverlay.current,
    haloBlur: Dp = HaloSize.Default.blur,
    haloSpread: Dp = HaloSize.Default.spread,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = VibeTheme.colors
    val bgColor = when {
        filled -> colors.content
        outlined -> colors.background
        else -> null
    }
    Box(
        modifier = modifier
            .then(
                if (floating && bgColor != null) {
                    Modifier.blackHalo(CircleShape, blur = haloBlur, spread = haloSpread)
                } else {
                    Modifier
                },
            )
            .size(size)
            .clip(CircleShape)
            .then(if (bgColor != null) Modifier.background(bgColor) else Modifier)
            .then(if (outlined) Modifier.vibeOutline(CircleShape) else Modifier)
            .vibeClickable(onClick, label = contentDescription),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** [CircleButton] showing one icon. On a filled button the icon is black. */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: Dp = VibeTheme.dimens.button,
    iconSize: Dp = 20.dp,
    filled: Boolean = false,
    outlined: Boolean = !filled,
    floating: Boolean = LocalFloatingOverlay.current,
    haloBlur: Dp = HaloSize.Default.blur,
    haloSpread: Dp = HaloSize.Default.spread,
) {
    CircleButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
        filled = filled,
        outlined = outlined,
        floating = floating,
        haloBlur = haloBlur,
        haloSpread = haloSpread,
    ) {
        VibeIcon(icon, iconSize, tint = if (filled) VibeTheme.colors.onContent else VibeTheme.colors.content)
    }
}

/**
 * Pill button, 48 tall, 22 side padding, 16 sp: outlined on opaque black (default) or filled
 * cream ([filled]). [bordered] = the CSS box has a 1.5 border (CSS border-box: the padding
 * starts inside it). An outlined pill always has one; a filled pill has none (`border: none`)
 * unless it is the selected state of a toggle pill whose border stays on, cream on cream, in
 * both states. When [floating] is true (inherited from [LocalFloatingOverlay] inside
 * [BottomFloating]), adds the mockups' black halo around the pill while keeping the fill opaque;
 * use [contentAlpha] to dim disabled foreground text/outline without making the fill or halo
 * translucent.
 */
@Composable
fun PillButton(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    height: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp),
    textStyle: TextStyle = VibeTheme.type.label,
    icon: ImageVector? = null,
    iconSize: Dp = 20.dp,
    contentDescription: String? = null,
    bordered: Boolean = !filled,
    iconGap: Dp = 10.dp,
    floating: Boolean = LocalFloatingOverlay.current,
    haloBlur: Dp = HaloSize.Default.blur,
    haloSpread: Dp = HaloSize.Default.spread,
    contentAlpha: Float = 1f,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(height / 2)
    val bgColor = when {
        filled -> colors.content
        bordered -> colors.background
        else -> null
    }
    Row(
        modifier = modifier
            .then(
                if (floating && bgColor != null) {
                    Modifier.blackHalo(shape, blur = haloBlur, spread = haloSpread)
                } else {
                    Modifier
                },
            )
            .height(height)
            .clip(shape)
            .then(if (bgColor != null) Modifier.background(bgColor) else Modifier)
            .then(
                if (!filled && bordered) {
                    Modifier.vibeOutline(shape, color = colors.content.copy(alpha = contentAlpha))
                } else {
                    Modifier
                },
            )
            .vibeClickable(onClick, label = contentDescription)
            // CSS border-box: the padding starts inside the snapped border, drawn or not.
            .then(if (bordered) Modifier.padding(cssBorderInset()) else Modifier)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(iconGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = (if (filled) colors.onContent else colors.content).copy(alpha = contentAlpha)
        if (icon != null) VibeIcon(icon, iconSize, tint = ink)
        VibeTextLine(text, textStyle, color = ink)
    }
}

/** Chip: 36 tall outlined pill on opaque black with 14 sp text; [selected] fills it cream. */
@Composable
fun Chip(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    floating: Boolean = LocalFloatingOverlay.current,
    haloBlur: Dp = HaloSize.Default.blur,
    haloSpread: Dp = HaloSize.Default.spread,
) {
    PillButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        filled = selected,
        bordered = true,
        height = 36.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        textStyle = VibeTheme.type.supporting.copy(lineHeight = TextStyle.Default.lineHeight),
        floating = floating,
        haloBlur = haloBlur,
        haloSpread = haloSpread,
    )
}

/**
 * The round action button that floats over a list (default 64, filled cream with black icon,
 * or outlined on opaque black when `filled = false`), with the mockups' `16 dp / 10 dp` black
 * halo that lifts it off the content under it.
 */
@Composable
fun FloatingCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    iconSize: Dp = 24.dp,
    filled: Boolean = true,
    blur: Dp = 16.dp,
    spread: Dp = 10.dp,
) {
    CircleIconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        filled = filled,
        floating = true,
        haloBlur = blur,
        haloSpread = spread,
    )
}

/**
 * Extended floating button: icon + label on a 60-tall pill (filled cream by default, or
 * outlined on opaque black when `filled = false`), with the mockups' `16 dp / 10 dp` halo.
 */
@Composable
fun FloatingPillButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    blur: Dp = 16.dp,
    spread: Dp = 10.dp,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(30.dp)
    val ink = if (filled) colors.onContent else colors.content
    Row(
        modifier = modifier
            .blackHalo(shape, blur = blur, spread = spread)
            .height(60.dp)
            .clip(shape)
            .background(if (filled) colors.content else colors.background)
            .then(if (!filled) Modifier.vibeOutline(shape) else Modifier)
            .vibeClickable(onClick)
            .padding(start = 20.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(icon, 22.dp, tint = ink)
        VibeTextLine(text, VibeTheme.type.bodyMedium, color = ink)
    }
}

/** Horizontal row of round actions, used under headers and in detail screens. */
@Composable
fun ActionRow(
    modifier: Modifier = Modifier,
    spacing: Dp = VibeTheme.dimens.gap,
    content: @Composable RowScope.() -> Unit,
) = Row(modifier, Arrangement.spacedBy(spacing), Alignment.CenterVertically, content)
