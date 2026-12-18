package com.vibeos.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme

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
