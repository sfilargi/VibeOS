/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Blink CSS `line-height: normal` alignment for Inter 4.1 (`Alignment.Bottom` places any 1 px
 * half-integer ascent delta above the baseline, matching `Type.kt` `CssNormalLineHeight`).
 */
internal val FilesCssNormalLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Bottom,
    trim = LineHeightStyle.Trim.None,
)

/** Maps a pure-Kotlin [FileCategory] to its v5 [VibeIcons] glyph. */
internal fun categoryIcon(category: FileCategory): ImageVector = when (category) {
    FileCategory.Downloads -> VibeIcons.Download
    FileCategory.Images -> VibeIcons.Image
    FileCategory.Videos -> VibeIcons.Video
    FileCategory.Audio -> VibeIcons.Music
    FileCategory.Documents -> VibeIcons.File
    FileCategory.Apps -> VibeIcons.Grid
}

/** Maps a pure-Kotlin [FileIconKind] to its v5 [VibeIcons] glyph. */
internal fun fileIcon(kind: FileIconKind): ImageVector = when (kind) {
    FileIconKind.Folder -> VibeIcons.Folder
    FileIconKind.Image -> VibeIcons.Image
    FileIconKind.Video -> VibeIcons.Video
    FileIconKind.Audio -> VibeIcons.Music
    FileIconKind.Archive -> VibeIcons.Archive
    FileIconKind.Document -> VibeIcons.File
    FileIconKind.App -> VibeIcons.Grid
}

/** Convenience mapper from [FileEntry] to its v5 [VibeIcons] glyph. */
internal fun entryIcon(entry: FileEntry): ImageVector = fileIcon(FilesFormatting.iconKindFor(entry))

/**
 * Equal-column CSS grid (`GalleryFilesGrid` from the v5 handover `GalleryFilesParts.kt:35-54`).
 * A short last row preserves the exact column width with trailing weight spacers.
 */
@Composable
internal fun <T> FilesGrid(
    items: List<T>,
    columns: Int,
    spacing: Dp,
    modifier: Modifier = Modifier,
    rowSpacing: Dp = spacing,
    cell: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(rowSpacing),
    ) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { item -> Box(Modifier.weight(1f)) { cell(item) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * 104 dp tall outlined tile (radius 20, CSS padding 14 inside the 1.5 dp snapped border):
 * glyph at the top, title and supporting caption at the bottom (`FilesHome.dc.html:28`).
 */
@Composable
internal fun FilesTileCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val titleStyle = vibeTextStyle(
        size = 15.sp,
        lineHeight = interNormalLineHeight(15.sp),
    ).copy(lineHeightStyle = FilesCssNormalLineHeight)
    val captionStyle = VibeTheme.type.caption.copy(
        lineHeight = interNormalLineHeight(12.sp),
        lineHeightStyle = FilesCssNormalLineHeight,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(shape)
            .vibeOutline(shape)
            .vibeClickable(onClick)
            .padding(14.dp + cssBorderInset()),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        VibeIcon(icon, 22.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            VibeTextLine(title, titleStyle)
            VibeTextLine(subtitle, captionStyle, alpha = VibeAlpha.Muted)
        }
    }
}

/**
 * 72 dp file/folder row with 44 dp [IconBadge] (`GalleryFilesFileRow` from `GalleryFilesParts.kt:112-123`).
 */
@Composable
internal fun FilesEntryRow(
    name: String,
    detail: String,
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    ListRow(
        title = name,
        subtitle = detail,
        height = 72.dp,
        onClick = onClick,
        role = role,
        leading = { IconBadge(icon) },
        trailing = trailing,
    )
}

/** Circular multi-select / destination selection indicator (outlined cream or filled orange check). */
@Composable
internal fun FilesSelectionIndicator(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(colors.accent)
                } else {
                    Modifier.vibeOutline(CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            VibeIcon(VibeIcons.Check, 16.dp, tint = colors.onContent)
        }
    }
}

/** Inline v5 error notice in orange accent (`VibeTheme.colors.accent`). */
@Composable
internal fun FilesErrorNotice(
    message: String?,
    modifier: Modifier = Modifier,
) {
    if (!message.isNullOrBlank()) {
        VibeText(
            text = message,
            style = VibeTheme.type.supporting,
            color = VibeTheme.colors.accent,
            modifier = modifier.padding(top = 12.dp, bottom = 4.dp),
        )
    }
}
