/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.ComponentName
import android.graphics.Rect
import android.os.Process
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.vibeos.ui.theme.VibeTheme
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class HomeScreenScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun homeControlsMeetTouchTargetsAndPassTileBoundsOnLaunch() {
        val launchedTargets = mutableListOf<Pair<HomeAppTarget, Rect?>>()
        var notificationsOpened = false
        var communicationOpened = false

        val state = HomeUiState(
            clockText = "8:23",
            weather = null,
            calendarEvent = HomeGlanceData("Design review", "3:30 PM"),
        )

        screenshotRule.captureScreen(name = "launcher-home-v5-interactive") {
            VibeTheme {
                HomeScreen(
                    state = state,
                    onOpenTarget = { target, bounds -> launchedTargets.add(target to bounds) },
                    onExpandNotifications = { notificationsOpened = true },
                    onOpenCommunication = { communicationOpened = true },
                )
            }
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("8:23").assertIsDisplayed()
        rule.onNodeWithText("Design review").assertIsDisplayed()
        rule.onNodeWithText("3:30 PM").assertIsDisplayed()

        // Top grabber opens notifications & quick settings.
        rule.onNodeWithContentDescription("Open notifications and quick settings")
            .assertIsDisplayed()
            .performClick()
        assertTrue(notificationsOpened)

        // Communication heading opens the Communication category screen.
        rule.onNodeWithText("Communication").assertIsDisplayed().performClick()
        assertTrue(communicationOpened)

        // Every one of the 17 Home targets meets 64 dp size and launches with valid tile bounds.
        for (target in HomeAppTarget.entries) {
            rule.onNodeWithContentDescription(target.label)
                .assertWidthIsEqualTo(64.dp)
                .assertHeightIsAtLeast(64.dp)
                .performClick()
        }

        assertEquals(HomeAppTarget.entries, launchedTargets.map { it.first })
        val phoneBounds = launchedTargets.first().second
        assertNotNull("Expected non-null tile sourceBounds for Phone launch", phoneBounds)
        assertTrue("Expected positive tile width", (phoneBounds?.width() ?: 0) > 0)
        assertEquals(phoneBounds?.width(), phoneBounds?.height())
    }

    @Test
    fun homeRemainsReachableInCompactViewport() {
        var openedSettings = false
        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                Box(Modifier.size(width = 424.dp, height = 424.dp)) {
                    HomeScreen(
                        state = HomeUiState(clockText = "9:41"),
                        onOpenTarget = { target, _ ->
                            if (target == HomeAppTarget.Phone) openedSettings = true
                        },
                        onExpandNotifications = {},
                        onOpenCommunication = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Phone").assertIsDisplayed().performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun homeTargetResolutionPrefersVibeosAppsAndProvidesSettingsFallbacks() {
        val user = Process.myUserHandle()
        val allApps = listOf(
            InstalledApp(ComponentName("com.android.dialer", ".Dialtacts"), user, 0L, "Phone", KnownTool.Phone, 'P', false),
            InstalledApp(ComponentName("org.vibeos.phone", ".PhoneActivity"), user, 0L, "Phone", KnownTool.Phone, 'P', false),
            InstalledApp(ComponentName("com.oplus.camera", "org.vibeos.camera.CameraActivity"), user, 0L, "Camera", KnownTool.Camera, 'C', false),
            InstalledApp(ComponentName("org.vibeos.listen", ".ListenActivity"), user, 0L, "Listen", KnownTool.Listen, 'L', false),
            InstalledApp(ComponentName("org.vibeos.photos", ".PhotosActivity"), user, 0L, "Photos", KnownTool.Photos, 'P', false),
            InstalledApp(ComponentName("org.vibeos.files", ".FilesActivity"), user, 0L, "Files", KnownTool.Files, 'F', false),
        )

        assertEquals("org.vibeos.phone", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Phone, allApps)?.packageName)
        assertEquals("com.oplus.camera", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Camera, allApps)?.packageName)
        assertEquals("org.vibeos.listen", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Music, allApps)?.packageName)
        assertEquals("org.vibeos.listen", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Podcasts, allApps)?.packageName)
        assertEquals("org.vibeos.photos", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Videos, allApps)?.packageName)
        assertEquals("org.vibeos.files", HomeAppTarget.resolveInstalledApp(HomeAppTarget.Files, allApps)?.packageName)

        assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, HomeAppTarget.Camera.fallbackIntents().first().action)
        assertEquals(HomeAppTarget.ACTION_VIBEOS_SETTINGS_BATTERY, HomeAppTarget.Battery.fallbackIntents().first().action)
        assertTrue(HomeAppTarget.Battery.fallbackIntents().any { it.action == android.content.Intent.ACTION_POWER_USAGE_SUMMARY })
        assertTrue(HomeAppTarget.Network.fallbackIntents().any { it.action == HomeAppTarget.ACTION_VIBEOS_SETTINGS_INTERNET })
    }

    @Test
    fun clockAndDateFormattersMatchV5SpecAndRespectLocale() {
        assertEquals("12:05", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 0, 5)))
        assertEquals("8:23", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 8, 23)))
        assertEquals("12:00", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 12, 0)))
        assertEquals("3:30", formatV5HomeClock(LocalDateTime.of(2026, 12, 18, 15, 30)))

        val sample = LocalDateTime.of(2026, 12, 13, 20, 6)
        val enDate = formatHomeDate(sample, Locale.UK)
        val elDate = formatHomeDate(sample, Locale.forLanguageTag("el-GR"))
        assertEquals("Sunday 13 December", enDate)
        assertNotEquals("Greek locale date must not stay frozen in English", enDate, elDate)
        assertEquals(
            listOf("Sun 13 Dec", "13 Dec", "13"),
            formatStatusDateCandidates(sample.toLocalDate(), Locale.UK),
        )
    }
}
