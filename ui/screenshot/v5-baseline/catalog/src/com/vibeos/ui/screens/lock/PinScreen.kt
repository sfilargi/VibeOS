package com.vibeos.ui.screens.lock

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeTrack
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/** One key of the PIN pad. */
private sealed interface PinKey {
    data class Digit(val digit: String) : PinKey
    data object Reset : PinKey
    data object Delete : PinKey
}

/** 1–9, then Reset, 0, Delete: four rows of three. */
private val PinKeys: List<PinKey> =
    (1..9).map { PinKey.Digit(it.toString()) } + listOf(PinKey.Reset, PinKey.Digit("0"), PinKey.Delete)

/** The script accepts up to 16 digits. */
private const val MaxPinLength = 16

/** Digit on a key: 28, 300, line-height 1. */
private val KeyDigit = vibeTextStyle(28.sp, FontWeight.Light, 1.em)

/** PIN entry (mockup Pin). */
@Composable
fun PinScreen(nav: Navigator) {
    var pin by rememberSaveable { mutableStateOf("") }
    val d = VibeTheme.dimens

    VibeScreen {
        CircleIconButton(
            icon = VibeIcons.ArrowLeft,
            contentDescription = "Back",
            onClick = { nav.back(Route.Fingerprint) },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = d.headerTop, start = d.pageMargin),
            iconSize = 22.dp,
        )

        // Entered digits: 14 dots, 20 apart, centred at top 250.
        val pinLabel = pin.length.toString() + if (pin.length == 1) " digit entered" else " digits entered"
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 250.dp)
                .fillMaxWidth()
                .height(14.dp)
                .semantics {
                    contentDescription = pinLabel
                    liveRegion = LiveRegionMode.Polite
                },
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        ) {
            repeat(pin.length) {
                Box(Modifier.size(14.dp).background(VibeTheme.colors.content, CircleShape))
            }
        }

        // Keypad: 280 wide at top 328, centred (left 66 = (412 − 280) / 2); 3 columns 32 apart, rows 20 apart.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 328.dp)
                .width(280.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            PinKeys.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    row.forEach { key ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            when (key) {
                                is PinKey.Digit -> PinKeyButton(key.digit, onClick = {
                                    if (pin.length < MaxPinLength) pin += key.digit
                                }) {
                                    VibeText(key.digit, KeyDigit)
                                }
                                PinKey.Reset -> PinKeyButton("Reset", onClick = { pin = "" }) {
                                    VibeIcon(VibeIcons.RotateCcw, 24.dp)
                                }
                                PinKey.Delete -> PinKeyButton("Delete", onClick = { pin = pin.dropLast(1) }) {
                                    VibeIcon(VibeIcons.Backspace, 24.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Emergency call: full-width groove (left 24, right 24), 48 above the bottom.
        BoxWithConstraints(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = d.pageMargin, end = d.pageMargin, bottom = d.floatingBottom),
        ) {
            SwipeTrack(
                direction = SwipeDirection.Right,
                length = maxWidth,
                goalIcon = VibeIcons.Siren,
                contentDescription = "Swipe right to make an emergency call",
            )
        }
    }
}

/**
 * 72 outlined round key. While pressed it takes the quiet cream tint (the mockup's
 * `.key:active { background: rgba(cream, .14) }`).
 */
@Composable
private fun PinKeyButton(
    label: String,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .then(
                if (pressed) Modifier.background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Tint))
                else Modifier,
            )
            .vibeOutline(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@VibeScreenPreview
@Composable
private fun PinPreview() = PreviewFrame { PinScreen(PreviewNavigator) }
