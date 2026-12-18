package com.vibeos.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Tint of the placeholder photo. */
private const val PhotoViewTone = 0.22f

/** Actions in the bottom bar: glyph and label. */
private val PhotoViewActions = listOf(
    VibeIcons.Share to "Share",
    VibeIcons.Pen to "Edit",
    VibeIcons.Star to "Favorite",
    VibeIcons.Trash to "Delete",
)

/** Photos › one photo, full width (mockup PhotoView). */
@Composable
fun PhotoViewScreen(nav: Navigator) {
    val margin = VibeTheme.dimens.pageMargin
    VibeScreen {
        // The photo: full width, 3 : 4, centred between 120 from the top and 180 from the bottom.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 120.dp, bottom = 180.dp),
            contentAlignment = Alignment.Center,
        ) {
            GalleryFilesArt(
                tone = PhotoViewTone,
                shape = RectangleShape,
                outlined = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .semantics {
                        contentDescription = "Photo: Corner café, Thursday"
                        role = Role.Image
                    },
            ) {
                VibeIcon(VibeIcons.Image, 40.dp)
            }
        }

        VibeText(
            text = "Thursday, December 17 · 1:02 PM · Corner café",
            style = vibeTextStyle(15.sp),
            alpha = VibeAlpha.Quiet,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = margin, end = margin, bottom = 132.dp),
        )

        BottomFloating {
            BottomBar {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhotoViewActions.forEach { (icon, label) -> CircleIconButton(icon, label, onClick = {}) }
                }
            }
        }

        Box(Modifier.align(Alignment.TopStart)) {
            // The mockup's header has no title, only the flexible gap before the actions.
            ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.PhotosGrid) })) {
                CircleIconButton(VibeIcons.Cast, "Cast", onClick = {})
                CircleIconButton(VibeIcons.MoreVertical, "More options", onClick = {})
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun PhotoViewPreview() = PreviewFrame { PhotoViewScreen(PreviewNavigator) }
