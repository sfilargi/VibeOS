/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.CalibratedSlider
import org.vibeos.rams.design.ComposeViewOwner
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.hairline

/** Placement of the RamsOS Volume card within the display frame. */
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

/**
 * RamsOS hardware volume card: a flat [Rams.Paper] surface (`10 dp` corners, `1 px`
 * [Rams.QuietInk] border, zero shadow) holding either:
 *  - the active stream's [CalibratedSlider] (`"Media"`, `"Ringing"`, `"Call"`, or `"Alarms"`,
 *    mapping smoothly onto raw stream indices including `macan` stepless `0..160`), or
 *  - the hearing-safety confirmation in one plain sentence with two equal `183.5 x 48 dp`
 *    round-ended [Rams.LightTone] buttons (`Cancel` / `Raise`).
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

    val shape = RoundedCornerShape(RamsVolumeLogic.CARD_CORNER_DP.dp)
    val scaleValue = RamsVolumeLogic.indexToScale(
        level = state.level,
        minLevel = state.minLevel,
        maxLevel = state.maxLevel,
        muted = state.muted,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = RamsVolumeLogic.CARD_OUTER_HORIZONTAL_DP.dp)
            .semantics { testTag = RamsVolumeTags.CARD }
            .clip(shape)
            .background(Rams.Paper)
            .border(hairline(), Rams.QuietInk, shape)
            .padding(
                horizontal = RamsVolumeLogic.CARD_INNER_HORIZONTAL_DP.dp,
                vertical = RamsVolumeLogic.CARD_INNER_VERTICAL_DP.dp,
            ),
    ) {
        if (state.safetyWarningVisible) {
            Label(
                text = RamsVolumeLogic.SAFETY_WARNING_MESSAGE,
                size = 17.sp,
                color = Rams.Ink,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        testTag = RamsVolumeTags.SAFETY_MESSAGE
                        liveRegion = LiveRegionMode.Assertive
                    },
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HairlineButton(
                    text = RamsVolumeLogic.SAFETY_CANCEL_LABEL,
                    onClick = {
                        localInteractionTick++
                        onCancelSafetyWarning()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = RamsVolumeTags.SAFETY_CANCEL },
                )
                Spacer(Modifier.width(Grid.KeyGap))
                HairlineButton(
                    text = RamsVolumeLogic.SAFETY_CONFIRM_LABEL,
                    onClick = {
                        localInteractionTick++
                        onConfirmSafetyWarning()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = RamsVolumeTags.SAFETY_CONFIRM },
                )
            }
        } else {
            CalibratedSlider(
                label = state.stream.label,
                value = scaleValue,
                onValue = { nextScale ->
                    localInteractionTick++
                    val rawIndex = RamsVolumeLogic.scaleToIndex(
                        scaleValue = nextScale,
                        minLevel = state.minLevel,
                        maxLevel = state.maxLevel,
                    )
                    onSetStreamLevel(state.stream.streamType, rawIndex)
                },
                modifier = Modifier.semantics { testTag = RamsVolumeTags.SLIDER },
            )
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
 * View factory for P3.7 `SystemUI` `VolumeDialog` integration.
 *
 * Mounts [RamsVolumeSheet] inside a [ComposeView] backed by [ComposeViewOwner] when
 * `R.bool.config_vibeosRamsUiEnabled` is true, so `VolumeDialog` (`TYPE_VOLUME_OVERLAY`)
 * can bind its `VolumeDialogSlidersInteractor` / `VolumeDialogSafetyWarningModel` state
 * directly without pulling `SystemUI-core` into `RamsSystemUILib`.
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
