package com.vibeos.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.vibeos.navigation.Navigator
import com.vibeos.navigation.PreviewNavigator
import com.vibeos.navigation.Route
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.preview.PreviewFrame
import com.vibeos.ui.preview.VibeScreenPreview
import com.vibeos.ui.theme.VibeTheme

/** What fills the storage: name, size in GB, and the opacity of its segment in the bar. */
private data class StorageCategory(val name: String, val gigabytes: Int, val alpha: Float)

private const val StorageTotalGb = 128

private val storageCategories = listOf(
    StorageCategory("Apps", 28, 1.00f),
    StorageCategory("Images", 14, 0.86f),
    StorageCategory("Videos", 9, 0.72f),
    StorageCategory("Audio", 3, 0.58f),
    StorageCategory("Documents and other", 6, 0.44f),
    StorageCategory("System", 4, 0.30f),
)

private val storageTools = listOf(
    SettingsAEntry(VibeIcons.Trash, "Trash", "1.2 GB · deleted after 30 days"),
    SettingsAEntry(VibeIcons.Download, "Free up space", "Remove downloads, duplicates and unused apps"),
)

/** Settings › Storage (mockup SetStorage). */
@Composable
fun SetStorageScreen(nav: Navigator) {
    var manager by rememberSaveable { mutableStateOf(false) }
    val usedGb = storageCategories.sumOf { it.gigabytes }

    ListScreen(
        header = {
            ScreenHeader(title = "Storage", nav = HeaderNav.back({ nav.back(Route.SetMain) }))
        },
    ) {
        SettingsASummary(value = "$usedGb GB", caption = "used of $StorageTotalGb GB") {
            StorageBar(freeGb = StorageTotalGb - usedGb)
        }
        storageCategories.forEach { SettingsAValueRow(it.name, "${it.gigabytes} GB") }
        storageTools.forEach { SettingsAEntryRow(it, nav) }
        SwitchRow(
            title = "Storage manager",
            subtitle = "Remove backed-up photos after 90 days",
            checked = manager,
            onCheckedChange = { manager = it },
        )
    }
}

/**
 * 28 tall capsule split by size: one cream segment per category (fading opacity), 3 apart,
 * then the free space as an outlined segment with the round end. Decorative.
 */
@Composable
private fun StorageBar(freeGb: Int) {
    val cream = VibeTheme.colors.content
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp)),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        storageCategories.forEach { category ->
            Box(
                Modifier
                    .weight(category.gigabytes.toFloat())
                    .fillMaxHeight()
                    .background(cream.copy(alpha = category.alpha)),
            )
        }
        Box(
            Modifier
                .weight(freeGb.toFloat())
                .fillMaxHeight()
                .vibeOutline(RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 14.dp, bottomEnd = 14.dp)),
        )
    }
}

@VibeScreenPreview
@Composable
private fun SetStoragePreview() = PreviewFrame { SetStorageScreen(PreviewNavigator) }
