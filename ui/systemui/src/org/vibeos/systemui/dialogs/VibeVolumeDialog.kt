/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.dialogs

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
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
import org.vibeos.design.ComposeViewOwner
import org.vibeos.design.Grid

/** Placement of the VibeOS v5 Volume card within the display frame. */
enum class VolumeSheetPosition {
    Top,
    Bottom,
}

/** Semantics test tags for [VibeVolumeSheet] and [VibeVolumeDialogOverlay]. */
object VibeVolumeTags {
    const val OVERLAY = "vibe_volume_overlay"
    const val CARD = "vibe_volume_card"
    const val SLIDER = "vibe_volume_slider"
    const val SAFETY_MESSAGE = "vibe_volume_safety_message"
    const val SAFETY_CANCEL = "vibe_volume_safety_cancel"
    const val SAFETY_CONFIRM = "vibe_volume_safety_confirm"
}

private fun streamIcon(stream: VibeVolumeStream): ImageVector = when (stream) {
    VibeVolumeStream.CALL -> VibeIcons.Phone
    VibeVolumeStream.RINGING -> VibeIcons.Bell
    VibeVolumeStream.ALARMS -> VibeIcons.AlarmClock
    VibeVolumeStream.MEDIA,
    VibeVolumeStream.SYSTEM,
    VibeVolumeStream.ACCESSIBILITY,
    -> VibeIcons.Volume
}

/**
 * VibeOS v5 hardware volume card: a `#000000` outlined card (`24 dp` corners, `1.5 dp` cream
 * [vibeOutline], zero Material deps) holding either:
 *  - the active stream's icon badge, label (`"Media"`, `"Ringing"`, `"Call"`, or `"Alarms"`),
 *    and v5 [LevelSlider] (mapping smoothly onto raw `[minLevel, maxLevel]` stream indices), or
 *  - the hearing-safety confirmation in one plain sentence with `Cancel` (outlined) and `Raise`
 *    (filled cream) [PillButton]s.
 *
 * Auto-dismisses after [VibeVolumeLogic.DEFAULT_TIMEOUT_MS] (3 s) untouched; resets on any
 * slider drag or hardware volume key bump, and pauses while the safety warning is visible.
 */
@Composable
fun VibeVolumeSheet(
    state: VibeVolumeState,
    onSetStreamLevel: (streamType: Int, rawIndex: Int) -> Unit,
    onConfirmSafetyWarning: () -> Unit,
    onCancelSafetyWarning: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    accessibilityActive: Boolean = false,
    autoDismissEnabled: Boolean = true,
) {
    var localInteractionTick by remember { mutableLongStateOf(0L) }
    val timeoutMs = VibeVolumeLogic.timeoutMs(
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

    val scaleValue = VibeVolumeLogic.indexToScale(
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
                .semantics { testTag = VibeVolumeTags.CARD }
                .floatingSurface(shape)
                .clip(shape)
                .vibeOutline(shape)
                .padding(horizontal = 20.dp + outline, vertical = 16.dp + outline),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.safetyWarningVisible) {
                VibeText(
                    text = VibeVolumeLogic.SAFETY_WARNING_MESSAGE,
                    style = VibeTheme.type.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            testTag = VibeVolumeTags.SAFETY_MESSAGE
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
                        text = VibeVolumeLogic.SAFETY_CANCEL_LABEL,
                        onClick = {
                            localInteractionTick++
                            onCancelSafetyWarning()
                        },
                        modifier = Modifier.semantics { testTag = VibeVolumeTags.SAFETY_CANCEL },
                    )
                    PillButton(
                        text = VibeVolumeLogic.SAFETY_CONFIRM_LABEL,
                        onClick = {
                            localInteractionTick++
                            onConfirmSafetyWarning()
                        },
                        filled = true,
                        modifier = Modifier.semantics { testTag = VibeVolumeTags.SAFETY_CONFIRM },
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
                        val rawIndex = VibeVolumeLogic.scaleToIndex(
                            scaleValue = nextScale,
                            minLevel = state.minLevel,
                            maxLevel = state.maxLevel,
                        )
                        onSetStreamLevel(state.stream.streamType, rawIndex)
                    },
                    contentDescription = state.stream.label,
                    modifier = Modifier.semantics { testTag = VibeVolumeTags.SLIDER },
                )
            }
        }
    }
}

/**
 * Full-screen overlay positioning [VibeVolumeSheet] safely below the top cutout/status band
 * ([VolumeSheetPosition.Top]) or above the bottom gesture clearance ([VolumeSheetPosition.Bottom]).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun VibeVolumeDialogOverlay(
    state: VibeVolumeState,
    onSetStreamLevel: (streamType: Int, rawIndex: Int) -> Unit,
    onConfirmSafetyWarning: () -> Unit,
    onCancelSafetyWarning: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    position: VolumeSheetPosition = VolumeSheetPosition.Top,
    accessibilityActive: Boolean = false,
    autoDismissEnabled: Boolean = true,
) {
    val overlayInsets = when (position) {
        VolumeSheetPosition.Top -> WindowInsets.statusBarsIgnoringVisibility
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Top)
            .union(WindowInsets(top = Grid.Top))
        VolumeSheetPosition.Bottom -> WindowInsets.navigationBarsIgnoringVisibility
            .only(WindowInsetsSides.Bottom)
            .union(WindowInsets(bottom = Grid.Bottom))
    }

    val alignment = when (position) {
        VolumeSheetPosition.Top -> Alignment.TopCenter
        VolumeSheetPosition.Bottom -> Alignment.BottomCenter
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(overlayInsets)
            .padding(
                top = if (position == VolumeSheetPosition.Top) 8.dp else 0.dp,
                bottom = if (position == VolumeSheetPosition.Bottom) 8.dp else 0.dp,
            )
            .semantics { testTag = VibeVolumeTags.OVERLAY },
        contentAlignment = alignment,
    ) {
        VibeVolumeSheet(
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
 * View factory for `SystemUI` `VolumeDialog` integration (`VibeVolumeDialogHost`).
 */
object VibeVolumeDialogViewFactory {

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
        stateFlow: StateFlow<VibeVolumeState>,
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
            VibeVolumeSheet(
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
