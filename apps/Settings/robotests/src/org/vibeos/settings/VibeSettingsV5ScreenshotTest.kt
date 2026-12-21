/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import kotlin.math.abs

/**
 * Captures all 28 VibeOS v5 Settings mockup screens through the production `RamsSettingsLib`
 * composables at reference phone resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3)
 * for offline pixelmatch scoring against `design/mockups/<Name>.dc.html`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class VibeSettingsV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun mockupFixtureState(): SettingsUiState = SettingsUiState(
        silenceOn = false,
        flightModeOn = false,
        account = AccountBannerState(
            initial = "Y",
            title = "Your account",
            subtitle = "you@example.com · backup on",
        ),
        display = DisplayState(
            brightnessPercent = 70,
            autoBrightness = true,
            screenOffChoice = 1,
            fontSizePercent = 40,
            displaySizePercent = 50,
            darkThemeOn = true,
            darkThemeSubtitle = "Always on for this OS",
            darkThemeEnabled = true,
            nightLightOn = false,
            lockScreenSummary = "Show all content",
            tapToCheckOn = true,
            liftToCheckOn = true,
            autoRotateOn = false,
            smoothDisplayOn = true,
            boldTextOn = false,
            highContrastTextOn = false,
            outlineButtonsOn = true,
            showOutlineButtonsRow = true,
            showAutoBrightness = true,
            showDisplayWhiteBalance = false,
        ),
        sound = SoundState(
            mediaPercent = 60,
            callPercent = 70,
            ringingPercent = 80,
            alarmsPercent = 75,
            vibrateOn = true,
            touchFeedbackOn = true,
            dialPadTonesOn = true,
            screenLockSoundOn = false,
            chargingSoundsOn = true,
            keySoundsOn = false,
            phoneRingtoneName = "Chime",
            notificationSoundName = "Note",
            alarmSoundName = "Morning",
        ),
        keyboard = KeyboardUiState(
            englishOn = true,
            greekOn = true,
            wordSuggestionsOn = true,
            clipboardHistoryOn = false,
            numberRowOn = false,
            emojiInSymbolsOn = true,
            keyPopupOn = true,
            soundOnKeypressOn = false,
            hapticOnKeypressOn = true,
            keyboardHeightLabel = "Normal",
            autoCorrectionOn = true,
            autoCapitalizationOn = true,
            doubleSpacePeriodOn = true,
            greekAccentKeyOn = true,
            glideTypingOn = true,
            showClipboardHistoryRow = false,
            showExtendedMockupRows = true,
        ),
        lock = LockState(
            pinSummary = "PIN",
        ),
        about = AboutState(
            deviceName = "My phone",
            modelName = "Prototype",
            osVersion = "5.1",
            phoneNumber = "+1 555 0100",
            androidVersion = "17",
            securityPatch = "December 1, 2026",
            buildNumber = "CREAM.5.1.261218",
            ipAddress = "192.168.1.24",
            wifiMacAddress = "Randomized",
            uptime = "42:18:07",
            totalStorageGb = 128,
            emergencySummary = "Mom · medical info",
            showProductionRows = false,
            canErasePhone = true,
        ),
        internet = InternetState(
            wifiEnabled = true,
            connectedSsid = "Home",
            wifiNetworks = listOf(
                WifiNetworkEntry("Home", secured = true, connected = true, saved = true, levelDbm = -45),
                WifiNetworkEntry("Studio", secured = true, connected = false, saved = false, levelDbm = -60),
                WifiNetworkEntry("Café Guest", secured = false, connected = false, saved = false, levelDbm = -72),
                WifiNetworkEntry("Neighbor 5G", secured = true, connected = false, saved = false, levelDbm = -84),
                WifiNetworkEntry("Library", secured = false, connected = false, saved = false, levelDbm = -86),
            ),
            savedNetworkCount = 6,
            mobileDataEnabled = true,
            simSummary = "Carrier · 5G",
            carrierDetail = "Connected · 5G",
            hotspotSummary = "Off",
            dataSaverSummary = "Off",
            vpnSummary = "None",
            privateDnsSummary = "Automatic",
            adaptiveConnectivitySummary = "Extends battery life by managing connections",
            showProductionMobileRows = false,
        ),
        bluetooth = BluetoothState(
            enabled = true,
            nfcEnabled = true,
            hasNfcHardware = true,
            pairedDevices = listOf(
                BluetoothDeviceEntry(
                    "00:01",
                    "Studio Buds",
                    paired = true,
                    connected = true,
                    subtitle = "Connected · 72% battery",
                    kind = BluetoothDeviceEntry.DeviceKind.HEADPHONES,
                ),
                BluetoothDeviceEntry(
                    "00:02",
                    "Watch",
                    paired = true,
                    connected = false,
                    subtitle = "Not connected",
                    kind = BluetoothDeviceEntry.DeviceKind.WATCH,
                ),
                BluetoothDeviceEntry(
                    "00:03",
                    "Car audio",
                    paired = true,
                    connected = false,
                    subtitle = "Not connected",
                    kind = BluetoothDeviceEntry.DeviceKind.CAR,
                ),
            ),
            castSummary = "Not connected",
            printingSummary = "1 print service on",
            quickShareSummary = "Contacts only",
        ),
        apps = AppsState(
            recentApps = listOf(
                AppEntry("org.vibeos.messages", "Messages", "2 minutes ago"),
                AppEntry("org.vibeos.phone", "Phone", "5 minutes ago"),
                AppEntry("org.vibeos.calendar", "Calendar", "1 hour ago"),
                AppEntry("org.vibeos.clock", "Clock", "Today"),
            ),
            totalInstalledCount = 42,
            defaultAppsSummary = "Phone, messages, browser",
            screenTimeSummary = "2 h 14 min today",
            unusedAppsSummary = "3 unused apps",
            specialAccessSummary = "4 apps can use unrestricted data",
        ),
        notifications = NotificationsState(
            appNotificationCountSummary = "On for 38 apps",
            conversationsSummary = "Mom is a priority conversation",
            bubblesSummary = "On",
            lockScreenSummary = "Show all",
            sensitiveOnLockScreen = false,
            allowSnoozing = true,
            notificationDot = true,
            hideSilentInStatusBar = false,
            flashNotifications = false,
            dndPeopleSummary = "Starred contacts and repeat callers can call",
            dndAppsSummary = "Clock and Calendar can interrupt",
            dndAlarmsSummary = "Alarms, media",
            dndSchedulesSummary = "Sleeping · 10:30 PM – 6:30 AM",
            dndDurationSummary = "Until you turn off",
            dndDisplayOptionsSummary = "No sound from notifications",
            appList = listOf(
                AppEntry("a0", "Messages", "Mom, Jonas, Maya", notificationsEnabled = true),
                AppEntry("a1", "Phone", "Calls and voicemail", notificationsEnabled = true),
                AppEntry("a2", "Mail", "Inbox", notificationsEnabled = true),
                AppEntry("a3", "Calendar", "Event reminders", notificationsEnabled = true),
                AppEntry("a4", "Clock", "Alarms and timers", notificationsEnabled = true),
                AppEntry("a5", "Music", "Now playing", notificationsEnabled = false),
                AppEntry("a6", "Photos", "Memories", notificationsEnabled = false),
                AppEntry("a7", "Podcasts", "New episodes", notificationsEnabled = true),
                AppEntry("a8", "Files", "Downloads", notificationsEnabled = false),
                AppEntry("a9", "Notes", "Reminders", notificationsEnabled = false),
            ),
        ),
        battery = BatteryState(
            percent = 82,
            charging = false,
            caption = "About 1 day left · until about 7 PM tomorrow",
            usageSummary = "Since last full charge: Messages 18%, Phone 11%",
            usageCaption = "Since last full charge at 7:40 AM · 9 hours ago",
            batterySaverOn = false,
            adaptiveBatteryOn = true,
            showPercentageInStatusBar = true,
            adaptiveChargingOn = true,
            adaptiveChargingSubtitle = "Finish charging just before you wake up",
            showAdaptiveChargingRow = true,
            usageEntries = listOf(
                BatteryUsageEntry("Messages", 18),
                BatteryUsageEntry("Phone", 11),
                BatteryUsageEntry("Display", 9),
                BatteryUsageEntry("Music", 7),
                BatteryUsageEntry("Calendar", 5),
                BatteryUsageEntry("Mail", 4),
                BatteryUsageEntry("Clock", 2),
                BatteryUsageEntry("System", 6),
            ),
        ),
        storage = StorageState(
            usedGb = 64,
            totalGb = 128,
            freeGb = 64,
            usedPercent = 50,
            categories = listOf(
                StorageCategoryEntry("Apps", 28, 1.00f),
                StorageCategoryEntry("Images", 14, 0.86f),
                StorageCategoryEntry("Videos", 9, 0.72f),
                StorageCategoryEntry("Audio", 3, 0.58f),
                StorageCategoryEntry("Documents and other", 6, 0.44f),
                StorageCategoryEntry("System", 4, 0.30f),
            ),
            trashSummary = "1.2 GB · deleted after 30 days",
            freeUpSpaceSummary = "Remove downloads, duplicates and unused apps",
            storageManagerOn = false,
        ),
        security = SecurityState(
            summaryTitle = "All clear",
            summaryCaption = "Last checked today at 2:40 PM",
            deviceUnlockSummary = "PIN and fingerprint",
            findMyDeviceSummary = "On",
            appSecuritySummary = "Apps scanned today",
            systemUpdatesSummary = "December 1, 2026",
            cameraAccessOn = true,
            micAccessOn = true,
            showSensorPrivacyToggles = true,
            showClipboardAccessOn = true,
            showPasswordsOn = false,
        ),
        location = LocationState(
            enabled = true,
            recentSummary = "On · 6 apps have access",
            recentApps = listOf(
                "Maps" to "5 minutes ago",
                "Weather" to "1 hour ago",
                "Camera" to "Yesterday",
            ),
            permissionsSummary = "6 of 30 apps have access",
            servicesSummary = "Wi-Fi and Bluetooth scanning",
        ),
        safety = SafetyState(
            emergencySosSummary = "Press the power button 5 times",
            medicalInfoSummary = "Allergies, medications, blood type",
            emergencyContactsSummary = "Mom",
            emergencyLocationOn = true,
            showEmergencyLocationRow = true,
            crisisAlertsOn = true,
            showCrisisAlertsRow = true,
            wirelessAlertsSummary = "Extreme threats, AMBER alerts",
            crashDetectionOn = false,
            showCrashDetectionRow = true,
            safetyCheckSummary = "Check in with contacts while out",
        ),
        passwords = PasswordsState(
            passwordManagerSummary = "42 saved passwords and passkeys",
            autofillServiceName = "Password manager",
            accounts = listOf(
                "Personal" to "you@example.com",
                "Work" to "you@work.example.com",
            ),
            autoSyncOn = true,
        ),
        wellbeing = WellbeingState(
            screenTimeValue = "2 h 14 min",
            screenTimeCaption = "Screen time today · 46 unlocks",
            week = listOf(
                WellbeingDayEntry("S", 62),
                WellbeingDayEntry("M", 76),
                WellbeingDayEntry("T", 53),
                WellbeingDayEntry("W", 88),
                WellbeingDayEntry("T", 65, today = true),
                WellbeingDayEntry("F", null),
                WellbeingDayEntry("S", null),
            ),
            bedtimeSummary = "On · 10:30 PM – 6:30 AM",
            showIconInAppList = false,
            showGmsWellbeingRows = true,
        ),
        accessibility = AccessibilityState(
            talkBackSummary = "Off",
            selectToSpeakSummary = "Off",
            switchAccessSummary = "Off",
            removeAnimationsOn = false,
            powerEndsCallOn = false,
            liveCaptionOn = false,
            showLiveCaptionRow = true,
            hearingAidsSummary = "None paired",
            audioAdjustmentSummary = "Mono off",
        ),
        wallpaper = WallpaperState(
            wallpaperSummary = "Solid black",
            selectedSwatchIndex = 0,
            themedIconsOn = true,
            appGridSummary = "4 × 4",
            lockClockSummary = "Large, thin",
            lockShortcutsSummary = "Torch and camera",
            swipeUnlockOn = true,
            showConfigurableStyleRows = true,
        ),
        gestures = GesturesState(
            flipToSilenceOn = true,
            showFlipToSilenceRow = true,
            liftToCheckOn = true,
            tapToCheckOn = true,
            quickCameraOn = true,
            oneHandedModeOn = false,
            quickTapOn = false,
            showQuickTapRow = true,
            navigationModeLabel = "Gestures",
            powerButtonHoldLabel = "Power menu",
        ),
        languages = LanguagesState(
            systemLanguages = listOf(
                LanguageEntry("English", "United States"),
                LanguageEntry("Ελληνικά", "Ελλάδα"),
            ),
            voiceInputSummary = "English (US)",
            ttsSummary = "Rate 1.0",
            temperatureUnit = "Fahrenheit",
            firstDayOfWeek = "Sunday",
            numbersFormat = "1,234.56",
        ),
        dateTime = DateTimeState(
            autoTimeOn = true,
            autoTimeZoneOn = true,
            timeZoneSubtitle = "GMT−08:00 Pacific Standard Time",
            timeZoneCity = "Los Angeles",
            localeDefaultOn = true,
            use24HourOn = false,
        ),
        system = SystemState(
            backupSummary = "On",
            multipleUsersSummary = "Signed in as you",
            systemUpdateSummary = "Up to date",
        ),
        showHardwareRow = false,
        showMoreSettingsRow = false,
        mainSubtitlesOverride = mapOf(
            "network" to "Wi-Fi, mobile, data saver, hotspot",
            "connected" to "Bluetooth, pairing",
            "apps" to "Recent apps, default apps",
            "notifications" to "Notification history, conversations",
            "battery" to "82% · about 1 day left",
            "storage" to "50% used · 64 GB free",
            "sound" to "Volume, haptics, Do Not Disturb",
            "display" to "Brightness, dark theme, font size",
            "wallpaper" to "Colors, themed icons, app grid",
            "accessibility" to "Display, interaction, audio",
            "security" to "Device unlock, app security, permissions",
            "location" to "On · 6 apps have access",
            "safety" to "Emergency SOS, medical info, alerts",
            "passwords" to "Saved passwords, autofill, accounts",
            "wellbeing" to "Screen time, app timers, bedtime",
            "system" to "Languages, keyboard, gestures, time, backup",
            "about" to "Prototype",
        ),
    )

    @Test
    fun captureAllTwentyEightV5SettingsScreens() {
        val f = mockupFixtureState()
        val quickState = f.copy(
            sound = f.sound.copy(mediaPercent = 45),
            bluetooth = f.bluetooth.copy(pairedDevices = emptyList()),
        )

        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "Settings" to { SettingsQuickScreen(state = quickState) },
            "SetMain" to { SetMainScreen(state = f) },
            "SetNetwork" to { SetNetworkScreen(state = f.internet, flightModeOn = f.flightModeOn) },
            "SetWifi" to { SetWifiScreen(state = f.internet) },
            "SetConnected" to { SetConnectedScreen(state = f.bluetooth) },
            "SetDisplay" to { SetDisplayScreen(state = f.display) },
            "SetDisplayText" to { SetDisplayTextScreen(state = f.display) },
            "SetWallpaper" to { SetWallpaperScreen(state = f.wallpaper) },
            "SetSound" to { SetSoundScreen(state = f.sound, dndOn = f.silenceOn) },
            "SetDND" to { SetDNDScreen(dndOn = f.silenceOn, state = f.notifications) },
            "SetNotifications" to { SetNotificationsScreen(state = f.notifications, dndOn = f.silenceOn) },
            "SetAppNotifications" to { SetAppNotificationsScreen(state = f.notifications) },
            "SetApps" to { SetAppsScreen(state = f.apps) },
            "SetBattery" to { SetBatteryScreen(state = f.battery) },
            "SetBatteryUsage" to { SetBatteryUsageScreen(state = f.battery) },
            "SetStorage" to { SetStorageScreen(state = f.storage) },
            "SetSecurity" to { SetSecurityScreen(state = f.security) },
            "SetPasswords" to { SetPasswordsScreen(state = f.passwords) },
            "SetSafety" to { SetSafetyScreen(state = f.safety) },
            "SetLocation" to { SetLocationScreen(state = f.location) },
            "SetAccessibility" to { SetAccessibilityScreen(state = f.accessibility) },
            "SetWellbeing" to { SetWellbeingScreen(state = f.wellbeing, dndOn = f.silenceOn) },
            "SetGestures" to { SetGesturesScreen(state = f.gestures) },
            "SetLanguages" to { SetLanguagesScreen(state = f.languages) },
            "SetKeyboard" to { SetKeyboardScreen(state = f.keyboard) },
            "SetDateTime" to { SetDateTimeScreen(state = f.dateTime) },
            "SetSystem" to {
                SetSystemScreen(
                    languagesSubtitle = "English, Ελληνικά",
                    keyboardSubtitle = "English, Greek",
                    dateTimeSubtitle = f.dateTime.timeZoneSubtitle,
                    system = f.system,
                    canErasePhone = true,
                )
            },
            "SetAbout" to { SetAboutScreen(state = f.about) },
        )

        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter != null) {
            screens.filter { (name, _) -> name in filter }
        } else {
            screens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(selected.size, captured)
    }

    @Test
    fun setMainSearchPillStaysPinnedAndOpaqueOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val f = mockupFixtureState()
        screenshotRule.composeRule.mainClock.autoAdvance = false

        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                SetMainScreen(state = f, scrollState = ScrollState(initial = 0))
            }
        }
        val pillBefore = screenshotRule.composeRule.onNodeWithText("Search settings").fetchSemanticsNode().boundsInRoot
        val accountBefore = screenshotRule.composeRule.onNodeWithText("Your account").fetchSemanticsNode().boundsInRoot
        try {
            // Pill sits at headerHeight (104 dp = 312 px, 16 dp below title row) with undimmed outline.
            assertEquals("Search settings pill top must match headerHeight (104 dp)", 312f, pillBefore.top, 1.5f)
            val cx = ((pillBefore.left + pillBefore.right) / 2f).toInt()
            val topSum = brightestRgbSum(bmpTop, cx, pillBefore.top.toInt(), pillBefore.top.toInt() + 8)
            val botSum = brightestRgbSum(bmpTop, cx, pillBefore.bottom.toInt() - 8, pillBefore.bottom.toInt())
            assertTrue("Search settings pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Search settings pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        // Scroll so list rows pass directly behind the pinned "Search settings" pill.
        val bmpScrolled = screenshotRule.captureScreen(name = "SetMainScrolled") {
            VibeTheme {
                SetMainScreen(state = f, scrollState = ScrollState(initial = 520))
            }
        }
        try {
            val pillAfter = screenshotRule.composeRule.onNodeWithText("Search settings").fetchSemanticsNode().boundsInRoot
            val accountAfter = screenshotRule.composeRule.onNodeWithText("Your account").fetchSemanticsNode().boundsInRoot
            assertEquals(pillBefore.top, pillAfter.top, 0.5f)
            assertEquals(pillBefore.bottom, pillAfter.bottom, 0.5f)
            assertTrue("Settings list must scroll upward under search pill", accountAfter.top < accountBefore.top - 400f)

            // Sample right-hand interior of the 52 dp pill (y = 104..156 dp = 312..468 px; centerY = 390 px).
            val interiorX = 960
            val interiorY = ((pillAfter.top + pillAfter.bottom) / 2f).toInt()
            assertEquals(
                "Pinned Search settings pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(interiorX, interiorY),
            )
        } finally {
            bmpScrolled.recycle()
        }

        // SettingsSearchScreen also pins its search bar at headerHeight (104 dp) with undimmed outline.
        val bmpSearchTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                SettingsSearchScreen(showHardware = true, scrollState = ScrollState(initial = 0))
            }
        }
        val searchFieldBefore = screenshotRule.composeRule
            .onNodeWithContentDescription("Search settings")
            .fetchSemanticsNode().boundsInRoot
        val firstRowBefore = screenshotRule.composeRule
            .onNodeWithText("Network and internet")
            .fetchSemanticsNode().boundsInRoot
        try {
            val topSum = brightestRgbSum(bmpSearchTop, 636, 312, 320)
            val botSum = brightestRgbSum(bmpSearchTop, 636, 448, 456)
            assertTrue("SettingsSearch pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("SettingsSearch pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpSearchTop.recycle()
        }

        val bmpSearchScrolled = screenshotRule.captureScreen(name = "SettingsSearchScrolled") {
            VibeTheme {
                SettingsSearchScreen(showHardware = true, scrollState = ScrollState(initial = 480))
            }
        }
        try {
            val searchFieldAfter = screenshotRule.composeRule
                .onNodeWithContentDescription("Search settings")
                .fetchSemanticsNode().boundsInRoot
            val firstRowAfter = screenshotRule.composeRule
                .onNodeWithText("Network and internet")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(searchFieldBefore.top, searchFieldAfter.top, 0.5f)
            assertTrue("SettingsSearch list must scroll upward", firstRowAfter.top < firstRowBefore.top - 400f)
            assertEquals(
                "Pinned SettingsSearch pill interior must be opaque black",
                Color.BLACK,
                bmpSearchScrolled.getPixel(920, 384),
            )
        } finally {
            bmpSearchScrolled.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }

    @Test
    fun captureAllNotificationSubpagesV5() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val appDetail = AppNotificationDetailState(
            packageName = "org.vibeos.messages",
            uid = 10123,
            appLabel = "Messages",
            notificationsEnabled = true,
            canToggleApp = true,
            channelGroups = listOf(
                NotificationChannelGroupUi(
                    id = "messages_group",
                    name = "Incoming messages",
                    blocked = false,
                    canToggleGroup = true,
                    channels = listOf(
                        NotificationChannelItemUi(
                            id = "default_msg",
                            name = "Default messages",
                            description = "New SMS and MMS messages",
                            importance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                            enabled = true,
                            canToggle = true,
                            alerting = true,
                            highlighted = true,
                        ),
                        NotificationChannelItemUi(
                            id = "group_msg",
                            name = "Group chats",
                            importance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
                            enabled = true,
                            canToggle = true,
                            alerting = true,
                        ),
                    ),
                ),
                NotificationChannelGroupUi(
                    id = null,
                    name = "Other",
                    channels = listOf(
                        NotificationChannelItemUi(
                            id = "bg_sync",
                            name = "Background sync",
                            importance = NotificationSettingsLogic.IMPORTANCE_LOW,
                            enabled = true,
                            canToggle = true,
                            alerting = false,
                        ),
                    ),
                ),
            ),
            totalChannelCount = 4,
            conversations = listOf(
                ConversationEntryUi(
                    packageName = "org.vibeos.messages",
                    uid = 10123,
                    appLabel = "Messages",
                    channelId = "default_msg:mom",
                    parentChannelId = "default_msg",
                    conversationId = "mom",
                    title = "Mom",
                    subtitle = "Messages · Default messages",
                    isPriority = true,
                ),
            ),
            showAppBadgeRow = true,
            appShowBadge = true,
            showAppBubblesRow = true,
            appBubbleSummary = "Selected conversations can bubble",
            hasAdditionalSettingsInApp = true,
            highlightChannelId = "default_msg",
        )

        val channelDetail = ChannelNotificationState(
            packageName = "org.vibeos.messages",
            uid = 10123,
            appLabel = "Messages",
            channelId = "default_msg",
            channelName = "Default messages",
            description = "New SMS and MMS messages",
            groupName = "Incoming messages",
            importance = NotificationSettingsLogic.IMPORTANCE_HIGH,
            enabled = true,
            canToggle = true,
            configurable = true,
            soundTitle = "Note",
            vibrationOn = true,
            effectiveVisibility = NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE,
            globalVisibility = NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE,
            visibilityOptions = NotificationSettingsLogic.availableChannelVisibilities(
                showNotifications = true,
                allowPrivate = true,
            ),
            showBadge = true,
            bypassDnd = false,
            visibility = NotificationSettingsLogic.channelControlVisibility(
                appBanned = false,
                groupBlocked = false,
                importance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                isDefaultChannel = false,
                isConversation = false,
                isDemotedConversation = false,
                hasVibrator = true,
                globalBadgingOn = true,
                appShowBadge = true,
                hasNotificationLed = false,
                ledPulseOn = false,
                lockScreenSecure = true,
                bubblesGloballyEnabled = true,
                appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED,
            ),
        )

        val convoChannelDetail = channelDetail.copy(
            channelId = "default_msg:mom",
            channelName = "Mom",
            conversationId = "mom",
            conversationTitle = "Mom",
            parentChannelName = "Default messages",
            isConversation = true,
            isImportantConversation = true,
            allowBubbles = true,
            showBubbleAppLink = true,
            visibility = NotificationSettingsLogic.channelControlVisibility(
                appBanned = false,
                groupBlocked = false,
                importance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                isDefaultChannel = false,
                isConversation = true,
                isDemotedConversation = false,
                hasVibrator = true,
                globalBadgingOn = true,
                appShowBadge = true,
                hasNotificationLed = false,
                ledPulseOn = false,
                lockScreenSecure = true,
                bubblesGloballyEnabled = true,
                appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED,
            ),
        )

        val historyState = NotificationHistoryState(
            enabled = true,
            snoozed = listOf(
                NotificationHistoryItemUi(
                    key = "s1",
                    packageName = "org.vibeos.calendar",
                    uid = 10124,
                    appLabel = "Calendar",
                    title = "Design review",
                    text = "Starts in 15 minutes",
                    postedTimeMs = 1_000L,
                    relativeTime = "10m ago",
                    channelId = "events",
                    isSnoozed = true,
                ),
            ),
            recentlyDismissed = listOf(
                NotificationHistoryItemUi(
                    key = "d1",
                    packageName = "org.vibeos.messages",
                    uid = 10123,
                    appLabel = "Messages",
                    title = "Mom",
                    text = "Dinner at 7?",
                    postedTimeMs = 2_000L,
                    relativeTime = "18m ago",
                    channelId = "default_msg",
                    conversationId = "mom",
                    isDismissed = true,
                ),
            ),
            last24HoursByApp = listOf(
                NotificationHistoryAppGroupUi(
                    packageName = "org.vibeos.mail",
                    uid = 10125,
                    appLabel = "Mail",
                    items = listOf(
                        NotificationHistoryItemUi(
                            key = "h1",
                            packageName = "org.vibeos.mail",
                            uid = 10125,
                            appLabel = "Mail",
                            title = "Release 34 notes",
                            text = "Notification settings summary",
                            postedTimeMs = 3_000L,
                            relativeTime = "2h ago",
                            channelId = "inbox",
                        ),
                    ),
                ),
            ),
        )

        val conversationsState = ConversationsState(
            priority = listOf(
                ConversationEntryUi(
                    packageName = "org.vibeos.messages",
                    uid = 10123,
                    appLabel = "Messages",
                    channelId = "default_msg:mom",
                    parentChannelId = "default_msg",
                    conversationId = "mom",
                    title = "Mom",
                    subtitle = "Messages · Default messages",
                    isPriority = true,
                ),
            ),
            modified = listOf(
                ConversationEntryUi(
                    packageName = "org.vibeos.messages",
                    uid = 10123,
                    appLabel = "Messages",
                    channelId = "default_msg:jonas",
                    parentChannelId = "default_msg",
                    conversationId = "jonas",
                    title = "Jonas",
                    subtitle = "Messages · Default messages",
                    isPriority = false,
                ),
            ),
            recent = listOf(
                ConversationEntryUi(
                    packageName = "org.vibeos.messages",
                    uid = 10123,
                    appLabel = "Messages",
                    channelId = "default_msg",
                    parentChannelId = "default_msg",
                    conversationId = "maya",
                    title = "Maya",
                    subtitle = "Messages · Default messages",
                    isRecent = true,
                    canRemoveRecent = true,
                ),
            ),
            canClearRecent = true,
        )

        val bubblesState = BubblesState(
            supported = true,
            globallyEnabled = true,
            apps = listOf(
                BubbleAppItemUi(
                    packageName = "org.vibeos.messages",
                    uid = 10123,
                    label = "Messages",
                    preference = NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED,
                    summary = "Selected conversations can bubble",
                ),
                BubbleAppItemUi(
                    packageName = "org.vibeos.mail",
                    uid = 10125,
                    label = "Mail",
                    preference = NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE,
                    summary = "Nothing can bubble",
                ),
            ),
        )

        val appBubblesState = AppBubblesState(
            packageName = "org.vibeos.messages",
            uid = 10123,
            appLabel = "Messages",
            globallyEnabled = true,
            preference = NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED,
            showSelectedOption = true,
            exceptionConversations = conversationsState.priority,
        )

        val lockScreenState = LockScreenNotificationsState(
            showNotifications = true,
            canToggleShowNotifications = true,
            showSilent = false,
            showSensitive = true,
            canToggleShowSensitive = true,
            lockScreenSecure = true,
            sensitiveRestrictedByAdmin = false,
            showSeenNotifications = true,
            showSeenRowVisible = true,
        )

        val notifPages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "SetAppNotificationDetail" to { SetAppNotificationDetailScreen(state = appDetail) },
            "SetChannelNotification" to { SetChannelNotificationScreen(state = channelDetail) },
            "SetConversationChannel" to { SetChannelNotificationScreen(state = convoChannelDetail) },
            "SetNotificationHistory" to { SetNotificationHistoryScreen(state = historyState) },
            "SetConversations" to { SetConversationsScreen(state = conversationsState) },
            "SetBubbles" to { SetBubblesScreen(state = bubblesState) },
            "SetAppBubbles" to { SetAppBubblesScreen(state = appBubblesState) },
            "SetLockScreenNotifications" to { SetLockScreenNotificationsScreen(state = lockScreenState) },
        )

        for ((name, content) in notifPages) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            assertEquals(Color.BLACK, bmp.getPixel(12, 1400))
            bmp.recycle()
        }
    }

    @Test
    fun captureAllDndSubpagesV5() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val policy = DndPolicyState(
            dndOn = true,
            callSenders = DndSettingsLogic.SENDERS_STARRED,
            repeatCallersAllowed = true,
            repeatCallersThresholdMinutes = 15,
            messageSenders = DndSettingsLogic.SENDERS_CONTACTS,
            conversationSenders = DndSettingsLogic.CONVO_IMPORTANT,
            allowPriorityChannels = true,
            alarmsAllowed = true,
            mediaAllowed = true,
            touchSoundsAllowed = false,
            remindersAllowed = false,
            eventsAllowed = true,
            suppressedVisualEffects = DndSettingsLogic.SUPPRESSED_PEEK or DndSettingsLogic.SUPPRESSED_BADGE,
            hasNotificationLed = false,
            durationMinutes = 60,
        )
        val appsState = DndAppsState(
            allowPriorityChannels = true,
            bypassingApps = listOf(
                DndBypassAppUi("org.vibeos.clock", 10110, "Clock", 2, 2, allChannelsBypass = true),
                DndBypassAppUi("org.vibeos.calendar", 10111, "Calendar", 1, 3, allChannelsBypass = false),
            ),
            addableApps = listOf(
                DndBypassAppUi("org.vibeos.messages", 10112, "Messages", 0, 2, allChannelsBypass = false),
            ),
        )
        val appChannels = DndAppBypassDetailState(
            packageName = "org.vibeos.calendar",
            uid = 10111,
            appLabel = "Calendar",
            allowPriorityChannels = true,
            channels = listOf(
                DndBypassChannelUi("events", "Event reminders", "Reminders", bypassDnd = true),
                DndBypassChannelUi("invites", "Invitations", "Reminders", bypassDnd = false),
            ),
        )
        val scheduleItem = DndScheduleItemUi(
            id = "sched-sleep",
            name = "Sleeping",
            enabled = true,
            active = false,
            triggerDescription = "Sun–Thu · 10:30 PM – 6:30 AM",
            isTimeSchedule = true,
            days = DndSettingsLogic.WEEKDAYS_SUN_THU,
            startHour = 22,
            startMinute = 30,
            endHour = 6,
            endMinute = 30,
            exitAtAlarm = true,
        )
        val schedulesState = DndSchedulesState(
            schedules = listOf(scheduleItem),
            use24Hour = false,
        )

        val dndPages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "SetDndPeople" to { SetDndPeopleScreen(state = policy) },
            "SetDndApps" to { SetDndAppsScreen(state = appsState) },
            "SetDndAppChannels" to { SetDndAppChannelsScreen(state = appChannels) },
            "SetDndAlarms" to { SetDndAlarmsScreen(state = policy) },
            "SetDndDisplayOptions" to { SetDndDisplayOptionsScreen(state = policy) },
            "SetDndDuration" to { SetDndDurationScreen(durationMinutes = 60) },
            "SetDndSchedules" to { SetDndSchedulesScreen(state = schedulesState) },
            "SetDndScheduleDetail" to {
                SetDndScheduleDetailScreen(schedule = scheduleItem, use24Hour = false)
            },
            "SetDndErrorBanner" to {
                SettingsActionErrorHost(
                    errorMessage = "Couldn’t change Do Not Disturb: does not have STATUS_BAR_SERVICE",
                    onDismiss = {},
                ) {
                    SetDNDScreen(dndOn = false, state = mockupFixtureState().notifications)
                }
            },
        )

        for ((name, content) in dndPages) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            assertEquals(Color.BLACK, bmp.getPixel(12, 1400))
            bmp.recycle()
        }
    }
}
