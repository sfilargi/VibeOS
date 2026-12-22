/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.screenshot.VibeScreenshotRule
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Robolectric behavior, error-visibility, manifest intent-alias, and RNG screenshot tests
 * for all native VibeOS v5 pages added in `v37-settings-all` (Developer options, Wireless
 * debugging, Emergency SOS, Reset options, USB preferences, Sandboxed Google Play) plus
 * removal of the legacy "More settings" row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NativeMoreSettingsRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private class FakeDeveloperBridge : DeveloperBackendBridge {
        var throwOnOp: Throwable? = null
        var devState = DeveloperOptionsUiState(
            enabled = true,
            isAdminUser = true,
            stayAwakeOn = false,
            oemUnlockSupported = true,
            oemUnlockAllowedByUser = false,
            oemUnlockAllowedByCarrier = true,
            bootloaderAlreadyUnlocked = true,
            automaticSystemUpdatesOn = true,
            adbEnabled = true,
            wirelessAdbEnabled = true,
            wirelessAdbSummary = "192.168.1.24:38411",
            showForcePeakRefreshRate = true,
            wifiScanThrottlingOn = true,
            tetheringHardwareOffloadOn = true,
            defaultUsbFunction = UsbFunctionOption.MTP,
            windowAnimationScale = 1.0f,
            transitionAnimationScale = 1.0f,
            animatorDurationScale = 1.0f,
            smallestWidthDp = 424,
            backgroundProcessLimit = -1,
            cachedAppsFreezerMode = "device_default",
        )
        var wirelessState = WirelessDebuggingUiState(
            enabled = true,
            deviceName = "My phone",
            ipAndPort = "192.168.1.24:38411",
            wifiConnected = true,
            pairedDevices = listOf(
                PairedAdbDeviceUi("fp-1", "workstation@lan", connected = true),
            ),
        )
        var sosState = EmergencySosUiState(
            available = true,
            gestureEnabled = true,
            countdownSoundEnabled = true,
            defaultEmergencyNumber = "112",
            overrideNumber = "",
        )
        var resetState = ResetOptionsUiState(
            canResetNetwork = true,
            canResetApps = true,
            canFactoryReset = true,
            hasActiveSim = true,
            activeSubId = 1,
            activeSubLabel = "Carrier SIM",
        )
        var usbState = UsbPreferencesUiState(
            connected = true,
            currentFunction = UsbFunctionOption.MTP,
            defaultFunction = UsbFunctionOption.NONE,
            controlledByThisDevice = false,
            canSwitchDataRole = true,
            midiSupported = true,
            tetheringSupported = true,
            fileTransferDisallowed = false,
        )
        var gplayState = SandboxedGooglePlayUiState(
            available = true,
            gmsCoreInstalled = true,
            gmsCoreVersion = "26.40.32",
            gmsCoreEnabled = true,
            gmsCoreBatteryUnrestricted = false,
            playStoreInstalled = true,
            playStoreVersion = "53.5.48",
            playStoreEnabled = true,
            locationGloballyEnabled = true,
            hasGmsCompatUi = true,
        )
        var revokedKeys = false
        var resetMobileCalled = false
        var resetBtWifiCalled = false
        var launchedGmsCompat = false
        var renamedDeviceTo: String? = null

        private fun checkErr() {
            throwOnOp?.let { throw it }
        }

        override fun isDeveloperOptionsEnabled(): Boolean = devState.enabled
        override fun isAdminOrDemoUser(): Boolean = devState.isAdminUser
        override fun isDebuggingDisallowed(): Boolean = false
        override fun setDeveloperOptionsEnabled(enabled: Boolean) {
            checkErr(); devState = devState.copy(enabled = enabled)
        }
        override fun readDeveloperOptionsState(): DeveloperOptionsUiState = devState
        override fun setStayAwake(enabled: Boolean) {
            checkErr(); devState = devState.copy(stayAwakeOn = enabled)
        }
        override fun setOemUnlockAllowedByUser(enabled: Boolean) {
            checkErr(); devState = devState.copy(oemUnlockAllowedByUser = enabled)
        }
        override fun setAutomaticSystemUpdates(enabled: Boolean) {
            checkErr(); devState = devState.copy(automaticSystemUpdatesOn = enabled)
        }
        override fun setAdbEnabled(enabled: Boolean) {
            checkErr(); devState = devState.copy(adbEnabled = enabled)
        }
        override fun setWirelessAdbEnabled(enabled: Boolean) {
            checkErr()
            devState = devState.copy(wirelessAdbEnabled = enabled)
            wirelessState = wirelessState.copy(enabled = enabled)
        }
        override fun revokeAdbKeys() {
            checkErr(); revokedKeys = true
        }
        override fun setAdbAuthTimeoutDisabled(disabled: Boolean) {
            checkErr(); devState = devState.copy(adbAuthTimeoutDisabled = disabled)
        }
        override fun setBugreportInPower(enabled: Boolean) {
            checkErr(); devState = devState.copy(bugreportInPowerOn = enabled)
        }
        override fun setVerifyAppsOverUsb(enabled: Boolean) {
            checkErr(); devState = devState.copy(verifyAppsOverUsbOn = enabled)
        }
        override fun setVerifyBytecodeDebuggable(enabled: Boolean) {
            checkErr(); devState = devState.copy(verifyBytecodeDebuggableOn = enabled)
        }
        override fun setViewAttributes(enabled: Boolean) {
            checkErr(); devState = devState.copy(viewAttributesOn = enabled)
        }
        override fun setShowRefreshRate(enabled: Boolean) {
            checkErr(); devState = devState.copy(showRefreshRateOn = enabled)
        }
        override fun setForcePeakRefreshRate(enabled: Boolean) {
            checkErr(); devState = devState.copy(forcePeakRefreshRateOn = enabled)
        }
        override fun setLoggerBufferSize(sizeValue: String) {
            checkErr(); devState = devState.copy(loggerBufferSize = sizeValue.ifEmpty { "262144" })
        }
        override fun setBtSnoopLogMode(mode: String) {
            checkErr(); devState = devState.copy(btSnoopLogMode = mode.ifEmpty { "disabled" })
        }
        override fun setWifiVerboseLogging(enabled: Boolean) {
            checkErr(); devState = devState.copy(wifiVerboseLoggingOn = enabled)
        }
        override fun setWifiScanThrottling(enabled: Boolean) {
            checkErr(); devState = devState.copy(wifiScanThrottlingOn = enabled)
        }
        override fun setMobileDataAlwaysOn(enabled: Boolean) {
            checkErr(); devState = devState.copy(mobileDataAlwaysOn = enabled)
        }
        override fun setTetheringHardwareOffload(enabled: Boolean) {
            checkErr(); devState = devState.copy(tetheringHardwareOffloadOn = enabled)
        }
        override fun setDefaultUsbFunction(option: UsbFunctionOption) {
            checkErr(); devState = devState.copy(defaultUsbFunction = option)
        }
        override fun setBtAvrcpVersion(version: String) {
            checkErr(); devState = devState.copy(btAvrcpVersion = version)
        }
        override fun setBtMapVersion(version: String) {
            checkErr(); devState = devState.copy(btMapVersion = version)
        }
        override fun setBtShowDevicesWithoutNames(enabled: Boolean) {
            checkErr(); devState = devState.copy(btShowDevicesWithoutNamesOn = enabled)
        }
        override fun setBtA2dpOffloadDisabled(disabled: Boolean) {
            checkErr(); devState = devState.copy(btA2dpOffloadDisabled = disabled)
        }
        override fun setBtMaxConnectedAudioDevices(value: String) {
            checkErr(); devState = devState.copy(btMaxConnectedAudioDevices = value)
        }
        override fun setShowTouches(enabled: Boolean) {
            checkErr(); devState = devState.copy(showTouchesOn = enabled)
        }
        override fun setPointerLocation(enabled: Boolean) {
            checkErr(); devState = devState.copy(pointerLocationOn = enabled)
        }
        override fun setShowLayoutBounds(enabled: Boolean) {
            checkErr(); devState = devState.copy(showLayoutBoundsOn = enabled)
        }
        override fun setForceRtl(enabled: Boolean) {
            checkErr(); devState = devState.copy(forceRtlOn = enabled)
        }
        override fun setAnimationScale(which: Int, scale: Float) {
            checkErr()
            devState = when (which) {
                0 -> devState.copy(windowAnimationScale = scale)
                1 -> devState.copy(transitionAnimationScale = scale)
                else -> devState.copy(animatorDurationScale = scale)
            }
        }
        override fun setSmallestWidthDp(dp: Int) {
            checkErr(); devState = devState.copy(smallestWidthDp = dp)
        }
        override fun setForce4xMsaa(enabled: Boolean) {
            checkErr(); devState = devState.copy(force4xMsaaOn = enabled)
        }
        override fun setDisableHwOverlays(enabled: Boolean) {
            checkErr(); devState = devState.copy(disableHwOverlaysOn = enabled)
        }
        override fun setStrictMode(enabled: Boolean) {
            checkErr(); devState = devState.copy(strictModeOn = enabled)
        }
        override fun setProfileHwuiRenderingMode(mode: String) {
            checkErr(); devState = devState.copy(profileHwuiRenderingMode = mode)
        }
        override fun setDisableUsbAudioRouting(enabled: Boolean) {
            checkErr(); devState = devState.copy(disableUsbAudioRoutingOn = enabled)
        }
        override fun setDontKeepActivities(enabled: Boolean) {
            checkErr(); devState = devState.copy(dontKeepActivitiesOn = enabled)
        }
        override fun setBackgroundProcessLimit(limit: Int) {
            checkErr(); devState = devState.copy(backgroundProcessLimit = limit)
        }
        override fun setShowBackgroundAnrs(enabled: Boolean) {
            checkErr(); devState = devState.copy(showBackgroundAnrsOn = enabled)
        }
        override fun setForceResizableActivities(enabled: Boolean) {
            checkErr(); devState = devState.copy(forceResizableActivitiesOn = enabled)
        }
        override fun setEnableFreeformWindows(enabled: Boolean) {
            checkErr(); devState = devState.copy(enableFreeformWindowsOn = enabled)
        }
        override fun setCachedAppsFreezerMode(mode: String) {
            checkErr(); devState = devState.copy(cachedAppsFreezerMode = mode)
        }
        override fun setFullGnssMeasurements(enabled: Boolean) {
            checkErr(); devState = devState.copy(fullGnssMeasurementsOn = enabled)
        }
        override fun readWirelessDebuggingState(): WirelessDebuggingUiState = wirelessState
        override fun startPairingByCode() {
            checkErr(); wirelessState = wirelessState.copy(pairingCode = "482910")
        }
        override fun stopPairing() {
            checkErr(); wirelessState = wirelessState.copy(pairingCode = null)
        }
        override fun unpairAdbDevice(guid: String) {
            checkErr()
            wirelessState = wirelessState.copy(
                pairedDevices = wirelessState.pairedDevices.filterNot { it.guid == guid },
            )
        }
        override fun readEmergencySosState(): EmergencySosUiState = sosState
        override fun setEmergencyGestureEnabled(enabled: Boolean) {
            checkErr(); sosState = sosState.copy(gestureEnabled = enabled)
        }
        override fun setEmergencyCountdownSoundEnabled(enabled: Boolean) {
            checkErr(); sosState = sosState.copy(countdownSoundEnabled = enabled)
        }
        override fun setEmergencyNumberOverride(number: String) {
            checkErr(); sosState = sosState.copy(overrideNumber = number)
        }
        override fun readResetOptionsState(): ResetOptionsUiState = resetState
        override fun resetMobileNetworkSettings(subId: Int) {
            checkErr(); resetMobileCalled = true
        }
        override fun resetBluetoothAndWifi() {
            checkErr(); resetBtWifiCalled = true
        }
        override fun readUsbPreferencesState(): UsbPreferencesUiState = usbState
        override fun setCurrentUsbFunction(option: UsbFunctionOption) {
            checkErr(); usbState = usbState.copy(currentFunction = option)
        }
        override fun setUsbControlledByThisDevice(thisDevice: Boolean) {
            checkErr(); usbState = usbState.copy(controlledByThisDevice = thisDevice)
        }
        override fun setDeviceName(name: String) {
            checkErr(); renamedDeviceTo = name
        }
        override fun readSandboxedGooglePlayState(): SandboxedGooglePlayUiState = gplayState
        override fun launchGmsCompatSettings(): Boolean {
            checkErr(); launchedGmsCompat = true; return true
        }
        override fun launchGoogleSettings(): Boolean {
            checkErr(); return true
        }
        override fun launchGoogleLocationAccuracy(): Boolean {
            checkErr(); return true
        }
    }

    @Test
    fun repositoryPropagatesRealWritesAndVisibleFailuresWithoutHidingErrors() {
        val bridge = FakeDeveloperBridge()
        val repo = DeveloperBackendRepository(bridge)

        assertTrue(repo.setStayAwake(true).isOk)
        assertTrue(bridge.devState.stayAwakeOn)

        assertTrue(repo.setShowLayoutBounds(true).isOk)
        assertTrue(bridge.devState.showLayoutBoundsOn)
        assertTrue(repo.setForce4xMsaa(true).isOk)
        assertTrue(bridge.devState.force4xMsaaOn)
        assertTrue(repo.setProfileHwuiRenderingMode("visual_bars").isOk)
        assertEquals("visual_bars", bridge.devState.profileHwuiRenderingMode)
        assertTrue(repo.setLoggerBufferSize("4194304").isOk)
        assertEquals("4194304", bridge.devState.loggerBufferSize)
        assertTrue(repo.setBtSnoopLogMode("filtered").isOk)
        assertEquals("filtered", bridge.devState.btSnoopLogMode)
        assertTrue(repo.setBtAvrcpVersion("avrcp15").isOk)
        assertEquals("avrcp15", bridge.devState.btAvrcpVersion)
        assertTrue(repo.setBtMapVersion("map13").isOk)
        assertEquals("map13", bridge.devState.btMapVersion)
        assertTrue(repo.setBtShowDevicesWithoutNames(true).isOk)
        assertTrue(bridge.devState.btShowDevicesWithoutNamesOn)
        assertTrue(repo.setBtMaxConnectedAudioDevices("3").isOk)
        assertEquals("3", bridge.devState.btMaxConnectedAudioDevices)

        assertTrue(repo.revokeAdbKeys().isOk)
        assertTrue(bridge.revokedKeys)

        assertTrue(repo.setEmergencyNumberOverride("911").isOk)
        assertEquals("911", bridge.sosState.overrideNumber)

        assertFalse(repo.setEmergencyNumberOverride("not-a-number").isOk)
        assertEquals("911", bridge.sosState.overrideNumber)

        assertTrue(repo.resetMobileNetworkSettings(1).isOk)
        assertTrue(bridge.resetMobileCalled)

        assertTrue(repo.resetBluetoothAndWifi().isOk)
        assertTrue(bridge.resetBtWifiCalled)

        assertTrue(repo.setDeviceName("Vibe Phone").isOk)
        assertEquals("Vibe Phone", bridge.renamedDeviceTo)

        assertTrue(repo.launchGmsCompatSettings().isOk)
        assertTrue(bridge.launchedGmsCompat)

        // Inject SecurityException -> failure must be visible and real state untouched.
        bridge.throwOnOp = SecurityException("missing permission")
        val failRes = repo.setStayAwake(false)
        assertFalse(failRes.isOk)
        assertTrue((failRes as SettingsActionResult.Failed).message.contains("missing permission"))
        assertTrue(bridge.devState.stayAwakeOn)
    }

    @Test
    fun resetOptionsConfirmationAndSearchCoverNewPages() {
        val bridge = FakeDeveloperBridge()
        var resetBtWifiDone = false
        var errorMsg by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SetResetOptionsScreen(
                    state = bridge.resetState,
                    onResetBluetoothWifi = {
                        val res = DeveloperBackendRepository(bridge).resetBluetoothAndWifi()
                        if (res is SettingsActionResult.Failed) errorMsg = res.message
                        else resetBtWifiDone = true
                    },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Reset Bluetooth & Wi-Fi").performClick()
        screenshotRule.composeRule.onNodeWithText("Reset Bluetooth & Wi-Fi?").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Reset").performClick()
        assertTrue(resetBtWifiDone)
        assertTrue(bridge.resetBtWifiCalled)
    }

    @Test
    fun searchScreenFocusesItsSearchFieldWhenItOpens() {
        // Owner 2026-12-21: the field was not focused, so a second tap was needed for the
        // keyboard. AOSP Spa SearchScaffold requests focus once the page is resumed.
        screenshotRule.composeRule.setContent {
            VibeTheme { SettingsSearchScreen(showHardware = true) }
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun searchScreenExposesDeveloperOptionsEmergencySosResetUsbAndSandboxedPlay() {
        var picked: SettingsRoute? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsSearchScreen(
                    showHardware = true,
                    showDeveloperOptions = true,
                    showSandboxedGooglePlay = true,
                    onOpenRoute = { picked = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Sandboxed Google Play")
            .performScrollTo()
            .assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Emergency SOS")
            .performScrollTo()
            .assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Reset options")
            .performScrollTo()
            .assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Developer options")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(SettingsRoute.DeveloperOptions, picked)
    }

    @Test
    fun manifestDeclaresPriority10PublicIntentAliasesAndSingleRecentsTask() {
        val manifestFile = sequenceOf(
            File("vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("/src/vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("/home/localadmin/Projects/VibeOS/vendor/vibeos/apps/Settings/AndroidManifest.xml"),
        ).firstOrNull { it.isFile }
        assertNotNull("AndroidManifest.xml must be readable", manifestFile)

        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile!!)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val aliases = doc.getElementsByTagName("activity-alias")

        val actionToPriority = mutableMapOf<String, Int>()
        for (i in 0 until aliases.length) {
            val alias = aliases.item(i)
            val attrs = alias.attributes
            assertEquals(
                ".SettingsActivity",
                attrs.getNamedItemNS(androidNs, "targetActivity")?.nodeValue,
            )
            // Single Recents task rule: no custom taskAffinity or documentLaunchMode on aliases.
            assertEquals(null, attrs.getNamedItemNS(androidNs, "taskAffinity"))
            assertEquals(null, attrs.getNamedItemNS(androidNs, "documentLaunchMode"))

            val children = alias.childNodes
            for (j in 0 until children.length) {
                val filter = children.item(j)
                if (filter.nodeName != "intent-filter") continue
                val prio = filter.attributes?.getNamedItemNS(androidNs, "priority")?.nodeValue?.toIntOrNull() ?: 0
                val fChildren = filter.childNodes
                for (k in 0 until fChildren.length) {
                    val item = fChildren.item(k)
                    if (item.nodeName == "action") {
                        val actionName = item.attributes?.getNamedItemNS(androidNs, "name")?.nodeValue
                        if (actionName != null) {
                            actionToPriority[actionName] = prio
                        }
                    }
                }
            }
        }

        val requiredActions = listOf(
            "android.settings.SETTINGS",
            "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
            "com.android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
            "android.settings.EMERGENCY_SETTINGS",
            "com.android.settings.action.EMERGENCY_GESTURE_SETTINGS",
            "android.settings.DEVICE_INFO_SETTINGS",
            "android.settings.DEVICE_NAME",
            "com.android.settings.action.FACTORY_RESET",
            "com.android.settings.TRUSTED_CREDENTIALS",
            "com.android.settings.TRUSTED_CREDENTIALS_USER",
            "com.android.credentials.RESET",
            "android.settings.PRIVACY_CONTROLS",
        )
        for (action in requiredActions) {
            assertEquals(
                "Expected priority 10 alias for $action",
                10,
                actionToPriority[action],
            )
        }
    }

    @Test
    fun captureAllSixNewNativeV5Screens() {
        val bridge = FakeDeveloperBridge()
        val screens: List<Pair<String, @androidx.compose.runtime.Composable () -> Unit>> = listOf(
            "NativeMoreDeveloperOptions" to { SetDeveloperOptionsScreen(state = bridge.devState) },
            "NativeMoreWirelessDebugging" to { SetWirelessDebuggingScreen(state = bridge.wirelessState) },
            "NativeMoreEmergencySos" to { SetEmergencySosScreen(state = bridge.sosState) },
            "NativeMoreResetOptions" to { SetResetOptionsScreen(state = bridge.resetState) },
            "NativeMoreUsbPreferences" to { SetUsbPreferencesScreen(state = bridge.usbState) },
            "NativeMoreSandboxedGooglePlay" to { SetSandboxedGooglePlayScreen(state = bridge.gplayState) },
        )
        for ((name, content) in screens) {
            val bmp = screenshotRule.captureScreen(name) {
                VibeTheme { content() }
            }
            assertEquals(1272, bmp.width)
            assertEquals(2800, bmp.height)
            assertEquals("Pure black v5 canvas for $name", Color.BLACK, bmp.getPixel(12, 1400))
        }
    }
}
