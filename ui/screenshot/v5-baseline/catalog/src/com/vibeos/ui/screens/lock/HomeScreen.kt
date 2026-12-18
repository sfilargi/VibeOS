package com.vibeos.ui.screens.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class HomeApp(val label: String, val icon: ImageVector, val route: Route)

/** One group of four apps; [top] is its position on the page. */
private data class HomeGroup(val title: String, val top: Dp, val apps: List<HomeApp>)

private val HomeGroups = listOf(
    HomeGroup(
        "Communication", 244.dp,
        listOf(
            HomeApp("Phone", VibeIcons.Phone, Route.PhoneRecents),
            HomeApp("Messages", VibeIcons.Message, Route.MsgList),
            HomeApp("Mail", VibeIcons.Mail, Route.MailInbox),
            HomeApp("Contacts", VibeIcons.User, Route.PhoneContacts),
        ),
    ),
    HomeGroup(
        "Entertainment", 372.dp,
        listOf(
            HomeApp("Music", VibeIcons.Music, Route.MusicLibrary),
            HomeApp("Videos", VibeIcons.Tv, Route.VideoLibrary),
            HomeApp("Photos", VibeIcons.Image, Route.PhotosGrid),
            HomeApp("Podcasts", VibeIcons.Headphones, Route.PodHome),
        ),
    ),
    HomeGroup(
        "Tools", 500.dp,
        listOf(
            HomeApp("Calendar", VibeIcons.Calendar, Route.CalMonth),
            HomeApp("Calculator", VibeIcons.Calculator, Route.Calculator),
            HomeApp("Notes", VibeIcons.Pen, Route.NotesList),
            HomeApp("Clock", VibeIcons.AlarmClock, Route.ClockAlarm),
        ),
    ),
    HomeGroup(
        "Machine", 771.dp,
        listOf(
            HomeApp("Settings", VibeIcons.Sliders, Route.SetMain),
            HomeApp("Files", VibeIcons.Folder, Route.FilesHome),
            HomeApp("Battery", VibeIcons.Battery, Route.SetBattery),
            HomeApp("Network", VibeIcons.Wifi, Route.SetNetwork),
        ),
    ),
)

/** Home glance text: 16 / 22, 300, tabular numbers. */
private val HomeLine: TextStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp, tabularNumbers = true)

/** Home screen (mockup Home). */
@Composable
fun HomeScreen(nav: Navigator) {
    val colors = VibeTheme.colors
    val margin = VibeTheme.dimens.pageMargin

    VibeScreen {
        // Grabber: 120 x 36 link at top 8, centred (left 146 = (412 − 120) / 2); 48 x 4 bar at Faint.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
                .size(width = 120.dp, height = 36.dp)
                .vibeClickable({ nav.go(Route.PanelShade) }, label = "Open notifications and quick settings"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(width = 48.dp, height = 4.dp)
                    .background(colors.content.copy(alpha = VibeAlpha.Faint), RoundedCornerShape(2.dp)),
            )
        }

        LiveClock(VibeTheme.type.displayClock, Modifier.align(Alignment.TopStart).padding(top = 72.dp))
        GlanceLine(
            icon = VibeIcons.CloudSun,
            iconSize = 20.dp,
            gap = 8.dp,
            style = HomeLine,
            text = "54°",
            detail = "Partly cloudy",
            modifier = Modifier.align(Alignment.TopStart).padding(top = 132.dp),
        )
        GlanceLine(
            icon = VibeIcons.Calendar,
            iconSize = 18.dp,
            gap = 8.dp,
            style = HomeLine,
            text = "Design review",
            detail = "3:30 PM",
            modifier = Modifier.align(Alignment.TopStart).padding(top = 164.dp),
        )

        HomeGroups.forEach { group ->
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = group.top, start = margin, end = margin)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VibeText(
                    text = group.title,
                    style = VibeTheme.type.group,
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.semantics { heading() },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    group.apps.forEach { app ->
                        CircleIconButton(
                            icon = app.icon,
                            contentDescription = app.label,
                            onClick = { nav.go(app.route) },
                            size = 64.dp,
                            iconSize = 26.dp,
                        )
                    }
                }
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun HomePreview() = PreviewFrame { HomeScreen(PreviewNavigator) }
