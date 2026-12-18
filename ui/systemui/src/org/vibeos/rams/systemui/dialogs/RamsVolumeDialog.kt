/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.LevelSlider
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.ComposeViewOwner
import org.vibeos.rams.design.Grid

/** Placement of the VibeOS v5 Volume card within the display frame. */
enum class VolumeSheetPosition {
    Top,
    Bottom,
}

/** Semantics test tags for [RamsVolumeSheet] and [RamsVolumeDialogOverlay]. */
object RamsVolumeTags {
    const val OVERLAY = "rams_volume_overlay"
    const val CARD = "rams_volume_card"
    const val SLIDER = "rams_volume_slider"
    const val SAFETY_MESSAGE = "rams_volume_safety_message"
    const val SAFETY_CANCEL = "rams_volume_safety_cancel"
    const val SAFETY_CONFIRM = "rams_volume_safety_confirm"
}

private fun streamIcon(stream: RamsVolumeStream): ImageVector = when (stream) {
    RamsVolumeStream.CALL -> VibeIcons.Phone
    RamsVolumeStream.RINGING -> VibeIcons.Bell
    RamsVolumeStream.ALARMS -> VibeIcons.AlarmClock
    RamsVolumeStream.MEDIA,
    RamsVolumeStream.SYSTEM,
    RamsVolumeStream.ACCESSIBILITY,
    -> VibeIcons.Volume
}

/**
 * VibeOS v5 hardware volume card: a `#000000` outlined card (`24 dp` corners, `1.5 dp` cream
 * [vibeOutline], zero Material deps) holding either:
 *  - the active stream's icon badge, label (`"Media"`, `"Ringing"`, `"Call"`, or `"Alarms"`),
 *    and v5 [LevelSlider] (mapping smoothly onto raw stream indices including `macan` stepless
 *    `0..160`), or
 *  - the hearing-safety confirmation in one plain sentence with `Cancel` (outlined) and `Raise`
 *    (filled cream) [PillButton]s.
 *
 * Auto-dismisses after [RamsVolumeLogic.DEFAULT_TIMEOUT_MS] (3 s) untouched; resets on any
 * slider drag or hardware volume key bump, and pauses while the safety warning is visible.
 */
@Composable
fun RamsVolumeSheet(
    state: RamsVolumeState,
    onSetStreamLevel: (streamType: Int, rawIndex: Int) -> Unit,
    onConfirmSafetyWarning: () -> Unit,
    onCancelSafetyWarning: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    accessibilityActive: Boolean = false,
    autoDismissEnabled: Boolean = true,
) {
    var localInteractionTick by remember { mutableLongStateOf(0L) }
    val timeoutMs = RamsVolumeLogic.timeoutMs(
        safetyWarningVisible = state.safetyWarningVisible,
        accessibilityActive = accessibilityActive,
    )

    LaunchedEffect(
        autoDismissEnabled,
        timeoutMs,
        state.stream,
        state.level,
        state.muted,
        state.interactionGeneration,
        localInteractionTick,
    ) {
        if (autoDismissEnabled && timeoutMs != null) {
            delay(timeoutMs)
            onDismiss()
        }
    }

    val scaleValue = RamsVolumeLogic.indexToScale(
        level = state.level,
        minLevel = state.minLevel,
        maxLevel = state.maxLevel,
        muted = state.muted,
    )

    VibeTheme {
        val outline = VibeTheme.dimens.outline
        val shape = RoundedCornerShape(24.dp)

        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .semantics { testTag = RamsVolumeTags.CARD }
                .floatingSurface(shape)
                .clip(shape)
                .vibeOutline(shape)
                .padding(horizontal = 20.dp + outline, vertical = 16.dp + outline),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.safetyWarningVisible) {
                VibeText(
                    text = RamsVolumeLogic.SAFETY_WARNING_MESSAGE,
                    style = VibeTheme.type.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            testTag = RamsVolumeTags.SAFETY_MESSAGE
                            liveRegion = LiveRegionMode.Assertive
                        },
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(
                        text = RamsVolumeLogic.SAFETY_CANCEL_LABEL,
                        onClick = {
                            localInteractionTick++
                            onCancelSafetyWarning()
                        },
                        modifier = Modifier.semantics { testTag = RamsVolumeTags.SAFETY_CANCEL },
                    )
                    PillButton(
                        text = RamsVolumeLogic.SAFETY_CONFIRM_LABEL,
                        onClick = {
                            localInteractionTick++
                            onConfirmSafetyWarning()
                        },
                        filled = true,
                        modifier = Modifier.semantics { testTag = RamsVolumeTags.SAFETY_CONFIRM },
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(
                        icon = streamIcon(state.stream),
                        size = 36.dp,
                        iconSize = 18.dp,
                    )
                    VibeText(
                        text = state.stream.label,
                        style = VibeTheme.type.bodySmall,
                    )
                }
                LevelSlider(
                    value = scaleValue,
                    onValueChange = { nextScale ->
                        localInteractionTick++
                        val rawIndex = RamsVolumeLogic.scaleToIndex(
                            scaleValue = nextScale,
                            minLevel = state.minLevel,
                            maxLevel = state.maxLevel,
                        )
                        onSetStreamLevel(state.stream.streamType, rawIndex)
                    },
                    contentDescription = state.stream.label,
                    modifier = Modifier.semantics { testTag = RamsVolumeTags.SLIDER },
                )
            }
        }
    }
}

/**
 * Full-screen overlay positioning [RamsVolumeSheet] safely below the top cutout/status band
 * ([VolumeSheetPosition.Top]) or above the bottom gesture clearance ([VolumeSheetPosition.Bottom]).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RamsVolumeDialogOverlay(
    state: RamsVolumeState,
    onSetStreamLevel: (streamType: Int, rawIndex: Int) -> Unit,
    onConfirmSafetyWarning: () -> Unit,
    onCancelSafetyWarning: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    position: VolumeSheetPosition = VolumeSheetPosition.Top,
    accessibilityActive: Boolean = false,
    autoDismissEnabled: Boolean = true,
) {
    val density = LocalDensity.current
    val statusTopDp = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(density).toDp() }
    val navBottomDp = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(density).toDp() }
    val topClearance = max(Grid.Top, statusTopDp) + 8.dp
    val bottomClearance = max(Grid.Bottom, navBottomDp) + 8.dp

    val alignment = when (position) {
        VolumeSheetPosition.Top -> Alignment.TopCenter
        VolumeSheetPosition.Bottom -> Alignment.BottomCenter
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                top = if (position == VolumeSheetPosition.Top) topClearance else 0.dp,
                bottom = if (position == VolumeSheetPosition.Bottom) bottomClearance else 0.dp,
            )
            .semantics { testTag = RamsVolumeTags.OVERLAY },
        contentAlignment = alignment,
    ) {
        RamsVolumeSheet(
            state = state,
            onSetStreamLevel = onSetStreamLevel,
            onConfirmSafetyWarning = onConfirmSafetyWarning,
            onCancelSafetyWarning = onCancelSafetyWarning,
            onDismiss = onDismiss,
            accessibilityActive = accessibilityActive,
            autoDismissEnabled = autoDismissEnabled,
        )
    }
}

/**
 * View factory for `SystemUI` `VolumeDialog` integration (`RamsVolumeDialogHost`).
 */
object RamsVolumeDialogViewFactory {

    data class Handle(
        val view: ComposeView,
        val owner: ComposeViewOwner,
    ) {
        fun onShow() = owner.onResume()
        fun onHide() = owner.onStop()
        fun onDestroy() = owner.onDestroy()
    }

    fun create(
        context: Context,
        stateFlow: StateFlow<RamsVolumeState>,
        onSetStreamLevel: (streamType: Int, rawIndex: Int) -> Unit,
        onConfirmSafetyWarning: () -> Unit,
        onCancelSafetyWarning: () -> Unit,
        onDismiss: () -> Unit,
        accessibilityActive: Boolean = false,
        autoDismissEnabled: Boolean = true,
    ): Handle {
        val owner = ComposeViewOwner().apply { onCreate() }
        val view = owner.createComposeView(
            context = context,
            strategy = ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        ) {
            val state by stateFlow.collectAsStateWithLifecycle()
            RamsVolumeSheet(
                state = state,
                onSetStreamLevel = onSetStreamLevel,
                onConfirmSafetyWarning = onConfirmSafetyWarning,
                onCancelSafetyWarning = onCancelSafetyWarning,
                onDismiss = onDismiss,
                accessibilityActive = accessibilityActive,
                autoDismissEnabled = autoDismissEnabled,
            )
        }
        return Handle(view = view, owner = owner)
    }
}
