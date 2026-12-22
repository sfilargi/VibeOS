/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomBar
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingSearchPill
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedHeaderScaffold
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SegmentedTabs
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeSwitch
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextField
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeListContentPadding
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import java.time.ZoneId
import com.vibeos.ui.components.HaloSize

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

private val AppStoreTabs = listOf("Installed", "Updates")

private val HeroTitleStyle = vibeTextStyle(30.sp, FontWeight.ExtraLight, 36.sp, (-0.4).sp)
private val HeroMetaStyle = vibeTextStyle(14.sp, FontWeight.Light, 20.sp, tabularNumbers = true)
private val DescriptionStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)
private val StatementStyle = vibeTextStyle(18.sp, FontWeight.Light, 1.5.em)
private val FootnoteStyle = vibeTextStyle(13.sp, FontWeight.Light, 1.45.em, tabularNumbers = true)
private val EmptyMessageStyle = vibeTextStyle(16.sp, FontWeight.Light, 1.45.em)
private val TabularBodyStyle = vibeTextStyle(19.sp, FontWeight.Light, 24.sp, tabularNumbers = true)
private val TabularSupportingStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp, tabularNumbers = true)
private val SearchFieldShape = RoundedCornerShape(24.dp)
private val PillHaloShape = RoundedCornerShape(24.dp)
private val ProgressBarShape = RoundedCornerShape(8.dp)

/**
 * Installed tab (`AppStoreInstalled` and `AppStoreInstalledEmpty`).
 * Follows `SetMain` (header + 52 dp outlined search pill), `PhoneFavorites`/`PhoneRecents`
 * (bottom floating `SegmentedTabs` bar), and `SetApps`/`PhoneContacts` (`SectionLabel` + `ListRow`).
 */
@Composable
fun AppStoreInstalledContent(
    installedApps: List<InstalledAppRecord>,
    deletedApps: List<DeletedAppRecord>,
    repoErrors: List<String> = emptyList(),
    onSearchTap: () -> Unit = {},
    onSelectTab: (Int) -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val d = VibeTheme.dimens
    VibeScreen {
        PinnedHeaderScaffold(
            header = { halo ->
                ScreenHeader(
                    title = "App store",
                    nav = HeaderNav.home(onClose),
                    halo = halo,
                )
            },
            pinned = {
                SearchEntryPill(placeholder = "Search the store", onClick = onSearchTap)
            },
            pinnedBottomGap = 12.dp,
            overlay = {
                AppStoreBottomTabs(selectedIndex = 0, onSelectTab = onSelectTab)
            },
        ) { topPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = PaddingValues(top = topPadding, bottom = 140.dp),
            ) {
                if (repoErrors.isNotEmpty()) {
                    item(key = "installed-repo-errors") {
                        StoreErrorNotices(repoErrors)
                    }
                }
                if (installedApps.isEmpty() && deletedApps.isEmpty()) {
                    item(key = "installed-completely-empty") {
                        EmptyStateNote("No apps installed by you.")
                    }
                    return@LazyColumn
                }

                if (installedApps.isNotEmpty()) {
                    item(key = "installed-section") {
                        SectionLabel("Installed by you", top = 8.dp)
                    }
                    items(installedApps, key = { it.packageName }) { app ->
                        StoreAppRow(
                            name = app.name,
                            subtitle = AppStoreFormatting.formatInstalledRowSubtitle(app),
                            size = AppStoreFormatting.formatSizeMb(app.totalSizeBytes),
                            hasIndicator = app.update != null,
                            indicatorLabel = "Update available",
                            onClick = { onOpenApp(app.packageName) },
                        )
                    }
                    item(key = "installed-summary") {
                        val totalBytes = installedApps.sumOf { it.totalSizeBytes }
                        StoreFootnote(AppStoreFormatting.formatAppCountAndSize(installedApps.size, totalBytes))
                    }
                } else {
                    item(key = "installed-empty") {
                        EmptyStateNote("No apps installed by you.")
                    }
                }

                if (deletedApps.isNotEmpty()) {
                    item(key = "deleted-section") {
                        SectionLabel("Deleted", top = 28.dp)
                        ListRow(
                            title = "Deleted",
                            subtitle = AppStoreFormatting.formatDeletedPageRowState(deletedApps),
                            leading = { IconBadge(VibeIcons.Trash) },
                            onClick = onOpenDeleted,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Updates tab (`AppStoreUpdates` and `AppStoreUpdatesNone`).
 * Follows `SetMain` (header + pinned search pill), `SetNotifications` / `SettingsBParts` (wrapping
 * switch row and footnote), `MailRead` (inline primary action pill), and `PhoneTabsParts` (bottom
 * `SegmentedTabs`).
 */
@Composable
fun AppStoreUpdatesContent(
    updates: List<UpdateCandidate>,
    automaticUpdates: Boolean,
    lastCheckedMillis: Long?,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    isRefreshing: Boolean = false,
    indexLoaded: Boolean = true,
    repoErrors: List<String> = emptyList(),
    indexError: String? = null,
    onSearchTap: () -> Unit = {},
    onSelectTab: (Int) -> Unit = {},
    onToggleAutomaticUpdates: (Boolean) -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onUpdateAll: () -> Unit = {},
    onClose: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val d = VibeTheme.dimens
    val effectiveErrors = repoErrors.ifEmpty {
        listOfNotNull(indexError?.takeIf { it.isNotBlank() })
    }
    VibeScreen {
        PinnedHeaderScaffold(
            header = { halo ->
                ScreenHeader(
                    title = "App store",
                    nav = HeaderNav.home(onClose),
                    halo = halo,
                )
            },
            pinned = {
                SearchEntryPill(placeholder = "Search the store", onClick = onSearchTap)
            },
            pinnedBottomGap = 12.dp,
            overlay = {
                AppStoreBottomTabs(selectedIndex = 1, onSelectTab = onSelectTab)
            },
        ) { topPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = d.pageMargin),
                contentPadding = PaddingValues(top = topPadding, bottom = 140.dp),
            ) {
                item(key = "automatic-updates") {
                    WrappingSwitchRow(
                        title = "Automatic updates",
                        subtitle = if (automaticUpdates) {
                            "Installed at night, on Wi-Fi. More reach waits."
                        } else {
                            "Updates wait here until you install them."
                        },
                        checked = automaticUpdates,
                        onCheckedChange = onToggleAutomaticUpdates,
                        leading = { IconBadge(VibeIcons.Refresh) },
                    )
                }

                if (effectiveErrors.isNotEmpty()) {
                    item(key = "updates-error") {
                        StoreErrorNotices(effectiveErrors)
                    }
                }

                if (updates.isNotEmpty()) {
                    item(key = "updates-ready-section") {
                        SectionLabel("Ready", top = 24.dp)
                    }
                    items(updates, key = { it.packageName }) { upd ->
                        StoreAppRow(
                            name = upd.name,
                            subtitle = AppStoreFormatting.formatUpdateRowSubtitle(upd),
                            size = AppStoreFormatting.formatSizeMb(upd.downloadSizeBytes),
                            hasIndicator = upd.newReach.isNotEmpty(),
                            indicatorLabel = "Asks for new reach",
                            onClick = { onOpenApp(upd.packageName) },
                        )
                    }
                    item(key = "updates-actions") {
                        val totalBytes = updates.sumOf { it.downloadSizeBytes }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VibeText(
                                text = AppStoreFormatting.formatUpdateCountAndSize(updates.size, totalBytes),
                                style = TabularSupportingStyle,
                                alpha = VibeAlpha.Muted,
                            )
                            PillButton(
                                text = "Update all",
                                onClick = onUpdateAll,
                                filled = true,
                                icon = VibeIcons.Download,
                            )
                        }
                    }
                    item(key = "updates-system-note") {
                        SystemUpdatesFootnote()
                    }
                } else {
                    if (isRefreshing) {
                        item(key = "updates-empty") {
                            EmptyStateNote("Checking for updates\u2026")
                        }
                    } else if (indexLoaded || effectiveErrors.isEmpty()) {
                        item(key = "updates-empty") {
                            EmptyStateNote(
                                AppStoreFormatting.formatNoUpdatesLine(lastCheckedMillis, nowMillis, zone),
                            )
                        }
                    }
                    item(key = "updates-system-note") {
                        SystemUpdatesFootnote()
                    }
                }
            }
        }
    }
}

/**
 * Store search screen (`AppStoreSearch` and `AppStoreNoResults`).
 * Follows `PhoneSearch` and `MsgSearch`: back button + 48 dp outlined search pill in the 104 dp
 * header, A-to-Z merged store results below, and quiet empty/unmatched states.
 */
@Composable
fun AppStoreSearchContent(
    query: String,
    results: List<SearchResultRow>,
    indexLoaded: Boolean = true,
    isRefreshing: Boolean = false,
    repoErrors: List<String> = emptyList(),
    indexError: String? = null,
    onQueryChange: (String) -> Unit = {},
    onOpenApp: (String) -> Unit = {},
    onBack: () -> Unit = {},
    staticFieldForPreview: Boolean = false,
) {
    val fieldState = rememberTextFieldState(initialText = query)
    if (!staticFieldForPreview) {
        LaunchedEffect(fieldState.text) {
            val current = fieldState.text.toString()
            if (current != query) {
                onQueryChange(current)
            }
        }
        LaunchedEffect(query) {
            if (fieldState.text.toString() != query) {
                fieldState.setTextAndPlaceCursorAtEnd(query)
            }
        }
    }

    val trimmed = query.trim()
    val statusText = AppStoreFormatting.formatAppCount(results.size)
    val effectiveErrors = repoErrors.ifEmpty {
        listOfNotNull(indexError?.takeIf { it.isNotBlank() })
    }

    AppStoreLazyScreen(
        modifier = Modifier.imePadding(),
        header = {
            StoreSearchHeader(
                query = query,
                fieldState = fieldState,
                status = statusText,
                staticFieldForPreview = staticFieldForPreview,
                onClear = {
                    fieldState.clearText()
                    onQueryChange("")
                },
                onSearchSubmit = {
                    results.firstOrNull()?.let { onOpenApp(it.packageName) }
                },
                onBack = onBack,
            )
        },
        bottomPadding = VibeTheme.dimens.listBottom,
    ) {
        if (effectiveErrors.isNotEmpty()) {
            item(key = "search-repo-errors") {
                StoreErrorNotices(effectiveErrors)
            }
        }
        when {
            trimmed.isEmpty() -> {
                if (!indexLoaded && isRefreshing) {
                    item(key = "search-loading") {
                        EmptyStateNote("Loading the store\u2026")
                    }
                }
            }
            results.isEmpty() -> {
                if (!indexLoaded && isRefreshing) {
                    item(key = "search-no-results") {
                        EmptyStateNote("Loading the store\u2026")
                    }
                } else if (indexLoaded || effectiveErrors.isEmpty()) {
                    item(key = "search-no-results") {
                        EmptyStateNote("Nothing in the store matches \u201c$trimmed\u201d.")
                    }
                }
            }
            else -> {
                item(key = "search-header-label") {
                    SectionLabel(
                        text = "By name, A to Z.",
                        top = 8.dp,
                        modifier = Modifier.semantics {
                            stateDescription = statusText
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                }
                items(results, key = { it.packageName }) { row ->
                    val subtitle = if (row.installed) {
                        if (row.summary.isNotBlank()) "Installed \u00b7 ${row.summary}" else "Installed"
                    } else {
                        row.summary
                    }
                    StoreAppRow(
                        name = row.name,
                        subtitle = subtitle,
                        size = AppStoreFormatting.formatSizeMb(row.sizeBytes),
                        hasIndicator = row.installed,
                        indicatorLabel = "Installed",
                        onClick = { onOpenApp(row.packageName) },
                    )
                }
                item(key = "search-count-footnote") {
                    StoreFootnote(statusText)
                }
            }
        }
    }
}

/**
 * App detail page (`AppStoreApp`, `AppStoreInstalling`, `AppStoreAppInstalled`).
 * Follows `CalEvent` / `PhoneContactDetails` / `MailRead` (untitled back header, hero identity block,
 * `FilesHome`-style orange progress bar while installing, `IconBadge` reach toggles, `SetAbout`-style
 * facts, and bottom floating action pills).
 */
@Composable
fun AppStoreAppDetailContent(
    detail: AppDetailState,
    backDestination: String,
    onToggleReach: (ReachKind, Boolean) -> Unit = { _, _ -> },
    onInstallOrUpdate: () -> Unit = {},
    onStop: () -> Unit = {},
    onDelete: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "",
                nav = HeaderNav.back(onBack, "Back to $backDestination"),
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (detail.installed) {
                        Arrangement.SpaceBetween
                    } else {
                        Arrangement.End
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (detail.installed) {
                        PillButton(
                            text = "Delete",
                            onClick = onDelete,
                            icon = VibeIcons.Trash,
                        )
                        when {
                            detail.progress != null -> PillButton(
                                text = "Stop",
                                onClick = onStop,
                                icon = VibeIcons.Close,
                            )
                            detail.update != null -> PillButton(
                                text = "Update",
                                onClick = onInstallOrUpdate,
                                filled = true,
                                icon = VibeIcons.Download,
                            )
                        }
                    } else {
                        if (detail.progress != null) {
                            PillButton(
                                text = "Stop",
                                onClick = onStop,
                                icon = VibeIcons.Close,
                            )
                        } else {
                            PillButton(
                                text = "Install",
                                onClick = onInstallOrUpdate,
                                filled = true,
                                icon = VibeIcons.Download,
                            )
                        }
                    }
                }
            }
        },
    ) {
        AppDetailHero(
            name = detail.name,
            stateLine = AppStoreFormatting.formatDetailHeadState(detail),
            sourceLine = detail.sourceRepoName
                ?.takeIf { it.isNotBlank() }
                ?.let { AppStoreFormatting.formatSourceLine(it) },
            progress = detail.progress,
        )

        if (detail.description.isNotBlank()) {
            VibeText(
                text = detail.description,
                style = DescriptionStyle,
                alpha = VibeAlpha.Quiet,
                modifier = Modifier.padding(top = 16.dp),
            )
        }

        if (!detail.signerMismatchNote.isNullOrBlank()) {
            StoreErrorNotice(detail.signerMismatchNote)
        }

        if (!detail.errorMessage.isNullOrBlank()) {
            StoreErrorNotice(detail.errorMessage)
        }

        SectionLabel("It asks to reach", top = 24.dp)
        if (detail.reachRows.isNotEmpty()) {
            detail.reachRows.forEach { row ->
                val icon = reachIcon(row.kind)
                if (row.enabled == null) {
                    WrappingInfoRow(
                        title = row.kind.title,
                        subtitle = row.stateLine,
                        leading = { IconBadge(icon) },
                    )
                } else {
                    WrappingSwitchRow(
                        title = row.kind.title,
                        subtitle = row.stateLine,
                        checked = row.enabled,
                        onCheckedChange = { next -> onToggleReach(row.kind, next) },
                        leading = { IconBadge(icon) },
                    )
                }
            }
            StoreFootnote(
                if (detail.installed) {
                    "Nothing else. Change these at any time."
                } else {
                    "Nothing else. Install switches none of these on; change them at any time."
                },
            )
        } else {
            StoreFootnote("Nothing.")
        }

        SectionLabel("About it", top = 28.dp)
        AppFactRow(
            value = detail.authorName.ifBlank { "Unknown" },
            kind = "Made by",
        )
        AppFactRow(
            value = AppStoreFormatting.formatAntiFeatures(detail.antiFeatures),
            kind = "Ads and trackers",
        )
    }
}

/**
 * Soft-deleted apps list (`AppStoreDeleted`), newest first, ending with the step-1 `Erase` row.
 * Follows `SetApps` and `MsgDetails` (`titleMedium` sub-screen header, `ListRow`, `IconBadge(Trash)`).
 */
@Composable
fun AppStoreDeletedContent(
    deletedApps: List<DeletedAppRecord>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onOpenDeletedApp: (String) -> Unit = {},
    onOpenErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Deleted",
                nav = HeaderNav.back(onBack, "Back to App store"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (deletedApps.isEmpty()) {
            EmptyStateNote("No deleted apps.")
            return@ListScreen
        }

        deletedApps.forEach { app ->
            StoreAppRow(
                name = app.name,
                subtitle = AppStoreFormatting.formatDeletedRowSubtitle(app.deletedAtMillis, nowMillis, zone),
                size = AppStoreFormatting.formatSizeMb(app.totalSizeBytes),
                onClick = { onOpenDeletedApp(app.packageName) },
            )
        }

        SectionLabel("Erase", top = 28.dp)
        ListRow(
            title = "Erase deleted apps",
            subtitle = AppStoreFormatting.formatEraseRowState(deletedApps),
            leading = { IconBadge(VibeIcons.Trash) },
            onClick = onOpenErase,
        )
    }
}

/**
 * Soft-deleted app inspection page (`AppStoreDeletedApp`) with read-only kept facts and `Put back`.
 * Follows `PhoneContactDetails` / `SetAbout` (hero identity block + value/kind rows + floating pill).
 */
@Composable
fun AppStoreDeletedAppContent(
    app: DeletedAppRecord,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "",
                nav = HeaderNav.back(onBack, "Back to Deleted"),
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = "Put back",
                    onClick = onPutBack,
                    filled = true,
                    icon = VibeIcons.RotateCcw,
                )
            }
        },
    ) {
        AppDetailHero(
            name = app.name,
            stateLine = AppStoreFormatting.formatDeletedDetailState(app.deletedAtMillis, nowMillis, zone),
        )
        AppFactRow(
            value = "Version ${app.versionName}, ${AppStoreFormatting.formatSizeMb(app.apkSizeBytes)}",
            kind = "The app",
        )
        AppFactRow(
            value = "${app.keptSummary}, ${AppStoreFormatting.formatSizeMb(app.dataSizeBytes)}",
            kind = "What it kept",
        )
        AppFactRow(
            value = AppStoreFormatting.formatReachSummary(app.reachStates),
            kind = "What it could reach, and will again",
        )
    }
}

/**
 * Step-2 permanent erase confirmation (`AppStoreErase`): exact loss in words and primary erase pill.
 * Follows `SetSafety` / `MailRead` (`titleMedium` sub-screen header, plain body copy, floating pill).
 */
@Composable
fun AppStoreEraseContent(
    deletedApps: List<DeletedAppRecord>,
    onConfirmErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val canErase = deletedApps.isNotEmpty()
    ListScreen(
        header = {
            ScreenHeader(
                title = "Erase",
                nav = HeaderNav.back(onBack, "Back to Deleted"),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 128.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomStart) {
                PillButton(
                    text = AppStoreFormatting.formatEraseButtonLabel(deletedApps.size),
                    onClick = if (canErase) onConfirmErase else null,
                    filled = canErase,
                    icon = VibeIcons.Trash,
                )
            }
        },
    ) {
        VibeText(
            text = AppStoreFormatting.formatEraseStatement(deletedApps),
            style = StatementStyle,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
        VibeText(
            text = if (deletedApps.size == 1) "Back keeps it in Deleted." else "Back keeps them in Deleted.",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
        )
    }
}

/* Shared VibeOS v5 building blocks for AppStore. */

/**
 * Lazy-backed equivalent of [ListScreen] with identical header, margins, padding, and overlay geometry,
 * used on screens that may list hundreds of installed or F-Droid catalog entries.
 */
@Composable
private fun AppStoreLazyScreen(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = VibeTheme.dimens.listBottom,
    topPadding: Dp = VibeTheme.dimens.listTop,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val d = VibeTheme.dimens
    VibeScreen(modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = d.pageMargin),
            contentPadding = vibeListContentPadding(top = topPadding, bottom = bottomPadding),
            content = content,
        )
        Box(Modifier.align(Alignment.TopStart)) { header() }
        overlay()
    }
}

/** Floating bottom tab bar (`Installed` / `Updates`) matching `PhoneTabsParts.kt:83-94`. */
@Composable
private fun BoxScope.AppStoreBottomTabs(
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
) {
    BottomFloating {
        BottomBar(Modifier.semantics { contentDescription = "App store sections" }) {
            SegmentedTabs(
                items = AppStoreTabs,
                selectedIndex = selectedIndex,
                onSelect = onSelectTab,
            )
        }
    }
}

/**
 * 52 dp tall outlined search entry pill pinned beneath the App store header via [PinnedHeaderScaffold].
 */
@Composable
private fun SearchEntryPill(placeholder: String, onClick: () -> Unit) {
    FloatingSearchPill(
        height = 52.dp,
        floating = LocalFloatingOverlay.current,
        onClick = onClick,
        role = Role.Button,
        contentDescription = placeholder,
        horizontalPadding = 20.dp,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp)
        VibeTextLine(placeholder, VibeTheme.type.label, alpha = VibeAlpha.Muted)
    }
}

/**
 * 104 dp search header with back button and 48 dp outlined search pill matching
 * `PhoneSearchScreen.kt:120-172` and `MsgSearchScreen.kt:153-192`.
 */
@Composable
private fun StoreSearchHeader(
    query: String,
    fieldState: TextFieldState,
    status: String,
    staticFieldForPreview: Boolean,
    onClear: () -> Unit,
    onSearchSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    val d = VibeTheme.dimens
    val inset = cssBorderInset()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .blackHalo(blur = HaloSize.Header.blur, spread = HaloSize.Header.spread)
            .background(VibeTheme.colors.background)
            .windowInsetsPadding(vibeTopExtraInsets())
            .height(d.headerHeight)
            .padding(start = d.pageMargin, end = d.pageMargin, top = d.headerTop, bottom = d.headerBottom),
        horizontalArrangement = Arrangement.spacedBy(d.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(VibeIcons.ArrowLeft, "Back to App store", onBack)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .vibeOutline(SearchFieldShape)
                .padding(start = 18.dp + inset, end = 4.dp + inset)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = status
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeIcon(VibeIcons.Search, 18.dp)
            if (staticFieldForPreview) {
                VibeTextLine(
                    text = query.ifEmpty { "Search the store" },
                    style = VibeTheme.type.label,
                    alpha = if (query.isEmpty()) VibeAlpha.Placeholder else 1f,
                    modifier = Modifier.weight(1f),
                )
            } else {
                VibeTextField(
                    state = fieldState,
                    placeholder = "Search the store",
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    style = VibeTheme.type.label,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = KeyboardActionHandler { onSearchSubmit() },
                    contentDescription = "Search the store",
                )
            }
            if (query.isNotEmpty()) {
                CircleIconButton(
                    icon = VibeIcons.Close,
                    contentDescription = "Clear search",
                    onClick = onClear,
                    size = 40.dp,
                    iconSize = 18.dp,
                    outlined = false,
                )
            }
        }
    }
}

/**
 * 76 dp v5 app list row following `MsgList`/`MsgSearch`: 44 dp [InitialBadge], title with
 * optional orange [AccentDot] and right-aligned tabular [RowValue] size on line 1, and full-width
 * muted subtitle on line 2 so descriptive copy does not clip against the size column.
 */
@Composable
internal fun StoreAppRow(
    name: String,
    subtitle: String,
    size: String,
    hasIndicator: Boolean = false,
    indicatorLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    ListRow(
        height = 76.dp,
        onClick = onClick,
        leading = { InitialBadge(initial) },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VibeTextLine(name, VibeTheme.type.body, Modifier.weight(1f, fill = false))
                if (hasIndicator) {
                    AccentDot(
                        if (indicatorLabel != null) {
                            Modifier.semantics { contentDescription = indicatorLabel }
                        } else {
                            Modifier
                        },
                    )
                }
            }
            RowValue(size)
        }
        RowSubtitle(subtitle, style = TabularSupportingStyle)
    }
}

/**
 * Detail screen identity block: 64 dp [InitialBadge], 30 sp ExtraLight app name, tabular status line,
 * and optional `FilesHome`-style orange progress bar while downloading/installing.
 */
@Composable
private fun AppDetailHero(
    name: String,
    stateLine: String,
    sourceLine: String? = null,
    progress: InstallProgress? = null,
) {
    val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(top = 4.dp, bottom = 20.dp + VibeTheme.dimens.divider),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InitialBadge(initial, size = 64.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VibeText(
                    text = name,
                    style = HeroTitleStyle,
                    modifier = Modifier.semantics { heading() },
                )
                VibeText(
                    text = stateLine,
                    style = HeroMetaStyle,
                    alpha = VibeAlpha.Muted,
                )
                if (!sourceLine.isNullOrBlank()) {
                    VibeText(
                        text = sourceLine,
                        style = HeroMetaStyle,
                        alpha = VibeAlpha.Muted,
                    )
                }
            }
        }
        if (progress != null) {
            val fraction = when {
                progress.stage != InstallProgress.Stage.Downloading -> 1f
                progress.totalBytes > 0L ->
                    (progress.downloadedBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0.05f, 1f)
                else -> 0.25f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .vibeOutline(ProgressBarShape)
                    .padding(2.dp + cssBorderInset()),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .background(VibeTheme.colors.accent, ProgressBarShape),
                )
            }
        }
    }
}

/**
 * Multi-line-safe switch row matching `ListRow` + `VibeSwitch` geometry without truncating
 * plain-English permission or update-policy sentences.
 */
@Composable
private fun WrappingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .vibeClickable(onClick = { onCheckedChange(!checked) }, role = Role.Switch)
            .padding(top = 12.dp, bottom = 12.dp + VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
        VibeSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
    }
}

/** Read-only reach row used when OS firewall state cannot be read (`"Unknown."`, U-14). */
@Composable
private fun WrappingInfoRow(
    title: String,
    subtitle: String,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .bottomDivider()
            .padding(top = 12.dp, bottom = 12.dp + VibeTheme.dimens.divider),
        horizontalArrangement = Arrangement.spacedBy(VibeTheme.dimens.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowTitle(title)
            VibeText(subtitle, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
        }
    }
}

/** Read-only value/label row matching `PhoneContactDetails` and `SetAbout` without truncation. */
@Composable
private fun AppFactRow(value: String, kind: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .bottomDivider()
            .padding(top = 12.dp, bottom = 12.dp + VibeTheme.dimens.divider),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        VibeText(value, TabularBodyStyle)
        VibeText(kind, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
    }
}

@Composable
private fun StoreFootnote(text: String) {
    VibeText(
        text = text,
        style = FootnoteStyle,
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}

@Composable
private fun SystemUpdatesFootnote() = StoreFootnote(
    "Phone, Messages and the other tools of VibeOS update with the system, in Settings.",
)

@Composable
private fun EmptyStateNote(text: String) {
    VibeText(
        text = text,
        style = EmptyMessageStyle,
        alpha = VibeAlpha.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
    )
}

@Composable
private fun StoreErrorNotice(message: String) {
    VibeText(
        text = message,
        style = DescriptionStyle,
        color = VibeTheme.colors.accent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    )
}

@Composable
private fun StoreErrorNotices(messages: List<String>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        messages.forEach { message ->
            VibeText(
                text = message,
                style = DescriptionStyle,
                color = VibeTheme.colors.accent,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun reachIcon(kind: ReachKind): ImageVector = when (kind) {
    ReachKind.Internet -> VibeIcons.Globe
    ReachKind.Notifications -> VibeIcons.Bell
    ReachKind.Location -> VibeIcons.MapPin
    ReachKind.Camera -> VibeIcons.Camera
    ReachKind.Microphone -> VibeIcons.Mic
    ReachKind.People -> VibeIcons.Users
}
