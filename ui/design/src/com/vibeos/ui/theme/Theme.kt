package com.vibeos.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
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

/** Access to the current theme values: `VibeTheme.colors.content`, `VibeTheme.type.body`. */
object VibeTheme {
    val colors: VibeColors
        @Composable @ReadOnlyComposable get() = LocalVibeColors.current
    val type: VibeTypography
        @Composable @ReadOnlyComposable get() = LocalVibeTypography.current
    val dimens: VibeDimens
        @Composable @ReadOnlyComposable get() = LocalVibeDimens.current
}
