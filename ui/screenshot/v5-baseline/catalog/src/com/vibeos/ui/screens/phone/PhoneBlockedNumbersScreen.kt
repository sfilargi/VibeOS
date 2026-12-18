package com.vibeos.ui.screens.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val BlockedNumbersInitial = listOf("+1 555 0109", "+1 555 0111")

/** Phone › Call settings › Blocked numbers: unknown callers switch, add / unblock numbers (mockup PhoneBlockedNumbers). */
@Composable
fun PhoneBlockedNumbersScreen(nav: Navigator) {
    var unknown by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val draft = rememberTextFieldState()
    val numbers = rememberPhoneFormStrings(BlockedNumbersInitial)
    val divider = VibeTheme.dimens.divider
    val rowText = vibeTextStyle(19.sp)

    fun add() {
        val n = draft.text.toString().trim()
        if (n.isNotEmpty()) numbers.add(n)
        adding = false
        draft.clearText()
    }

    ListScreen(
        header = {
            ScreenHeader(title = "Blocked numbers", nav = HeaderNav.back({ nav.back(Route.PhoneSettings) }))
        },
    ) {
        // 76 content + the 1 dp line (CSS content-box).
        ListRow(
            height = 76.dp + divider,
            trailing = { VibeSwitch(unknown, { unknown = it }, contentDescription = "Block unknown callers") },
        ) {
            VibeText("Unknown", rowText)
            VibeText(
                text = if (unknown) "Calls from private or unknown numbers are blocked" else "Block calls from private or unknown numbers",
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
        }

        SectionLabel("Blocked", top = 24.dp)
        if (adding) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp + divider)
                    .bottomDivider()
                    .padding(bottom = divider),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhoneFormInput(
                    state = draft,
                    label = "Number to block",
                    height = 36.dp,
                    modifier = Modifier.weight(1f),
                    placeholder = "Number",
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done,
                    onImeAction = { add() },
                    accent = true,
                    autoFocus = true,
                )
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Cancel",
                    onClick = { adding = false; draft.clearText() },
                    size = 44.dp,
                    iconSize = 18.dp,
                )
                PillButton(
                    text = "Block",
                    onClick = { add() },
                    filled = true,
                    height = 44.dp,
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    textStyle = vibeTextStyle(15.sp),
                    contentDescription = "Block",
                )
            }
        } else {
            ListRow(height = 72.dp, onClick = { adding = true }, leading = { IconBadge(VibeIcons.Plus) }) {
                VibeText("Add a number", rowText)
            }
        }

        numbers.forEachIndexed { i, n ->
            // 72 content + the 1 dp line (CSS content-box).
            ListRow(
                height = 72.dp + divider,
                leading = { PhoneFormIconSlot(VibeIcons.Ban) },
                trailing = {
                    CircleIconButton(
                        icon = VibeIcons.Close,
                        contentDescription = "Unblock $n",
                        onClick = { numbers.removeAt(i) },
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                },
            ) {
                VibeText(n, vibeTextStyle(19.sp, tabularNumbers = true))
            }
        }
        if (numbers.isEmpty()) {
            VibeText(
                text = "No blocked numbers",
                style = vibeTextStyle(15.sp),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
        VibeText(
            text = "You won’t get calls or texts from blocked numbers. They aren’t told they’re blocked.",
            style = vibeTextStyle(13.sp, lineHeight = 18.sp),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

@VibeScreenPreview
@Composable
private fun PhoneBlockedNumbersPreview() = PreviewFrame { PhoneBlockedNumbersScreen(PreviewNavigator) }
