/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.controls

import android.graphics.drawable.Icon
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.icons.VibeIcons
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.DisplayProfile
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.systemui.bouncer.BouncerActionButtonState
import org.vibeos.rams.systemui.bouncer.RamsBouncerFrame
import org.vibeos.rams.systemui.bouncer.RamsPinBouncerContent
import org.vibeos.rams.systemui.dialogs.RamsPowerMenu
import org.vibeos.rams.systemui.dialogs.RamsPowerMenuState
import org.vibeos.rams.systemui.keyguard.RamsLockscreen
import org.vibeos.rams.systemui.keyguard.RamsLockscreenLogic
import org.vibeos.rams.systemui.keyguard.RamsLockscreenUiState
import org.vibeos.rams.systemui.keyguard.UdfpsLockState
import org.vibeos.rams.systemui.keyguard.UdfpsSensorPixels
import org.vibeos.rams.systemui.keyguard.RamsLockNotificationIcon
import org.vibeos.rams.systemui.keyguard.VibeLockWeather
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

/**
 * Captures all 9 VibeOS v5 SystemUI mockup screens at the reference phone resolution
 * (`1272 x 2800 px` @ `480 dpi` / DPR 3) into `-Dvibe.pixelmatch.captureDir=...` for offline
 * pixelmatch scoring via `vendor/vibeos/tools/pixelmatch/score.sh`.
 *
 * Mockups covered: `Main`, `Fingerprint`, `Pin`, `PanelShade`, `PanelExpanded`, `PanelEdit`,
 * `PanelInternet`, `PanelBluetooth`, `PanelPower`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeSystemUiV5CaptureTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun mockupTiles(): List<VibePanelTileState> {
        val onIds = setOf(
            VibePanelCatalog.TILE_WIFI,
            VibePanelCatalog.TILE_BT,
            VibePanelCatalog.TILE_LOC,
        )
        val details = mapOf(
            VibePanelCatalog.TILE_WIFI to ("Home" to "Off"),
            VibePanelCatalog.TILE_BT to ("Studio Buds" to "Off"),
            VibePanelCatalog.TILE_TORCH to ("On" to "Off"),
            VibePanelCatalog.TILE_DND to ("On" to "Off"),
            VibePanelCatalog.TILE_ROTATE to ("On" to "Off"),
            VibePanelCatalog.TILE_SAVER to ("On" to "82%"),
            VibePanelCatalog.TILE_PLANE to ("On" to "Off"),
            VibePanelCatalog.TILE_HOTSPOT to ("On" to "Off"),
            VibePanelCatalog.TILE_LOC to ("On" to "Off"),
            VibePanelCatalog.TILE_NIGHT to ("On until 7 AM" to "Off"),
            VibePanelCatalog.TILE_REC to ("Recording" to "Start"),
            VibePanelCatalog.TILE_CAST to ("Connected" to "Not connected"),
        )
        return VibePanelCatalog.ALL_TILES.map { spec ->
            val active = spec.id in onIds
            val (onText, offText) = details.getValue(spec.id)
            VibePanelTileState(
                spec = spec,
                active = active,
                detail = if (active) onText else offText,
            )
        }
    }

    @Test
    fun captureAllSystemUiV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        val epoch = System.currentTimeMillis() / 1000L
        val now: LocalDateTime = Instant.ofEpochSecond(epoch)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()

        val mockupWeather = VibeLockWeather(
            icon = VibeIcons.CloudSun,
            temperature = "54°",
            condition = "Partly cloudy",
        )
        val mockupLockIcons = listOf(
            RamsLockNotificationIcon("call", "Phone", Icon.createWithResource("android", android.R.drawable.stat_notify_missed_call)),
            RamsLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
        )
        val tiles = mockupTiles()
        val shadeNotices = listOf(
            VibePanelNotice("1", VibeIcons.Message, "Messages · 9:02 AM", true, "Mom", "Bring the blue dish if you can"),
            VibePanelNotice("2", VibeIcons.PhoneMissed, "Phone · 2:05 PM", true, "Missed call from Maya", "Today, 2:05 PM"),
            VibePanelNotice("3", VibeIcons.Calendar, "Calendar · Soon", false, "Design review", "3:30 – 4:30 PM · Studio, 2nd floor"),
            VibePanelNotice("4", VibeIcons.AlarmClock, "Clock · Tomorrow", false, "Alarm tomorrow", "Wake up · 6:30 AM"),
        )
        val internetNetworks = listOf(
            VibeInternetNetwork("1", "Home", "Connected · Excellent", true),
            VibeInternetNetwork("2", "Studio", "Good", false),
            VibeInternetNetwork("3", "Café Guest", "Fair", false),
            VibeInternetNetwork("4", "Neighbor 5G", "Weak", false),
        )
        val bluetoothDevices = listOf(
            VibeBluetoothDevice("1", "Studio Buds", "Connected · 72% battery", VibeIcons.Headphones, true),
            VibeBluetoothDevice("2", "Watch", "Saved", VibeIcons.Watch, false),
            VibeBluetoothDevice("3", "Car audio", "Saved", VibeIcons.Car, false),
        )

        val screens: List<Pair<String, @androidx.compose.runtime.Composable () -> Unit>> = listOf(
            "Main" to {
                RamsLockscreen(
                    state = RamsLockscreenUiState(
                        time = RamsLockscreenLogic.formatV5Clock(now),
                        date = RamsLockscreenLogic.formatV5Date(now),
                        weather = mockupWeather,
                        notificationIcons = mockupLockIcons,
                        hasTorch = true,
                        torchOn = false,
                        cameraAvailable = true,
                        udfpsState = UdfpsLockState.NotArmed,
                    ),
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                    enableInternalSwipeUp = false,
                )
            },
            "Fingerprint" to {
                RamsLockscreen(
                    state = RamsLockscreenUiState(
                        time = RamsLockscreenLogic.formatV5Clock(now),
                        date = RamsLockscreenLogic.formatV5Date(now),
                        weather = mockupWeather,
                        notificationIcons = mockupLockIcons,
                        hasTorch = true,
                        torchOn = false,
                        cameraAvailable = true,
                        udfpsState = UdfpsLockState.Armed(
                            UdfpsSensorPixels(centerXPx = 636f, centerYPx = 2089f, radiusPx = 98f),
                        ),
                        useMockupFingerprintPosition = true,
                    ),
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                    enableInternalSwipeUp = false,
                )
            },
            "Pin" to {
                RamsBouncerFrame(
                    statusInputs = RamsStatusLineInputs(showTime = false),
                    showStatusLine = false,
                ) {
                    RamsPinBouncerContent(
                        enteredDigitsCount = 0,
                        displayMessage = null,
                        isInputEnabled = true,
                        canSubmit = false,
                        canDismissToLock = true,
                        actionButton = BouncerActionButtonState.EmergencyCall,
                        onBack = {},
                        onDigit = {},
                        onReset = {},
                        onErase = {},
                        onEmergencyCall = {},
                        onReturnToCall = {},
                        onSubmit = {},
                    )
                }
            },
            "PanelShade" to {
                VibePanelShadeScreen(
                    timeText = now.formatPanelTime(),
                    dateText = now.formatPanelDate(),
                    batteryPercent = 82,
                    wifiConnected = true,
                    tiles = tiles.take(6),
                    notices = shadeNotices,
                    onToggleTile = {},
                    onExpand = {},
                    onClickNotice = {},
                    onManage = {},
                    onClearAll = {},
                )
            },
            "PanelExpanded" to {
                VibePanelExpandedScreen(
                    timeText = now.formatPanelTime(),
                    dateText = now.formatPanelDate(),
                    batteryPercent = 82,
                    wifiConnected = true,
                    brightnessPercent = 70,
                    brightnessEditable = true,
                    onBrightnessChange = {},
                    tiles = tiles,
                    onTileClick = {},
                    media = VibePanelMedia(
                        title = "Rain on leaves",
                        subtitle = "Sleep sounds · Studio Buds",
                        playing = true,
                    ),
                    onEditTiles = {},
                    onOpenSettings = {},
                    onOpenPower = {},
                )
            },
            "PanelEdit" to {
                VibePanelEditScreen(
                    usedIds = VibePanelCatalog.DEFAULT_EDIT_USED_IDS,
                    spareIds = VibePanelCatalog.DEFAULT_EDIT_SPARE_IDS,
                    onRemoveTile = {},
                    onAddTile = {},
                    onBack = {},
                    onDone = {},
                )
            },
            "PanelInternet" to {
                VibePanelInternetDialog(
                    mobileDataEnabled = true,
                    mobileDataSubtitle = "Carrier · 5G",
                    onMobileDataChange = {},
                    wifiEnabled = true,
                    onWifiChange = {},
                    networks = internetNetworks,
                    onSelectNetwork = {},
                    onSeeAllNetworks = {},
                    onSettings = {},
                    onDone = {},
                )
            },
            "PanelBluetooth" to {
                VibePanelBluetoothDialog(
                    bluetoothEnabled = true,
                    onBluetoothChange = {},
                    devices = bluetoothDevices,
                    onToggleDevice = {},
                    onPairNewDevice = {},
                    onSettings = {},
                    onDone = {},
                )
            },
            "PanelPower" to {
                RamsPowerMenu(
                    state = RamsPowerMenuState(
                        showLockNow = true,
                        showEmergencyCall = true,
                        showFindMyDevice = true,
                        findMyDeviceStatus = "On",
                    ),
                    onPowerOff = {},
                    onRestart = {},
                    onLockNow = {},
                    onEmergencyCall = {},
                    onClose = {},
                )
            },
        )

        val selected = if (filter != null) screens.filter { it.first in filter } else screens
        var captured = 0
        for ((name, content) in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = name,
                outputDir = outDir,
                epochSeconds = epoch,
            ) {
                content()
            }
            assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bmp.width)
            assertEquals(DisplayProfile.REFERENCE_PHONE.heightPx, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(selected.size, captured)
    }

    @Test
    fun panelShadeScrollsFullBleedUnderTopQsAndOpaqueBottomPills() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val tiles = mockupTiles().take(6)
        val manyNotices = listOf(
            VibePanelNotice("1", VibeIcons.Message, "Messages · 9:02 AM", true, "Mom", "Bring the blue dish if you can"),
            VibePanelNotice("2", VibeIcons.PhoneMissed, "Phone · 2:05 PM", true, "Missed call from Maya", "Today, 2:05 PM"),
            VibePanelNotice("3", VibeIcons.Calendar, "Calendar · Soon", false, "Design review", "3:30 – 4:30 PM · Studio, 2nd floor"),
            VibePanelNotice("4", VibeIcons.AlarmClock, "Clock · Tomorrow", false, "Alarm tomorrow", "Wake up · 6:30 AM"),
            VibePanelNotice("5", VibeIcons.Mail, "Mail · 1:58 PM", true, "Priya", "Lunch photos from the café"),
            VibePanelNotice("6", VibeIcons.Message, "Messages · 1:48 PM", false, "Jonas", "Sounds good, see you then"),
            VibePanelNotice("7", VibeIcons.Calendar, "Calendar · 5:00 PM", false, "Dinner prep", "Pick up bread on the way home"),
            VibePanelNotice("8", VibeIcons.Mail, "Mail · Yesterday", false, "Ben", "Files for Monday are in the shared folder"),
            VibePanelNotice("9", VibeIcons.AlarmClock, "Clock · 6:45 AM", false, "Backup alarm", "Weekdays · 6:45 AM"),
        )

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibePanelShadeScreen(
                timeText = "9:41",
                dateText = "Fri, Dec 18",
                batteryPercent = 82,
                wifiConnected = true,
                tiles = tiles,
                notices = manyNotices,
                onToggleTile = {},
                onExpand = {},
                onClickNotice = {},
                onManage = {},
                onClearAll = {},
                scrollState = ScrollState(initial = 0),
            )
        }
        val manageBefore = screenshotRule.composeRule.onNodeWithText("Manage").fetchSemanticsNode().boundsInRoot
        val clearBefore = screenshotRule.composeRule.onNodeWithText("Clear all").fetchSemanticsNode().boundsInRoot
        val momBefore = screenshotRule.composeRule.onNodeWithText("Mom").fetchSemanticsNode().boundsInRoot
        bmpTop.recycle()

        // Scroll notifications so cards sit directly behind both the top QS area and the bottom pills.
        val bmpScrolled = screenshotRule.captureScreen(name = "PanelShadeScrolled") {
            VibePanelShadeScreen(
                timeText = "9:41",
                dateText = "Fri, Dec 18",
                batteryPercent = 82,
                wifiConnected = true,
                tiles = tiles,
                notices = manyNotices,
                onToggleTile = {},
                onExpand = {},
                onClickNotice = {},
                onManage = {},
                onClearAll = {},
                scrollState = ScrollState(initial = 480),
            )
        }
        try {
            val manageAfter = screenshotRule.composeRule.onNodeWithText("Manage").fetchSemanticsNode().boundsInRoot
            val clearAfter = screenshotRule.composeRule.onNodeWithText("Clear all").fetchSemanticsNode().boundsInRoot
            val momAfter = screenshotRule.composeRule.onNodeWithText("Mom").fetchSemanticsNode().boundsInRoot

            assertEquals(manageBefore.top, manageAfter.top, 0.5f)
            assertEquals(clearBefore.top, clearAfter.top, 0.5f)
            assertTrue("Notifications must scroll upward behind top QS", momAfter.top < momBefore.top - 400f)

            // Interior of outlined "Manage" pill must be opaque black (#000000).
            val managePixel = bmpScrolled.getPixel(
                ((manageAfter.left + manageAfter.right) / 2f).toInt(),
                (manageAfter.top + 18f).toInt(),
            )
            assertEquals("Manage pill interior must be opaque black", Color.BLACK, managePixel)

            // Interior of filled "Clear all" pill must be opaque cream (#F4ECDB).
            val clearPixel = bmpScrolled.getPixel(
                ((clearAfter.left + clearAfter.right) / 2f).toInt(),
                (clearAfter.top + 18f).toInt(),
            )
            assertEquals("Clear all pill interior must be opaque cream", 0xFFF4ECDB.toInt(), clearPixel)

            // Top QS opaque surface between clock and tiles (y = 120 dp = 360 px) must occlude scrolled cards.
            val qsBackdropPixel = bmpScrolled.getPixel(bmpScrolled.width / 2, 360)
            assertEquals("Top QS area must be opaque black over scrolled cards", Color.BLACK, qsBackdropPixel)
        } finally {
            bmpScrolled.recycle()
        }
    }
}
