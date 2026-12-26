/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.keyguard

import android.graphics.drawable.Icon
import androidx.compose.ui.test.assertContentDescriptionEquals
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.icons.VibeIcons
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.screenshot.DisplayProfile
import org.vibeos.screenshot.VibeScreenshotRule

/**
 * Host Robolectric Compose, Direct Boot security, UDFPS geometry, and Native Graphics (RNG)
 * verification for VibeOS v5 [VibeLockscreen] (`Main` & `Fingerprint`) and
 * [VibeLockscreenController] on the reference phone display profile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeLockscreenRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private val syncExecutor = Executor { it.run() }

    @After
    fun tearDown() {
        FakeCalendarProvider.reset()
    }

    @Test
    fun mainLockscreenRendersV5BlackCanvasSwipeGroovesAndClock() {
        val state = VibeLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            weather = VibeLockWeather(VibeIcons.CloudSun, "54°", "Partly cloudy"),
            notificationIcons = listOf(
                VibeLockNotificationIcon("call", "Phone", Icon.createWithResource("android", android.R.drawable.stat_notify_missed_call)),
                VibeLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
                VibeLockNotificationIcon("mail", "Mail", Icon.createWithResource("android", android.R.drawable.sym_action_email)),
            ),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.NotArmed,
        )

        val bmp = screenshotRule.captureScreen("lockscreen-v5-main") {
            VibeLockscreen(
                state = state,
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bmp.width)
        assertEquals(DisplayProfile.REFERENCE_PHONE.heightPx, bmp.height)
        assertEquals("v5 lockscreen background must be pure black", AndroidColor.BLACK, bmp.getPixel(50, 50))
        screenshotRule.composeRule.onNodeWithText("9:41").assertIsDisplayed()
        // No unlock slider (owner 2026-12-21): a swipe up anywhere unlocks.
        screenshotRule.composeRule.onNodeWithContentDescription("Swipe up to unlock").assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.TORCH_BUTTON).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.CAMERA_BUTTON).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.UDFPS_RING).assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.NOTIFICATION_ICONS)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Notifications from Phone, Messages, Mail")
    }

    @Test
    fun humanCategoriesAreAndroidsCallMissedCallMessageAndEmailCategories() {
        assertEquals(
            setOf(
                android.app.Notification.CATEGORY_CALL,
                android.app.Notification.CATEGORY_MISSED_CALL,
                android.app.Notification.CATEGORY_MESSAGE,
                android.app.Notification.CATEGORY_EMAIL,
            ),
            VibeLockscreenLogic.HUMAN_CATEGORIES,
        )
    }

    @Test
    fun moreThanThreeNotificationAppsShowThreeIconsAndNameEveryApp() {
        val icons = (1..5).map {
            VibeLockNotificationIcon("k$it", "App $it", Icon.createWithResource("android", android.R.drawable.stat_notify_chat))
        }
        screenshotRule.captureScreen("lockscreen-v5-icons-overflow") {
            VibeLockscreen(
                state = VibeLockscreenUiState(time = "9:41", date = "Fri, Dec 18", notificationIcons = icons),
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.NOTIFICATION_ICONS)
            .assertContentDescriptionEquals("Notifications from App 1, App 2, App 3, App 4, App 5")
    }

    @Test
    fun aPulsingAppIconIsShownFirstWhileDozing() {
        // A doze pulse for app 5's mail: no card, its icon pulses in the first slot.
        val icons = (1..5).map {
            VibeLockNotificationIcon(
                "k$it",
                "App $it",
                Icon.createWithResource("android", android.R.drawable.stat_notify_chat),
                pulsing = it == 5,
            )
        }
        screenshotRule.captureScreen("lockscreen-v5-icons-pulsing") {
            VibeLockscreen(
                state = VibeLockscreenUiState(
                    time = "9:41",
                    date = "Fri, Dec 18",
                    notificationIcons = icons,
                    isDozing = true,
                ),
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.NOTIFICATION_ICONS)
            .assertContentDescriptionEquals("Notifications from App 1, App 2, App 3, App 4, App 5")
    }

    @Test
    fun armedUdfpsDrawsV5DashedRingCenteredOnHalSensorAndHidesShortcutsOnAod() {
        val sensor = UdfpsSensorPixels(centerXPx = 636f, centerYPx = 2089f, radiusPx = 98f)
        val armedState = VibeLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            notificationIcons = listOf(
                VibeLockNotificationIcon("call", "Phone", Icon.createWithResource("android", android.R.drawable.stat_notify_missed_call)),
                VibeLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
                VibeLockNotificationIcon("mail", "Mail", Icon.createWithResource("android", android.R.drawable.sym_action_email)),
            ),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Armed(sensor),
        )

        val armedBitmap = screenshotRule.captureScreen("lockscreen-v5-udfps-armed") {
            VibeLockscreen(
                state = armedState,
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, armedBitmap.width)
        assertEquals(DisplayProfile.REFERENCE_PHONE.heightPx, armedBitmap.height)

        // Verify the 96 dp dashed ring is centred on HAL sensor (636 / 3 = 212.0 dp, 2089 / 3 = 696.33 dp).
        val ringBounds = screenshotRule.composeRule
            .onNodeWithTag(VibeLockscreenTags.UDFPS_RING)
            .getUnclippedBoundsInRoot()
        assertEquals(VibeLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP, (ringBounds.right - ringBounds.left).value, 0.5f)
        assertEquals(VibeLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP, (ringBounds.bottom - ringBounds.top).value, 0.5f)
        val centerXDp = (ringBounds.left.value + ringBounds.right.value) / 2f
        val centerYDp = (ringBounds.top.value + ringBounds.bottom.value) / 2f
        assertEquals(sensor.centerXDp(DisplayProfile.REFERENCE_PHONE.density), centerXDp, 0.5f)
        assertEquals(sensor.centerYDp(DisplayProfile.REFERENCE_PHONE.density), centerYDp, 0.5f)

        // Cream ring pixels present around radius ~142 px (47.25 dp * 3) from (636, 2089).
        val creamRingPixels = countCreamPixelsInAnnulus(
            armedBitmap,
            cx = 636,
            cy = 2089,
            minRadius = 136,
            maxRadius = 148,
        )
        assertTrue(
            "Expected v5 cream dashed ring pixels around HAL UDFPS sensor, found $creamRingPixels",
            creamRingPixels > 200,
        )
        // Centre of ring is pure black.
        assertEquals(AndroidColor.BLACK, armedBitmap.getPixel(636, 2089))

        // AOD (isDozing = true) keeps pure black background, clock, and UDFPS ring, hiding shortcuts.
        val aodBitmap = screenshotRule.captureScreen("lockscreen-v5-aod") {
            VibeLockscreen(
                state = armedState.copy(isDozing = true),
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        assertEquals(AndroidColor.BLACK, aodBitmap.getPixel(100, 1400))
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.UDFPS_RING).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.PAIR_ROW).assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.FOOTER).assertDoesNotExist()
    }

    /**
     * Fingerprint unavailable (after a restart until the PIN is entered): AOSP's lock icon on the
     * sensor, where a 100 ms press opens the bouncer (owner 2026-12-26, Pixel PIN screen closing).
     */
    @Test
    fun lockedUdfpsShowsALockOnTheSensorThatOpensTheBouncerOnALongPress() {
        val sensor = UdfpsSensorPixels(centerXPx = 636f, centerYPx = 2089f, radiusPx = 98f)
        var longPresses = 0
        val state = VibeLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Locked(sensor, longPressMillis = 100),
        )
        val bitmap = screenshotRule.captureScreen("lockscreen-v5-udfps-locked") {
            VibeLockscreen(
                state = state,
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
                onLockIconLongPress = {
                    longPresses++
                    true
                },
            )
        }
        assertEquals(DisplayProfile.REFERENCE_PHONE.widthPx, bitmap.width)
        val rule = screenshotRule.composeRule

        // A lock, not the fingerprint ring, centred on the sensor.
        rule.onNodeWithTag(VibeLockscreenTags.UDFPS_RING).assertDoesNotExist()
        val icon = rule.onNodeWithTag(VibeLockscreenTags.LOCK_ICON)
        icon.assertContentDescriptionEquals("Locked")
        val bounds = icon.getUnclippedBoundsInRoot()
        assertEquals(
            sensor.centerXDp(DisplayProfile.REFERENCE_PHONE.density),
            (bounds.left.value + bounds.right.value) / 2f,
            0.5f,
        )
        assertEquals(
            sensor.centerYDp(DisplayProfile.REFERENCE_PHONE.density),
            (bounds.top.value + bounds.bottom.value) / 2f,
            0.5f,
        )

        // A quick tap is not a long press.
        icon.performTouchInput {
            down(center)
            up()
        }
        rule.waitForIdle()
        assertEquals(0, longPresses)

        // A swipe that starts on the lock is not a long press either.
        icon.performTouchInput { swipeUp(startY = centerY, endY = centerY - 600f, durationMillis = 200) }
        rule.waitForIdle()
        assertEquals(0, longPresses)

        // Held past 100 ms (AOSP config_udfpsDeviceEntryIconLongPress): one long press.
        icon.performTouchInput {
            down(center)
            advanceEventTime(150)
            up()
        }
        rule.waitForIdle()
        assertEquals(1, longPresses)
    }

    @Test
    fun directBootLockedNeverQueriesCalendarAndExposesZeroPrivateStrings() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()

        FakeCalendarProvider.reset(throwOnQuery = true)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )

        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 1)

        val fixedNow = LocalDateTime.of(2026, 12, 13, 20, 39)
        val controller = VibeLockscreenController(
            context = ctx,
            clockNow = { fixedNow },
            epochMillisNow = { fixedNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            localeProvider = { Locale.UK },
            isUserUnlockedProvider = { false },
            hasReadCalendarPermissionProvider = { true },
            ioExecutor = syncExecutor,
        )
        controller.start()
        try {
            assertEquals(0, FakeCalendarProvider.queryCount.get())
            assertNull(controller.state.value.nextEvent)

            screenshotRule.composeRule.setContent {
                LiveVibeLockscreen(
                    bridge = VibeLockscreenBridgeState(
                        udfpsState = UdfpsLockState.NotArmed,
                        notificationIcons = listOf(
                            VibeLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
                        ),
                        onUnlock = {},
                    ),
                    locale = Locale.UK,
                    controller = controller,
                )
            }
            screenshotRule.composeRule.waitForIdle()

            screenshotRule.composeRule
                .onNodeWithTag(VibeLockscreenTags.NOTIFICATION_ICONS)
                .assertIsDisplayed()
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("Anna", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("998877", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("dentist", substring = true).fetchSemanticsNodes().size)
        } finally {
            controller.stop()
        }
    }

    @Test
    fun privateNotificationsDisabledSkipsCalendarQueryEvenWhenUnlocked() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FakeCalendarProvider.reset(throwOnQuery = true)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )

        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 0)

        val fixedNow = LocalDateTime.of(2026, 12, 13, 20, 39)
        val controller = VibeLockscreenController(
            context = ctx,
            clockNow = { fixedNow },
            epochMillisNow = { fixedNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            localeProvider = { Locale.UK },
            isUserUnlockedProvider = { true },
            hasReadCalendarPermissionProvider = { true },
            ioExecutor = syncExecutor,
        )
        controller.start()
        try {
            assertEquals(0, FakeCalendarProvider.queryCount.get())
            assertNull(controller.state.value.nextEvent)
            assertTrue(controller.state.value.showLockscreenNotifications)
            assertFalse(controller.state.value.allowPrivateNotifications)
        } finally {
            controller.stop()
        }
    }

    @Test
    fun unlockedWithPrivateAllowedQueriesRealCalendarEventAndFormatsNextLine() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fixedNow = LocalDateTime.of(2026, 12, 13, 20, 39)
        val eventStart = LocalDateTime.of(2026, 12, 14, 9, 30)
        val eventStartMs = eventStart.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        FakeCalendarProvider.reset(
            throwOnQuery = false,
            eventTitle = "Design review",
            eventBeginMs = eventStartMs,
        )
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )

        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 1)

        val controller = VibeLockscreenController(
            context = ctx,
            clockNow = { fixedNow },
            epochMillisNow = { fixedNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            localeProvider = { Locale.UK },
            isUserUnlockedProvider = { true },
            hasReadCalendarPermissionProvider = { true },
            ioExecutor = syncExecutor,
        )
        controller.start()
        try {
            assertEquals(1, FakeCalendarProvider.queryCount.get())
            assertEquals("Mon 09:30  Design review", controller.state.value.nextEvent)
        } finally {
            controller.stop()
        }
    }

    @Test
    fun noUnlockSliderSwipeUpAnywhereAndTheAccessibilityEnterActionUnlock() {
        var unlockClicks = 0
        val state = VibeLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            udfpsState = UdfpsLockState.NotArmed,
        )
        screenshotRule.composeRule.setContent {
            VibeLockscreen(
                state = state,
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = { unlockClicks++ },
            )
        }
        val rule = screenshotRule.composeRule
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Swipe up to unlock").assertDoesNotExist()

        // A swipe up from the middle of the empty lock face, where the slider used to be.
        rule.onNodeWithTag(VibeLockscreenTags.ROOT).performTouchInput {
            swipeUp(startY = height * 0.7f, endY = height * 0.1f)
        }
        rule.waitForIdle()
        assertEquals(1, unlockClicks)

        // Accessibility: the AOSP lock icon's "enter device" click action.
        val root = rule.onNodeWithTag(VibeLockscreenTags.ROOT)
        root.assert(
            SemanticsMatcher("onClick labelled enter device") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == ENTER_DEVICE_ACTION_LABEL
            }
        )
        root.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(2, unlockClicks)
    }

    @Test
    fun torchAndCameraTracksBothSwipeLeftToRightAndBackIsANoOp() {
        var torchClicks = 0
        var cameraClicks = 0
        var unlockClicks = 0
        var controlDowns = 0

        val state = VibeLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.NotArmed,
        )

        screenshotRule.composeRule.setContent {
            VibeLockscreen(
                state = state,
                onToggleTorch = { torchClicks++ },
                onOpenCamera = { cameraClicks++ },
                onUnlock = { unlockClicks++ },
                enableInternalSwipeUp = false,
                onControlPointerDown = { controlDowns++ },
            )
        }
        val rule = screenshotRule.composeRule
        rule.waitForIdle()

        // 1. The torch track swipes left to right, like the camera track (owner 2026-12-21);
        //    a swipe to the left does nothing.
        rule.onNodeWithContentDescription("Swipe right to turn on the torch").performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - 500f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(0, torchClicks)
        rule.onNodeWithContentDescription("Swipe right to turn on the torch").performTouchInput {
            swipeRight(startX = left + 10f, endX = right + 500f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(1, torchClicks)
        // Both track drags were reported to falsing before the track consumed them.
        assertEquals(2, controlDowns)

        // 2. Swipe right on camera knob triggers onOpenCamera after the v5.1 260 ms delay.
        rule.mainClock.autoAdvance = false
        try {
            rule.onNodeWithContentDescription("Swipe right to open the camera").performTouchInput {
                swipeRight(startX = centerX, endX = centerX + 500f)
            }
            rule.mainClock.advanceTimeBy(100L)
            assertEquals(0, cameraClicks)
            rule.mainClock.advanceTimeBy(250L)
            assertEquals(1, cameraClicks)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()

        // 3b. Keyboard activation (DPAD_RIGHT) on the camera knob also triggers onOpenCamera.
        val cameraKnobNode = rule.onNodeWithContentDescription("Swipe right to open the camera")
        cameraKnobNode.requestFocus()
        cameraKnobNode.performKeyPress(
            androidx.compose.ui.input.key.KeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)),
        )
        rule.mainClock.advanceTimeBy(350L)
        rule.waitForIdle()
        assertEquals(2, cameraClicks)

        // 4. Back key on lock screen is a no-op.
        rule.onNodeWithTag(VibeLockscreenTags.ROOT).performKeyPress(
            androidx.compose.ui.input.key.KeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)),
        )
        assertEquals(1, torchClicks)
        assertEquals(2, cameraClicks)
        // Three track drags; the key presses are not pointer input.
        assertEquals(3, controlDowns)
        assertEquals(0, unlockClicks)

        // 5. Verify secure camera intent contract.
        val camIntent = VibeLockscreenController.buildSecureCameraIntent()
        assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE, camIntent.action)
        assertTrue((camIntent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) != 0)
        assertTrue((camIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun dpmUnavailableFailsClosedOnNotificationsAndCamera() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FakeCalendarProvider.reset(throwOnQuery = true)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 1)
        val noDpmContext = object : android.content.ContextWrapper(ctx) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.DEVICE_POLICY_SERVICE) null else super.getSystemService(name)
        }
        val fixedNow = LocalDateTime.of(2026, 12, 13, 20, 39)
        val controller = VibeLockscreenController(
            context = noDpmContext,
            clockNow = { fixedNow },
            epochMillisNow = { fixedNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            localeProvider = { Locale.UK },
            isUserUnlockedProvider = { true },
            hasReadCalendarPermissionProvider = { true },
            ioExecutor = syncExecutor,
        )
        controller.start()
        try {
            val st = controller.state.value
            assertTrue(st.dpmDisableSecureNotifications)
            assertTrue(st.dpmDisableUnredactedNotifications)
            assertFalse(st.cameraAvailable)
            assertNull(st.nextEvent)
            assertEquals(0, FakeCalendarProvider.queryCount.get())
        } finally {
            controller.stop()
        }
    }

    @Test
    fun bridgePolicyOverridesGateCalendarAndHideTorchWithoutBridgeCallback() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FakeCalendarProvider.reset(throwOnQuery = true)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, 1)
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 1)

        val fixedNow = LocalDateTime.of(2026, 12, 13, 20, 39)
        val controller = VibeLockscreenController(
            context = ctx,
            clockNow = { fixedNow },
            epochMillisNow = { fixedNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            localeProvider = { Locale.UK },
            isUserUnlockedProvider = { true },
            hasReadCalendarPermissionProvider = { true },
            ioExecutor = syncExecutor,
        )
        controller.setBridgePolicyOverrides(
            showLockscreenNotifications = false,
            allowPrivateNotifications = false,
        )
        controller.start()
        try {
            assertEquals(0, FakeCalendarProvider.queryCount.get())
            assertFalse(controller.state.value.showLockscreenNotifications)
            assertFalse(controller.state.value.allowPrivateNotifications)

            screenshotRule.composeRule.setContent {
                LiveVibeLockscreen(
                    bridge = VibeLockscreenBridgeState(
                        udfpsState = UdfpsLockState.NotArmed,
                        showLockscreenNotifications = false,
                        allowPrivateNotifications = false,
                        hasTorch = true,
                        onToggleTorch = null,
                        onUnlock = {},
                    ),
                    locale = Locale.UK,
                    controller = controller,
                )
            }
            screenshotRule.composeRule.waitForIdle()
            screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.TORCH_BUTTON).assertDoesNotExist()
            screenshotRule.composeRule.onNodeWithTag(VibeLockscreenTags.NOTIFICATION_ICONS).assertDoesNotExist()
        } finally {
            controller.stop()
        }
    }

    @Test
    fun keyguardTimeUpdateRefreshesTheClock() {
        // A doze pulse wakes the screen: ACTION_TIME_TICK was not delivered while asleep, but
        // KeyguardService.onScreenTurningOn -> KeyguardUpdateMonitor.triggerTimeUpdate ->
        // onTimeChanged reaches the bridge as timeUpdates.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var now = LocalDateTime.of(2026, 12, 24, 14, 24)
        val controller = VibeLockscreenController(
            context = ctx,
            clockNow = { now },
            epochMillisNow = { now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            localeProvider = { Locale.UK },
            isUserUnlockedProvider = { false },
            hasReadCalendarPermissionProvider = { false },
            ioExecutor = syncExecutor,
        )
        controller.start()
        try {
            var timeUpdates by mutableStateOf(0)
            screenshotRule.composeRule.setContent {
                LiveVibeLockscreen(
                    bridge = VibeLockscreenBridgeState(isDozing = true, timeUpdates = timeUpdates),
                    locale = Locale.UK,
                    controller = controller,
                )
            }
            screenshotRule.composeRule.waitForIdle()
            screenshotRule.composeRule.onNodeWithText(VibeLockscreenLogic.formatV5Clock(now)).assertExists()

            now = LocalDateTime.of(2026, 12, 24, 14, 25)
            timeUpdates++
            screenshotRule.composeRule.waitForIdle()
            screenshotRule.composeRule.onNodeWithText(VibeLockscreenLogic.formatV5Clock(now)).assertExists()
        } finally {
            controller.stop()
        }
    }

    private fun countCreamPixelsInAnnulus(
        bitmap: Bitmap,
        cx: Int,
        cy: Int,
        minRadius: Int,
        maxRadius: Int,
    ): Int {
        val minR2 = minRadius * minRadius
        val maxR2 = maxRadius * maxRadius
        var count = 0
        for (y in (cy - maxRadius)..(cy + maxRadius)) {
            if (y !in 0 until bitmap.height) continue
            for (x in (cx - maxRadius)..(cx + maxRadius)) {
                if (x !in 0 until bitmap.width) continue
                val dx = x - cx
                val dy = y - cy
                val d2 = dx * dx + dy * dy
                if (d2 in minR2..maxR2) {
                    val p = bitmap.getPixel(x, y)
                    if (AndroidColor.red(p) > 150 && AndroidColor.green(p) > 140 && AndroidColor.blue(p) > 120) {
                        count++
                    }
                }
            }
        }
        return count
    }

    class FakeCalendarProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            queryCount.incrementAndGet()
            if (throwOnQuery) {
                throw AssertionError("CalendarContract.Instances must NOT be queried while locked/private-disabled!")
            }
            val title = eventTitle ?: return MatrixCursor(arrayOf("title", "begin"))
            return MatrixCursor(arrayOf("title", "begin")).apply {
                addRow(arrayOf(title, eventBeginMs))
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

        companion object {
            val queryCount = AtomicInteger(0)
            @Volatile var throwOnQuery: Boolean = false
            @Volatile var eventTitle: String? = null
            @Volatile var eventBeginMs: Long = 0L

            fun reset(
                throwOnQuery: Boolean = false,
                eventTitle: String? = null,
                eventBeginMs: Long = 0L,
            ) {
                queryCount.set(0)
                this.throwOnQuery = throwOnQuery
                this.eventTitle = eventTitle
                this.eventBeginMs = eventBeginMs
            }
        }
    }
}
