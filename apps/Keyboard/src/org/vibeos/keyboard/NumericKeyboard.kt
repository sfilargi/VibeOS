/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.vibeos.rams.design.Device
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Rams

/**
 * Numeric and phone input surface for [RamsImeService] when [EditorInfo.inputType] is
 * `TYPE_CLASS_NUMBER` ([InputMode.Number]) or `TYPE_CLASS_PHONE` ([InputMode.Phone]).
 *
 * Mounts `RamsDesignSystem`'s unified 5-row round-ended [Keypad] (`* 0 #` when [starHash]
 * is true, empty spacers otherwise, `Erase` at bottom right) on the warm-grey
 * [Rams.KeyboardTray] plate with [Device.Corner] top corners and no top hairline.
 */
@Composable
fun NumericKeyboard(
    starHash: Boolean,
    onDigit: (String) -> Unit,
    onErase: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Keypad already includes 24 dp below its last row; ensure clearance above gesture handle.
    val extraBottom = (navBottom - Grid.KeyboardLow).coerceAtLeast(0.dp)
    val trayShape = RoundedCornerShape(topStart = Device.Corner, topEnd = Device.Corner)

    Column(
        modifier
            .fillMaxWidth()
            .clip(trayShape)
            .background(Rams.KeyboardTray)
            .padding(
                start = Grid.Margin,
                end = Grid.Margin,
                top = 16.dp,
                bottom = extraBottom,
            ),
    ) {
        Keypad(
            starHash = starHash,
            erase = true,
            eraseEnabled = true,
            onDigit = onDigit,
            onErase = onErase,
        )
    }
}
