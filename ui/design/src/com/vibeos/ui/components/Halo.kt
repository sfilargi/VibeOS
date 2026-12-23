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
 *
 * Owner 2026-12-20: "make all halos 2dp max". A halo reaches `spread + blur` past its element, so
 * every size here is a 2 dp blur with no spread, and nothing may pass more than [MAX_REACH]
 * (host test `test_halo_reach_host.py`). This replaces the mockups' 20 dp / 14 dp halo.
 */
@Immutable
data class HaloSize(val blur: Dp, val spread: Dp) {
    companion object {
        /** Furthest any halo may reach past its element (blur + spread). */
        val MAX_REACH: Dp = 2.dp

        /** Every floating control's halo: a 2 dp soft edge. */
        val Default = HaloSize(blur = 2.dp, spread = 0.dp)

        /** Home search bar under the dock (was 8 dp / 4 dp); same as [Default] since 2026-12-20. */
        val Small = Default

        /** Headers and pinned search blocks (was 8 dp / 4 dp); same as [Default] since 2026-12-20. */
        val Header = Default

        /**
         * The All apps drawer's title + search block (one backdrop in [PinnedHeaderScaffold]).
         * Owner 2026-12-22: "let's add 12dp halo to it", applied screen by screen ("we will do
         * it one by one, as we need to be careful"), so this is the one named exception to
         * [MAX_REACH] (host test `test_halo_reach_host.py`); every other halo stays at 2 dp.
         */
        val AllAppsHeader = HaloSize(blur = 12.dp, spread = 0.dp)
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
 * halo feathers cleanly outside the bounds. Defaults to [HaloSize.Default] (2 dp) and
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
