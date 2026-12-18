package com.vibeos.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme

/**
 * Whether child controls are placed inside a floating overlay container (such as
 * [BottomFloating]) where scrollable content can pass beneath them. Controls like [PillButton],
 * [CircleButton], [CircleIconButton], and [Chip] inherit this as their default `floating` state
 * so every floating control gets an opaque fill and a [blackHalo]. Containers that draw their
 * own halo and opaque fill ([ScreenHeader], [BottomBar], [FloatingSearchPill]) reset this to
 * `false` for their children so halos never double-stack.
 */
val LocalFloatingOverlay = compositionLocalOf { false }

/**
 * Black halo around a floating element (header, bottom bar, floating button): content that
 * scrolls under it fades out instead of being cut. Same as the mockups'
 * `box-shadow: 0 0 <blur> <spread> #000`.
 */
@Composable
fun Modifier.blackHalo(
    shape: Shape = RectangleShape,
    blur: Dp = 20.dp,
    spread: Dp = 14.dp,
): Modifier = dropShadow(
    shape = shape,
    shadow = Shadow(radius = blur, color = VibeTheme.colors.background, spread = spread),
)

/**
 * Opaque surface with the black halo around it ([blackHalo] + solid [background] fill) for
 * floating controls drawn over scrollable content. Always apply before `.clip(shape)` so the
 * halo feathers cleanly outside the bounds. Defaults to the mockups' `20 dp / 14 dp` halo and
 * [VibeTheme.colors.background].
 */
@Composable
fun Modifier.floatingSurface(
    shape: Shape = RectangleShape,
    blur: Dp = 20.dp,
    spread: Dp = 14.dp,
    color: Color = VibeTheme.colors.background,
): Modifier = this
    .blackHalo(shape = shape, blur = blur, spread = spread)
    .background(color = color, shape = shape)
