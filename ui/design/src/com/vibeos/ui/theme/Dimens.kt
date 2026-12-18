package com.vibeos.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spacing and sizes shared by every screen. Mockup px = dp (frame 412 x 915). */
@Immutable
data class VibeDimens(
    /** Left/right page margin. */
    val pageMargin: Dp = 24.dp,
    /** Header: 104 tall, content row starts 40 from the top, 16 above the bottom. */
    val headerHeight: Dp = 104.dp,
    val headerTop: Dp = 40.dp,
    val headerBottom: Dp = 16.dp,
    /** Lists start 120 from the top (under the header). */
    val listTop: Dp = 120.dp,
    /** Bottom inset of a plain scrolling list. */
    val listBottom: Dp = 48.dp,
    /** Outline of every control. */
    val outline: Dp = 1.5.dp,
    /** List divider. */
    val divider: Dp = 1.dp,
    /** Standard round button (header). */
    val button: Dp = 48.dp,
    /** Leading badge in list rows. */
    val badge: Dp = 44.dp,
    /** Gap between controls in a row. */
    val gap: Dp = 12.dp,
    /** Floating bars sit 48 above the bottom edge. */
    val floatingBottom: Dp = 48.dp,
) {
    /**
     * The same dimensions below a status bar [statusBarTop] tall. The mockups leave 40 above
     * the header row; a taller status bar pushes the header row, the header and the list start
     * down by the difference, as Material3's TopAppBar pads itself by
     * `TopAppBarDefaults.windowInsets` and Scaffold moves the content below the bar.
     */
    fun belowStatusBar(statusBarTop: Dp): VibeDimens {
        val extra = (statusBarTop - headerTop).coerceAtLeast(0.dp)
        if (extra == 0.dp) return this
        return copy(
            headerTop = headerTop + extra,
            headerHeight = headerHeight + extra,
            listTop = listTop + extra,
        )
    }
}
