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
}
