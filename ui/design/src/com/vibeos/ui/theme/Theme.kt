package com.vibeos.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

val LocalVibeColors = staticCompositionLocalOf { VibeColors() }
val LocalVibeTypography = staticCompositionLocalOf { VibeTypography() }
val LocalVibeDimens = staticCompositionLocalOf { VibeDimens() }

/** VibeOS v5 theme: black page, cream ink, one orange accent, Inter. */
@Composable
fun VibeTheme(
    colors: VibeColors = VibeColors(),
    typography: VibeTypography = VibeTypography(),
    dimens: VibeDimens = VibeDimens(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalVibeColors provides colors,
        LocalVibeTypography provides typography,
        LocalVibeDimens provides dimens,
        LocalIndication provides VibePressIndication,
        LocalTextSelectionColors provides TextSelectionColors(
            handleColor = colors.accent,
            backgroundColor = colors.accent.copy(alpha = 0.35f),
        ),
        content = content,
    )
}

/**
 * Extra top clearance beyond [mockupTop] (default [VibeDimens.headerTop] = `40.dp`) needed when
 * the live status bar or top display cutout is taller than the mockup header margin.
 *
 * Returns a pure [WindowInsets] value whose pixels are never read during composition; apply it
 * in the layout phase via `Modifier.windowInsetsPadding`, `Modifier.windowInsetsTopHeight`, or
 * `WindowInsets.getTop(density)` inside a measure block (androidx `WindowInsets.kt:34-39,200-226`,
 * Material3 `AppBar.kt:1520-1525,2979`, `Scaffold.kt:163-172`). When window insets are 0 or
 * `<= mockupTop`, `exclude` yields 0 with no special case.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun vibeTopExtraInsets(mockupTop: Dp = VibeTheme.dimens.headerTop): WindowInsets {
    val systemTop = WindowInsets.statusBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top)
    val mockupInset = remember(mockupTop) { WindowInsets(top = mockupTop) }
    return remember(systemTop, mockupInset) { systemTop.exclude(mockupInset) }
}

/**
 * [PaddingValues] whose top combines [top] with [extraTop] (default [vibeTopExtraInsets]) in the
 * layout phase. [WindowInsets.getTop] is only invoked when a measure policy calls
 * [PaddingValues.calculateTopPadding] (e.g. `LazyColumn`'s `LazyLayoutMeasurePolicy` in
 * `LazyList.kt:261-287`, matching androidx `WindowInsets.kt:632-642` and `Scaffold.kt:148-161`).
 */
@Composable
fun vibeListContentPadding(
    top: Dp = VibeTheme.dimens.listTop,
    bottom: Dp = VibeTheme.dimens.listBottom,
    start: Dp = 0.dp,
    end: Dp = 0.dp,
    extraTop: WindowInsets = vibeTopExtraInsets(),
): PaddingValues {
    val density = LocalDensity.current
    return remember(top, bottom, start, end, extraTop, density) {
        VibeInsetsPaddingValues(
            base = PaddingValues(start = start, top = top, end = end, bottom = bottom),
            extraTop = extraTop,
            density = density,
        )
    }
}

@Stable
private data class VibeInsetsPaddingValues(
    private val base: PaddingValues,
    private val extraTop: WindowInsets,
    private val density: Density,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateLeftPadding(layoutDirection)

    override fun calculateTopPadding(): Dp =
        base.calculateTopPadding() + with(density) { extraTop.getTop(density).toDp() }

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateRightPadding(layoutDirection)

    override fun calculateBottomPadding(): Dp =
        base.calculateBottomPadding()
}

/** Access to the current theme values: `VibeTheme.colors.content`, `VibeTheme.type.body`. */
object VibeTheme {
    val colors: VibeColors
        @Composable @ReadOnlyComposable get() = LocalVibeColors.current
    val type: VibeTypography
        @Composable @ReadOnlyComposable get() = LocalVibeTypography.current
    val dimens: VibeDimens
        @Composable @ReadOnlyComposable get() = LocalVibeDimens.current
}
