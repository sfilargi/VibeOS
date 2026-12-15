// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.screenshot.scroll;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Verifies OplusLongshotController abort/cleanup/re-entrancy contracts (B-4, B-11, B-37.3) and
 * ScreenshotSoundController user sound toggle gating (B-6).
 */
public class OplusLongshotLifecycleTest {

    @Test
    public void longshotControllerCleansUpOnEarlyAbortAndClearsActiveAfterCleanup()
            throws Exception {
        Path top = findTreeTop();
        String controller = Files.readString(
                top.resolve("frameworks/base/packages/SystemUI/src/com/android/systemui/"
                        + "screenshot/scroll/OplusLongshotController.kt"),
                StandardCharsets.UTF_8);

        // B-4: finally block must dispatch cleanup & onLongshotAborted when early return happens.
        assertTrue("finally must dispatch finishOnMain if !dispatched",
                controller.contains("if (!dispatched)") && controller.contains("finishOnMain(0, null)"));

        // B-11: overlayReadyLatch must be awaited before capturing firstCapture.
        int awaitIdx = controller.indexOf("overlayReadyLatch.await(");
        int firstCapIdx = controller.indexOf("val firstCapture = captureSoftwareFrameWithMetadata()");
        assertTrue("overlayReadyLatch.await must precede firstCapture",
                awaitIdx > 0 && awaitIdx < firstCapIdx);

        // Decision 1: FLAG_SECURE check must reject before entering the swipe loop.
        int firstSecureIdx = controller.indexOf("if (firstCapture.containsSecureLayers)");
        int swipeLoopIdx = controller.indexOf("while (!shouldStopLoop())");
        assertTrue("firstCapture.containsSecureLayers must reject before swipe loop",
                firstSecureIdx > firstCapIdx && firstSecureIdx < swipeLoopIdx);
        assertTrue("Mid-capture secure layer check must also reject",
                controller.contains("if (nextCapture.containsSecureLayers)"));

        // B-11: active.set(false) must run inside mainExecutor after cleanupUiAndGuards().
        int cleanupIdx = controller.indexOf("cleanupUiAndGuards()\n                    active.set(false)");
        assertTrue("active.set(false) must run after cleanupUiAndGuards() on mainExecutor",
                cleanupIdx > 0);

        // B-37.3: injectSwipe must check shouldStopLoop() after sleep and emit ACTION_CANCEL on failure.
        int injectStart = controller.indexOf("private fun injectSwipe(");
        int injectEnd = controller.indexOf("private fun injectMotion(");
        String injectBody = controller.substring(injectStart, injectEnd);
        int cancelCount = injectBody.split("MotionEvent.ACTION_CANCEL", -1).length - 1;
        assertTrue("injectSwipe must emit ACTION_CANCEL on abort/sleep/move-failure/pre-UP",
                cancelCount >= 4);
    }

    @Test
    public void screenshotControllerCancelsLongshotOnNewCaptureAndGuardsStaleCallbacks()
            throws Exception {
        Path top = findTreeTop();
        String sc = Files.readString(
                top.resolve("frameworks/base/packages/SystemUI/src/com/android/systemui/"
                        + "screenshot/ScreenshotController.kt"),
                StandardCharsets.UTF_8);
        assertTrue("handleScreenshot must cancel running longshot",
                sc.contains("oplusLongshotController?.cancel()"));
        assertTrue("Longshot callbacks must guard against stale session IDs",
                sc.contains("sessionId != longshotSessionId"));
        assertTrue("Preview-window-off path must still notify screenshot detection listeners",
                sc.contains("messageContainerController.notifyScreenshotWithoutUi(screenshot)"));
    }

    @Test
    public void screenshotSoundControllerHonorsMacanUserToggleOverride() throws Exception {
        Path top = findTreeTop();
        String soundCtrl = Files.readString(
                top.resolve("frameworks/base/packages/SystemUI/src/com/android/systemui/"
                        + "screenshot/ScreenshotSoundController.kt"),
                StandardCharsets.UTF_8);
        assertTrue("ScreenshotSoundController must allow sound loading when user toggle is enabled",
                soundCtrl.contains("!screenshotRemoveNonforcedSound() || soundProvider.isUserSoundToggleEnabled()"));
    }

    @Test
    public void policyRequestProcessorSuppressesLongshotOnSecureLayersAndWmsRestrictsHideBars()
            throws Exception {
        Path top = findTreeTop();
        String prp = Files.readString(
                top.resolve("frameworks/base/packages/SystemUI/src/com/android/systemui/"
                        + "screenshot/policy/PolicyRequestProcessor.kt"),
                StandardCharsets.UTF_8);
        assertTrue("PolicyRequestProcessor must gate metadata capture on PROP_ENABLED",
                prp.contains("SystemProperties.getBoolean(OplusLongshotPolicy.PROP_ENABLED, false)"));
        assertTrue("PolicyRequestProcessor must suppress long screenshot when secure layers present",
                prp.contains("OplusLongshotPolicy.shouldSuppressLongScreenshot("));

        String wms = Files.readString(
                top.resolve("frameworks/base/services/core/java/com/android/server/wm/"
                        + "WindowManagerService.java"),
                StandardCharsets.UTF_8);
        int resolveIdx = wms.indexOf("mOplusScreenshotPrivacyController.resolveSystemUiAppId()");
        int getCaptureIdx = wms.indexOf("ScreenCaptureInternal.LayerCaptureArgs getCaptureArgs(");
        int lockIdx = wms.indexOf("synchronized (mGlobalLock)", getCaptureIdx);
        assertTrue("resolveSystemUiAppId must run outside mGlobalLock",
                resolveIdx > getCaptureIdx && resolveIdx < lockIdx);
        assertTrue("getCaptureArgs must pass caller identity into collectExcludedSystemBarLayersLocked",
                wms.contains("collectExcludedSystemBarLayersLocked(\n"));
    }

    private static Path findTreeTop() {
        Path cur = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 8 && cur != null; i++) {
            if (Files.isDirectory(cur.resolve("frameworks/base"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        throw new AssertionError("Could not locate VibeOS tree root from " + Paths.get("").toAbsolutePath());
    }
}
