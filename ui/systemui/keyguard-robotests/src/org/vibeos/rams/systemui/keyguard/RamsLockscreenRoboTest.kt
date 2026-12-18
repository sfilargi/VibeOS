/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.keyguard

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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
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
import org.vibeos.rams.design.DeviceSpec
import org.vibeos.rams.design.GridSpec
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Rams
import org.vibeos.rams.ledger.LedgerClassifier
import org.vibeos.rams.ledger.LedgerContract
import org.vibeos.rams.ledger.LedgerCountProvider
import org.vibeos.rams.ledger.LedgerRepository
import org.vibeos.rams.ledger.NotificationSignal
import org.vibeos.rams.ledger.SqliteLedgerBackingStore
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

/**
 * Host Robolectric Compose, Direct Boot security, UDFPS geometry, and Native Graphics (RNG)
 * screenshot verification for [RamsLockscreen] and [RamsLockscreenController] at exact
 * OnePlus 15R (`macan`) geometry (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsLockscreenRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val syncExecutor = Executor { it.run() }

    @After
    fun tearDown() {
        LedgerRepository.setInstanceForTesting(null)
        FakeCalendarProvider.reset()
    }

    @Test
    fun lockFaceMatchesStorybookGolden() {
        val state = RamsLockscreenUiState(
            time = "20:39",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            ledgerCounts = RamsLockscreenLedgerCounts(peopleCount = 3, machineCount = 3),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.NotArmed,
        )

        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "lockscreen-face",
            expectedContent = StorybookScreens.getValue("lock"),
            actualContent = {
                MockScreen {
                    RamsLockscreenContent(
                        state = state,
                        onToggleTorch = {},
                        onOpenCamera = {},
                        onUnlock = {},
                    )
                }
            },
        )
        assertTrue(
            "Expected RamsLockscreen face to match StorybookScreens[\"lock\"], got SSIM=${result.ssim}",
            result.ssim >= 0.99,
        )
    }

    @Test
    fun armedUdfpsDrawsSingle8dpUnlitInkRingCenteredOnMacanSensor() {
        val armedState = RamsLockscreenUiState(
            time = "20:39",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            ledgerCounts = RamsLockscreenLedgerCounts(peopleCount = 3, machineCount = 3),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Armed(UdfpsSensorPixels.MACAN),
        )

        val armedBitmap = screenshotRule.captureScreen("lockscreen-udfps-armed-decision8b") {
            // Production lockscreen is transparent over the paper-white system wallpaper.
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsLockscreen(
                    state = armedState,
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                )
            }
        }
        assertEquals(DeviceSpec.WIDTH_PX, armedBitmap.width)
        assertEquals(DeviceSpec.HEIGHT_PX, armedBitmap.height)

        // Verify the semantics node is exactly 8 x 8 dp centred on (212.0 dp, 696.33 dp).
        val ringBounds = screenshotRule.composeRule
            .onNodeWithTag(RamsLockscreenTags.UDFPS_RING)
            .getUnclippedBoundsInRoot()
        assertEquals(GridSpec.LIGHT_DP, (ringBounds.right - ringBounds.left).value, 0.5f)
        assertEquals(GridSpec.LIGHT_DP, (ringBounds.bottom - ringBounds.top).value, 0.5f)
        val centerXDp = (ringBounds.left.value + ringBounds.right.value) / 2f
        val centerYDp = (ringBounds.top.value + ringBounds.bottom.value) / 2f
        assertEquals(DeviceSpec.UDFPS_CENTER_X_DP, centerXDp, 0.5f)
        assertEquals(DeviceSpec.UDFPS_CENTER_Y_DP, centerYDp, 0.5f)

        // Exact pixel verification around macan sensor centre (636, 2089) px:
        // 1. Interior centre (636, 2089) is pure Rams.Paper (unlit socket, no orange dot).
        assertEquals(
            "UDFPS ring centre must be pure Paper (unlit Light(false))",
            PAPER_ARGB,
            armedBitmap.getPixel(636, 2089),
        )
        // 2. Zero orange pixels anywhere inside the full 196 x 196 px sensor box [538..734, 1991..2187].
        assertEquals(
            "Armed UDFPS indicator must be unlit (zero orange pixels)",
            0,
            countOrangePixels(armedBitmap, left = 538, top = 1991, right = 734, bottom = 2187),
        )
        // 3. Dark Rams.Ink stroke pixels present on the 8 dp ring (r ~ 8..13 px around (636, 2089)).
        val ringInkPixels = countDarkInkPixelsInAnnulus(
            armedBitmap,
            cx = 636,
            cy = 2089,
            minRadius = 7,
            maxRadius = 14,
        )
        assertTrue(
            "Expected Rams.Ink pixels along the 8 dp ring circumference, found $ringInkPixels",
            ringInkPixels >= 80,
        )
        // 4. Everything outside radius 16 px inside the 196 x 196 px sensor box is 100% pure Paper
        //    (proving zero fingerprint icon, zero ripple, and zero glow).
        val outerNonPaper = countNonPaperOutsideRadius(
            armedBitmap,
            left = 538,
            top = 1991,
            right = 734,
            bottom = 2187,
            cx = 636,
            cy = 2089,
            excludeRadius = 16,
        )
        assertEquals(
            "No icon, ripple, or glow may be drawn outside the 8 dp ring in the sensor box",
            0,
            outerNonPaper,
        )

        // When NotArmed (e.g. BFU / lockout / no enrolled fingerprint), zero ring is drawn.
        val unarmedBitmap = screenshotRule.captureScreen("lockscreen-udfps-not-armed") {
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsLockscreen(
                    state = armedState.copy(udfpsState = UdfpsLockState.NotArmed),
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                )
            }
        }
        screenshotRule.composeRule
            .onNodeWithTag(RamsLockscreenTags.UDFPS_RING)
            .assertDoesNotExist()
        assertEquals(
            "Unarmed lock face must leave the entire sensor box pure Paper",
            0,
            countNonPaperPixels(unarmedBitmap, left = 538, top = 1991, right = 734, bottom = 2187),
        )
    }

    @Test
    fun lockscreenIsTransparentOverPaperWhiteAndAdaptsToDarkWallpaperAndAod() {
        val baseState = RamsLockscreenUiState(
            time = "20:39",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            ledgerCounts = RamsLockscreenLedgerCounts(peopleCount = 3, machineCount = 3),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Armed(UdfpsSensorPixels.MACAN),
        )

        // 1. Paper-white wallpaper (#F2F2F0) with supportsDarkText = true:
        //    transparent background shows #F2F2F0, clock and UDFPS ring draw in dark ink.
        val paperBitmap = screenshotRule.captureScreen("lockscreen-wallpaper-paper") {
            Box(Modifier.fillMaxSize().background(Rams.Paper)) {
                RamsLockscreen(
                    state = baseState.copy(supportsDarkText = true, isDozing = false),
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                )
            }
        }
        assertEquals(PAPER_ARGB, paperBitmap.getPixel(100, 1400))
        assertTrue(
            "Expected dark clock pixels over paper-white wallpaper",
            countDarkPixels(paperBitmap, left = 60, top = 550, right = 900, bottom = 950) > 2000,
        )
        assertTrue(
            "Expected dark UDFPS ring pixels over paper-white wallpaper",
            countDarkInkPixelsInAnnulus(paperBitmap, cx = 636, cy = 2089, minRadius = 7, maxRadius = 14) >= 80,
        )

        // 2. Dark wallpaper (#102040) with supportsDarkText = false:
        //    proves RamsLockscreen is genuinely transparent (background stays #102040)
        //    and flips clock + UDFPS ring to crisp white.
        val darkWallpaperArgb = 0xFF102040.toInt()
        val darkBitmap = screenshotRule.captureScreen("lockscreen-wallpaper-dark") {
            Box(Modifier.fillMaxSize().background(Color(darkWallpaperArgb))) {
                RamsLockscreen(
                    state = baseState.copy(supportsDarkText = false, isDozing = false),
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                )
            }
        }
        assertEquals(
            "Transparent lockscreen must let dark wallpaper pixels show through unmodified",
            darkWallpaperArgb,
            darkBitmap.getPixel(100, 1400),
        )
        assertTrue(
            "Expected white clock pixels over dark wallpaper",
            countLightPixels(darkBitmap, left = 60, top = 550, right = 900, bottom = 950) > 2000,
        )
        assertTrue(
            "Expected white UDFPS ring pixels over dark wallpaper",
            countLightPixelsInAnnulus(darkBitmap, cx = 636, cy = 2089, minRadius = 7, maxRadius = 14) >= 80,
        )

        // 3. AOD (isDozing = true) over black LightRevealScrim (#000000):
        //    even when the lock wallpaper is light (supportsDarkText = true), AOD stays black
        //    with white clock text and hides interactive buttons.
        val aodBitmap = screenshotRule.captureScreen("lockscreen-aod-black") {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                RamsLockscreen(
                    state = baseState.copy(supportsDarkText = true, isDozing = true),
                    onToggleTorch = {},
                    onOpenCamera = {},
                    onUnlock = {},
                )
            }
        }
        assertEquals(AndroidColor.BLACK, aodBitmap.getPixel(100, 1400))
        assertTrue(
            "Expected white clock pixels on black AOD",
            countLightPixels(aodBitmap, left = 60, top = 550, right = 900, bottom = 950) > 2000,
        )
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.PAIR_ROW).assertDoesNotExist()
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.FOOTER).assertDoesNotExist()
    }

    @Test
    fun udfpsSensorBoundingBoxDoesNotOverlapFaceOrPairRow() {
        val state = RamsLockscreenUiState(
            time = "20:39",
            date = "Sunday 13 December",
            nextEvent = "Mon 09:30  Design review",
            ledgerCounts = RamsLockscreenLedgerCounts(peopleCount = 3, machineCount = 3),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Armed(UdfpsSensorPixels.MACAN),
        )

        screenshotRule.composeRule.setContent {
            RamsLockscreen(
                state = state,
                onToggleTorch = {},
                onOpenCamera = {},
                onUnlock = {},
            )
        }
        screenshotRule.composeRule.waitForIdle()

        val faceBounds = screenshotRule.composeRule
            .onNodeWithTag(RamsLockscreenTags.FACE_SECTION)
            .getUnclippedBoundsInRoot()
        val pairRowBounds = screenshotRule.composeRule
            .onNodeWithTag(RamsLockscreenTags.PAIR_ROW)
            .getUnclippedBoundsInRoot()
        val footerBounds = screenshotRule.composeRule
            .onNodeWithTag(RamsLockscreenTags.FOOTER)
            .getUnclippedBoundsInRoot()

        val macan = UdfpsSensorPixels.MACAN
        val udfpsTopDp = macan.topDp() // 663.67 dp
        val udfpsBottomDp = macan.bottomDp() // 729.00 dp

        assertTrue(
            "Face + Ledger bottom (${faceBounds.bottom.value} dp) must be well above UDFPS top ($udfpsTopDp dp)",
            faceBounds.bottom.value < 430f && faceBounds.bottom.value < udfpsTopDp,
        )
        assertTrue(
            "PairRow top (${pairRowBounds.top.value} dp) must sit below UDFPS bottom ($udfpsBottomDp dp)",
            pairRowBounds.top.value > udfpsBottomDp,
        )
        assertEquals(RamsLockscreenLogic.PAIR_ROW_TOP_DP, pairRowBounds.top.value, 1.5f)
        assertEquals(GridSpec.FOOTER_TOP_DP, footerBounds.top.value, 1.5f)
        assertTrue(
            "Verified macan UDFPS touch box must not overlap Face or PairRow",
            macan.isClearOfContent(
                upperContentBottomDp = faceBounds.bottom.value,
                lowerControlsTopDp = pairRowBounds.top.value,
            ),
        )
    }

    @Test
    fun directBootLockedNeverQueriesCalendarAndExposesZeroPrivateStrings() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()

        // Register a Calendar provider that fails the test immediately if queried during Direct Boot.
        FakeCalendarProvider.reset(throwOnQuery = true)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )

        // Wire real LedgerCountProvider in BFU locked mode with private notification content.
        var ceOpened = false
        val db = SqliteLedgerBackingStore(ctx, dbName = "lockscreen_bfu_test.db")
        val repo = LedgerRepository(
            appContext = ctx,
            initiallyUnlocked = false,
            backingStoreFactory = {
                ceOpened = true
                db
            },
            notifyCountsChanged = {},
        )
        LedgerRepository.setInstanceForTesting(repo)
        Robolectric.buildContentProvider(LedgerCountProvider::class.java).create(
            ProviderInfo().apply { authority = LedgerContract.COUNTS_AUTHORITY },
        )
        repo.onNotificationPosted(
            NotificationSignal(
                key = "bfu-person-1",
                packageName = "org.vibeos.messages",
                uid = 10011,
                appLabel = "Messages",
                postedAtMillis = 1_000L,
                title = "Anna Weber",
                text = "Secret code 998877",
                category = LedgerClassifier.CATEGORY_MESSAGE,
            ),
        )
        repo.onNotificationPosted(
            NotificationSignal(
                key = "bfu-machine-1",
                packageName = "org.vibeos.calendar",
                uid = 10013,
                appLabel = "Calendar",
                postedAtMillis = 2_000L,
                title = "Calendar",
                text = "Private dentist appointment",
                category = LedgerClassifier.CATEGORY_EVENT,
            ),
        )

        // Even with LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS = 1 and READ_CALENDAR granted,
        // Direct Boot (isUserUnlocked = false) must block CalendarContract queries completely.
        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
            1,
        )
        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
            1,
        )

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
            assertEquals(
                "CalendarContract must NEVER be queried during Direct Boot (BFU)",
                0,
                FakeCalendarProvider.queryCount.get(),
            )
            assertFalse("CE Ledger SQLite must not be touched during Direct Boot", ceOpened)
            assertNull("Next event must be null while user is locked", controller.state.value.nextEvent)
            assertEquals(1, controller.state.value.ledgerCounts.peopleCount)
            assertEquals(1, controller.state.value.ledgerCounts.machineCount)
            assertTrue(controller.state.value.ledgerCounts.lockedMode)

            // Render LiveRamsLockscreen and verify ONLY the count sentence appears — zero PII.
            screenshotRule.composeRule.setContent {
                LiveRamsLockscreen(
                    bridge = RamsLockscreenBridgeState(
                        udfpsState = UdfpsLockState.NotArmed,
                        onUnlock = {},
                    ),
                    locale = Locale.UK,
                    controller = controller,
                )
            }
            screenshotRule.composeRule.waitForIdle()

            screenshotRule.composeRule
                .onNodeWithText("1 from people and 1 from machines in the Ledger.")
                .assertIsDisplayed()
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("Anna", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("998877", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("dentist", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, screenshotRule.composeRule.onAllNodesWithText("Next", substring = true).fetchSemanticsNodes().size)
        } finally {
            controller.stop()
            db.close()
        }
    }

    @Test
    fun privateNotificationsDisabledSkipsCalendarQueryEvenWhenUnlocked() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FakeCalendarProvider.reset(throwOnQuery = true)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(
            ProviderInfo().apply { authority = CalendarContract.AUTHORITY },
        )

        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
            1,
        )
        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
            0,
        )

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
            assertEquals(
                "CalendarContract must not be queried when LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS == 0",
                0,
                FakeCalendarProvider.queryCount.get(),
            )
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

        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
            1,
        )
        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
            1,
        )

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
    fun torchCameraUnlockSwipeUpAndBackNoOpBehaveCorrectly() {
        var torchClicks = 0
        var cameraClicks = 0
        var unlockClicks = 0

        val state = RamsLockscreenUiState(
            time = "20:39",
            date = "Sunday 13 December",
            nextEvent = null,
            ledgerCounts = RamsLockscreenLedgerCounts(0, 0),
            hasTorch = true,
            torchOn = false,
            cameraAvailable = true,
            udfpsState = UdfpsLockState.Armed(UdfpsSensorPixels.MACAN),
        )

        screenshotRule.composeRule.setContent {
            RamsLockscreen(
                state = state,
                onToggleTorch = { torchClicks++ },
                onOpenCamera = { cameraClicks++ },
                onUnlock = { unlockClicks++ },
            )
        }
        screenshotRule.composeRule.waitForIdle()

        // 1. Direct button taps.
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.TORCH_BUTTON).performClick()
        assertEquals(1, torchClicks)

        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.CAMERA_BUTTON).performClick()
        assertEquals(1, cameraClicks)

        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.UNLOCK_BUTTON).performClick()
        assertEquals(1, unlockClicks)

        // 2. Stationary tap on macan UDFPS sensor (636, 2089) must NOT trigger swipe-up unlock.
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.ROOT).performTouchInput {
            down(Offset(636f, 2089f))
            advanceEventTime(100L)
            up()
        }
        assertEquals(1, unlockClicks)

        // 3. Short upward drag (60 dp = 180 px < 120 dp threshold) must NOT unlock.
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.ROOT).performTouchInput {
            swipeUp(startY = 1800f, endY = 1620f)
        }
        assertEquals(1, unlockClicks)

        // 4. Vertical upward swipe > 120 dp (200 dp = 600 px) anywhere on the face unlocks.
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.ROOT).performTouchInput {
            swipeUp(startY = 1800f, endY = 1200f)
        }
        assertEquals(2, unlockClicks)

        // 5. Back key on the lock face is a no-op (triggers neither unlock nor any other act).
        screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.ROOT).performKeyPress(
            androidx.compose.ui.input.key.KeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)),
        )
        assertEquals(2, unlockClicks)
        assertEquals(1, torchClicks)
        assertEquals(1, cameraClicks)

        // 6. Verify secure camera intent contract matches CameraIntents.DEFAULT_SECURE_CAMERA_INTENT_ACTION.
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
        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
            1,
        )
        Settings.Secure.putInt(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
            1,
        )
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
            assertTrue("DPM unavailable must disable secure notifications", st.dpmDisableSecureNotifications)
            assertTrue("DPM unavailable must disable unredacted notifications", st.dpmDisableUnredactedNotifications)
            assertFalse("DPM unavailable must disable lockscreen camera", st.cameraAvailable)
            assertNull("Calendar next event must stay null when DPM is unavailable", st.nextEvent)
            assertEquals(0, FakeCalendarProvider.queryCount.get())
            assertFalse(
                RamsLockscreenLogic.canShowLedgerCounts(
                    showLockscreenNotifications = st.showLockscreenNotifications,
                    dpmDisableSecureNotifications = st.dpmDisableSecureNotifications,
                ),
            )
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

            // Without FlashlightInteractor bridge callback, Torch button must stay hidden.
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
            screenshotRule.composeRule.onNodeWithTag(RamsLockscreenTags.LEDGER_SENTENCE).assertDoesNotExist()
        } finally {
            controller.stop()
        }
    }

    private fun countNonPaperPixels(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (bitmap.getPixel(x, y) != PAPER_ARGB) count++
            }
        }
        return count
    }

    private fun countOrangePixels(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val p = bitmap.getPixel(x, y)
                val r = AndroidColor.red(p)
                val g = AndroidColor.green(p)
                val b = AndroidColor.blue(p)
                if (r > 180 && g in 90..190 && b < 80) count++
            }
        }
        return count
    }

    private fun countDarkInkPixelsInAnnulus(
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
            for (x in (cx - maxRadius)..(cx + maxRadius)) {
                val dx = x - cx
                val dy = y - cy
                val d2 = dx * dx + dy * dy
                if (d2 in minR2..maxR2) {
                    val p = bitmap.getPixel(x, y)
                    val r = AndroidColor.red(p)
                    val g = AndroidColor.green(p)
                    val b = AndroidColor.blue(p)
                    if (r < 120 && g < 120 && b < 120) count++
                }
            }
        }
        return count
    }

    private fun countNonPaperOutsideRadius(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        cx: Int,
        cy: Int,
        excludeRadius: Int,
    ): Int {
        val exR2 = excludeRadius * excludeRadius
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val dx = x - cx
                val dy = y - cy
                if (dx * dx + dy * dy > exR2 && bitmap.getPixel(x, y) != PAPER_ARGB) {
                    count++
                }
            }
        }
        return count
    }

    private fun countDarkPixels(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val p = bitmap.getPixel(x, y)
                if (AndroidColor.red(p) < 80 && AndroidColor.green(p) < 80 && AndroidColor.blue(p) < 80) {
                    count++
                }
            }
        }
        return count
    }

    private fun countLightPixels(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in left until right) {
                val p = bitmap.getPixel(x, y)
                if (AndroidColor.red(p) > 200 && AndroidColor.green(p) > 200 && AndroidColor.blue(p) > 200) {
                    count++
                }
            }
        }
        return count
    }

    private fun countLightPixelsInAnnulus(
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
            for (x in (cx - maxRadius)..(cx + maxRadius)) {
                val dx = x - cx
                val dy = y - cy
                val d2 = dx * dx + dy * dy
                if (d2 in minR2..maxR2) {
                    val p = bitmap.getPixel(x, y)
                    if (AndroidColor.red(p) > 200 && AndroidColor.green(p) > 200 && AndroidColor.blue(p) > 200) {
                        count++
                    }
                }
            }
        }
        return count
    }

    /** Spying ContentProvider for `CalendarContract.AUTHORITY` in Direct Boot / privacy tests. */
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
                throw AssertionError("CalendarContract must not be queried when locked or private disallowed: $uri")
            }
            val cursor = MatrixCursor(
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN),
            )
            val title = eventTitle
            if (title != null) {
                cursor.addRow(arrayOf<Any>(title, eventBeginMs))
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0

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

    companion object {
        private const val PAPER_ARGB: Int = 0xFFF2F2F0.toInt()
    }
}
