/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.content.ComponentName
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
                    SettingsDisplayContent(state = mainGoldenState.display)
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
        var autoBrightnessToggled: Boolean? = null
        val displayBmp = screenshotRule.captureScreen("settings-display-production") {
            MockScreen(status = "20:10") {
                SettingsDisplayContent(
                    state = DisplayState(
                        brightnessPercent = 65,
                        autoBrightness = true,
                        screenOffChoice = 1,
                        textSizeChoice = 0,
                        showAutoBrightness = true,
                    ),
                    onAutoBrightnessToggle = { autoBrightnessToggled = it },
                )
            }
        }
        assertEquals(1272, displayBmp.width)
        assertEquals(2800, displayBmp.height)
        // Center background pixel stays RamsOS Paper (#F2F2F0)
        assertEquals(0xFFF2F2F0.toInt(), displayBmp.getPixel(636, 2200))
        screenshotRule.composeRule.onNodeWithText("Auto-brightness").assertIsDisplayed().performClick()
        assertEquals(false, autoBrightnessToggled)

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
        val hwBmp = screenshotRule.captureScreen("settings-hardware-macan") {
            MockScreen(status = "20:10") {
                SettingsHardwareContent(
                    state = MacanHardwareState(
                        available = true,
                        hasCharging = true,
                        chargeLimitOn = true,
                        chargeLimitLevel = 80,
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
                )
            }
        }
        assertEquals(0xFFF2F2F0.toInt(), hwBmp.getPixel(636, 2600))
        screenshotRule.composeRule.onNodeWithText("Charge limit (80%)").assertIsDisplayed().performClick()
        assertEquals(false, chargeLimitToggled)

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
}
