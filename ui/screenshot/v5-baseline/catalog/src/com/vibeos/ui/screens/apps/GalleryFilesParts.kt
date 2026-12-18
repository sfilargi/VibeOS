package com.vibeos.ui.screens.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.theme.VibeTheme

/**
 * CSS grid of [columns] equal cells ([spacing] between columns, [rowSpacing] between rows).
 * A short last row keeps its cells at the same width.
 */
@Composable
internal fun <T> GalleryFilesGrid(
    items: List<T>,
    columns: Int,
    spacing: Dp,
    modifier: Modifier = Modifier,
    rowSpacing: Dp = spacing,
    cell: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(rowSpacing),
    ) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { item -> Box(Modifier.weight(1f)) { cell(item) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Placeholder artwork: a cream tint at [tone] (the mockups' rgba(244,236,219,tone)) in [shape];
 * [outlined] adds the 1.5 hairline-coloured border (rgba .35).
 */
@Composable
internal fun GalleryFilesArt(
    tone: Float,
    shape: Shape,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = VibeTheme.colors
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.content.copy(alpha = tone))
            .then(if (outlined) Modifier.border(VibeTheme.dimens.outline, colors.line, shape) else Modifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Photos sections, in tab order. Search opens Albums, as in the mockups. */
private val GalleryFilesPhotosSections = listOf(
    "Photos" to Route.PhotosGrid,
    "Albums" to Route.PhotosAlbums,
    "Search" to Route.PhotosAlbums,
)

/** The Photos bottom bar: Photos / Albums / Search, [current] filled. */
@Composable
internal fun BoxScope.GalleryFilesPhotosTabs(nav: Navigator, current: Route) {
    BottomFloating {
        BottomBar {
            SegmentedTabs(
                items = GalleryFilesPhotosSections.map { it.first },
                selectedIndex = GalleryFilesPhotosSections.indexOfFirst { it.second == current },
                onSelect = { i ->
                    val to = GalleryFilesPhotosSections[i].second
                    if (to != current) nav.switchTo(to)
                },
            )
        }
    }
}

/** A file: name, type glyph, and the detail line ("240 KB · Today"). */
internal data class GalleryFilesFile(
    val name: String,
    val icon: ImageVector,
    val detail: String,
)

/** 72 file row: 44 glyph, name, detail; optional [trailing] action. */
@Composable
internal fun GalleryFilesFileRow(
    file: GalleryFilesFile,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    ListRow(
        title = file.name,
        subtitle = file.detail,
        height = 72.dp,
        leading = { IconBadge(file.icon) },
        trailing = trailing,
    )
}
