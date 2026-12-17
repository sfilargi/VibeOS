/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.AppTile
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Haptics
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import java.time.ZoneId

/**
 * Search result presentation row: package name, display title, summary, download/installed size,
 * and whether already installed.
 */
data class SearchResultRow(
    val packageName: String,
    val name: String,
    val summary: String,
    val sizeBytes: Long,
    val installed: Boolean,
)

/**
 * Installed tab (`appstore-installed` and `appstore-installed-empty`).
 * Search sits above the Installed/Updates choice because it searches the whole store.
 */
@Composable
fun ColumnScope.AppStoreInstalledContent(
    installedApps: List<InstalledAppRecord>,
    deletedApps: List<DeletedAppRecord>,
    onSearchTap: () -> Unit = {},
    onSelectTab: (Int) -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("App store", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    SearchEntryBox(placeholder = "Search the store", onClick = onSearchTap)
    Spacer(Modifier.height(20.dp))
    Choice(null, listOf("Installed", "Updates"), chosen = 0, onChoose = onSelectTab)

    if (installedApps.isEmpty() && deletedApps.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No apps installed by you.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        Footer {}
        return
    }

    LazyColumn(Modifier.weight(1f).clipToBounds()) {
        if (installedApps.isNotEmpty()) {
            item(key = "installed-section") {
                Section("Installed by you")
            }
            itemsIndexed(installedApps, key = { _, app -> app.packageName }) { idx, app ->
                StoreRow(
                    name = app.name,
                    about = AppStoreFormatting.formatInstalledRowSubtitle(app),
                    size = AppStoreFormatting.formatSizeMb(app.totalSizeBytes),
                    line = idx < installedApps.lastIndex,
                    onClick = { onOpenApp(app.packageName) },
                )
            }
        } else {
            item(key = "installed-empty") {
                Spacer(Modifier.height(28.dp))
                Label("No apps installed by you.", size = 17.sp, color = Rams.QuietInk)
            }
        }
        if (deletedApps.isNotEmpty()) {
            item(key = "deleted-entry") {
                Spacer(Modifier.height(28.dp))
                Hairline()
                PageRow(
                    title = "Deleted",
                    state = AppStoreFormatting.formatDeletedPageRowState(deletedApps),
                    onClick = onOpenDeleted,
                )
            }
        }
    }

    Footer {
        if (installedApps.isNotEmpty()) {
            val totalBytes = installedApps.sumOf { it.totalSizeBytes }
            Label(
                text = AppStoreFormatting.formatAppCountAndSize(installedApps.size, totalBytes),
                size = 15.sp,
                color = Rams.QuietInk,
                tabular = true,
            )
        }
    }
}

/**
 * Updates tab (`appstore-updates` and `appstore-updates-none`).
 * Automatic updates switch comes first, followed by waiting updates or the honest last-checked sentence.
 */
@Composable
fun ColumnScope.AppStoreUpdatesContent(
    updates: List<UpdateCandidate>,
    automaticUpdates: Boolean,
    lastCheckedMillis: Long?,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    isRefreshing: Boolean = false,
    indexError: String? = null,
    onSearchTap: () -> Unit = {},
    onSelectTab: (Int) -> Unit = {},
    onToggleAutomaticUpdates: (Boolean) -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onUpdateAll: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("App store", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    SearchEntryBox(placeholder = "Search the store", onClick = onSearchTap)
    Spacer(Modifier.height(20.dp))
    Choice(null, listOf("Installed", "Updates"), chosen = 1, onChoose = onSelectTab)
    Spacer(Modifier.height(16.dp))
    Hairline()
    SwitchRow(
        title = "Automatic updates",
        state = if (automaticUpdates) {
            "Installed at night, on Wi-Fi. More reach waits."
        } else {
            "Updates wait here until you install them."
        },
        on = automaticUpdates,
        onToggle = onToggleAutomaticUpdates,
    )
    Hairline()

    if (updates.isNotEmpty()) {
        if (!indexError.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Label(indexError, size = 15.sp, color = Rams.Red)
        }
        LazyColumn(Modifier.weight(1f).clipToBounds()) {
            item(key = "updates-ready-section") {
                Section("Ready")
            }
            itemsIndexed(updates, key = { _, upd -> upd.packageName }) { idx, upd ->
                StoreRow(
                    name = upd.name,
                    about = AppStoreFormatting.formatUpdateRowSubtitle(upd),
                    size = AppStoreFormatting.formatSizeMb(upd.downloadSizeBytes),
                    line = idx < updates.lastIndex,
                    onClick = { onOpenApp(upd.packageName) },
                )
            }
            item(key = "updates-system-note") {
                Spacer(Modifier.height(28.dp))
                SystemNote()
            }
        }
        Footer {
            val totalBytes = updates.sumOf { it.downloadSizeBytes }
            Label(
                text = AppStoreFormatting.formatUpdateCountAndSize(updates.size, totalBytes),
                size = 15.sp,
                color = Rams.QuietInk,
                tabular = true,
            )
            Spacer(Modifier.weight(1f))
            ForwardButton("Update all", onClick = onUpdateAll)
        }
    } else {
        Spacer(Modifier.height(28.dp))
        when {
            !indexError.isNullOrBlank() -> Label(
                text = indexError,
                size = 17.sp,
                color = Rams.Red,
            )
            isRefreshing -> Label(
                text = "Checking for updates\u2026",
                size = 17.sp,
                color = Rams.QuietInk,
            )
            else -> Label(
                text = AppStoreFormatting.formatNoUpdatesLine(lastCheckedMillis, nowMillis, zone),
                size = 17.sp,
                color = Rams.QuietInk,
            )
        }
        Spacer(Modifier.height(28.dp))
        SystemNote()
        Spacer(Modifier.weight(1f))
        Footer {}
    }
}

/**
 * Store search screen (`appstore-search` and `appstore-no-results`).
 * Answers what was typed strictly A to Z by name; suggests nothing when empty or unmatched.
 */
@Composable
fun ColumnScope.AppStoreSearchContent(
    query: String,
    results: List<SearchResultRow>,
    indexLoaded: Boolean = true,
    isRefreshing: Boolean = false,
    indexError: String? = null,
    onQueryChange: (String) -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    staticFieldForPreview: Boolean = false,
) {
    Header("Search", back = "App store", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    if (staticFieldForPreview) {
        Field(
            value = query,
            onValueChange = {},
            placeholder = "Search the store",
            modifier = Modifier.fillMaxWidth(),
            search = true,
            readOnly = true,
        )
    } else {
        Field(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search the store",
            modifier = Modifier.fillMaxWidth(),
            search = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    results.firstOrNull()?.let { onOpenApp(it.packageName) }
                },
            ),
            contentDescription = "Search the store",
        )
    }

    val trimmed = query.trim()
    when {
        trimmed.isEmpty() -> {
            if (!indexLoaded && !indexError.isNullOrBlank()) {
                Spacer(Modifier.height(28.dp))
                Label(indexError, size = 17.sp, color = Rams.Red)
            } else if (!indexLoaded && isRefreshing) {
                Spacer(Modifier.height(28.dp))
                Label("Loading the store\u2026", size = 17.sp, color = Rams.QuietInk)
            }
            Spacer(Modifier.weight(1f))
            Footer {}
        }
        results.isEmpty() -> {
            Spacer(Modifier.height(28.dp))
            when {
                !indexLoaded && !indexError.isNullOrBlank() -> Label(
                    text = indexError,
                    size = 17.sp,
                    color = Rams.Red,
                )
                !indexLoaded && isRefreshing -> Label(
                    text = "Loading the store\u2026",
                    size = 17.sp,
                    color = Rams.QuietInk,
                )
                else -> Label(
                    text = "Nothing in the store matches \u201c$trimmed\u201d.",
                    size = 17.sp,
                    color = Rams.QuietInk,
                )
            }
            Spacer(Modifier.weight(1f))
            Footer {}
        }
        else -> {
            Spacer(Modifier.height(16.dp))
            Label("From F-Droid, by name, A to Z.", size = 15.sp, color = Rams.QuietInk)
            Spacer(Modifier.height(12.dp))
            Hairline()
            LazyColumn(Modifier.weight(1f).clipToBounds()) {
                itemsIndexed(results, key = { _, row -> row.packageName }) { idx, row ->
                    val about = if (row.installed) {
                        if (row.summary.isNotBlank()) "Installed  ·  ${row.summary}" else "Installed"
                    } else {
                        row.summary
                    }
                    StoreRow(
                        name = row.name,
                        about = about,
                        size = AppStoreFormatting.formatSizeMb(row.sizeBytes),
                        line = idx < results.lastIndex,
                        onClick = { onOpenApp(row.packageName) },
                    )
                }
            }
            Footer {
                Label(
                    text = AppStoreFormatting.formatAppCount(results.size),
                    size = 15.sp,
                    color = Rams.QuietInk,
                )
            }
        }
    }
}

/**
 * App detail page (`appstore-app`, `appstore-installing`, `appstore-app-installed`).
 * Untitled header (an opened Thing), `Name` at margin, plain description, identical "It asks to reach"
 * toggles before/during/after installation, honest "About it" facts, and fixed-width run key at footer right.
 */
@Composable
fun ColumnScope.AppStoreAppDetailContent(
    detail: AppDetailState,
    backDestination: String,
    onToggleReach: (ReachKind, Boolean) -> Unit = { _, _ -> },
    onInstallOrUpdate: () -> Unit = {},
    onStop: () -> Unit = {},
    onDelete: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header(null, back = backDestination, onBack = onBack, onClose = onClose)
    Column(Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())) {
        AppHead(detail.name, AppStoreFormatting.formatDetailHeadState(detail))
        if (detail.description.isNotBlank()) {
            Label(detail.description, size = 17.sp)
        }
        if (!detail.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Label(detail.errorMessage, size = 15.sp, color = Rams.Red)
        }
        Section("It asks to reach")
        if (detail.reachRows.isNotEmpty()) {
            detail.reachRows.forEach { row ->
                if (row.enabled == null) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = Grid.Row)
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Label(row.kind.title, size = 17.sp)
                        Label(row.stateLine, size = 13.sp, color = Rams.QuietInk)
                    }
                } else {
                    SwitchRow(
                        title = row.kind.title,
                        state = row.stateLine,
                        on = row.enabled,
                        onToggle = { next -> onToggleReach(row.kind, next) },
                    )
                }
                Hairline()
            }
            Spacer(Modifier.height(12.dp))
            Label(
                text = if (detail.installed) {
                    "Nothing else. Change these at any time."
                } else {
                    "Nothing else. Install switches none of these on; change them at any time."
                },
                size = 15.sp,
                color = Rams.QuietInk,
            )
        } else {
            Spacer(Modifier.height(12.dp))
            Label("Nothing.", size = 15.sp, color = Rams.QuietInk)
        }
        Section("About it")
        Detail(detail.authorName.ifBlank { "Unknown" }, "Made by")
        Hairline()
        Detail(AppStoreFormatting.formatAntiFeatures(detail.antiFeatures), "Ads and trackers")
        Hairline()
    }
    Footer {
        if (detail.installed) {
            HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
            Spacer(Modifier.weight(1f))
            when {
                detail.progress != null -> RunKey("Stop", onClick = onStop)
                detail.update != null -> RunKey("Update", onClick = onInstallOrUpdate)
            }
        } else {
            Spacer(Modifier.weight(1f))
            if (detail.progress != null) {
                RunKey("Stop", onClick = onStop)
            } else {
                RunKey("Install", onClick = onInstallOrUpdate)
            }
        }
    }
}

/**
 * Soft-deleted apps list (`appstore-deleted`), newest first, ending with the step-1 `Erase` PageRow.
 */
@Composable
fun ColumnScope.AppStoreDeletedContent(
    deletedApps: List<DeletedAppRecord>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedApp: (String) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Deleted", back = "App store", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    if (deletedApps.isEmpty()) {
        Spacer(Modifier.height(12.dp))
        Label("No deleted apps.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }
    Column(Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())) {
        deletedApps.forEachIndexed { idx, app ->
            StoreRow(
                name = app.name,
                about = AppStoreFormatting.formatDeletedRowSubtitle(app.deletedAtMillis, nowMillis, zone),
                size = AppStoreFormatting.formatSizeMb(app.totalSizeBytes),
                line = idx < deletedApps.lastIndex,
                onClick = { onOpenDeletedApp(app.packageName) },
            )
        }
        Section("Erase")
        PageRow(
            title = "Erase deleted apps",
            state = AppStoreFormatting.formatEraseRowState(deletedApps),
            onClick = onOpenErase,
        )
    }
}

/**
 * Soft-deleted app inspection page (`appstore-deleted-app`) with read-only kept facts and `Put back`.
 */
@Composable
fun ColumnScope.AppStoreDeletedAppContent(
    app: DeletedAppRecord,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header(null, back = "Deleted", onBack = onBack, onClose = onClose)
    AppHead(app.name, AppStoreFormatting.formatDeletedDetailState(app.deletedAtMillis, nowMillis, zone))
    Hairline()
    Detail("Version ${app.versionName}, ${AppStoreFormatting.formatSizeMb(app.apkSizeBytes)}", "The app")
    Hairline()
    Detail("${app.keptSummary}, ${AppStoreFormatting.formatSizeMb(app.dataSizeBytes)}", "What it kept")
    Hairline()
    Detail(AppStoreFormatting.formatReachSummary(app.reachStates), "What it could reach, and will again")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step-2 permanent erase confirmation (`appstore-erase`): exact loss in words and filled red act at footer left.
 */
@Composable
fun ColumnScope.AppStoreEraseContent(
    deletedApps: List<DeletedAppRecord>,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Erase", back = "Deleted", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(AppStoreFormatting.formatEraseStatement(deletedApps), size = 17.sp)
    Spacer(Modifier.height(12.dp))
    Label(
        text = if (deletedApps.size == 1) "Back keeps it in Deleted." else "Back keeps them in Deleted.",
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = AppStoreFormatting.formatEraseButtonLabel(deletedApps.size),
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
            enabled = deletedApps.isNotEmpty(),
        )
    }
}

/* Shared private building blocks matching `mockup/apps/AppStore.kt`. */

@Composable
private fun SearchEntryBox(placeholder: String, onClick: () -> Unit) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    Field(
        placeholder = placeholder,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = placeholder,
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            },
        search = true,
    )
}

/**
 * 64 dp app list row: 44 dp monochrome monogram tile at margin, name on 85 dp text column,
 * quiet subtitle on left and tabular size at right margin.
 */
@Composable
internal fun StoreRow(
    name: String,
    about: String,
    size: String,
    line: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val clickModifier = if (onClick != null) {
        Modifier
            .background(if (pressed) lerp(Rams.Paper, Rams.Ink, 0.06f) else Rams.Paper)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open $name",
            ) {
                view.performHapticFeedback(Haptics.click)
                onClick()
            }
    } else {
        Modifier
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppTile(
            glyph = Glyph.Monogram,
            monogram = name.firstOrNull() ?: ' ',
            size = Grid.Tile,
            pressed = pressed,
        )
        Spacer(Modifier.width(Grid.Text - Grid.Tile))
        Column(Modifier.weight(1f)) {
            Label(name, size = 18.sp, maxLines = 1, ellipsis = true)
            Row(Modifier.fillMaxWidth()) {
                Label(
                    text = about,
                    modifier = Modifier.weight(1f),
                    size = 13.sp,
                    color = Rams.QuietInk,
                    maxLines = 1,
                    ellipsis = true,
                    tabular = true,
                )
                Spacer(Modifier.width(8.dp))
                Label(size, size = 13.sp, color = Rams.QuietInk, tabular = true)
            }
        }
    }
    if (line) RowLine()
}

@Composable
private fun SystemNote() = Label(
    text = "Phone, Messages and the other tools of RamsOS update with the system, in Settings.",
    size = 15.sp,
    color = Rams.QuietInk,
)

@Composable
private fun AppHead(name: String, state: String) {
    Name(name)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Detail(value: String, kind: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = true)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

@Composable
private fun RunKey(word: String, onClick: () -> Unit) =
    HairlineButton(word, onClick = onClick, modifier = Modifier.width(Grid.Button))
