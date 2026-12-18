package com.vibeos.ui.screens.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeKnob
import com.vibeos.ui.components.SwipeKnobState
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.launch

/** One lasting act of the power menu: its label, groove glyph, the status once confirmed, and its top. */
private data class PowerAction(
    val label: String,
    val icon: ImageVector,
    val status: String,
    val top: Dp,
)

private val PowerActions = listOf(
    PowerAction("Power off", VibeIcons.Power, "Powering off…", 150.dp),
    PowerAction("Restart", VibeIcons.Refresh, "Restarting…", 310.dp),
    PowerAction("Emergency", VibeIcons.Siren, "Calling emergency services…", 470.dp),
)

/** Knob 80; the groove's 1.5 border + 4.5 padding put it 6 in, so the groove is 92 tall. */
private val PowerKnob = 80.dp
private val PowerKnobInset = 4.5.dp

/** Power menu: three swipe-to-confirm grooves, Lockdown, Find My Device (mockup PanelPower). */
@Composable
fun PanelPowerScreen(nav: Navigator) {
    // The confirmed act lives with the knobs' positions, which are not saved either:
    // after recreation both start over together.
    var done by remember { mutableStateOf<PowerAction?>(null) }
    val knobs = PowerActions.map { rememberSwipeKnobState() }
    val scope = rememberCoroutineScope()
    val margin = VibeTheme.dimens.pageMargin

    VibeScreen {
        PowerActions.forEachIndexed { i, action ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = action.top, start = margin, end = margin),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VibeText(action.label, VibeTheme.type.label)
                PowerGroove(
                    action = action,
                    state = knobs[i],
                    enabled = done == null,
                    onComplete = { if (done == null) done = action },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 640.dp, start = margin, end = margin),
        ) {
            ListRow(
                title = "Lockdown",
                subtitle = "Turn off fingerprint unlock and notifications on the lock screen",
                leading = { IconBadge(VibeIcons.Lock) },
                onClick = {},
            )
            ListRow(
                title = "Find My Device",
                subtitle = "On",
                leading = { IconBadge(VibeIcons.MapPin) },
                onClick = {},
            )
        }

        val confirmed = done
        if (confirmed != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 48.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VibeText(confirmed.status, VibeTheme.type.label)
                PillButton(
                    text = "Cancel",
                    onClick = {
                        done = null
                        knobs.forEach { knob -> scope.launch { knob.reset() } }
                    },
                )
            }
        } else {
            VibeText(
                text = "Swipe a button all the way right to confirm",
                style = VibeTheme.type.meta,
                alpha = VibeAlpha.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 60.dp),
            )
        }

        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(
                title = "Power",
                nav = HeaderNav.close({ nav.back(Route.PanelExpanded) }),
            )
        }
    }
}

/**
 * Full-width 92 groove: the knob starts at the left, the 26 glyph waits in the right knob slot.
 * Like [com.vibeos.ui.components.SwipeTrack], plus [enabled]: once one act is confirmed the
 * other knobs no longer move (the mockup ignores pointer-down while one is done).
 */
@Composable
private fun PowerGroove(
    action: PowerAction,
    state: SwipeKnobState,
    enabled: Boolean,
    onComplete: () -> Unit,
) {
    val inset = VibeTheme.dimens.outline + PowerKnobInset
    val thickness = PowerKnob + inset * 2
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val length = maxWidth
        Box(
            modifier = Modifier
                .size(width = length, height = thickness)
                .vibeOutline(RoundedCornerShape(thickness / 2))
                .padding(inset),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(PowerKnob),
                contentAlignment = Alignment.Center,
            ) {
                VibeIcon(action.icon, 26.dp)
            }
            SwipeKnob(
                state = state,
                direction = SwipeDirection.Right,
                forwardTravel = length - inset * 2 - PowerKnob,
                contentDescription = "Swipe right to ${action.label}",
                size = PowerKnob,
                enabled = enabled,
                onForward = onComplete,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }
}

@VibeScreenPreview
@Composable
private fun PanelPowerPreview() = PreviewFrame { PanelPowerScreen(PreviewNavigator) }
