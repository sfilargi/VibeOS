package com.vibeos.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
 * Size of a [blackHalo]: the mockups' `box-shadow: 0 0 <blur> <spread> #000`. Every floating
 * control takes its default halo from [Default]; a screen that needs another size passes one of
 * these to the control's `haloBlur` / `haloSpread` (or `blur` / `spread`) parameters.
 */
@Immutable
data class HaloSize(val blur: Dp, val spread: Dp) {
    companion object {
        /** The mockups' floating-control halo, `box-shadow: 0 0 20px 14px #000`. */
        val Default = HaloSize(blur = 20.dp, spread = 14.dp)

        /**
         * Small halo for controls with nothing scrolling beneath them, such as the home screen's
         * search bar 16 dp under the dock: it reaches about 12 dp, so it stops short of the dock
         * icons instead of dimming their lower edge (owner, 2026-12-19).
         */
        val Small = HaloSize(blur = 8.dp, spread = 4.dp)

        /**
         * The halo under every header: ScreenHeader, the pinned title + search block, and the
         * apps' own search headers. It fades out within about 12 dp, inside the 16 dp between a
         * header and the first row of its list (listTop) and the 12 dp under a pinned search bar,
         * so the first row's top edge (a note card's outline, a tile border) stays at full
         * brightness while scrolled rows still fade beneath the header. Owner 2026-12-19: "Halo of
         * the header is affecting the notes outline. Make the header halo smaller everywhere."
         */
        val Header = HaloSize(blur = 8.dp, spread = 4.dp)
    }
}

/**
 * Black halo around a floating element (header, bottom bar, floating button): content that
 * scrolls under it fades out instead of being cut. Same as the mockups'
 * `box-shadow: 0 0 <blur> <spread> #000`.
 */
@Composable
fun Modifier.blackHalo(
    shape: Shape = RectangleShape,
    blur: Dp = HaloSize.Default.blur,
    spread: Dp = HaloSize.Default.spread,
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
    blur: Dp = HaloSize.Default.blur,
    spread: Dp = HaloSize.Default.spread,
    color: Color = VibeTheme.colors.background,
): Modifier = this
    .blackHalo(shape = shape, blur = blur, spread = spread)
    .background(color = color, shape = shape)
