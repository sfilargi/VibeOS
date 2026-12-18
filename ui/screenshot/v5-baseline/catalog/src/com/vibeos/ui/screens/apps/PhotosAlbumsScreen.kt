package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/** An album: name, item count, and the tint of its placeholder cover. */
private data class PhotosAlbumsItem(val name: String, val count: String, val tone: Float)

private val PhotosAlbumsItems = listOf(
    PhotosAlbumsItem("Favorites", "48 items", 0.20f),
    PhotosAlbumsItem("Camera", "1,204 items", 0.14f),
    PhotosAlbumsItem("Screenshots", "86 items", 0.08f),
    PhotosAlbumsItem("Family", "312 items", 0.26f),
    PhotosAlbumsItem("Trips", "540 items", 0.18f),
    PhotosAlbumsItem("Videos", "64 items", 0.10f),
)

/** Utilities under the albums: glyph, title, optional subtitle. */
private data class PhotosAlbumsUtility(val icon: ImageVector, val title: String, val subtitle: String? = null)

private val PhotosAlbumsUtilities = listOf(
    PhotosAlbumsUtility(VibeIcons.Archive, "Archive"),
    PhotosAlbumsUtility(VibeIcons.Trash, "Trash", "Items are deleted after 60 days"),
    PhotosAlbumsUtility(VibeIcons.Lock, "Locked folder"),
)

/** Photos › albums and utilities (mockup PhotosAlbums). */
@Composable
fun PhotosAlbumsScreen(nav: Navigator) {
    ListScreen(
        header = {
            ScreenHeader(title = "Albums", nav = HeaderNav.home({ nav.back(Route.Home) })) {
                CircleIconButton(VibeIcons.Plus, "New album", onClick = {})
            }
        },
        bottomPadding = 140.dp,
        overlay = { GalleryFilesPhotosTabs(nav, current = Route.PhotosAlbums) },
    ) {
        GalleryFilesGrid(PhotosAlbumsItems, columns = 2, spacing = 16.dp) { album ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vibeClickable({}),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GalleryFilesArt(
                    tone = album.tone,
                    shape = RoundedCornerShape(18.dp),
                    outlined = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .semantics {
                            contentDescription = "${album.name} album"
                            role = Role.Image
                        },
                )
                VibeText(album.name, VibeTheme.type.label)
                VibeText(album.count, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
            }
        }
        SectionLabel("Utilities", top = 24.dp)
        PhotosAlbumsUtilities.forEach { utility ->
            ListRow(
                title = utility.title,
                subtitle = utility.subtitle,
                leading = { IconBadge(utility.icon) },
                onClick = {},
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhotosAlbumsPreview() = PreviewFrame { PhotosAlbumsScreen(PreviewNavigator) }
