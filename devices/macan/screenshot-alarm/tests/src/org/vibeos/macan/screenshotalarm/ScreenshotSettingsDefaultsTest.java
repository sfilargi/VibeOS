// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.vibeos.macan.screenshotalarm.core.ScreenshotSettingsDefaults;

public class ScreenshotSettingsDefaultsTest {

    @Test
    public void stockKeysAndDefaultsMatchCph2771() {
        assertEquals(
                "oplus_customize_smart_apperceive_screen_capture",
                ScreenshotSettingsDefaults.SYS_THREE_FINGER_SWIPE_DOWN);
        assertEquals(1, ScreenshotSettingsDefaults.DEFAULT_THREE_FINGER_SWIPE_DOWN);

        assertEquals(
                "oplus_customize_screenshot_enable_physical_keys",
                ScreenshotSettingsDefaults.SYS_PHYSICAL_KEYS_SCREENSHOT);
        assertEquals(1, ScreenshotSettingsDefaults.DEFAULT_PHYSICAL_KEYS_SCREENSHOT);

        assertEquals(
                "disable_screen_capture_sound",
                ScreenshotSettingsDefaults.SECURE_DISABLE_SCREEN_CAPTURE_SOUND);
        assertEquals(0, ScreenshotSettingsDefaults.DEFAULT_DISABLE_SCREEN_CAPTURE_SOUND);
        assertTrue(ScreenshotSettingsDefaults.isScreenshotSoundEnabled(
                ScreenshotSettingsDefaults.DEFAULT_DISABLE_SCREEN_CAPTURE_SOUND));

        assertEquals(
                "oplus_screenshot_capture_notify_app_listeners",
                ScreenshotSettingsDefaults.SECURE_NOTIFY_APP_LISTENERS);
        assertEquals(1, ScreenshotSettingsDefaults.DEFAULT_NOTIFY_APP_LISTENERS);

        assertEquals(
                "recording_settings_enable_block_notify",
                ScreenshotSettingsDefaults.SYS_RECORD_PRIVACY_PROTECTION);
        assertEquals(0, ScreenshotSettingsDefaults.DEFAULT_RECORD_PRIVACY_PROTECTION);

        assertEquals(4500, ScreenshotSettingsDefaults.STOCK_PREVIEW_TIMEOUT_MS);
    }

    @Test
    public void invertedSoundKeyConversion() {
        assertTrue(ScreenshotSettingsDefaults.isScreenshotSoundEnabled(0));
        assertFalse(ScreenshotSettingsDefaults.isScreenshotSoundEnabled(1));
        assertEquals(0, ScreenshotSettingsDefaults.toDisableSoundSetting(true));
        assertEquals(1, ScreenshotSettingsDefaults.toDisableSoundSetting(false));
    }

    @Test
    public void recordRuntimeStateBitmaskEncodingMatchesStock() {
        assertEquals(0, ScreenshotSettingsDefaults.encodeRecordRuntimeState(false, false));
        assertEquals(1, ScreenshotSettingsDefaults.encodeRecordRuntimeState(true, false));
        assertEquals(2, ScreenshotSettingsDefaults.encodeRecordRuntimeState(false, true));
        assertEquals(3, ScreenshotSettingsDefaults.encodeRecordRuntimeState(true, true));

        assertFalse(ScreenshotSettingsDefaults.isRecordPrivacyActive(0));
        assertFalse(ScreenshotSettingsDefaults.isRecordPrivacyActive(1));
        assertTrue(ScreenshotSettingsDefaults.isRecordPrivacyActive(2));
        assertTrue(ScreenshotSettingsDefaults.isRecordPrivacyActive(3));
    }
}
