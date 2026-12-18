package com.vibeos.ui.screens.earlier

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private data class Person(val name: String, val detail: String, val isNew: Boolean = false)

private data class CommTab(val label: String, val people: List<Person>)

private val CommTabs = listOf(
    CommTab(
        "Recent",
        listOf(
            Person("Maya", "Missed call · 2:05 PM", isNew = true),
            Person("Jonas", "Message · 1:48 PM", isNew = true),
            Person("Priya", "Call · 11:20 AM"),
            Person("Mom", "Message · 9:02 AM", isNew = true),
            Person("Leo", "Missed call · Yesterday", isNew = true),
            Person("Sam", "Call · Yesterday"),
            Person("Ben", "Message · Yesterday"),
            Person("Alex", "Call · Monday"),
            Person("Nina", "Message · Monday"),
            Person("Omar", "Missed call · Sunday"),
            Person("Jonas", "Call · Sunday"),
            Person("Rosa", "Message · Saturday"),
        ),
    ),
    CommTab(
        "Favorites",
        listOf(
            Person("Mom", "Mobile"),
            Person("Maya", "Mobile"),
            Person("Priya", "Mobile"),
            Person("Leo", "Mobile"),
        ),
    ),
    CommTab(
        "Everyone",
        listOf(
            Person("Alex", "Mobile"),
            Person("Ben", "Work"),
            Person("Jonas", "Mobile"),
            Person("Leo", "Mobile"),
            Person("Maya", "Mobile"),
            Person("Mom", "Mobile"),
            Person("Nina", "Mobile"),
            Person("Omar", "Mobile"),
            Person("Priya", "Work"),
            Person("Rosa", "Mobile"),
            Person("Sam", "Mobile"),
            Person("Tom", "Work"),
        ),
    ),
)

/** The list opens scrolled this far, so rows show cropped under the header (script: scrollTop = 120). */
private val InitialScroll = 120.dp

/** Tab labels: 16, 300, line-height 1. */
private val TabText = vibeTextStyle(16.sp, FontWeight.Light, 1.em)

/** Communication: one list of people, Recent / Favorites / Everyone (mockup Communication). */
@Composable
fun CommunicationScreen(nav: Navigator) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val initialScroll = with(LocalDensity.current) { InitialScroll.roundToPx() }

    ListScreen(
        header = { ScreenHeader("Communication", HeaderNav.back({ nav.back(Route.Home) })) },
        bottomPadding = 132.dp,
        scrollState = rememberScrollState(initialScroll),
        overlay = {
            BottomFloating {
                BottomBar {
                    CommTabStrip(CommTabs.map { it.label }, tab, onSelect = { tab = it })
                }
            }
        },
    ) {
        CommTabs[tab].people.forEach { person ->
            PersonRow(person, onOpen = if (person.name == "Mom") ({ nav.go(Route.Mom) }) else null)
        }
    }
}

/** 72 row: name (orange dot when new) over the detail, then Call and Message (44). Only Mom opens. */
@Composable
private fun PersonRow(person: Person, onOpen: (() -> Unit)?) {
    ListRow(
        // S85 is content-box: 72 of content, the hairline below it.
        height = 72.dp + VibeTheme.dimens.divider,
        trailing = {
            CircleIconButton(VibeIcons.Phone, "Call ${person.name}", onClick = {}, size = 44.dp, iconSize = 18.dp)
            CircleIconButton(VibeIcons.Message, "Message ${person.name}", onClick = {}, size = 44.dp, iconSize = 18.dp)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .vibeClickable(onOpen),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = if (person.isNew) "${person.name}, new" else person.name
                },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowTitle(person.name)
                if (person.isNew) AccentDot()
            }
            RowSubtitle(person.detail)
        }
    }
}

/**
 * The view switcher: an outlined 60 pill, 4.5 inset, tabs 4 apart (SegmentedTabs has 2),
 * 16 sp labels; the current tab is a filled cream pill with black text.
 */
@Composable
private fun RowScope.CommTabStrip(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = Modifier
            .weight(1f)
            .height(60.dp)
            .vibeOutline(shape)
            .padding(4.5.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .then(if (on) Modifier.background(colors.content) else Modifier)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                VibeTextLine(label, TabText, color = if (on) colors.onContent else colors.content)
            }
        }
    }
}

@VibeScreenPreview
@Composable
private fun CommunicationPreview() = PreviewFrame { CommunicationScreen(PreviewNavigator) }
