package com.vibeos.ui.screens.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** A storage category: name, glyph, size, and the screen it opens (only Downloads has one). */
private data class FilesHomeCategory(
    val name: String,
    val icon: ImageVector,
    val size: String,
    val route: Route? = null,
)

private val FilesHomeCategories = listOf(
    FilesHomeCategory("Downloads", VibeIcons.Download, "1.4 GB", Route.FilesBrowse),
    FilesHomeCategory("Images", VibeIcons.Image, "14 GB"),
    FilesHomeCategory("Videos", VibeIcons.Video, "9 GB"),
    FilesHomeCategory("Audio", VibeIcons.Music, "3 GB"),
    FilesHomeCategory("Documents", VibeIcons.File, "2 GB"),
    FilesHomeCategory("Apps", VibeIcons.Grid, "28 GB"),
)

/** Storage: GB used of GB total. */
private const val FilesHomeUsedGb = 64
private const val FilesHomeTotalGb = 128

private val FilesHomeRecent = listOf(
    GalleryFilesFile("review-notes.pdf", VibeIcons.File, "Downloads · 240 KB · Today"),
    GalleryFilesFile("cafe-0412.jpg", VibeIcons.Image, "Images · 3.1 MB · Today"),
    GalleryFilesFile("train-times.pdf", VibeIcons.File, "Downloads · 88 KB · Mon"),
)

/** Files › categories, storage, recent files (mockup FilesHome). */
@Composable
fun FilesHomeScreen(nav: Navigator) {
    val outline = VibeTheme.dimens.outline
    ListScreen(
        header = {
            ScreenHeader(title = "Files", nav = HeaderNav.home({ nav.back(Route.Home) })) {
                CircleIconButton(VibeIcons.Search, "Search files", onClick = {})
            }
        },
    ) {
        GalleryFilesGrid(
            items = FilesHomeCategories,
            columns = 3,
            spacing = 12.dp,
            modifier = Modifier.padding(bottom = 8.dp),
        ) { category ->
            val route = category.route
            FilesHomeTile(category, onClick = { if (route != null) nav.go(route) })
        }

        SectionLabel("Storage", top = 20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VibeText("$FilesHomeUsedGb GB used of $FilesHomeTotalGb GB", VibeTheme.type.label)
            // 16 tall outlined bar, radius 8, padding 2 inside the border; orange fill.
            val barShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .vibeOutline(barShape)
                    .padding(2.dp + outline),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(FilesHomeUsedGb.toFloat() / FilesHomeTotalGb)
                        .background(VibeTheme.colors.accent, barShape),
                )
            }
        }

        SectionLabel("Recent", top = 20.dp)
        FilesHomeRecent.forEach { file -> GalleryFilesFileRow(file) }
    }
}

/** 104 tall outlined tile (radius 20, padding 14): glyph at the top, name and size at the bottom. */
@Composable
private fun FilesHomeTile(category: FilesHomeCategory, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(14.dp + VibeTheme.dimens.outline),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        VibeIcon(category.icon, 22.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            VibeText(category.name, vibeTextStyle(15.sp))
            VibeText(category.size, VibeTheme.type.caption, alpha = VibeAlpha.Muted)
        }
    }
}

@VibeScreenPreview
@Composable
private fun FilesHomePreview() = PreviewFrame { FilesHomeScreen(PreviewNavigator) }
