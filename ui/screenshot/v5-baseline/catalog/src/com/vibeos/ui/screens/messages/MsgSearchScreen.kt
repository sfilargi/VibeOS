package com.vibeos.ui.screens.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** Every message the search looks through: who, what, when. */
private class SearchableMessage(val name: String, val text: String, val time: String)

private val SearchData = listOf(
    SearchableMessage("Maya", "Did you get my voicemail? It’s about Saturday", "2:08 PM"),
    SearchableMessage("Jonas", "Sounds good, see you then", "1:48 PM"),
    SearchableMessage("Mom", "Bring the blue dish if you can", "9:02 AM"),
    SearchableMessage("Priya", "You: Lunch was great, thanks!", "Yesterday"),
    SearchableMessage("Leo", "Call you back in a bit", "Yesterday"),
    SearchableMessage("Sam", "Photo", "Tue"),
    SearchableMessage("Ben", "You: Sent the files", "Mon"),
    SearchableMessage("Nina", "Happy birthday!! 🎉", "Dec 14"),
    SearchableMessage("Alex", "You: See you at 4", "Dec 12"),
    SearchableMessage("Omar", "Thanks again", "Dec 9"),
    SearchableMessage("Mom", "Happy Monday! Call me when you have a minute.", "8:30 AM"),
    SearchableMessage("Mom", "Great talking. I’ll check the train times for Sunday.", "12:31 PM"),
    SearchableMessage("Mom", "Did you get home okay?", "9:15 PM"),
    SearchableMessage("Mom", "Yes, just walked in. Thanks for dinner!", "9:18 PM"),
    SearchableMessage("Mom", "Are you still coming Sunday?", "8:55 AM"),
    SearchableMessage("Mom", "Bring the blue dish if you can", "9:02 AM"),
    SearchableMessage("Jonas", "Are we still on for Sunday brunch?", "Mon"),
)

private val Filters = listOf("Unread", "Starred", "Images", "Videos", "Places", "Links")

private val SearchFieldShape = RoundedCornerShape(24.dp)
private val ChipStyle = vibeTextStyle(15.sp, FontWeight.Light)
private val ResultNameStyle = vibeTextStyle(19.sp, FontWeight.Light)
private val ResultSnippetStyle = vibeTextStyle(15.sp, FontWeight.Light)
private val EmptyStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)

/** Messages › search, with "Sunday" typed (mockup MsgSearch). */
@Composable
fun MsgSearchScreen(nav: Navigator) {
    val query = rememberTextFieldState("Sunday")
    var filter by rememberSaveable { mutableStateOf("") }
    val d = VibeTheme.dimens

    val q = query.text.toString().trim().lowercase()
    val results = if (q.isEmpty()) {
        emptyList()
    } else {
        SearchData.filter { it.text.lowercase().contains(q) || it.name.lowercase().contains(q) }
    }

    ListScreen(header = { SearchHeader(query, onBack = { nav.back(Route.MsgList) }) }) {
        // Filter chips. The mockup's margin-right: -24px is clipped by the list (overflow-y: auto
        // clips both axes), so the row ends at the page margin like the rest of the list.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Filters.forEach { label ->
                val on = filter == label
                PillButton(
                    text = label,
                    onClick = { filter = if (on) "" else label },
                    modifier = Modifier.semantics { selected = on },
                    filled = on,
                    bordered = true,
                    height = 40.dp,
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    textStyle = ChipStyle,
                )
            }
        }
        // The hidden "N results" status line is announced with the section heading.
        SectionLabel(
            text = "Messages",
            top = 16.dp,
            modifier = Modifier.semantics {
                stateDescription = "${results.size} results"
                liveRegion = LiveRegionMode.Polite
            },
        )
        results.forEach { r ->
            // height: 76px without border-box: the 1 px hairline comes on top.
            ListRow(
                height = 76.dp + d.divider,
                onClick = if (r.name == "Mom") ({ nav.go(Route.MsgConversation) }) else null,
                leading = { InitialBadge(r.name.take(1)) },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VibeTextLine(r.name, ResultNameStyle, Modifier.weight(1f))
                    VibeTextLine(r.time, VibeTheme.type.meta, alpha = VibeAlpha.Muted)
                }
                VibeTextLine(r.text, ResultSnippetStyle, alpha = VibeAlpha.Quiet)
            }
        }
        if (q.isNotEmpty() && results.isEmpty()) {
            VibeText("No messages match", EmptyStyle, Modifier.padding(top = 32.dp), alpha = VibeAlpha.Muted)
        }
    }
}

/** Header with the search field in place of the title: back, then the 48 field (12 apart). */
@Composable
private fun SearchHeader(query: TextFieldState, onBack: () -> Unit) {
    val d = VibeTheme.dimens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo()
            .background(VibeTheme.colors.background)
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back", onBack)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .vibeOutline(SearchFieldShape)
                .padding(start = 18.dp + d.outline, end = 4.dp + d.outline),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            InlineInput(
                state = query,
                placeholder = "Search messages",
                label = "Search messages",
                modifier = Modifier.weight(1f),
            )
            CircleIconButton(
                icon = VibeIcons.Close,
                contentDescription = "Clear search",
                onClick = { query.clearText() },
                size = 40.dp,
                iconSize = 18.dp,
                outlined = false,
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun MsgSearchPreview() = PreviewFrame { MsgSearchScreen(PreviewNavigator) }
