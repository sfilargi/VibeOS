package com.vibeos.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.ui.unit.max

val LocalVibeColors = staticCompositionLocalOf { VibeColors() }
val LocalVibeTypography = staticCompositionLocalOf { VibeTypography() }
val LocalVibeDimens = staticCompositionLocalOf { VibeDimens() }

/** VibeOS v5 theme: black page, cream ink, one orange accent, Inter. */
@Composable
fun VibeTheme(
    colors: VibeColors = VibeColors(),
    typography: VibeTypography = VibeTypography(),
    dimens: VibeDimens = rememberVibeDimens(),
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
 * [VibeDimens] for this window: the header and list start move below the status bar and top
 * display cutout when either is taller than the 40 dp the mockups leave. Uses
 * [WindowInsets.statusBarsIgnoringVisibility] and [WindowInsets.displayCutout] so the layout
 * adapts to any device and does not jump when the status bar hides.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberVibeDimens(): VibeDimens {
    val statusBarTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val topInset = max(statusBarTop, cutoutTop)
    return remember(topInset) { VibeDimens().belowStatusBar(topInset) }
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
