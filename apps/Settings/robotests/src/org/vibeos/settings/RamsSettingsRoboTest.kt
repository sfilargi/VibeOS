/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.keyboard.InputPolicy
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class RamsSettingsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun allSevenStorybookScreensMatchGoldens() {
        val mainGoldenState = SettingsUiState(
            silenceOn = true,
            flightModeOn = false,
            display = DisplayState(
                brightnessPercent = 65,
                autoBrightness = false,
                screenOffChoice = 1,
                textSizeChoice = 0,
                showAutoBrightness = false,
                showOplusColorControls = false,
            ),
            sound = SoundState(
                ringingPercent = 50,
                mediaPercent = 33,
                alarmsPercent = 70,
                vibrateOn = true,
                keySoundsOn = false,
            ),
            keyboard = KeyboardUiState(
                englishOn = true,
                greekOn = true,
                wordSuggestionsOn = true,
                clipboardHistoryOn = false,
            ),
            lock = LockState(
                lockAfterChoice = 0,
                pinSummary = "4 digits",
                hasFingerprintHardware = false,
                fingerprintEnrolledCount = 0,
                showFingerprintRow = false,
                showPasswordsAndPasskeysRow = false,
            ),
            about = AboutState(
                deviceName = "Studio phone",
                phoneNumber = "+44 7700 900123",
                softwareVersion = "RamsOS 1.0, 1 December 2026",
                aboutRowSummary = "RamsOS 1.0",
                storageSummary = "87 GB free of 128 GB",
                batterySummary = "100%, charging",
                showProductionRows = false,
            ),
            internet = InternetState(
                wifiEnabled = true,
                connectedSsid = null,
            ),
            bluetooth = BluetoothState(enabled = true),
            showHardwareRow = false,
            showMoreSettingsRow = false,
        )

        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-main",
            expectedContent = StorybookScreens.getValue("settings-main"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsMainContent(state = mainGoldenState, scrollable = false)
                }
            },
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-display",
            expectedContent = StorybookScreens.getValue("settings-display"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsDisplayContent(state = mainGoldenState.display, scrollable = false)
                }
            },
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-sound",
            expectedContent = StorybookScreens.getValue("settings-sound"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsSoundContent(state = mainGoldenState.sound)
                }
            },
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-keyboard",
            expectedContent = StorybookScreens.getValue("settings-keyboard"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsKeyboardContent(state = mainGoldenState.keyboard)
                }
            },
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-lock",
            expectedContent = StorybookScreens.getValue("settings-lock"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsLockContent(state = mainGoldenState.lock)
                }
            },
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-about",
            expectedContent = StorybookScreens.getValue("settings-about"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsAboutContent(state = mainGoldenState.about, scrollable = false)
                }
            },
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "settings-erase",
            expectedContent = StorybookScreens.getValue("settings-erase"),
            actualContent = {
                MockScreen(status = "20:10") {
                    SettingsEraseContent()
                }
            },
        )
    }

    @Test
    fun productionAndNativeSubpagesRenderPaperAndHandleInteractions() {
        var moreSettingsOpened = false
        val mainProdBmp = screenshotRule.captureScreen("settings-main-production") {
            MockScreen(status = "20:10") {
                SettingsMainContent(
                    state = SettingsUiState(
                        silenceOn = false,
                        flightModeOn = false,
                        internet = InternetState(wifiEnabled = true, connectedSsid = "Studio"),
                        bluetooth = BluetoothState(enabled = true),
                        showHardwareRow = true,
                        showMoreSettingsRow = true,
                    ),
                    onOpenMoreSettings = { moreSettingsOpened = true },
                )
            }
        }
        assertEquals(1272, mainProdBmp.width)
        assertEquals(2800, mainProdBmp.height)
        screenshotRule.composeRule.onNodeWithText("More settings")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(moreSettingsOpened)

        var autoBrightnessToggled: Boolean? = null
        var adaptiveToneToggled: Boolean? = null
        var colorTempOpened = false
        val displayBmp = screenshotRule.captureScreen("settings-display-production") {
            MockScreen(status = "20:10") {
                SettingsDisplayContent(
                    state = DisplayState(
                        brightnessPercent = 65,
                        autoBrightness = true,
                        adaptiveToneOn = true,
                        colorTemperatureSummary = "Paused while Adaptive tone is on",
                        screenOffChoice = 1,
                        textSizeChoice = 0,
                        showAutoBrightness = true,
                        showOplusColorControls = true,
                    ),
                    onAutoBrightnessToggle = { autoBrightnessToggled = it },
                    onAdaptiveToneToggle = { adaptiveToneToggled = it },
                    onOpenColorTemperature = { colorTempOpened = true },
                )
            }
        }
        assertEquals(1272, displayBmp.width)
        assertEquals(2800, displayBmp.height)
        // Center background pixel stays RamsOS Paper (#F2F2F0)
        assertEquals(0xFFF2F2F0.toInt(), displayBmp.getPixel(636, 2650))
        screenshotRule.composeRule.onNodeWithText("Auto-brightness").assertIsDisplayed().performClick()
        assertEquals(false, autoBrightnessToggled)
        screenshotRule.composeRule.onNodeWithText("Adaptive tone").assertIsDisplayed().performClick()
        assertEquals(false, adaptiveToneToggled)
        screenshotRule.composeRule.onNodeWithText("Screen color temperature").assertIsDisplayed().performClick()
        assertTrue(colorTempOpened)

        var passwordsOpened = false
        val lockBmp = screenshotRule.captureScreen("settings-lock-production") {
            MockScreen(status = "20:10") {
                SettingsLockContent(
                    state = LockState(
                        lockAfterChoice = 0,
                        pinSummary = "PIN or lock set",
                        hasFingerprintHardware = true,
                        fingerprintEnrolledCount = 2,
                        showFingerprintRow = true,
                        credentialProviderSummary = "stavfido2",
                        showPasswordsAndPasskeysRow = true,
                    ),
                    onPasswordsAndPasskeys = { passwordsOpened = true },
                )
            }
        }
        assertEquals(0xFFF2F2F0.toInt(), lockBmp.getPixel(636, 2500))
        screenshotRule.composeRule.onNodeWithText("Passwords and passkeys").assertIsDisplayed().performClick()
        assertTrue(passwordsOpened)

        val internetBmp = screenshotRule.captureScreen("settings-internet") {
            MockScreen(status = "20:10") {
                SettingsInternetContent(
                    state = InternetState(
                        wifiEnabled = true,
                        connectedSsid = "Studio",
                        wifiNetworks = listOf(
                            WifiNetworkEntry("Studio", secured = true, connected = true, saved = true, levelDbm = -48),
                            WifiNetworkEntry("Library", secured = true, connected = false, saved = false, levelDbm = -64),
                        ),
                        mobileDataEnabled = true,
                        simSummary = "O2 UK",
                        hasEsimManager = true,
                        hasEsimSwitch = true,
                    ),
                )
            }
        }
        assertEquals(0xFFF2F2F0.toInt(), internetBmp.getPixel(636, 2600))
        screenshotRule.composeRule.onNodeWithText("eSIM profiles").assertIsDisplayed()

        val bluetoothBmp = screenshotRule.captureScreen("settings-bluetooth") {
            MockScreen(status = "20:10") {
                SettingsBluetoothContent(
                    state = BluetoothState(
                        enabled = true,
                        pairedDevices = listOf(
                            BluetoothDeviceEntry("AA:BB:CC:DD:EE:01", "Braun LE01", paired = true, connected = true),
                        ),
                        availableDevices = listOf(
                            BluetoothDeviceEntry("AA:BB:CC:DD:EE:02", "Headphones", paired = false, connected = false),
                        ),
                    ),
                )
            }
        }
        assertEquals(0xFFF2F2F0.toInt(), bluetoothBmp.getPixel(636, 2500))
        screenshotRule.composeRule.onNodeWithText("Braun LE01").assertIsDisplayed()

        var chargeLimitToggled: Boolean? = null
        var plusKeyOpened = false
        val hwBmp = screenshotRule.captureScreen("settings-hardware-macan") {
            MockScreen(status = "20:10") {
                SettingsHardwareContent(
                    state = MacanHardwareState(
                        available = true,
                        hasCharging = true,
                        chargeLimitOn = true,
                        chargeLimitLevel = 80,
                        hasPlusKey = true,
                        plusKeySummary = "Sound and vibration",
                        hasTouch = true,
                        hasFingerprintPower = true,
                        hasHaptics = true,
                        hasAudio = true,
                        hasNfcSe = true,
                        nfcSeOptions = listOf("HCE", "Embedded SE"),
                        nfcActiveSe = "HCE",
                        hasEsimSwitch = true,
                    ),
                    onToggleChargeLimit = { chargeLimitToggled = it },
                    onOpenPlusKey = { plusKeyOpened = true },
                )
            }
        }
        assertEquals(0xFFF2F2F0.toInt(), hwBmp.getPixel(636, 2600))
        screenshotRule.composeRule.onNodeWithText("Charge limit (80%)").assertIsDisplayed().performClick()
        assertEquals(false, chargeLimitToggled)
        screenshotRule.composeRule.onNodeWithText("Plus key")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(plusKeyOpened)

        val licencesBmp = screenshotRule.captureScreen("settings-licences") {
            MockScreen(status = "20:10") {
                SettingsLicencesContent()
            }
        }
        assertEquals(0xFFF2F2F0.toInt(), licencesBmp.getPixel(636, 2500))
        screenshotRule.composeRule.onNodeWithText("Keyboard dictionaries").assertIsDisplayed()
    }

    @Test
    fun repositoryPersistsDisplaySoundKeyboardLockAndMacanHardwareKeys() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        shadowOf(ctx.getSystemService(UserManager::class.java)).setIsAdminUser(true)
        val repo = SettingsRepository(ctx)
        val cr = ctx.contentResolver

        repo.setAutoBrightness(true)
        assertEquals(
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, -1),
        )
        repo.setAutoBrightness(false)
        assertEquals(
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, -1),
        )

        // Adaptive tone writes the exact setting_enable_color_temperature_regulation key (default 1 when unset)
        assertTrue(repo.readState().display.adaptiveToneOn)
        repo.setAdaptiveTone(false)
        assertEquals(0, Settings.System.getInt(cr, OplusDisplayCctContract.SYS_ADAPTIVE_TONE, -1))
        assertFalse(repo.readState().display.adaptiveToneOn)
        repo.setAdaptiveTone(true)
        assertEquals(1, Settings.System.getInt(cr, OplusDisplayCctContract.SYS_ADAPTIVE_TONE, -1))
        assertTrue(repo.readState().display.adaptiveToneOn)

        repo.setScreenOffChoice(2) // 5 min
        assertEquals(300_000, Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, -1))

        repo.setTextSizeChoice(2) // Largest 1.30f
        assertEquals(1.30f, Settings.System.getFloat(cr, Settings.System.FONT_SCALE, 0f), 0.01f)

        repo.setVibrateOn(false)
        assertEquals(0, Settings.System.getInt(cr, Settings.System.VIBRATE_WHEN_RINGING, -1))
        repo.setKeySoundsOn(true)
        assertEquals(1, Settings.System.getInt(cr, Settings.System.SOUND_EFFECTS_ENABLED, -1))

        // Keyboard toggles sync via Settings.Secure and refuse disabling last language
        assertTrue(repo.setKeyboardLanguageEnabled("el", false))
        assertEquals("en", Settings.Secure.getString(cr, RamsKeyboardSettingsContract.SECURE_LANGUAGES))
        assertFalse(repo.setKeyboardLanguageEnabled("en", false))
        assertEquals("en", Settings.Secure.getString(cr, RamsKeyboardSettingsContract.SECURE_LANGUAGES))
        repo.setWordSuggestionsOn(false)
        assertEquals(0, Settings.Secure.getInt(cr, RamsKeyboardSettingsContract.SECURE_WORD_SUGGESTIONS, -1))
        repo.setClipboardHistoryOn(false)
        assertEquals(0, Settings.Secure.getInt(cr, RamsKeyboardSettingsContract.SECURE_CLIPBOARD_HISTORY, -1))

        repo.setLockAfterChoice(1) // 1 min
        assertEquals(60_000, Settings.Secure.getInt(cr, Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT, -1))

        // Macan hardware keys match companion apps verbatim
        repo.setChargeLimitOn(true)
        assertEquals(1, Settings.System.getInt(cr, MacanHardwareKeys.SYS_LIMIT_SWITCH, -1))
        assertEquals(80, Settings.System.getInt(cr, MacanHardwareKeys.SYS_LIMIT_LEVEL, -1))
        repo.setBypassChargingOn(true)
        assertEquals(1, Settings.System.getInt(cr, MacanHardwareKeys.SYS_BYPASS_STATE, -1))
        repo.setOtgOn(true)
        assertEquals(1, Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_OTG, -1))
        repo.setDoubleTapWakeOn(false)
        assertEquals(0, Settings.Secure.getInt(cr, MacanHardwareKeys.SECURE_DOUBLE_TAP_TO_WAKE, -1))
        repo.setGloveModeOn(true)
        assertEquals(1, Settings.Secure.getInt(cr, MacanHardwareKeys.SECURE_GLOVE_MODE, -1))
        repo.setRainTouchOn(true)
        assertEquals(1, Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_RAINSTORM_SWITCH, -1))
        repo.setRaiseToWakeOn(true)
        assertEquals(1, Settings.Secure.getInt(cr, MacanHardwareKeys.SECURE_WAKE_UP_AROUSE, -1))
        repo.setVolumeKeyCameraOn(true)
        assertEquals(1, Settings.Secure.getInt(cr, MacanHardwareKeys.SECURE_VOLUME_KEY_CAMERA, -1))
        repo.setTouchStrengthPercent(100)
        assertEquals(2400, Settings.System.getInt(cr, MacanHardwareKeys.SYS_TOUCH_STRENGTH, -1))
        repo.setMultiSoundsOn(true)
        assertEquals(1, Settings.System.getInt(cr, MacanHardwareKeys.SYS_MULTI_SOUNDS_PLAY, -1))
        repo.setRingBtOnlyOn(true)
        assertEquals(1, Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_RING_BT_ONLY, -1))
        repo.setMuteOnCallOn(false)
        assertEquals(0, Settings.System.getInt(cr, MacanHardwareKeys.SYS_MUTE_ON_CALL, -1))
        repo.setNfcActiveSe(MacanHardwareKeys.SE_ESE)
        assertEquals(MacanHardwareKeys.SE_ESE, Settings.Global.getString(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_ACTIVE))
        assertEquals(1, Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_ACTIVE_BY_USER, -1))
    }

    @Test
    fun launcherMigrationHidesAospSettingsOnceAndRespectsManualReenable() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pm = ctx.packageManager
        val shadowPm = shadowOf(pm)
        val pkgInfo = PackageInfo().apply {
            packageName = SettingsLauncherMigrationPolicy.AOSP_SETTINGS_PACKAGE
        }
        shadowPm.installPackage(pkgInfo)

        val comp: ComponentName = SettingsLauncherMigration.AOSP_LAUNCHER_COMPONENT
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, pm.getComponentEnabledSetting(comp))

        // Gate off -> skips and leaves component untouched
        val offAction = SettingsLauncherMigration.runIfNeeded(ctx, ramsUiEnabled = false)
        assertEquals(SettingsLauncherMigrationPolicy.Action.SKIP, offAction)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, pm.getComponentEnabledSetting(comp))

        // First boot / OTA with gate on -> disables AOSP launcher alias and writes marker
        val firstAction = SettingsLauncherMigration.runIfNeeded(ctx, ramsUiEnabled = true)
        assertEquals(SettingsLauncherMigrationPolicy.Action.DISABLE_AND_MARK, firstAction)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(comp))
        assertEquals(
            1,
            Settings.Secure.getInt(ctx.contentResolver, SettingsLauncherMigrationPolicy.SECURE_MARKER_KEY, 0),
        )

        // User manually re-enables AOSP Settings later -> subsequent boot must NOT disable it again
        pm.setComponentEnabledSetting(
            comp,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        val secondAction = SettingsLauncherMigration.runIfNeeded(ctx, ramsUiEnabled = true)
        assertEquals(SettingsLauncherMigrationPolicy.Action.SKIP, secondAction)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(comp))
    }

    @Test
    fun intentResolutionAndMigrationPreserveAospSettingsAndFallbackHome() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pm = ctx.packageManager
        val shadowPm = shadowOf(pm)

        fun registerExportedActivity(
            pkg: String,
            cls: String,
            actions: List<String> = emptyList(),
            dataScheme: String? = null,
        ) {
            val comp = ComponentName(pkg, cls)
            val actInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
                exported = true
                enabled = true
            }
            shadowPm.addOrUpdateActivity(actInfo)
            for (action in actions) {
                val filter = IntentFilter(action).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    if (dataScheme != null) addDataScheme(dataScheme)
                }
                shadowPm.addIntentFilterForActivity(comp, filter)
            }
        }

        // Install AOSP Settings components and PlusKey companion activity
        shadowPm.installPackage(PackageInfo().apply {
            packageName = AospSettingsTargets.PKG_AOSP_SETTINGS
        })
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            AospSettingsTargets.ACT_HOMEPAGE,
            listOf(Settings.ACTION_SETTINGS),
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            AospSettingsTargets.ACT_FALLBACK_HOME,
            listOf(Intent.ACTION_MAIN),
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            OplusDisplayCctContract.ACTIVITY_SCREEN_COLOR_TEMPERATURE,
            listOf(OplusDisplayCctContract.ACTION_SCREEN_COLOR_TEMPERATURE),
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            "com.android.settings.Settings\$DisplaySettingsActivity",
            listOf(Settings.ACTION_DISPLAY_SETTINGS),
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            AospSettingsTargets.ACT_ACCOUNT_DASHBOARD,
            listOf(Settings.ACTION_SYNC_SETTINGS),
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            "com.android.settings.applications.InstalledAppDetailsTop",
            listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS),
            dataScheme = "package",
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            "com.android.settings.Settings\$AppNotificationSettingsActivity",
            listOf(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        registerExportedActivity(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            "com.android.settings.Settings\$PrivacySettingsActivity",
            listOf(Settings.ACTION_PRIVACY_SETTINGS),
        )
        shadowPm.installPackage(PackageInfo().apply {
            packageName = MacanHardwareKeys.PKG_PLUS_KEY
        })
        registerExportedActivity(
            MacanHardwareKeys.PKG_PLUS_KEY,
            MacanHardwareKeys.ACT_PLUS_KEY_SETTINGS,
            listOf(MacanHardwareKeys.ACTION_PLUS_KEY_SETTINGS),
        )

        // Run launcher migration: disables ONLY com.android.settings/.Settings
        val action = SettingsLauncherMigration.runIfNeeded(ctx, ramsUiEnabled = true)
        assertEquals(SettingsLauncherMigrationPolicy.Action.DISABLE_AND_MARK, action)
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(SettingsLauncherMigration.AOSP_LAUNCHER_COMPONENT),
        )
        val homepageComp = ComponentName(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            AospSettingsTargets.ACT_HOMEPAGE,
        )
        val fallbackHomeComp = ComponentName(
            AospSettingsTargets.PKG_AOSP_SETTINGS,
            AospSettingsTargets.ACT_FALLBACK_HOME,
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            pm.getComponentEnabledSetting(homepageComp),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            pm.getComponentEnabledSetting(fallbackHomeComp),
        )

        // 1. "More settings" opens AOSP SettingsHomepageActivity explicitly and never loops to RamsSettings
        val moreIntent = SettingsIntents.moreSettingsIntent()
        assertEquals(homepageComp, moreIntent.component)
        val moreResolved: ResolveInfo? = pm.resolveActivity(moreIntent, PackageManager.MATCH_DEFAULT_ONLY)
        assertNotNull(moreResolved)
        assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, moreResolved!!.activityInfo.packageName)
        assertEquals(AospSettingsTargets.ACT_HOMEPAGE, moreResolved.activityInfo.name)

        val moreFallback = SettingsIntents.moreSettingsFallbackIntent()
        assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, moreFallback.`package`)
        val moreFallbackResolved = pm.resolveActivity(moreFallback, PackageManager.MATCH_DEFAULT_ONLY)
        assertNotNull(moreFallbackResolved)
        assertEquals(AospSettingsTargets.ACT_HOMEPAGE, moreFallbackResolved!!.activityInfo.name)

        // 2. "Screen color temperature" opens AOSP Settings sub-screen (patch 0004/0005)
        val cctIntent = SettingsIntents.screenColorTemperatureIntent()
        val cctResolved = pm.resolveActivity(cctIntent, PackageManager.MATCH_DEFAULT_ONLY)
        assertNotNull(cctResolved)
        assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, cctResolved!!.activityInfo.packageName)
        assertEquals(
            OplusDisplayCctContract.ACTIVITY_SCREEN_COLOR_TEMPERATURE,
            cctResolved.activityInfo.name,
        )
        val cctFallback = SettingsIntents.screenColorTemperatureFallbackIntent()
        assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, cctFallback.`package`)
        assertEquals(
            OplusDisplayCctContract.PREF_KEY_SCREEN_COLOR_TEMPERATURE,
            cctFallback.getStringExtra(AospSettingsTargets.EXTRA_FRAGMENT_ARG_KEY),
        )
        assertNotNull(pm.resolveActivity(cctFallback, PackageManager.MATCH_DEFAULT_ONLY))

        // 3. "Plus key" opens PlusKeySettingsActivity from r19-pluskey
        val plusKeyIntent = SettingsIntents.plusKeyIntent()
        val plusKeyResolved = pm.resolveActivity(plusKeyIntent, PackageManager.MATCH_DEFAULT_ONLY)
        assertNotNull(plusKeyResolved)
        assertEquals(MacanHardwareKeys.PKG_PLUS_KEY, plusKeyResolved!!.activityInfo.packageName)
        assertEquals(MacanHardwareKeys.ACT_PLUS_KEY_SETTINGS, plusKeyResolved.activityInfo.name)

        // 4. "Passwords and passkeys" opens AOSP credential-provider settings
        val credIntent = SettingsIntents.credentialProviderSettingsIntent()
        val credResolved = pm.resolveActivity(credIntent, PackageManager.MATCH_DEFAULT_ONLY)
        assertNotNull(credResolved)
        assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, credResolved!!.activityInfo.packageName)
        assertEquals(AospSettingsTargets.ACT_ACCOUNT_DASHBOARD, credResolved.activityInfo.name)

        // 5. External android.settings.* intents from other apps still land in com.android.settings
        val externalIntents = listOf(
            Intent(Settings.ACTION_SETTINGS),
            Intent(Settings.ACTION_DISPLAY_SETTINGS),
            Intent(Settings.ACTION_PRIVACY_SETTINGS),
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:org.vibeos.launcher")),
        )
        for (ext in externalIntents) {
            val resolved = pm.resolveActivity(ext, PackageManager.MATCH_DEFAULT_ONLY)
            assertNotNull("Expected AOSP Settings to resolve $ext", resolved)
            assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, resolved!!.activityInfo.packageName)
        }
    }

    @Test
    fun erasePhoneAndHardwareEnforceAdminRestrictionAndCredentialCheck() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val um = ctx.getSystemService(UserManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        val cr = ctx.contentResolver
        val repo = SettingsRepository(ctx)

        // Register a macan companion package so Hardware would be visible for admin users.
        shadowOf(ctx.packageManager).installPackage(
            PackageInfo().apply { packageName = MacanHardwareKeys.PKG_CHARGING },
        )

        // 1. Non-admin secondary user cannot erase phone, sees no Hardware section, and cannot
        //    write device-global hardware settings.
        shadowOf(um).setIsAdminUser(false)
        assertFalse(repo.canErasePhone())
        assertFalse(repo.erasePhone())
        assertFalse(repo.readState().about.canErasePhone)
        assertFalse(repo.readState().hardware.available)
        repo.setChargeLimitOn(false)
        repo.setOtgOn(true)
        repo.setNfcActiveSe(MacanHardwareKeys.SE_ESE)
        assertEquals(-1, Settings.System.getInt(cr, MacanHardwareKeys.SYS_LIMIT_SWITCH, -1))
        assertEquals(-1, Settings.Global.getInt(cr, MacanHardwareKeys.GLOBAL_OTG, -1))
        assertEquals(null, Settings.Global.getString(cr, MacanHardwareKeys.GLOBAL_NFC_MULTISE_ACTIVE))

        // 2. Admin user with DISALLOW_FACTORY_RESET cannot erase phone.
        shadowOf(um).setIsAdminUser(true)
        shadowOf(um).setUserRestriction(UserHandle.of(UserHandle.myUserId()), UserManager.DISALLOW_FACTORY_RESET, true)
        assertFalse(repo.canErasePhone())
        assertFalse(repo.erasePhone())
        assertFalse(repo.readState().about.canErasePhone)
        assertTrue(repo.readState().hardware.available)

        // 3. Admin user without DISALLOW_FACTORY_RESET can erase and gets credential intent when secure.
        shadowOf(um).setUserRestriction(UserHandle.of(UserHandle.myUserId()), UserManager.DISALLOW_FACTORY_RESET, false)
        assertTrue(repo.canErasePhone())
        assertTrue(repo.readState().about.canErasePhone)

        shadowOf(km).setIsDeviceSecure(false)
        assertFalse(repo.isDeviceSecure())
        assertEquals(null, repo.createConfirmEraseCredentialIntent())

        shadowOf(km).setIsDeviceSecure(true)
        assertTrue(repo.isDeviceSecure())
    }

    @Test
    fun wifiConfigUsesSetSecurityParamsForSaeOwePskAndDelegatesEap() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo = SettingsRepository(ctx)

        val saeCfg = repo.buildWifiConfiguration("Home6", "supersecret", WifiSecuritySupport.AuthKind.SAE)
        assertNotNull(saeCfg)
        assertTrue(saeCfg!!.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.SAE))
        assertFalse(saeCfg.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.WPA_PSK))
        assertEquals("\"supersecret\"", saeCfg.preSharedKey)

        val oweCfg = repo.buildWifiConfiguration("Cafe", null, WifiSecuritySupport.AuthKind.OWE)
        assertNotNull(oweCfg)
        assertTrue(oweCfg!!.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.OWE))

        val pskCfg = repo.buildWifiConfiguration(
            "Office",
            "password123",
            WifiSecuritySupport.AuthKind.PSK_SAE_TRANSITION,
        )
        assertNotNull(pskCfg)
        assertTrue(pskCfg!!.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.WPA_PSK))

        val eapCfg = repo.buildWifiConfiguration("Corp", "password123", WifiSecuritySupport.AuthKind.ENTERPRISE)
        assertEquals(null, eapCfg)

        val wifiIntent = SettingsIntents.wifiSettingsIntent()
        assertEquals(Settings.ACTION_WIFI_SETTINGS, wifiIntent.action)
        assertEquals(AospSettingsTargets.PKG_AOSP_SETTINGS, wifiIntent.`package`)
    }

    @Test
    fun brightnessAndFlightModeNeverWriteLegacyFallbacks() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val cr = ctx.contentResolver
        // Pre-seed legacy 0..255 brightness and AIRPLANE_MODE_ON=0.
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, 200)
        Settings.Global.putInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0)

        // Wrap context with null DisplayManager / ConnectivityManager to simulate service failure.
        val noServiceCtx = object : android.content.ContextWrapper(ctx) {
            override fun getSystemService(name: String): Any? = when (name) {
                android.content.Context.DISPLAY_SERVICE,
                android.content.Context.CONNECTIVITY_SERVICE,
                android.content.Context.NOTIFICATION_SERVICE -> null
                else -> super.getSystemService(name)
            }
        }
        val repo = SettingsRepository(noServiceCtx)

        // Flight mode must NOT write raw AIRPLANE_MODE_ON when ConnectivityManager is unavailable.
        assertFalse(repo.setFlightModeOn(true))
        assertEquals(0, Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, -1))

        // Brightness must NOT fall back to 0..255 Settings.System on read or write.
        assertFalse(repo.setBrightnessPercent(50))
        assertEquals(200, Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1))
        assertEquals(0, repo.readState().display.brightnessPercent)

        // Silence must return false when NotificationManager is unavailable.
        assertFalse(repo.setSilenceOn(true))
    }

    @Test
    fun telephonyErrorReturnsUnknownAndAbsentSimReturnsNoSim() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

        // No active SIMs without errors -> "No SIM".
        val normalRepo = SettingsRepository(ctx)
        assertEquals("No SIM", normalRepo.readState().about.phoneNumber)
        assertEquals("No SIM", normalRepo.readState().internet.simSummary)

        // Unavailable Telephony / Subscription services -> "Unknown", never "No SIM".
        val noTelephonyCtx = object : android.content.ContextWrapper(ctx) {
            override fun getSystemService(name: String): Any? = when (name) {
                android.content.Context.TELEPHONY_SUBSCRIPTION_SERVICE,
                android.content.Context.TELEPHONY_SERVICE -> null
                else -> super.getSystemService(name)
            }
        }
        val errRepo = SettingsRepository(noTelephonyCtx)
        assertEquals("Unknown", errRepo.readState().about.phoneNumber)
        assertEquals("Unknown", errRepo.readState().internet.simSummary)
    }

    @Test
    fun wifiPasswordFieldExposesPasswordEditorInfoToRamsKeyboard() {
        var hostView: View? = null
        screenshotRule.composeRule.setContent {
            hostView = LocalView.current
            MockScreen(status = "20:10") {
                SettingsWifiConnectContent(
                    ssid = "Studio",
                    secured = true,
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Password").performClick()
        screenshotRule.composeRule.waitForIdle()

        val editorInfo = EditorInfo()
        val ic = hostView!!.onCreateInputConnection(editorInfo)
        assertNotNull("Focusing Wi-Fi password field must open an InputConnection", ic)
        val expectedInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertEquals(
            "Wi-Fi password EditorInfo.inputType must match AOSP textPassword (0x81)",
            expectedInputType,
            editorInfo.inputType,
        )
        assertTrue(
            "RamsKeyboard InputPolicy.isPasswordField must recognize Wi-Fi password field",
            InputPolicy.isPasswordField(editorInfo.inputType),
        )
        assertFalse(
            "RamsKeyboard must suppress word suggestions on Wi-Fi password field",
            InputPolicy.allowsWords(editorInfo.inputType),
        )
        assertFalse(
            "RamsKeyboard must suppress clipboard history on Wi-Fi password field",
            InputPolicy.allowsClipboard(editorInfo.inputType),
        )
    }
}
