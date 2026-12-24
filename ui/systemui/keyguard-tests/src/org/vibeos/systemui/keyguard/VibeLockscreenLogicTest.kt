/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.keyguard

import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.design.GridSpec
import org.vibeos.design.VibeWallpaperContrastSpec

class VibeLockscreenLogicTest {

    @Test
    fun oneIconPerAppKeepsTheFirstEntryOfEachAppInShadeOrder() {
        // Stavmail (uid 10200) in an alerting and a silent auto-group, Phone (10050) once,
        // and Stavmail for another user (1010200).
        val entries = listOf(
            "mail-alerting" to 10200,
            "missed-call" to 10050,
            "mail-silent" to 10200,
            "mail-work-profile" to 1010200,
        )
        assertEquals(
            listOf("mail-alerting" to 10200, "missed-call" to 10050, "mail-work-profile" to 1010200),
            VibeLockscreenLogic.oneIconPerApp(entries) { it.second },
        )
        assertEquals(emptyList<Pair<String, Int>>(), VibeLockscreenLogic.oneIconPerApp(emptyList<Pair<String, Int>>()) { it.second })
    }

    @Test
    fun pulsingIconsComeFirstSoTheyAreNeverBehindTheOverflowDot() {
        val icons = listOf("a" to false, "b" to false, "c" to false, "mail" to true, "e" to false)
        assertEquals(
            listOf("mail" to true, "a" to false, "b" to false, "c" to false, "e" to false),
            VibeLockscreenLogic.pulsingFirst(icons) { it.second },
        )
        assertEquals(icons.take(2), VibeLockscreenLogic.pulsingFirst(icons.take(2)) { it.second })
    }

    @Test
    fun onlyCallsMessagesConversationsAndMailAreHumanNotifications() {
        fun facts(
            category: String? = null,
            isMessaging: Boolean = false,
            isConversation: Boolean = false,
            isFromDefaultPhoneApp: Boolean = false,
        ) = VibeLockNotificationFacts(category, isMessaging, isConversation, isFromDefaultPhoneApp)

        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(category = "email")))
        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(category = "call")))
        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(category = "missed_call")))
        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(category = "msg")))
        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(isMessaging = true)))
        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(isConversation = true)))
        assertTrue(VibeLockscreenLogic.isHumanNotification(facts(isFromDefaultPhoneApp = true)))

        assertFalse(VibeLockscreenLogic.isHumanNotification(facts()))
        assertFalse(VibeLockscreenLogic.isHumanNotification(facts(category = "promo")))
        assertFalse(VibeLockscreenLogic.isHumanNotification(facts(category = "social")))
        assertFalse(VibeLockscreenLogic.isHumanNotification(facts(category = "event")))
        assertFalse(VibeLockscreenLogic.isHumanNotification(facts(category = "transport")))
        assertFalse(VibeLockscreenLogic.isHumanNotification(facts(category = "alarm")))
    }

    @Test
    fun nextEventQueryIsStrictlyGatedOnDirectBootAndPrivateNotificationSetting() {
        // Direct Boot (BFU): must NEVER query CalendarContract even if every other flag is true.
        assertFalse(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = false,
                allowPrivateNotifications = true,
                showLockscreenNotifications = true,
                dpmDisableUnredactedNotifications = false,
                dpmDisableSecureNotifications = false,
                hasReadCalendarPermission = true,
            ),
        )

        // Unlocked, but LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS == 0: must NOT query.
        assertFalse(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = true,
                allowPrivateNotifications = false,
                showLockscreenNotifications = true,
                dpmDisableUnredactedNotifications = false,
                dpmDisableSecureNotifications = false,
                hasReadCalendarPermission = true,
            ),
        )

        // Unlocked + allowPrivate, but showLockscreenNotifications == false: must NOT query.
        assertFalse(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = true,
                allowPrivateNotifications = true,
                showLockscreenNotifications = false,
            ),
        )

        // DPM disables unredacted or secure notifications: must NOT query.
        assertFalse(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = true,
                allowPrivateNotifications = true,
                dpmDisableUnredactedNotifications = true,
            ),
        )
        assertFalse(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = true,
                allowPrivateNotifications = true,
                dpmDisableSecureNotifications = true,
            ),
        )

        // Missing READ_CALENDAR permission: must NOT query.
        assertFalse(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = true,
                allowPrivateNotifications = true,
                hasReadCalendarPermission = false,
            ),
        )

        // All gates satisfied: query permitted.
        assertTrue(
            VibeLockscreenLogic.canQueryNextEvent(
                isUserUnlocked = true,
                allowPrivateNotifications = true,
                showLockscreenNotifications = true,
                dpmDisableUnredactedNotifications = false,
                dpmDisableSecureNotifications = false,
                hasReadCalendarPermission = true,
            ),
        )
    }

    @Test
    fun lockscreenNotificationVisibilityAndCameraPolicyGates() {
        assertTrue(VibeLockscreenLogic.canShowLockscreenNotifications(true, false))
        assertFalse(VibeLockscreenLogic.canShowLockscreenNotifications(false, false))
        assertFalse(VibeLockscreenLogic.canShowLockscreenNotifications(true, true))

        assertTrue(VibeLockscreenLogic.canLaunchSecureCamera(true, false, false))
        assertFalse(VibeLockscreenLogic.canLaunchSecureCamera(false, false, false))
        assertFalse(VibeLockscreenLogic.canLaunchSecureCamera(true, true, false))
        assertFalse(VibeLockscreenLogic.canLaunchSecureCamera(true, false, true))
    }

    @Test
    fun clockAndNextEventFormatMatchHomeScreenExactly() {
        val now = LocalDateTime.of(2026, 12, 13, 20, 39)
        assertEquals("20:39", VibeLockscreenLogic.formatLockTime(now))
        assertEquals("Sunday 13 December", VibeLockscreenLogic.formatLockDate(now, Locale.UK))

        val sameDayEvent = LocalDateTime.of(2026, 12, 13, 21, 15)
        assertEquals(
            "21:15  Evening call",
            VibeLockscreenLogic.formatNextEvent(now, sameDayEvent, "Evening call", Locale.UK),
        )

        val nextDayEvent = LocalDateTime.of(2026, 12, 14, 9, 30)
        assertEquals(
            "Mon 09:30  Design review",
            VibeLockscreenLogic.formatNextEvent(now, nextDayEvent, "  Design review  ", Locale.UK),
        )

        assertNull(VibeLockscreenLogic.formatNextEvent(now, nextDayEvent, "   ", Locale.UK))
        assertNull(VibeLockscreenLogic.formatNextEvent(now, nextDayEvent, null, Locale.UK))
    }

    @Test
    fun udfpsSensorGeometryAndRingPlacementScaleWithLiveDensity() {
        val sensor = UdfpsSensorPixels(centerXPx = 636f, centerYPx = 2089f, radiusPx = 98f)
        val density = 3.0f
        assertEquals(636f, sensor.centerXPx, 0.01f)
        assertEquals(2089f, sensor.centerYPx, 0.01f)
        assertEquals(98f, sensor.radiusPx, 0.01f)

        // Exact dp coordinates at 480 dpi (3.0x): (212.0 dp, 696.33 dp), radius 32.67 dp.
        assertEquals(212.0f, sensor.centerXDp(density), 0.02f)
        assertEquals(696.33f, sensor.centerYDp(density), 0.02f)
        assertEquals(32.67f, sensor.radiusDp(density), 0.02f)

        // Vertical touch band: 663.67..729.00 dp.
        assertEquals(663.67f, sensor.topDp(density), 0.02f)
        assertEquals(729.00f, sensor.bottomDp(density), 0.02f)

        // Different display density (e.g. 2.625x / 420 dpi) scales proportionally.
        val otherDensity = 2.625f
        assertEquals(636f / otherDensity, sensor.centerXDp(otherDensity), 0.02f)
        assertEquals(2089f / otherDensity, sensor.centerYDp(otherDensity), 0.02f)

        // Single 8 dp unlit ring centred on (212.0 dp, 696.33 dp):
        // top-left sits at (208.0 dp, 692.33 dp).
        val (ringLeftDp, ringTopDp) = sensor.ringTopLeftDp(density = density)
        assertEquals(208.0f, ringLeftDp, 0.02f)
        assertEquals(692.33f, ringTopDp, 0.02f)
        assertEquals(sensor.centerXDp(density), ringLeftDp + GridSpec.LIGHT_DP / 2f, 0.01f)
        assertEquals(sensor.centerYDp(density), ringTopDp + GridSpec.LIGHT_DP / 2f, 0.01f)

        assertTrue(
            "UDFPS band 663.67..729.00 dp must sit strictly between upper (< 420 dp) and lower (795 dp)",
            sensor.isClearOfContent(
                upperContentBottomDp = 420f,
                lowerControlsTopDp = 795f,
                density = density,
            ),
        )
        assertFalse(
            "Overlap with upper content must be rejected",
            sensor.isClearOfContent(upperContentBottomDp = 670f, lowerControlsTopDp = 795f, density = density),
        )
        assertFalse(
            "Overlap with lower controls must be rejected",
            sensor.isClearOfContent(upperContentBottomDp = 390f, lowerControlsTopDp = 720f, density = density),
        )
    }

    @Test
    fun swipeUpUnlockRequiresVerticalDragExceeding120Dp() {
        val density = 3.0f // 3.0x -> 120 dp = 360 px
        // Stationary touch (e.g. ultrasonic fingerprint press) must never trigger unlock.
        assertFalse(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(0f, 0f, density))
        // Short upward drag (100 dp = 300 px) must not trigger.
        assertFalse(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(0f, 300f, density))
        // Exactly at 120 dp (360 px) must not trigger (strictly > 120 dp).
        assertFalse(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(0f, 360f, density))
        // Downward drag must never trigger.
        assertFalse(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(0f, -500f, density))
        // Predominantly horizontal diagonal drag must not trigger.
        assertFalse(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(450f, 400f, density))
        assertFalse(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(-450f, 400f, density))
        // Predominantly vertical upward swipe > 120 dp triggers unlock.
        assertTrue(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(40f, 365f, density))
        assertTrue(VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(-60f, 500f, density))
    }

    @Test
    fun lockscreenWallpaperContrastSelectsDarkOnPaperLightOnDarkAndWhiteOnAod() {
        assertTrue(VibeWallpaperContrastSpec.supportsDarkText(VibeWallpaperContrastSpec.HINT_SUPPORTS_DARK_TEXT))
        assertFalse(VibeWallpaperContrastSpec.supportsDarkText(0))

        // Paper-white default wallpaper (#F2F2F0) -> HINT_SUPPORTS_DARK_TEXT -> dark text, no shadow.
        val onPaper = VibeWallpaperContrastSpec.lockscreenPaletteFor(supportsDarkText = true, isDozing = false)
        assertEquals(VibeWallpaperContrastSpec.DARK_TEXT_PALETTE, onPaper)
        assertEquals(0xFF000000L, onPaper.primaryTextArgb)
        assertFalse(onPaper.hasTextShadow)

        // Dark wallpaper -> light text with drop shadow.
        val onDark = VibeWallpaperContrastSpec.lockscreenPaletteFor(supportsDarkText = false, isDozing = false)
        assertEquals(VibeWallpaperContrastSpec.LIGHT_TEXT_PALETTE, onDark)
        assertEquals(0xFFFFFFFFL, onDark.primaryTextArgb)
        assertTrue(onDark.hasTextShadow)

        // Black AOD overrides light-wallpaper hints to white text with no shadow.
        val onAod = VibeWallpaperContrastSpec.lockscreenPaletteFor(supportsDarkText = true, isDozing = true)
        assertEquals(VibeWallpaperContrastSpec.AOD_TEXT_PALETTE, onAod)
        assertEquals(0xFFFFFFFFL, onAod.primaryTextArgb)
        assertFalse(onAod.hasTextShadow)
    }
}
