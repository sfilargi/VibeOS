/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.theme.VibeTheme

/**
 * 45° top-right perimeter inset fraction of a circle (`0.5 - 0.5 / sqrt(2)`), matching AOSP
 * Launcher3's `DotRenderer.getPathPoint` for circular icon shapes
 * (`frameworks/libs/systemui/iconloaderlib/src/com/android/launcher3/icons/DotRenderer.java:68-82`).
 */
private const val CIRCLE_TOP_RIGHT_INSET_FRACTION = 0.1464466f

/**
 * VibeOS v5 orange notification dot (`AccentDot`, `VibeTheme.colors.accent` = `#F26B1F`) placed
 * at a circular app icon's 45° top-right perimeter point as AOSP Launcher3's `DotRenderer` does.
 *
 * Uses `Alignment.TopEnd` + `Modifier.offset` so RTL automatically mirrors the dot to top-left
 * (`DotRenderer.DrawParams.leftAlign`). A `1.5 dp` `VibeTheme.colors.background` cutout ring
 * separates the orange dot cleanly from the `1.5 dp` cream icon outline (matching `DotRenderer`'s
 * outline stroke at `DotRenderer.java:64-66,105`).
 */
@Composable
fun BoxScope.NotificationDotOverlay(
    iconSize: Dp,
    hasDot: Boolean,
    tag: String? = null,
    modifier: Modifier = Modifier,
) {
    if (!hasDot) return
    val dotSize = if (iconSize >= 52.dp) 10.dp else 8.dp
    val ringWidth = VibeTheme.dimens.outline
    val outerSize = dotSize + ringWidth * 2
    val inset = (iconSize * CIRCLE_TOP_RIGHT_INSET_FRACTION - outerSize / 2).coerceAtLeast(0.dp)

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .offset(x = -inset, y = inset)
            .size(outerSize)
            .background(VibeTheme.colors.background, CircleShape)
            .semantics { stateDescription = "Has unread notifications" }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        AccentDot(size = dotSize)
    }
}
