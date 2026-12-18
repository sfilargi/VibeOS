package com.vibeos.ui.screens.phone

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.topDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** The number field holds at most 20 characters. */
private const val MaxDigits = 20

/** From three digits on, the dialpad looks the number up (or offers to save it). */
private const val LookupLength = 3

/** Ten plain digits are shown as (555) 012-3456. */
private const val NationalLength = 10

/** Keys and the call row: a 304 wide, three-column grid, centred (left 54 = (412 − 304) / 2). */
private val GridWidth = 304.dp

/** Phone › Dialpad (mockup PhoneDialpad). */
@Composable
fun PhoneDialpadScreen(nav: Navigator) {
    var digits by rememberSaveable { mutableStateOf("") }
    val plain = digits.filter { it in '0'..'9' }
    val match = if (plain.length >= LookupLength) {
        PhoneTabsPeople.firstOrNull { (_, number) ->
            val n = number.filter { it in '0'..'9' }
            n.drop(1).startsWith(plain) || n.startsWith(plain)
        }
    } else {
        null
    }
    val shown = if (digits.length == NationalLength && digits.all { it in '0'..'9' }) {
        "(" + digits.substring(0, 3) + ") " + digits.substring(3, 6) + "-" + digits.substring(6)
    } else {
        digits
    }
    val d = VibeTheme.dimens

    VibeScreen {
        ScreenHeader(title = "", nav = HeaderNav.back({ nav.back(Route.PhoneRecents) })) {
            CircleIconButton(VibeIcons.MoreVertical, "More options", {})
        }

        // The number.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 132.dp, start = d.pageMargin, end = d.pageMargin)
                .fillMaxWidth()
                .height(56.dp),
            contentAlignment = Alignment.Center,
        ) {
            VibeTextLine(
                text = shown,
                style = vibeTextStyle(40.sp, FontWeight.ExtraLight, 56.sp, 1.sp, tabularNumbers = true),
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Number"
                    stateDescription = shown
                },
            )
        }

        // The contact the number belongs to, or "Create new contact".
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = 204.dp, start = d.pageMargin, end = d.pageMargin)
                .fillMaxWidth(),
        ) {
            when {
                match != null -> {
                    val (name, number) = match
                    MatchRow(onClick = { nav.go(if (name == "Mom") Route.PhoneContactDetails else Route.PhoneInCall) }) {
                        InitialBadge(name.take(1))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            VibeTextLine(name, vibeTextStyle(19.sp, FontWeight.Light))
                            VibeTextLine("Mobile · $number", vibeTextStyle(14.sp, FontWeight.Light), alpha = VibeAlpha.Muted)
                        }
                    }
                }
                digits.length >= LookupLength -> {
                    MatchRow(onClick = { nav.go(Route.PhoneNewContact) }) {
                        IconBadge(VibeIcons.UserPlus)
                        VibeTextLine("Create new contact", vibeTextStyle(19.sp, FontWeight.Light))
                    }
                }
            }
        }

        // Keys.
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 300.dp)
                .width(GridWidth),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PhoneTabsDialKeys.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (key, letters) ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DialKey(key, letters) { if (digits.length < MaxDigits) digits += key }
                        }
                    }
                }
            }
        }

        // Call, and delete once there is something to delete.
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 676.dp)
                .width(GridWidth),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                CircleIconButton(VibeIcons.Phone, "Call", { nav.go(Route.PhoneInCall) }, size = 76.dp, iconSize = 28.dp, filled = true)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (digits.isNotEmpty()) {
                    DeleteKey(onDelete = { digits = digits.dropLast(1) }, onClear = { digits = "" })
                }
            }
        }
    }
}

/** 72 row between two hairlines (the CSS row is content-box: 72 + the two 1 dp borders). */
@Composable
private fun MatchRow(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .topDivider()
            .bottomDivider()
            .vibeClickable(onClick)
            .padding(vertical = VibeTheme.dimens.divider)
            .height(72.dp),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 76 round key: the digit (28 / 30) over its letters (10 / 12, +1.2, Muted). */
@Composable
private fun DialKey(key: String, letters: String, onClick: () -> Unit) {
    CircleButton(
        onClick = onClick,
        contentDescription = if (letters.isEmpty()) key else "$key $letters",
        size = 76.dp,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VibeText(key, vibeTextStyle(28.sp, FontWeight.Light, 30.sp))
            if (letters.isNotEmpty()) {
                VibeText(letters, vibeTextStyle(10.sp, FontWeight.Light, 12.sp, 1.2.sp), alpha = VibeAlpha.Muted)
            }
        }
    }
}

/**
 * 56 borderless delete key. A tap deletes one digit; a double tap clears the number (as in the
 * browser: the second click of a double click lands within the double-tap timeout).
 */
@Composable
private fun DeleteKey(onDelete: () -> Unit, onClear: () -> Unit) {
    val doubleTapMillis = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTap by remember { mutableLongStateOf(0L) }
    CircleIconButton(
        icon = VibeIcons.Backspace,
        contentDescription = "Delete digit",
        onClick = {
            val now = SystemClock.uptimeMillis()
            if (now - lastTap <= doubleTapMillis) onClear() else onDelete()
            lastTap = now
        },
        size = 56.dp,
        iconSize = 26.dp,
        outlined = false,
    )
}

@VibeScreenPreview
@Composable
private fun PhoneDialpadPreview() = PreviewFrame { PhoneDialpadScreen(PreviewNavigator) }
