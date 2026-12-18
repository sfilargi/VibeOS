/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.navigation

import androidx.compose.runtime.Composable
import com.vibeos.ui.screens.apps.CalculatorScreen
import com.vibeos.ui.screens.apps.FilesBrowseScreen
import com.vibeos.ui.screens.apps.FilesHomeScreen
import com.vibeos.ui.screens.apps.MailComposeScreen
import com.vibeos.ui.screens.apps.MailInboxScreen
import com.vibeos.ui.screens.apps.MailReadScreen
import com.vibeos.ui.screens.apps.MusicAlbumScreen
import com.vibeos.ui.screens.apps.MusicLibraryScreen
import com.vibeos.ui.screens.apps.MusicNowPlayingScreen
import com.vibeos.ui.screens.apps.NoteEditScreen
import com.vibeos.ui.screens.apps.NotesListScreen
import com.vibeos.ui.screens.apps.PhotoViewScreen
import com.vibeos.ui.screens.apps.PhotosAlbumsScreen
import com.vibeos.ui.screens.apps.PhotosGridScreen
import com.vibeos.ui.screens.apps.PodEpisodeScreen
import com.vibeos.ui.screens.apps.PodHomeScreen
import com.vibeos.ui.screens.apps.VideoLibraryScreen
import com.vibeos.ui.screens.apps.VideoPlayerScreen
import com.vibeos.ui.screens.calendar.CalDayScreen
import com.vibeos.ui.screens.calendar.CalEventScreen
import com.vibeos.ui.screens.calendar.CalMonthScreen
import com.vibeos.ui.screens.calendar.CalNewEventScreen
import com.vibeos.ui.screens.calendar.CalScheduleScreen
import com.vibeos.ui.screens.calendar.CalSettingsScreen
import com.vibeos.ui.screens.calendar.CalWeekScreen
import com.vibeos.ui.screens.clock.ClockAddCityScreen
import com.vibeos.ui.screens.clock.ClockAlarmScreen
import com.vibeos.ui.screens.clock.ClockBedtimeScreen
import com.vibeos.ui.screens.clock.ClockRingingScreen
import com.vibeos.ui.screens.clock.ClockSettingsScreen
import com.vibeos.ui.screens.clock.ClockStopwatchScreen
import com.vibeos.ui.screens.clock.ClockTimerScreen
import com.vibeos.ui.screens.clock.ClockWorldScreen
import com.vibeos.ui.screens.earlier.CommunicationScreen
import com.vibeos.ui.screens.earlier.MomDetailsScreen
import com.vibeos.ui.screens.earlier.MomScreen
import com.vibeos.ui.screens.earlier.SettingsScreen
import com.vibeos.ui.screens.keyboard.KeyboardEnglishScreen
import com.vibeos.ui.screens.keyboard.KeyboardGreekScreen
import com.vibeos.ui.screens.keyboard.KeyboardSymbolsScreen
import com.vibeos.ui.screens.keyboard.SetKeyboardScreen
import com.vibeos.ui.screens.lock.FingerprintScreen
import com.vibeos.ui.screens.lock.HomeScreen
import com.vibeos.ui.screens.lock.MainScreen
import com.vibeos.ui.screens.lock.PinScreen
import com.vibeos.ui.screens.messages.MsgArchivedScreen
import com.vibeos.ui.screens.messages.MsgAttachScreen
import com.vibeos.ui.screens.messages.MsgBlockedScreen
import com.vibeos.ui.screens.messages.MsgConversationScreen
import com.vibeos.ui.screens.messages.MsgDetailsScreen
import com.vibeos.ui.screens.messages.MsgListScreen
import com.vibeos.ui.screens.messages.MsgNewChatScreen
import com.vibeos.ui.screens.messages.MsgNotificationsScreen
import com.vibeos.ui.screens.messages.MsgSearchScreen
import com.vibeos.ui.screens.messages.MsgSettingsScreen
import com.vibeos.ui.screens.panel.PanelBluetoothScreen
import com.vibeos.ui.screens.panel.PanelEditScreen
import com.vibeos.ui.screens.panel.PanelExpandedScreen
import com.vibeos.ui.screens.panel.PanelInternetScreen
import com.vibeos.ui.screens.panel.PanelPowerScreen
import com.vibeos.ui.screens.panel.PanelShadeScreen
import com.vibeos.ui.screens.phone.PhoneBlockedNumbersScreen
import com.vibeos.ui.screens.phone.PhoneCallDetailsScreen
import com.vibeos.ui.screens.phone.PhoneContactDetailsScreen
import com.vibeos.ui.screens.phone.PhoneContactsScreen
import com.vibeos.ui.screens.phone.PhoneDialpadScreen
import com.vibeos.ui.screens.phone.PhoneDisplayOptionsScreen
import com.vibeos.ui.screens.phone.PhoneEditContactScreen
import com.vibeos.ui.screens.phone.PhoneFavoritesScreen
import com.vibeos.ui.screens.phone.PhoneInCallScreen
import com.vibeos.ui.screens.phone.PhoneIncomingScreen
import com.vibeos.ui.screens.phone.PhoneNewContactScreen
import com.vibeos.ui.screens.phone.PhoneQuickResponsesScreen
import com.vibeos.ui.screens.phone.PhoneRecentsScreen
import com.vibeos.ui.screens.phone.PhoneSearchScreen
import com.vibeos.ui.screens.phone.PhoneSettingsScreen
import com.vibeos.ui.screens.phone.PhoneVideoCallScreen
import com.vibeos.ui.screens.phone.PhoneVoicemailScreen
import com.vibeos.ui.screens.settings.SetAboutScreen
import com.vibeos.ui.screens.settings.SetAccessibilityScreen
import com.vibeos.ui.screens.settings.SetAppNotificationsScreen
import com.vibeos.ui.screens.settings.SetAppsScreen
import com.vibeos.ui.screens.settings.SetBatteryScreen
import com.vibeos.ui.screens.settings.SetBatteryUsageScreen
import com.vibeos.ui.screens.settings.SetConnectedScreen
import com.vibeos.ui.screens.settings.SetDNDScreen
import com.vibeos.ui.screens.settings.SetDateTimeScreen
import com.vibeos.ui.screens.settings.SetDisplayScreen
import com.vibeos.ui.screens.settings.SetDisplayTextScreen
import com.vibeos.ui.screens.settings.SetGesturesScreen
import com.vibeos.ui.screens.settings.SetLanguagesScreen
import com.vibeos.ui.screens.settings.SetLocationScreen
import com.vibeos.ui.screens.settings.SetMainScreen
import com.vibeos.ui.screens.settings.SetNetworkScreen
import com.vibeos.ui.screens.settings.SetNotificationsScreen
import com.vibeos.ui.screens.settings.SetPasswordsScreen
import com.vibeos.ui.screens.settings.SetSafetyScreen
import com.vibeos.ui.screens.settings.SetSecurityScreen
import com.vibeos.ui.screens.settings.SetSoundScreen
import com.vibeos.ui.screens.settings.SetStorageScreen
import com.vibeos.ui.screens.settings.SetSystemScreen
import com.vibeos.ui.screens.settings.SetWallpaperScreen
import com.vibeos.ui.screens.settings.SetWellbeingScreen
import com.vibeos.ui.screens.settings.SetWifiScreen

/** The handover screen composable for [route] (ported from VibeNavHost.kt:141-248). */
@Composable
fun RouteScreen(route: Route, nav: Navigator) {
    when (route) {
        Route.Main -> MainScreen(nav)
        Route.Fingerprint -> FingerprintScreen(nav)
        Route.Pin -> PinScreen(nav)
        Route.Home -> HomeScreen(nav)
        Route.Communication -> CommunicationScreen(nav)
        Route.Mom -> MomScreen(nav)
        Route.MomDetails -> MomDetailsScreen(nav)
        Route.Settings -> SettingsScreen(nav)
        Route.MsgList -> MsgListScreen(nav)
        Route.MsgConversation -> MsgConversationScreen(nav)
        Route.MsgAttach -> MsgAttachScreen(nav)
        Route.MsgNewChat -> MsgNewChatScreen(nav)
        Route.MsgSearch -> MsgSearchScreen(nav)
        Route.MsgDetails -> MsgDetailsScreen(nav)
        Route.MsgArchived -> MsgArchivedScreen(nav)
        Route.MsgSettings -> MsgSettingsScreen(nav)
        Route.MsgNotifications -> MsgNotificationsScreen(nav)
        Route.MsgBlocked -> MsgBlockedScreen(nav)
        Route.KeyboardEnglish -> KeyboardEnglishScreen(nav)
        Route.KeyboardGreek -> KeyboardGreekScreen(nav)
        Route.KeyboardSymbols -> KeyboardSymbolsScreen(nav)
        Route.SetKeyboard -> SetKeyboardScreen(nav)
        Route.ClockAlarm -> ClockAlarmScreen(nav)
        Route.ClockWorld -> ClockWorldScreen(nav)
        Route.ClockTimer -> ClockTimerScreen(nav)
        Route.ClockStopwatch -> ClockStopwatchScreen(nav)
        Route.ClockBedtime -> ClockBedtimeScreen(nav)
        Route.ClockRinging -> ClockRingingScreen(nav)
        Route.ClockAddCity -> ClockAddCityScreen(nav)
        Route.ClockSettings -> ClockSettingsScreen(nav)
        Route.CalMonth -> CalMonthScreen(nav)
        Route.CalWeek -> CalWeekScreen(nav)
        Route.CalDay -> CalDayScreen(nav)
        Route.CalSchedule -> CalScheduleScreen(nav)
        Route.CalEvent -> CalEventScreen(nav)
        Route.CalNewEvent -> CalNewEventScreen(nav)
        Route.CalSettings -> CalSettingsScreen(nav)
        Route.SetMain -> SetMainScreen(nav)
        Route.SetNetwork -> SetNetworkScreen(nav)
        Route.SetWifi -> SetWifiScreen(nav)
        Route.SetConnected -> SetConnectedScreen(nav)
        Route.SetApps -> SetAppsScreen(nav)
        Route.SetNotifications -> SetNotificationsScreen(nav)
        Route.SetBattery -> SetBatteryScreen(nav)
        Route.SetStorage -> SetStorageScreen(nav)
        Route.SetSound -> SetSoundScreen(nav)
        Route.SetDisplay -> SetDisplayScreen(nav)
        Route.SetWallpaper -> SetWallpaperScreen(nav)
        Route.SetAccessibility -> SetAccessibilityScreen(nav)
        Route.SetSecurity -> SetSecurityScreen(nav)
        Route.SetLocation -> SetLocationScreen(nav)
        Route.SetSafety -> SetSafetyScreen(nav)
        Route.SetPasswords -> SetPasswordsScreen(nav)
        Route.SetWellbeing -> SetWellbeingScreen(nav)
        Route.SetSystem -> SetSystemScreen(nav)
        Route.SetLanguages -> SetLanguagesScreen(nav)
        Route.SetDateTime -> SetDateTimeScreen(nav)
        Route.SetAbout -> SetAboutScreen(nav)
        Route.SetDND -> SetDNDScreen(nav)
        Route.SetAppNotifications -> SetAppNotificationsScreen(nav)
        Route.SetBatteryUsage -> SetBatteryUsageScreen(nav)
        Route.SetGestures -> SetGesturesScreen(nav)
        Route.SetDisplayText -> SetDisplayTextScreen(nav)
        Route.MailInbox -> MailInboxScreen(nav)
        Route.MailRead -> MailReadScreen(nav)
        Route.MailCompose -> MailComposeScreen(nav)
        Route.NotesList -> NotesListScreen(nav)
        Route.NoteEdit -> NoteEditScreen(nav)
        Route.Calculator -> CalculatorScreen(nav)
        Route.MusicLibrary -> MusicLibraryScreen(nav)
        Route.MusicAlbum -> MusicAlbumScreen(nav)
        Route.MusicNowPlaying -> MusicNowPlayingScreen(nav)
        Route.PodHome -> PodHomeScreen(nav)
        Route.PodEpisode -> PodEpisodeScreen(nav)
        Route.VideoLibrary -> VideoLibraryScreen(nav)
        Route.VideoPlayer -> VideoPlayerScreen(nav)
        Route.PhotosGrid -> PhotosGridScreen(nav)
        Route.PhotoView -> PhotoViewScreen(nav)
        Route.PhotosAlbums -> PhotosAlbumsScreen(nav)
        Route.FilesHome -> FilesHomeScreen(nav)
        Route.FilesBrowse -> FilesBrowseScreen(nav)
        Route.PanelShade -> PanelShadeScreen(nav)
        Route.PanelExpanded -> PanelExpandedScreen(nav)
        Route.PanelEdit -> PanelEditScreen(nav)
        Route.PanelInternet -> PanelInternetScreen(nav)
        Route.PanelBluetooth -> PanelBluetoothScreen(nav)
        Route.PanelPower -> PanelPowerScreen(nav)
        Route.PhoneFavorites -> PhoneFavoritesScreen(nav)
        Route.PhoneRecents -> PhoneRecentsScreen(nav)
        Route.PhoneContacts -> PhoneContactsScreen(nav)
        Route.PhoneVoicemail -> PhoneVoicemailScreen(nav)
        Route.PhoneSearch -> PhoneSearchScreen(nav)
        Route.PhoneDialpad -> PhoneDialpadScreen(nav)
        Route.PhoneIncoming -> PhoneIncomingScreen(nav)
        Route.PhoneInCall -> PhoneInCallScreen(nav)
        Route.PhoneVideoCall -> PhoneVideoCallScreen(nav)
        Route.PhoneCallDetails -> PhoneCallDetailsScreen(nav)
        Route.PhoneContactDetails -> PhoneContactDetailsScreen(nav)
        Route.PhoneEditContact -> PhoneEditContactScreen(nav)
        Route.PhoneNewContact -> PhoneNewContactScreen(nav)
        Route.PhoneSettings -> PhoneSettingsScreen(nav)
        Route.PhoneDisplayOptions -> PhoneDisplayOptionsScreen(nav)
        Route.PhoneQuickResponses -> PhoneQuickResponsesScreen(nav)
        Route.PhoneBlockedNumbers -> PhoneBlockedNumbersScreen(nav)
    }
}
