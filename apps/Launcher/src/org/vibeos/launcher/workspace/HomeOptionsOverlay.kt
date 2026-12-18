/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.workspace

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/**
 * VibeOS v5 long-press Home options sheet ported from AOSP Launcher3's `OptionsPopupView`
 * (`packages/apps/Launcher3/src/com/android/launcher3/views/OptionsPopupView.java:132-160` and
 * `WorkspaceLongPressOptions.kt:129-158`).
 *
 * Shown when long-pressing empty workspace space, offering `"Widgets"` and `"Wallpaper"`.
 */
@Composable
fun HomeOptionsOverlay(
    onOpenWidgets: () -> Unit,
    onOpenWallpaper: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)

    val shape = RoundedCornerShape(24.dp)
    val colors = VibeTheme.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.copy(alpha = 0.72f))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onDismiss() })
            }
            .padding(horizontal = VibeTheme.dimens.pageMargin),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 340.dp)
                .floatingSurface(shape = shape)
                .clip(shape)
                .vibeOutline(shape)
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SectionLabel(text = "Home options", top = 4.dp, bottom = 4.dp)
            ListRow(
                title = "Widgets",
                subtitle = "Add widgets to home screen",
                leading = { IconBadge(VibeIcons.Grid) },
                onClick = {
                    onDismiss()
                    onOpenWidgets()
                },
            )
            ListRow(
                title = "Wallpaper",
                subtitle = "Choose home and lock screen wallpaper",
                leading = { IconBadge(VibeIcons.Palette) },
                divider = false,
                onClick = {
                    onDismiss()
                    onOpenWallpaper()
                },
            )
        }
    }
}
