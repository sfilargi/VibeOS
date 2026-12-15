// SPDX-License-Identifier: Apache-2.0
package com.android.server.wm;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OplusScreenRecordPrivacyPolicyTest {

    @Test
    public void hidesStockSystemUiWindowsFromScreenRecording() {
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                OplusScreenRecordPrivacyPolicy.TYPE_STATUS_BAR, "StatusBar"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                OplusScreenRecordPrivacyPolicy.TYPE_NAVIGATION_BAR, "NavigationBar0"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                OplusScreenRecordPrivacyPolicy.TYPE_NAVIGATION_BAR_PANEL, "NavPanel"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                OplusScreenRecordPrivacyPolicy.TYPE_NOTIFICATION_SHADE, "NotificationShade"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                OplusScreenRecordPrivacyPolicy.TYPE_STATUS_BAR_SUB_PANEL, "HeadsUp"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                2038, "NotificationHeadsUp"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                2038, "Simple Banner Window"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                2038, "SeedlingCard"));
    }

    @Test
    public void neverHidesRegularAppWindowsOrNavigationBarSettings() {
        assertFalse(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                1, "com.android.settings/com.android.settings.Settings"));
        assertFalse(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                1, "com.android.settings/.NavigationBarSettingsActivity"));
        // Regular app windows (windowType < 2000) must never match PRIVACY_WINDOW_TAGS.
        assertFalse(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                1, "com.example.app/.StatusBarDemoActivity"));
        assertFalse(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                2, "com.example.app/.NotificationShadePreview"));
        assertFalse(OplusScreenRecordPrivacyPolicy.shouldHideWindowFromRecording(
                1999, "com.example.app/SeedlingCardDialog"));
    }

    @Test
    public void screenshotSystemBarExclusionMatchesStock() {
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldExcludeWindowFromScreenshot(
                OplusScreenRecordPrivacyPolicy.TYPE_STATUS_BAR, "StatusBar"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldExcludeWindowFromScreenshot(
                OplusScreenRecordPrivacyPolicy.TYPE_NAVIGATION_BAR, "NavigationBar0"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldExcludeWindowFromScreenshot(
                OplusScreenRecordPrivacyPolicy.TYPE_NAVIGATION_BAR_PANEL, "NavPanel"));
        assertTrue(OplusScreenRecordPrivacyPolicy.shouldExcludeWindowFromScreenshot(
                2024, "OplusPrivacyIconTopRight"));

        assertFalse(OplusScreenRecordPrivacyPolicy.shouldExcludeWindowFromScreenshot(
                1, "com.example.app/MainActivity"));
        assertFalse(OplusScreenRecordPrivacyPolicy.shouldExcludeWindowFromScreenshot(
                OplusScreenRecordPrivacyPolicy.TYPE_NOTIFICATION_SHADE, "NotificationShade"));
    }

    @Test
    public void decodesPrivacyBitFromRuntimeState() {
        assertFalse(OplusScreenRecordPrivacyPolicy.isRecordPrivacyActive(0));
        assertFalse(OplusScreenRecordPrivacyPolicy.isRecordPrivacyActive(1));
        assertTrue(OplusScreenRecordPrivacyPolicy.isRecordPrivacyActive(2));
        assertTrue(OplusScreenRecordPrivacyPolicy.isRecordPrivacyActive(3));
    }

    @Test
    public void systemBarExclusionRestrictedToSystemUiScreenshotCaller() {
        final int sysUiAppId = 10123;

        // SystemUI :screenshot process (TakeScreenshotService / PolicyRequestProcessor / Longshot)
        assertTrue(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                sysUiAppId, sysUiAppId, "com.android.systemui:screenshot", false));
        assertTrue(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                sysUiAppId, sysUiAppId, "com.android.systemui:screenshot", true));
        // Secondary user SystemUI :screenshot process (user 10 -> 1010123)
        assertTrue(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                10 * 100000 + sysUiAppId, sysUiAppId, "com.android.systemui:screenshot", false));
        // Main SystemUI process with FLAG_SCREENSHOT_UI (ScreenshotInteractor)
        assertTrue(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                sysUiAppId, sysUiAppId, "com.android.systemui", true));

        // Main SystemUI non-screenshot captures (FeedbackLauncher, display thumbnails)
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                sysUiAppId, sysUiAppId, "com.android.systemui", false));
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                sysUiAppId, sysUiAppId, null, true));

        // Shell / adb / CTS (UiAutomation), root, system_server, and other apps must NEVER match
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                2000 /* SHELL_UID */, sysUiAppId, "com.android.systemui:screenshot", true));
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                0 /* ROOT_UID */, sysUiAppId, "com.android.systemui:screenshot", true));
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                1000 /* SYSTEM_UID */, sysUiAppId, "com.android.systemui:screenshot", true));
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                10250 /* other app */, sysUiAppId, "com.example.other", true));
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                sysUiAppId, -1 /* unresolved */, "com.android.systemui:screenshot", true));
        assertFalse(OplusScreenRecordPrivacyPolicy.isSystemUiScreenshotCaller(
                -1, sysUiAppId, "com.android.systemui:screenshot", true));
    }
}
