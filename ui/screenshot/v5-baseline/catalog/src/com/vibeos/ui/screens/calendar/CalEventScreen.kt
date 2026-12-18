package com.vibeos.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private class EventDetail(val icon: ImageVector, val title: String, val subtitle: String)

private val Details = listOf(
    EventDetail(VibeIcons.Video, "Join video call", "meet.example.com/design-review"),
    EventDetail(VibeIcons.MapPin, "Studio, 2nd floor", "Directions"),
    EventDetail(VibeIcons.Bell, "10 minutes before", "Notification"),
    EventDetail(VibeIcons.Calendar, "Work", "Calendar"),
)

/** Guest name to reply. */
private val Guests = listOf(
    "You" to "Organizer",
    "Priya" to "Going",
    "Jonas" to "Going",
    "Ben" to "Awaiting reply",
)

/** RSVP id to label; "yes" is chosen at first. */
private val RsvpOptions = listOf("yes" to "Yes", "no" to "No", "maybe" to "Maybe")

/** Opacity of the date and time lines under the title (CSS 0.85). */
private const val SubtitleAlpha = 0.85f

/** Opacity of the description paragraph (CSS 0.9). */
private const val DescriptionAlpha = 0.9f

/** Calendar › Event details, "Design review" (mockup CalEvent). */
@Composable
fun CalEventScreen(nav: Navigator) {
    var rsvp by rememberSaveable { mutableStateOf("yes") }

    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.CalDay) })) {
                CircleIconButton(VibeIcons.Pen, "Edit event", { nav.go(Route.CalNewEvent) })
                CircleIconButton(VibeIcons.Trash, "Delete event", {})
                CircleIconButton(VibeIcons.MoreVertical, "More options", {})
            }
        },
    ) {
        // Title block: 6 wide bar beside title, date and time; 20 above the hairline.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider)
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(VibeTheme.colors.content, RoundedCornerShape(3.dp)),
            )
            Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VibeText(
                    text = "Design review",
                    style = vibeTextStyle(34.sp, FontWeight.ExtraLight, 40.sp),
                    modifier = Modifier.semantics { heading() },
                )
                VibeText("Thursday, December 17", VibeTheme.type.label, alpha = SubtitleAlpha)
                VibeText("3:30 – 4:30 PM · Weekly on Thursday", VibeTheme.type.label, alpha = SubtitleAlpha)
            }
        }
        Details.forEach { detail ->
            ListRow(
                title = detail.title,
                subtitle = detail.subtitle,
                onClick = {},
                leading = { IconBadge(detail.icon) },
            )
        }

        SectionLabel("4 guests · 3 yes, 1 awaiting", top = 24.dp)
        Guests.forEach { (name, reply) ->
            ListRow(
                title = name,
                subtitle = reply,
                height = 72.dp,
                leading = { InitialBadge(name.take(1)) },
            )
        }

        SectionLabel("Description", top = 24.dp)
        VibeText(
            text = "Walk through the lock screen, home and Phone flows. Bring feedback on the action sliders.",
            style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
            alpha = DescriptionAlpha,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        SectionLabel("Going?", top = 20.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RsvpOptions.forEach { (id, label) ->
                RsvpOption(label, selected = rsvp == id, onSelect = { rsvp = id })
            }
        }
    }
}

/** One answer of "Going?": 48 tall outlined pill, filled cream when chosen. */
@Composable
private fun RowScope.RsvpOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(colors.content) else Modifier)
            .vibeOutline(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) {
        VibeTextLine(label, VibeTheme.type.label, color = if (selected) colors.onContent else colors.content)
    }
}

@VibeScreenPreview
@Composable
private fun CalEventPreview() = PreviewFrame { CalEventScreen(PreviewNavigator) }
