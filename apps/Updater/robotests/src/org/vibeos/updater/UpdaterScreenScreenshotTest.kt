/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.updater

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class UpdaterScreenScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val baseState = UpdaterUiState(
        currentBuild = "VibeOS 19 · build 2026121501 · slot _a",
        channel = "Stable",
    )

    @Test
    fun formatAndReducerLogic() {
        assertEquals("0 B", UpdaterFormat.bytes(0L))
        assertEquals("512 B", UpdaterFormat.bytes(512L))
        assertEquals("42 KB", UpdaterFormat.bytes(42_000L))
        assertEquals("412 MB", UpdaterFormat.bytes(412_000_000L))
        assertEquals("1.4 GB", UpdaterFormat.bytes(1_400_000_000L))
        assertEquals("Stable", UpdaterFormat.channel("stable"))
        assertEquals(
            "VibeOS 19 · build 2026121501 · slot _a",
            UpdaterFormat.currentBuild("19", "2026121501", "_a"),
        )

        val downloadingKnown = UpdaterReducer.onEngineStatus(
            state = baseState,
            status = UpdaterReducer.STATUS_DOWNLOADING,
            percent = 412f / 1400f,
            knownTotalBytes = 1_400_000_000L,
        )
        assertEquals(UpdaterPhase.DOWNLOADING, downloadingKnown.phase)
        assertEquals("Downloading · 412 MB of 1.4 GB", downloadingKnown.statusText)
        assertEquals("29%", downloadingKnown.heroHeadline)
        assertTrue(downloadingKnown.showProgressMeter)
        assertEquals("Install", downloadingKnown.actionLabel)
        assertFalse(downloadingKnown.actionEnabled)

        val downloadingUnknown = UpdaterReducer.onEngineStatus(
            state = baseState,
            status = UpdaterReducer.STATUS_DOWNLOADING,
            percent = 0.42f,
            knownTotalBytes = -1L,
        )
        assertEquals("Downloading · 42%", downloadingUnknown.statusText)

        val verifying = UpdaterReducer.onEngineStatus(
            state = downloadingKnown,
            status = UpdaterReducer.STATUS_VERIFYING,
            percent = 0.65f,
        )
        assertEquals("Verifying · 65%", verifying.statusText)
        assertFalse(verifying.actionEnabled)

        val finalizing = UpdaterReducer.onEngineStatus(
            state = verifying,
            status = UpdaterReducer.STATUS_FINALIZING,
            percent = 0.90f,
        )
        assertEquals("Finishing · 90%", finalizing.statusText)

        val ready = UpdaterReducer.onEngineStatus(
            state = finalizing,
            status = UpdaterReducer.STATUS_UPDATED_NEED_REBOOT,
            percent = 1.0f,
        )
        assertEquals(UpdaterPhase.NEED_REBOOT, ready.phase)
        assertEquals("Installed", ready.heroHeadline)
        assertFalse(ready.showProgressMeter)
        assertEquals("The update is installed. Restart to finish.", ready.statusText)
        assertEquals("Restart", ready.actionLabel)
        assertTrue(ready.actionEnabled)

        // SUCCESS and UPDATED_BUT_NOT_ACTIVE leave state unchanged.
        assertEquals(ready, UpdaterReducer.onEngineComplete(ready, UpdaterReducer.ERROR_SUCCESS))
        assertEquals(
            ready,
            UpdaterReducer.onEngineComplete(ready, UpdaterReducer.ERROR_UPDATED_BUT_NOT_ACTIVE),
        )

        // Real error code transitions to ERROR with red sentence.
        val failed = UpdaterReducer.onEngineComplete(downloadingKnown, 20)
        assertEquals(UpdaterPhase.ERROR, failed.phase)
        assertTrue(failed.isError)
        assertEquals("The update failed (error 20).", failed.statusText)
        assertTrue(failed.actionEnabled)

        // Synchronous Engine.apply() exception transitions to ERROR without crashing.
        val applyFailed = UpdaterReducer.onStartError(
            baseState.copy(phase = UpdaterPhase.PREPARING, availableBuild = 2026121601L),
            "Update already running",
        )
        assertEquals(UpdaterPhase.ERROR, applyFailed.phase)
        assertTrue(applyFailed.isError)
        assertEquals("Could not start update: Update already running", applyFailed.statusText)
        assertEquals("Install", applyFailed.actionLabel)
        assertTrue(applyFailed.actionEnabled)
    }

    @Test
    fun renderIdleDownloadingAndReadyStates() {
        var checkClicks = 0
        var backClicks = 0

        val idleBitmap = screenshotRule.captureV5Screen("UpdaterIdle") {
            UpdaterScreenContent(
                state = baseState,
                onBack = { backClicks++ },
                onAction = { checkClicks++ },
            )
        }
        assertDimensionsAndV5Surface(idleBitmap)
        screenshotRule.composeRule.onNodeWithText("System update").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Ready").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
        screenshotRule.composeRule.onNodeWithText("Check now").assertIsEnabled().performClick()
        assertEquals(1, backClicks)
        assertEquals(1, checkClicks)

        val upToDateState = baseState.copy(phase = UpdaterPhase.UP_TO_DATE)
        val upToDateBitmap = screenshotRule.captureV5Screen("UpdaterUpToDate") {
            UpdaterScreenContent(state = upToDateState)
        }
        assertDimensionsAndV5Surface(upToDateBitmap)
        screenshotRule.composeRule.onNodeWithText("Up to date").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Your system is up to date.").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Check now").assertIsEnabled()

        val availableState = baseState.copy(
            phase = UpdaterPhase.AVAILABLE,
            availableBuild = 2026121601L,
            availableIncremental = true,
        )
        val availableBitmap = screenshotRule.captureV5Screen("UpdaterAvailable") {
            UpdaterScreenContent(state = availableState)
        }
        assertDimensionsAndV5Surface(availableBitmap)
        screenshotRule.composeRule.onNodeWithText("Available").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Build 2026121601 is ready (incremental).").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Install").assertIsEnabled()

        val downloadingState = UpdaterReducer.onEngineStatus(
            state = availableState,
            status = UpdaterReducer.STATUS_DOWNLOADING,
            percent = 412f / 1400f,
            knownTotalBytes = 1_400_000_000L,
        )
        val downloadingBitmap = screenshotRule.captureV5Screen("UpdaterDownloading") {
            UpdaterScreenContent(state = downloadingState)
        }
        assertDimensionsAndV5Surface(downloadingBitmap)
        screenshotRule.composeRule.onNodeWithText("29%").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Downloading · 412 MB of 1.4 GB").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Install").assertIsNotEnabled()
        assertTrue(
            "Downloading screen should contain VibeOS v5 orange (#F26B1F) progress meter fill",
            containsColor(downloadingBitmap, 0xFFF26B1F.toInt(), tolerance = 12),
        )

        val readyState = UpdaterReducer.onEngineStatus(
            state = downloadingState,
            status = UpdaterReducer.STATUS_UPDATED_NEED_REBOOT,
            percent = 1.0f,
        )
        val readyBitmap = screenshotRule.captureV5Screen("UpdaterReady") {
            UpdaterScreenContent(state = readyState)
        }
        assertDimensionsAndV5Surface(readyBitmap)
        screenshotRule.composeRule.onNodeWithText("Installed").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("The update is installed. Restart to finish.").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Restart").assertIsEnabled()

        val errorState = UpdaterReducer.onEngineComplete(downloadingState, 20)
        val errorBitmap = screenshotRule.captureV5Screen("UpdaterError") {
            UpdaterScreenContent(state = errorState)
        }
        assertDimensionsAndV5Surface(errorBitmap)
        screenshotRule.composeRule.onNodeWithText("Failed").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("The update failed (error 20).").assertIsDisplayed()
        assertTrue(
            "Error screen should contain VibeOS v5 orange (#F26B1F) accent pixels",
            containsColor(errorBitmap, 0xFFF26B1F.toInt(), tolerance = 12),
        )
    }

    @Test
    fun checkJobServiceAwaitsEngineLatchAndReschedulesOnIoException() {
        val service = org.robolectric.Robolectric.setupService(CheckJobService::class.java)

        // 1. Timeout when update_engine never reports status -> requests reschedule.
        val unbound = Engine.createForTesting()
        val timedOutReschedule = service.runCheck(
            unbound,
            { null },
            20L,
            java.util.concurrent.TimeUnit.MILLISECONDS,
        )
        assertTrue("Timeout awaiting update_engine bind should request reschedule", timedOutReschedule)

        // 2. Latch unblocks as soon as onStatusUpdate fires; transient IOException requests reschedule.
        val ready = Engine.createForTesting()
        val callbackThread = Thread {
            ready.dispatchStatusUpdate(android.os.UpdateEngine.UpdateStatusConstants.IDLE, 0f)
        }
        callbackThread.start()
        val ioReschedule = service.runCheck(
            ready,
            { throw java.io.IOException("Simulated transient network failure") },
            2L,
            java.util.concurrent.TimeUnit.SECONDS,
        )
        callbackThread.join(1_000L)
        assertTrue("Transient IOException should request reschedule", ioReschedule)

        // 3. Clean check with no update -> does not request reschedule.
        val cleanReschedule = service.runCheck(
            ready,
            { null },
            2L,
            java.util.concurrent.TimeUnit.SECONDS,
        )
        assertEquals(false, cleanReschedule)
    }

    private fun assertDimensionsAndV5Surface(bitmap: Bitmap) {
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
        // Mid-page open VibeOS v5 background region must be exact #000000.
        val sample = bitmap.getPixel(bitmap.width / 2, (bitmap.height * 0.72f).toInt())
        assertEquals(0xFF000000.toInt(), sample)
    }

    private fun containsColor(bitmap: Bitmap, argb: Int, tolerance: Int): Boolean {
        val tr = (argb shr 16) and 0xFF
        val tg = (argb shr 8) and 0xFF
        val tb = argb and 0xFF
        for (y in 360 until 1200 step 2) {
            for (x in 60 until bitmap.width - 60 step 2) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if (kotlin.math.abs(r - tr) <= tolerance &&
                    kotlin.math.abs(g - tg) <= tolerance &&
                    kotlin.math.abs(b - tb) <= tolerance
                ) {
                    return true
                }
            }
        }
        return false
    }
}
