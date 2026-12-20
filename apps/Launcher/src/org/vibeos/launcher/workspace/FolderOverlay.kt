/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.workspace

import org.vibeos.launcher.ThemedIcon
import org.vibeos.launcher.rememberThemedIconForSerial
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.floatingSurface
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.launcher.notifications.NotificationDotOverlay
import org.vibeos.launcher.notifications.NotificationDotState
import org.vibeos.launcher.resolveVibeIcon

/**
 * VibeOS v5 open-folder overlay ported from AOSP Launcher3's `Folder` behaviour
 * (`packages/apps/Launcher3/src/com/android/launcher3/folder/Folder.java:670,1101,1505`).
 *
 * - Tap the folder title to rename it inline (commits on Done / close).
 * - Tap an app icon to launch it and close the folder.
 * - Long-press an app icon to close the folder and drag/move that app out onto Home
 *   (or use the inline remove action while editing), automatically dissolving the folder
 *   when only one app remains.
 */
@Composable
fun FolderOverlay(
    folder: WorkspaceItem.Folder,
    onLaunchApp: (WorkspaceItem.App, Rect?) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onStartDragFromFolder: (WorkspaceItem.Folder, WorkspaceItem.App) -> Unit,
    onRemoveFromFolder: (Long, Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    notificationDots: NotificationDotState = NotificationDotState(),
) {
    val view = LocalView.current
    var editingTitle by remember(folder.id) { mutableStateOf(false) }
    val titleState = rememberTextFieldState(initialText = folder.title)

    LaunchedEffect(folder.title) {
        if (!editingTitle && titleState.text.toString() != folder.title) {
            titleState.edit { replace(0, length, folder.title) }
        }
    }

    fun commitAndDismiss() {
        if (editingTitle) {
            onRenameFolder(folder.id, titleState.text.toString())
            editingTitle = false
        }
        onDismiss()
    }

    BackHandler {
        if (editingTitle) {
            onRenameFolder(folder.id, titleState.text.toString())
            editingTitle = false
        } else {
            onDismiss()
        }
    }

    val shape = RoundedCornerShape(28.dp)
    val colors = VibeTheme.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.copy(alpha = 0.85f))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { commitAndDismiss() })
            }
            .padding(horizontal = VibeTheme.dimens.pageMargin),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 376.dp)
                .floatingSurface(shape = shape)
                .clip(shape)
                .vibeOutline(shape)
                .pointerInput(Unit) {
                    // Absorb clicks inside the folder card so background dismiss does not fire.
                    detectTapGestures { }
                }
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (editingTitle) {
                    UnderlineTextField(
                        state = titleState,
                        placeholder = "Folder name",
                        height = 44.dp,
                        style = VibeTheme.type.titleMedium,
                        accent = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = {
                            onRenameFolder(folder.id, titleState.text.toString())
                            editingTitle = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                    CircleIconButton(
                        icon = VibeIcons.Check,
                        contentDescription = "Save folder name",
                        onClick = {
                            onRenameFolder(folder.id, titleState.text.toString())
                            editingTitle = false
                        },
                        size = 40.dp,
                        iconSize = 18.dp,
                        filled = true,
                        floating = false,
                    )
                } else {
                    VibeTextLine(
                        text = folder.title,
                        style = VibeTheme.type.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .vibeClickable(
                                onClick = { editingTitle = true },
                                label = "Rename folder ${folder.title}",
                            ),
                    )
                    CircleIconButton(
                        icon = VibeIcons.Pen,
                        contentDescription = "Rename folder",
                        onClick = { editingTitle = true },
                        size = 40.dp,
                        iconSize = 18.dp,
                        floating = false,
                    )
                    CircleIconButton(
                        icon = VibeIcons.Close,
                        contentDescription = "Close folder",
                        onClick = { commitAndDismiss() },
                        size = 40.dp,
                        iconSize = 18.dp,
                        floating = false,
                    )
                }
            }

            // 3-column grid of apps inside the folder.
            val rows = remember(folder.items) { folder.items.chunked(3) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                rows.forEach { rowApps ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowApps.forEach { app ->
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                FolderAppCell(
                                    app = app,
                                    hasDot = notificationDots.hasDot(app),
                                    showRemove = editingTitle,
                                    onClick = {
                                        onDismiss()
                                        onLaunchApp(app, null)
                                    },
                                    onLongPress = {
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        onStartDragFromFolder(folder, app)
                                    },
                                    onRemove = { onRemoveFromFolder(folder.id, app.id) },
                                )
                            }
                        }
                        repeat(3 - rowApps.size) {
                            Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderAppCell(
    app: WorkspaceItem.App,
    hasDot: Boolean,
    showRemove: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onRemove: () -> Unit,
) {
    val icon = app.resolveVibeIcon()
    val themed = if (icon == null) {
        rememberThemedIconForSerial(app.packageName, app.className, app.userSerialNumber, 24.dp)
    } else {
        null
    }
    Column(
        modifier = Modifier
            .semantics { contentDescription = app.title }
            .pointerInput(app.id) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongPress() },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(VibeTheme.colors.background, CircleShape)
                    .vibeOutline(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    icon != null -> VibeIcon(icon, 24.dp)
                    themed != null -> ThemedIcon(themed, 24.dp, app.packageName)
                    else -> VibeText(app.monogram.toString(), VibeTheme.type.bodyLarge)
                }
                NotificationDotOverlay(
                    iconSize = 56.dp,
                    hasDot = hasDot && !showRemove,
                    tag = "notification-dot-folder-app-${app.packageName}",
                )
            }
            if (showRemove) {
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Remove ${app.title} from folder",
                    onClick = onRemove,
                    size = 24.dp,
                    iconSize = 12.dp,
                    filled = true,
                    floating = false,
                )
            }
        }
        VibeTextLine(
            text = app.title,
            style = VibeTheme.type.caption,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
