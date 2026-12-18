package com.vibeos.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors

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
 * [VibeDimens] for this window: the header and list start move below the status bar when it is
 * taller than the 40 the mockups leave. Uses the status bar's height even while it is hidden, so
 * the layout does not jump when it shows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberVibeDimens(): VibeDimens {
    val statusBarTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    return remember(statusBarTop) { VibeDimens().belowStatusBar(statusBarTop) }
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
