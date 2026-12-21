/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.widgets

import org.vibeos.launcher.ThemedIconBadge
import org.vibeos.launcher.rememberThemedIcon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedHeaderScaffold
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.launcher.LauncherCatalogSpec
import org.vibeos.launcher.toVibeIcon

/**
 * VibeOS v5 Widget Picker (ported from Launcher3 `widgetpicker/` behaviour using v5 tokens
 * and components only).
 *
 * Groups all installed Android AppWidget providers by application, filters live via an opaque
 * haloed [FloatingSearchField], and adds the selected widget to the current home screen page.
 */
@Composable
fun WidgetPickerScreen(
    providers: List<WidgetProviderItem>,
    onSelectWidget: (WidgetProviderItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    val queryState = rememberTextFieldState()
    val query = queryState.text.toString().trim()
    val grouped = remember(providers, query) {
        val filtered = if (query.isEmpty()) {
            providers
        } else {
            val q = query.lowercase()
            providers.filter { item ->
                item.appLabel.lowercase().contains(q) ||
                    item.widgetLabel.lowercase().contains(q) ||
                    (item.description?.lowercase()?.contains(q) == true)
            }
        }
        filtered.groupBy { it.appLabel }.toList()
    }
    val margin = VibeTheme.dimens.pageMargin

    VibeScreen(modifier = modifier) {
        PinnedHeaderScaffold(
            header = { halo ->
                ScreenHeader(
                    title = "Widgets",
                    nav = HeaderNav.close(onClose),
                    halo = halo,
                )
            },
            pinned = {
                FloatingSearchField(
                    state = queryState,
                    placeholder = "Search widgets",
                    floating = LocalFloatingOverlay.current,
                    onClear = { queryState.clearText() },
                )
            },
            pinnedBottomGap = 16.dp,
        ) { topPadding ->
            LazyColumn(
                contentPadding = PaddingValues(
                    top = topPadding,
                    bottom = VibeTheme.dimens.listBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = margin),
            ) {
                if (grouped.isEmpty()) {
                    item(key = "empty") {
                        VibeText(
                            text = if (query.isEmpty()) {
                                "No widgets available."
                            } else {
                                "No widget matching “$query”."
                            },
                            style = VibeTheme.type.bodyMedium,
                            alpha = VibeAlpha.Muted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp),
                        )
                    }
                } else {
                    grouped.forEachIndexed { groupIdx, (appLabel, appWidgets) ->
                        item(key = "header-$appLabel") {
                            SectionLabel(
                                text = appLabel,
                                top = if (groupIdx == 0) 8.dp else 20.dp,
                                bottom = 4.dp,
                            )
                        }
                        items(
                            items = appWidgets,
                            key = { it.provider.flattenToShortString() },
                        ) { item ->
                            WidgetPickerCard(
                                item = item,
                                onAdd = { onSelectWidget(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetPickerCard(
    item: WidgetProviderItem,
    onAdd: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val context = androidx.compose.ui.platform.LocalContext.current
    val cameraPackages = remember(context) {
        org.vibeos.launcher.resolveSystemCameraPackages(context)
    }
    val tool = LauncherCatalogSpec.resolveTool(item.provider.packageName, cameraPackages)
    val icon = tool.toVibeIcon()
    val monogram = LauncherCatalogSpec.monogramChar(item.appLabel).toString()
    val themed = if (icon == null) rememberThemedIcon(item.provider.packageName, null, null, 18.dp) else null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape)
            .vibeClickable(onAdd, label = "Add ${item.widgetLabel} widget, ${item.spanLabel}")
            .padding(cssBorderInset() + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            icon != null -> IconBadge(icon)
            themed != null -> ThemedIconBadge(themed, item.provider.packageName)
            else -> InitialBadge(monogram)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(item.widgetLabel)
            val detail = buildString {
                append(item.spanLabel)
                if (!item.description.isNullOrBlank()) {
                    append(" · ")
                    append(item.description)
                }
            }
            RowSubtitle(detail)
        }
        PillButton(
            text = "Add",
            onClick = onAdd,
            height = 38.dp,
            contentPadding = PaddingValues(horizontal = 16.dp),
        )
    }
}

/** Minimal cell preview badge showing widget grid dimensions inside an outlined box. */
@Composable
internal fun WidgetSizePreviewChip(spanLabel: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(VibeTheme.colors.background)
            .vibeOutline(shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        VibeTextLine(spanLabel, VibeTheme.type.meta)
    }
}
