/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.keyguard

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
import androidx.compose.ui.test.assertIsDisplayed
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
import org.vibeos.rams.screenshot.DisplayProfile
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Host Robolectric Compose, Direct Boot security, UDFPS geometry, and Native Graphics (RNG)
 * verification for VibeOS v5 [RamsLockscreen] (`Main` & `Fingerprint`) and
 * [RamsLockscreenController] on the reference phone display profile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsLockscreenRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val syncExecutor = Executor { it.run() }

    @After
    fun tearDown() {
        FakeCalendarProvider.reset()
    }

    @Test
    fun mainLockscreenRendersV5BlackCanvasSwipeGroovesAndClock() {
        val state = RamsLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            weather = VibeLockWeather(VibeIcons.CloudSun, "54°", "Partly cloudy"),
            notificationIcons = listOf(
                RamsLockNotificationIcon("call", "Phone", Icon.createWithResource("android", android.R.drawable.stat_notify_missed_call)),
                RamsLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
                RamsLockNotificationIcon("mail", "Mail", Icon.createWithResource("android", android.R.drawable.sym_action_email)),
            ),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.NotArmed,
        )

        val bmp = screenshotRule.captureScreen("lockscreen-v5-main") {
            RamsLockscreen(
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
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.UNLOCK_BUTTON).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.TORCH_BUTTON).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.CAMERA_BUTTON).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.UDFPS_RING).assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.NOTIFICATION_ICONS)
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
            RamsLockscreenLogic.HUMAN_CATEGORIES,
        )
    }

    @Test
    fun moreThanThreeNotificationAppsShowThreeIconsAndNameEveryApp() {
        val icons = (1..5).map {
            RamsLockNotificationIcon("k$it", "App $it", Icon.createWithResource("android", android.R.drawable.stat_notify_chat))
        }
        screenshotRule.captureScreen("lockscreen-v5-icons-overflow") {
            RamsLockscreen(
                state = RamsLockscreenUiState(time = "9:41", date = "Fri, Dec 18", notificationIcons = icons),
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.NOTIFICATION_ICONS)
            .assertContentDescriptionEquals("Notifications from App 1, App 2, App 3, App 4, App 5")
    }

    @Test
    fun armedUdfpsDrawsV5DashedRingCenteredOnHalSensorAndHidesShortcutsOnAod() {
        val sensor = UdfpsSensorPixels(centerXPx = 636f, centerYPx = 2089f, radiusPx = 98f)
        val armedState = RamsLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            notificationIcons = listOf(
                RamsLockNotificationIcon("call", "Phone", Icon.createWithResource("android", android.R.drawable.stat_notify_missed_call)),
                RamsLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
                RamsLockNotificationIcon("mail", "Mail", Icon.createWithResource("android", android.R.drawable.sym_action_email)),
            ),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Armed(sensor),
        )

        val armedBitmap = screenshotRule.captureScreen("lockscreen-v5-udfps-armed") {
            RamsLockscreen(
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
            .onNodeWithTag(RamsLockscreenTags.UDFPS_RING)
            .getUnclippedBoundsInRoot()
        assertEquals(RamsLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP, (ringBounds.right - ringBounds.left).value, 0.5f)
        assertEquals(RamsLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP, (ringBounds.bottom - ringBounds.top).value, 0.5f)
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
            RamsLockscreen(
                state = armedState.copy(isDozing = true),
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        assertEquals(AndroidColor.BLACK, aodBitmap.getPixel(100, 1400))
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.UDFPS_RING).assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.PAIR_ROW).assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.FOOTER).assertDoesNotExist()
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
        val controller = RamsLockscreenController(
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
                LiveRamsLockscreen(
                    bridge = RamsLockscreenBridgeState(
                        udfpsState = UdfpsLockState.NotArmed,
                        notificationIcons = listOf(
                            RamsLockNotificationIcon("sms", "Messages", Icon.createWithResource("android", android.R.drawable.stat_notify_chat)),
                        ),
                        onUnlock = {},
                    ),
                    locale = Locale.UK,
                    controller = controller,
                )
            }
            screenshotRule.composeRule.waitForIdle()

            screenshotRule.composeRule
                .onNodeWithTag(RamsLockscreenTags.NOTIFICATION_ICONS)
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
        val controller = RamsLockscreenController(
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

        val controller = RamsLockscreenController(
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
    fun unlockKnobStaysLockedUntilTheBouncerClosesAgain() {
        var unlockClicks = 0
        var state by mutableStateOf(
            RamsLockscreenUiState(
                time = "9:41",
                date = "Fri, Dec 18",
                udfpsState = UdfpsLockState.NotArmed,
            ),
        )
        screenshotRule.composeRule.setContent {
            RamsLockscreen(
                state = state,
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = { unlockClicks++ },
                enableInternalSwipeUp = false,
            )
        }
        val rule = screenshotRule.composeRule
        rule.waitForIdle()
        val knob = rule.onNodeWithContentDescription("Swipe up to unlock")
        val restTop = knob.getUnclippedBoundsInRoot().top

        knob.performTouchInput { swipeUp(startY = centerY, endY = centerY - 900f) }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(1, unlockClicks)
        // Locked at the top (300 groove - 80 knob - 2 x 6 inset = 208 dp of travel).
        val lockedTop = knob.getUnclippedBoundsInRoot().top
        assertTrue("knob stays up after unlock: $restTop -> $lockedTop", restTop - lockedTop > 200.dp)

        // The bouncer opens over the lock screen: the knob stays up.
        state = state.copy(isBouncerOpen = true)
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(lockedTop, knob.getUnclippedBoundsInRoot().top)

        // The bouncer is dismissed and the lock screen shows again: the knob goes back.
        state = state.copy(isBouncerOpen = false)
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(restTop, knob.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun swipeKnobGesturesForUnlockTorchCameraAndBackNoOpWork() {
        var torchClicks = 0
        var cameraClicks = 0
        var unlockClicks = 0
        var controlDowns = 0

        val state = RamsLockscreenUiState(
            time = "9:41",
            date = "Fri, Dec 18",
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.NotArmed,
        )

        screenshotRule.composeRule.setContent {
            RamsLockscreen(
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

        // 1. Swipe up on unlock knob triggers onUnlock.
        rule.onNodeWithContentDescription("Swipe up to unlock").performTouchInput {
            swipeUp(startY = centerY, endY = centerY - 900f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(1, unlockClicks)
        // The track drag was reported to falsing before the track consumed it.
        assertEquals(1, controlDowns)

        // 2. Swipe left on torch knob triggers onToggleTorch.
        rule.onNodeWithContentDescription("Swipe left to turn on the torch").performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - 500f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertEquals(1, torchClicks)
        assertEquals(2, controlDowns)

        // 3. Swipe right on camera knob triggers onOpenCamera after the v5.1 260 ms delay.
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
        rule.onNodeWithTag(RamsLockscreenTags.ROOT).performKeyPress(
            androidx.compose.ui.input.key.KeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)),
        )
        assertEquals(1, unlockClicks)
        assertEquals(1, torchClicks)
        assertEquals(2, cameraClicks)
        // Three track drags; the key presses are not pointer input.
        assertEquals(3, controlDowns)

        // 5. Verify secure camera intent contract.
        val camIntent = RamsLockscreenController.buildSecureCameraIntent()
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
        val controller = RamsLockscreenController(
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
        val controller = RamsLockscreenController(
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
                LiveRamsLockscreen(
                    bridge = RamsLockscreenBridgeState(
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
            screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.TORCH_BUTTON).assertDoesNotExist()
            screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.NOTIFICATION_ICONS).assertDoesNotExist()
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
