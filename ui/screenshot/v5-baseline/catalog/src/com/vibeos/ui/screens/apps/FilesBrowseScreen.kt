package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.vibeTextStyle

private val FilesBrowseDownloads = listOf(
    GalleryFilesFile("review-notes.pdf", VibeIcons.File, "240 KB · Today"),
    GalleryFilesFile("cafe-0412.jpg", VibeIcons.Image, "3.1 MB · Today"),
    GalleryFilesFile("train-times.pdf", VibeIcons.File, "88 KB · Mon"),
    GalleryFilesFile("exports.zip", VibeIcons.Archive, "420 MB · Mon"),
    GalleryFilesFile("walkthrough.mp4", VibeIcons.Video, "880 MB · Dec 10"),
    GalleryFilesFile("voice-memo-03.m4a", VibeIcons.Music, "2.2 MB · Dec 9"),
    GalleryFilesFile("recipe.txt", VibeIcons.File, "4 KB · Dec 9"),
    GalleryFilesFile("screenshot-1209.png", VibeIcons.Image, "1.1 MB · Dec 9"),
)

/** Files › Downloads, as a list (mockup FilesBrowse). */
@Composable
fun FilesBrowseScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Downloads", nav = HeaderNav.back({ nav.back(Route.FilesHome) })) {
                CircleIconButton(VibeIcons.Grid, "Grid view", onClick = {})
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText("12 items · 1.4 GB", vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
            PillButton("Sort: Date", onClick = {})
        }
        FilesBrowseDownloads.forEach { file ->
            GalleryFilesFileRow(file) {
                CircleIconButton(
                    icon = VibeIcons.MoreVertical,
                    contentDescription = "More options for ${file.name}",
                    onClick = {},
                    size = 40.dp,
                    iconSize = 16.dp,
                )
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun FilesBrowsePreview() = PreviewFrame { FilesBrowseScreen(PreviewNavigator) }
