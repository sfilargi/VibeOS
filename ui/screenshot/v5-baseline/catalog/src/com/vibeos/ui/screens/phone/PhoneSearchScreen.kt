package com.vibeos.ui.screens.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private const val SearchPlaceholder = "Search contacts and numbers"

/** Typed digits (and +) of at least this length offer "Call <number>". */
private const val DialableLength = 3

private val NotDialable = Regex("[^0-9+]")
private val Whitespace = Regex("""\s""")

/** Phone › Search (mockup PhoneSearch). */
@Composable
fun PhoneSearchScreen(nav: Navigator) {
    val query = rememberTextFieldState("m")
    val q = query.text.toString().trim().lowercase()
    val digits = q.replace(NotDialable, "")
    val results = if (q.isEmpty()) {
        emptyList<Pair<String, String>>()
    } else {
        PhoneTabsPeople.filter { (name, number) ->
            name.lowercase().contains(q) || (digits.isNotEmpty() && number.replace(Whitespace, "").contains(digits))
        }
    }
    val count = "${results.size} " + if (results.size == 1) "result" else "results"

    ListScreen(
        header = {
            SearchHeader(
                query = query,
                status = count,
                onBack = { nav.back(Route.PhoneRecents) },
            )
        },
    ) {
        if (digits.length >= DialableLength) {
            ListRow(
                height = 72.dp,
                onClick = { nav.go(Route.PhoneInCall) },
                leading = { IconBadge(VibeIcons.Phone) },
            ) {
                VibeTextLine("Call $digits", vibeTextStyle(19.sp, FontWeight.Light))
            }
        }
        if (results.isNotEmpty()) {
            SectionLabel("Contacts", top = 8.dp)
            results.forEach { (name, number) ->
                val opens = if (name == "Mom") Route.PhoneContactDetails else null
                ListRow(
                    height = 72.dp,
                    onClick = opens?.let { r -> { nav.go(r) } },
                    leading = { InitialBadge(name.take(1)) },
                    trailing = {
                        CircleIconButton(VibeIcons.Phone, "Call $name", { nav.go(Route.PhoneInCall) }, size = 44.dp, iconSize = 18.dp)
                    },
                ) {
                    RowTitle(name)
                    RowSubtitle("Mobile · $number")
                }
            }
        }
        when {
            q.isEmpty() -> SearchHint("Search by name or number")
            results.isEmpty() -> SearchHint("No contacts match")
        }
    }
}

/**
 * Header with Back and the search field (48 tall pill: search glyph, input, clear button).
 * The result count (visually hidden in the mockup) is the field's live status.
 */
@Composable
private fun SearchHeader(
    query: TextFieldState,
    status: String,
    onBack: () -> Unit,
) {
    val d = VibeTheme.dimens
    val colors = VibeTheme.colors
    val fieldShape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo()
            .background(colors.background)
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
                .vibeOutline(fieldShape)
                .padding(start = 18.dp, end = 4.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = status
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            VibeTextField(
                state = query,
                placeholder = SearchPlaceholder,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                style = vibeTextStyle(16.sp, FontWeight.Light),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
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

/** Centred quiet line under the field when there is nothing to list. */
@Composable
private fun SearchHint(text: String) {
    VibeText(
        text = text,
        style = vibeTextStyle(16.sp, FontWeight.Light, 22.sp),
        alpha = VibeAlpha.Muted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp),
    )
}

@VibeScreenPreview
@Composable
private fun PhoneSearchPreview() = PreviewFrame { PhoneSearchScreen(PreviewNavigator) }
