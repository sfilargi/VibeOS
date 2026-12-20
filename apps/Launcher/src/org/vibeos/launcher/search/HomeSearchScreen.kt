/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.search

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingSearchPill
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PinnedHeaderScaffold
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.launcher.AllAppsSearchSpec
import org.vibeos.launcher.AppBadge
import org.vibeos.launcher.InstalledApp
import org.vibeos.launcher.LauncherCatalogSpec
import org.vibeos.launcher.handleAllAppsHardwareKey
import org.vibeos.launcher.notifications.NotificationDotState
import org.vibeos.launcher.notifications.hasDot
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.imePadding

/**
 * VibeOS v5 universal on-device search screen opened from the Home screen's bottom search bar.
 *
 * Searches **Apps**, **Contacts** (`ContactsContract`), and **Settings pages**
 * (`SearchIndexablesContract` + VibeOS Settings routes) strictly on the phone — no web results,
 * nothing leaves the device.
 */
@Composable
fun HomeSearchScreen(
    apps: List<InstalledApp>,
    contacts: List<ContactSearchResult>,
    settingsPages: List<SettingsSearchResult>,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onCallContact: (ContactSearchResult) -> Unit,
    onMessageContact: (ContactSearchResult) -> Unit,
    onOpenContact: (ContactSearchResult) -> Unit,
    onOpenSetting: (SettingsSearchResult) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    notificationDots: NotificationDotState = NotificationDotState(),
    initialQuery: String = "",
    initialKeyboardVisible: Boolean = true,
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    // The search box is a real text field typed with the system keyboard (LauncherSearchField).
    // Opening Search focuses it, so the keyboard comes up; Back with the keyboard up is taken by
    // the keyboard, and the next Back closes Search.
    var keyboardVisible by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val fieldFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching {
            if (initialKeyboardVisible) fieldFocusRequester.requestFocus() else focusRequester.requestFocus()
        }
    }

    BackHandler { onClose() }

    val matchedApps = remember(apps, query) {
        if (query.trim().isEmpty()) {
            emptyList()
        } else {
            AllAppsSearchSpec.filterAndOrder(apps, query) { it.label }.take(8)
        }
    }
    val matchedContacts = remember(contacts, query) {
        HomeSearchSpec.filterContacts(contacts, query)
    }
    val matchedSettings = remember(settingsPages, query) {
        HomeSearchSpec.filterSettings(settingsPages, query)
    }
    val hasResults = matchedApps.isNotEmpty() || matchedContacts.isNotEmpty() || matchedSettings.isNotEmpty()

    fun launchTopResult() {
        when {
            matchedApps.isNotEmpty() -> onLaunchApp(matchedApps.first(), null)
            matchedContacts.isNotEmpty() -> onOpenContact(matchedContacts.first())
            matchedSettings.isNotEmpty() -> onOpenSetting(matchedSettings.first())
        }
    }

    val margin = VibeTheme.dimens.pageMargin

    val focusManager = LocalFocusManager.current
    VibeScreen(
        modifier = modifier
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                // Once the field has focus it takes typing, Backspace and Enter itself.
                if (keyboardVisible && keyEvent.key != Key.Escape) return@onPreviewKeyEvent false
                handleAllAppsHardwareKey(
                    event = keyEvent,
                    query = query,
                    keyboardVisible = keyboardVisible,
                    onQuery = { query = it },
                    onEnter = { if (hasResults) launchTopResult() },
                    onHideKeyboard = { focusManager.clearFocus() },
                    onClose = onClose,
                )
            },
    ) {
        // adjustNothing launcher window: the list makes room for the system keyboard itself.
        Column(Modifier.fillMaxSize().imePadding()) {
            PinnedHeaderScaffold(
                header = { halo ->
                    ScreenHeader(
                        title = "Search",
                        nav = HeaderNav.back(onClose),
                        halo = halo,
                    )
                },
                pinned = {
                    LauncherSearchField(
                        query = query,
                        onQuery = { query = it },
                        placeholder = "Search apps, contacts, settings",
                        contentDescription = if (query.isEmpty()) "Search apps, contacts, settings" else "Search, $query",
                        focusRequester = fieldFocusRequester,
                        onFocusChanged = { keyboardVisible = it },
                        onGo = { if (hasResults) launchTopResult() },
                    )
                },
                modifier = Modifier.weight(1f),
                pinnedBottomGap = 16.dp,
            ) { topPadding ->
                LazyColumn(
                    contentPadding = PaddingValues(
                        top = topPadding,
                        bottom = if (keyboardVisible) 16.dp else VibeTheme.dimens.listBottom,
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = margin),
                ) {
                    if (query.trim().isEmpty() || !hasResults) {
                        item(key = "empty") {
                            VibeText(
                                text = HomeSearchSpec.emptyMessage(query),
                                style = VibeTheme.type.bodyMedium,
                                alpha = VibeAlpha.Muted,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp),
                            )
                        }
                    } else {
                        if (matchedApps.isNotEmpty()) {
                            item(key = "section-apps") {
                                SectionLabel(text = "Apps", top = 12.dp, bottom = 4.dp)
                            }
                            items(
                                items = matchedApps,
                                key = { "app-${it.storageKey}" },
                            ) { app ->
                                ListRow(
                                    title = app.label,
                                    subtitle = app.profileWord,
                                    height = if (app.profileWord != null) 76.dp else 72.dp,
                                    leading = {
                                        AppBadge(
                                            app = app,
                                            hasDot = notificationDots.hasDot(app),
                                            dotTag = "notification-dot-search-${app.packageName}-${app.userSerialNumber}",
                                        )
                                    },
                                    onClick = { onLaunchApp(app, null) },
                                )
                            }
                        }

                        if (matchedContacts.isNotEmpty()) {
                            item(key = "section-contacts") {
                                SectionLabel(
                                    text = "Contacts",
                                    top = if (matchedApps.isEmpty()) 12.dp else 24.dp,
                                    bottom = 4.dp,
                                )
                            }
                            items(
                                items = matchedContacts,
                                key = { "contact-${it.id}" },
                            ) { contact ->
                                ListRow(
                                    title = contact.name,
                                    subtitle = contact.detail,
                                    height = 76.dp,
                                    leading = {
                                        InitialBadge(
                                            LauncherCatalogSpec.monogramChar(contact.name).toString(),
                                        )
                                    },
                                    trailing = {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (!contact.phoneNumber.isNullOrBlank()) {
                                                CircleIconButton(
                                                    icon = VibeIcons.Phone,
                                                    contentDescription = "Call ${contact.name}",
                                                    onClick = { onCallContact(contact) },
                                                    size = 40.dp,
                                                    iconSize = 18.dp,
                                                )
                                                CircleIconButton(
                                                    icon = VibeIcons.Message,
                                                    contentDescription = "Message ${contact.name}",
                                                    onClick = { onMessageContact(contact) },
                                                    size = 40.dp,
                                                    iconSize = 18.dp,
                                                )
                                            }
                                        }
                                    },
                                    onClick = { onOpenContact(contact) },
                                )
                            }
                        }

                        if (matchedSettings.isNotEmpty()) {
                            item(key = "section-settings") {
                                SectionLabel(
                                    text = "Settings",
                                    top = if (matchedApps.isEmpty() && matchedContacts.isEmpty()) 12.dp else 24.dp,
                                    bottom = 4.dp,
                                )
                            }
                            items(
                                items = matchedSettings,
                                key = { "setting-${it.id}" },
                            ) { page ->
                                ListRow(
                                    title = page.title,
                                    subtitle = page.subtitle.takeIf { it.isNotBlank() },
                                    height = if (page.subtitle.isNotBlank()) 76.dp else 72.dp,
                                    leading = { IconBadge(VibeIcons.Sliders) },
                                    onClick = { onOpenSetting(page) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
