package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview

/** Placeholder tints of the photos: photo n uses tone (n − 1) mod 9. */
private val PhotosGridTones = listOf(0.11f, 0.14f, 0.17f, 0.20f, 0.23f, 0.26f, 0.29f, 0.32f, 0.08f)

/** One day of photos: its heading and the photo numbers it holds (numbered across days). */
private data class PhotosGridDay(val title: String, val photos: IntRange)

private val PhotosGridDays: List<PhotosGridDay> = run {
    var next = 1
    listOf("Today" to 5, "Yesterday" to 7, "Monday, December 14" to 9, "December 12" to 4).map { (title, count) ->
        PhotosGridDay(title, next until next + count).also { next += count }
    }
}

/** Photos › all photos by day (mockup PhotosGrid). */
@Composable
fun PhotosGridScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Photos", nav = HeaderNav.home({ nav.back(Route.Home) })) {
                CircleIconButton(VibeIcons.User, "Account", onClick = {})
            }
        },
        bottomPadding = 140.dp,
        overlay = { GalleryFilesPhotosTabs(nav, current = Route.PhotosGrid) },
    ) {
        PhotosGridDays.forEach { day ->
            SectionLabel(day.title, top = 16.dp)
            GalleryFilesGrid(day.photos.toList(), columns = 3, spacing = 4.dp) { n ->
                GalleryFilesArt(
                    tone = PhotosGridTones[(n - 1) % PhotosGridTones.size],
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .vibeClickable({ nav.go(Route.PhotoView) }, label = "Photo $n"),
                )
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhotosGridPreview() = PreviewFrame { PhotosGridScreen(PreviewNavigator) }
