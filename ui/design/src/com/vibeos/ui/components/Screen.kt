package com.vibeos.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets

/**
 * The page every screen is drawn on: full screen, black, cream ink.
 * Children are placed with mockup coordinates (412 x 915 frame, px = dp).
 */
@Composable
fun VibeScreen(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background),
        content = content,
    )
}

/** What the header's leading round button does: go back (arrow) or close (×). */
data class HeaderNav(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
) {
    companion object {
        fun back(onClick: () -> Unit, label: String = "Back") = HeaderNav(VibeIcons.ArrowLeft, label, onClick)
        fun home(onClick: () -> Unit) = HeaderNav(VibeIcons.ArrowLeft, "Home", onClick)
        fun close(onClick: () -> Unit, label: String = "Close") = HeaderNav(VibeIcons.Close, label, onClick)
    }
}

/**
 * Screen header: 104 tall, black with a halo, a 48 round nav button, the title (one line,
 * ellipsis) and trailing round [actions] (12 apart).
 * App main screens use [VibeTypography.titleLarge] (30), sub-screens [VibeTypography.titleMedium] (25).
 */
@Composable
fun ScreenHeader(
    title: String,
    nav: HeaderNav?,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = VibeTheme.type.titleLarge,
    spacing: Dp = 16.dp,
    halo: Boolean = true,
    haloBlur: Dp = HaloSize.Header.blur,
    haloSpread: Dp = HaloSize.Header.spread,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val d = VibeTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (halo) {
                    Modifier.floatingSurface(blur = haloBlur, spread = haloSpread)
                } else {
                    Modifier.background(VibeTheme.colors.background)
                },
            )
            .windowInsetsPadding(vibeTopExtraInsets())
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalFloatingOverlay provides false) {
            if (nav != null) {
                CircleIconButton(nav.icon, nav.contentDescription, nav.onClick)
            }
            VibeTextLine(
                text = title,
                style = titleStyle,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(d.gap),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/**
 * The common screen: a list that scrolls under a [header]. The list starts at 120 and keeps
 * the 24 page margins; [bottomPadding] leaves room for whatever floats at the bottom
 * (48 plain, 140 with a bottom bar, 210 with a bottom bar and a floating button).
 * [overlay] is drawn above the list and the header (bottom bars, floating buttons).
 */
@Composable
fun ListScreen(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = VibeTheme.dimens.listBottom,
    topPadding: Dp = VibeTheme.dimens.listTop,
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val d = VibeTheme.dimens
    VibeScreen(modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = d.pageMargin)
                .verticalScroll(scrollState)
                .windowInsetsPadding(vibeTopExtraInsets())
                .padding(PaddingValues(top = topPadding, bottom = bottomPadding)),
            verticalArrangement = verticalArrangement,
            content = content,
        )
        Box(Modifier.align(Alignment.TopStart)) { header() }
        overlay()
    }
}

/**
 * Places [content] at the bottom of a screen, [VibeDimens.floatingBottom] up and inside the
 * margins. Provides [LocalFloatingOverlay] (`true` by default) so floating buttons, pills, and
 * chips placed directly inside automatically inherit an opaque fill and the mockups' 20/14
 * [blackHalo]; [BottomBar] resets it so its children do not double-halo.
 */
@Composable
fun BoxScope.BottomFloating(
    modifier: Modifier = Modifier,
    bottom: Dp = VibeTheme.dimens.floatingBottom,
    alignment: Alignment = Alignment.BottomCenter,
    floating: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .align(alignment)
            .padding(start = VibeTheme.dimens.pageMargin, end = VibeTheme.dimens.pageMargin, bottom = bottom),
    ) {
        CompositionLocalProvider(LocalFloatingOverlay provides floating) {
            content()
        }
    }
}
