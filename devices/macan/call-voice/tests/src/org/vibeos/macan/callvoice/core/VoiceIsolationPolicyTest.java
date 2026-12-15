// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class VoiceIsolationPolicyTest {

    @Test
    public void stockWhitelistContainsExact45Packages() {
        assertEquals(45, VoiceIsolationWhitelist.packages().size());
        assertTrue(VoiceIsolationWhitelist.contains("com.android.server.telecom"));
        assertTrue(VoiceIsolationWhitelist.contains("com.whatsapp"));
        assertTrue(VoiceIsolationWhitelist.contains("com.tencent.mm"));
        assertTrue(VoiceIsolationWhitelist.contains("com.microsoft.teams"));
        assertTrue(VoiceIsolationWhitelist.contains("us.zoom.videomeetings"));
        assertTrue(VoiceIsolationWhitelist.contains("com.google.android.apps.tachyon"));
        assertTrue(VoiceIsolationWhitelist.contains("com.epicgames.fortnite"));
        assertFalse(VoiceIsolationWhitelist.contains("com.example.unlisted"));
        assertFalse(VoiceIsolationWhitelist.contains(""));
        assertFalse(VoiceIsolationWhitelist.contains(null));
    }

    @Test
    public void cellularCallActivatesHalOnEarpieceAndSpeakerAndGatesUiOnOffhook() {
        // MODE_IN_CALL before OFFHOOK (e.g. setup transition): HAL activates, UI waits.
        VoiceIsolationPolicy.Evaluation preOffhook = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.emptyList(),
                true);
        assertTrue(preOffhook.halActive);
        assertFalse(preOffhook.uiActive);
        assertEquals("com.android.server.telecom", preOffhook.activePackage);
        assertFalse(preOffhook.unsupportedHeadsetInCall);

        // MODE_IN_CALL + OFFHOOK on earpiece: both HAL and UI active.
        VoiceIsolationPolicy.Evaluation earpiece = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.emptyList(),
                true);
        assertTrue(earpiece.halActive);
        assertTrue(earpiece.uiActive);
        assertFalse(earpiece.unsupportedHeadsetInCall);

        // MODE_IN_CALL + OFFHOOK on speaker: both HAL and UI active (v2 supports speaker).
        VoiceIsolationPolicy.Evaluation speaker = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                VoiceIsolationPolicy.DEVICE_OUT_SPEAKER,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_SPEAKER,
                Collections.emptyList(),
                true);
        assertTrue(speaker.halActive);
        assertTrue(speaker.uiActive);
        assertFalse(speaker.unsupportedHeadsetInCall);
    }

    @Test
    public void headsetsDisableVoiceIsolationAndFlagUnsupportedHeadsetNotice() {
        int[] headsetMasks = {
            VoiceIsolationPolicy.DEVICE_OUT_WIRED_HEADSET,
            VoiceIsolationPolicy.DEVICE_OUT_WIRED_HEADPHONE,
            VoiceIsolationPolicy.DEVICE_OUT_BLUETOOTH_SCO_HEADSET,
            VoiceIsolationPolicy.DEVICE_OUT_USB_HEADSET,
            VoiceIsolationPolicy.DEVICE_OUT_BLE_HEADSET
        };
        for (int mask : headsetMasks) {
            VoiceIsolationPolicy.Evaluation eval = VoiceIsolationPolicy.evaluate(
                    true, false,
                    VoiceIsolationPolicy.MODE_IN_CALL,
                    VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                    mask,
                    VoiceIsolationPolicy.DEVICE_TYPE_UNKNOWN,
                    Collections.emptyList(),
                    true);
            assertFalse("HAL must be off for mask 0x" + Integer.toHexString(mask), eval.halActive);
            assertFalse("UI must be off for mask 0x" + Integer.toHexString(mask), eval.uiActive);
            assertTrue("Headset notice must trigger for mask 0x" + Integer.toHexString(mask),
                    eval.unsupportedHeadsetInCall);
        }

        // Fallback when voiceStreamDeviceMask == 0: relies on AudioDeviceInfo type.
        VoiceIsolationPolicy.Evaluation btFallback = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                0,
                VoiceIsolationPolicy.DEVICE_TYPE_BLUETOOTH_SCO,
                Collections.emptyList(),
                true);
        assertFalse(btFallback.halActive);
        assertTrue(btFallback.unsupportedHeadsetInCall);

        // Combined mask (e.g. speaker + wired headset) must NOT activate voice isolation.
        VoiceIsolationPolicy.Evaluation mixed = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                VoiceIsolationPolicy.DEVICE_OUT_SPEAKER | VoiceIsolationPolicy.DEVICE_OUT_WIRED_HEADSET,
                VoiceIsolationPolicy.DEVICE_TYPE_WIRED_HEADSET,
                Collections.emptyList(),
                true);
        assertFalse(mixed.halActive);
        assertTrue(mixed.unsupportedHeadsetInCall);
    }

    @Test
    public void voipRequiresActiveMicRecordingAndWhitelistByDefault() {
        // MODE_IN_COMMUNICATION without active mic recording: inactive.
        VoiceIsolationPolicy.Evaluation noRec = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_COMMUNICATION,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_SPEAKER,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_SPEAKER,
                Collections.emptyList(),
                true);
        assertFalse(noRec.halActive);
        assertFalse(noRec.uiActive);

        // MODE_IN_COMMUNICATION with whitelisted VoIP app actively recording: active.
        VoiceIsolationPolicy.Evaluation whatsapp = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_COMMUNICATION,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.singletonList("com.whatsapp"),
                true);
        assertTrue(whatsapp.halActive);
        assertTrue(whatsapp.uiActive);
        assertEquals("com.whatsapp", whatsapp.activePackage);

        // MODE_IN_COMMUNICATION with unlisted app when whitelist enforced: inactive.
        VoiceIsolationPolicy.Evaluation unlisted = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_COMMUNICATION,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.singletonList("org.thoughtcrime.securesms"),
                true);
        assertFalse(unlisted.halActive);
        assertFalse(unlisted.uiActive);

        // Unlisted app with whitelist disabled activates cleanly.
        VoiceIsolationPolicy.Evaluation relaxed = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_COMMUNICATION,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.singletonList("org.thoughtcrime.securesms"),
                false);
        assertTrue(relaxed.halActive);
        assertTrue(relaxed.uiActive);

        // Multiple recording sessions: activates if any matches whitelist.
        VoiceIsolationPolicy.Evaluation multi = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_IN_COMMUNICATION,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_SPEAKER,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_SPEAKER,
                Arrays.asList("com.example.other", "us.zoom.videomeetings"),
                true);
        assertTrue(multi.halActive);
        assertEquals("us.zoom.videomeetings", multi.activePackage);
    }

    @Test
    public void userSwitchOffOrSuperPowerSaveOrNormalModeSuppressesAllActivity() {
        // User switch OFF.
        VoiceIsolationPolicy.Evaluation off = VoiceIsolationPolicy.evaluate(
                false, false,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.emptyList(),
                true);
        assertFalse(off.halActive);
        assertFalse(off.uiActive);
        assertFalse(off.unsupportedHeadsetInCall);

        // Super power-save ON.
        VoiceIsolationPolicy.Evaluation powerSave = VoiceIsolationPolicy.evaluate(
                true, true,
                VoiceIsolationPolicy.MODE_IN_CALL,
                VoiceIsolationPolicy.CALL_STATE_OFFHOOK,
                VoiceIsolationPolicy.DEVICE_OUT_EARPIECE,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_EARPIECE,
                Collections.emptyList(),
                true);
        assertFalse(powerSave.halActive);
        assertFalse(powerSave.uiActive);

        // MODE_NORMAL and MODE_RINGTONE deactivate immediately.
        assertTrue(VoiceIsolationPolicy.shouldDeactivateImmediately(VoiceIsolationPolicy.MODE_NORMAL));
        assertTrue(VoiceIsolationPolicy.shouldDeactivateImmediately(VoiceIsolationPolicy.MODE_RINGTONE));
        assertFalse(VoiceIsolationPolicy.shouldDeactivateImmediately(VoiceIsolationPolicy.MODE_IN_CALL));
        assertFalse(VoiceIsolationPolicy.shouldDeactivateImmediately(VoiceIsolationPolicy.MODE_IN_COMMUNICATION));

        VoiceIsolationPolicy.Evaluation normal = VoiceIsolationPolicy.evaluate(
                true, false,
                VoiceIsolationPolicy.MODE_NORMAL,
                VoiceIsolationPolicy.CALL_STATE_IDLE,
                VoiceIsolationPolicy.DEVICE_OUT_SPEAKER,
                VoiceIsolationPolicy.DEVICE_TYPE_BUILTIN_SPEAKER,
                Collections.singletonList("com.whatsapp"),
                true);
        assertFalse(normal.halActive);
        assertFalse(normal.uiActive);
    }

    @Test
    public void halSyncTrackerDeduplicatesAndResetsOnAudioServerRestart() {
        VoiceIsolationPolicy.HalSyncTracker tracker = new VoiceIsolationPolicy.HalSyncTracker();

        // First emit sends boot values.
        assertEquals("op_voice_call_nc_enabled=0", tracker.nextSwitchParam(false));
        assertEquals("update_voice_call_nc_state=0", tracker.nextStateParam(false));

        // Repeated identical values are deduplicated.
        assertNull(tracker.nextSwitchParam(false));
        assertNull(tracker.nextStateParam(false));

        // Transition to enabled + active emits once.
        assertEquals("op_voice_call_nc_enabled=1", tracker.nextSwitchParam(true));
        assertEquals("update_voice_call_nc_state=1", tracker.nextStateParam(true));
        assertNull(tracker.nextSwitchParam(true));
        assertNull(tracker.nextStateParam(true));

        // DB state transitions emit only on change.
        assertFalse(tracker.consumeDbStateChange(false));
        assertTrue(tracker.consumeDbStateChange(true));
        assertFalse(tracker.consumeDbStateChange(true));

        // Audioserver restart forces HAL re-emission without re-triggering DB change.
        tracker.resetHalCacheForRestart();
        assertEquals("op_voice_call_nc_enabled=1", tracker.nextSwitchParam(true));
        assertEquals("update_voice_call_nc_state=1", tracker.nextStateParam(true));
        assertFalse(tracker.consumeDbStateChange(true));
        assertTrue(tracker.consumeDbStateChange(false));
    }

    @Test
    public void stockTimingsMatchVerifiedAudioServiceConstants() {
        assertEquals(500L, VoiceIsolationPolicy.EVAL_DEBOUNCE_MS);
        assertEquals(2_000L, VoiceIsolationPolicy.SWITCH_HAL_SYNC_DELAY_MS);
        assertEquals(3_000L, VoiceIsolationPolicy.DEACTIVATE_REBROADCAST_DELAY_MS);
    }

    @Test
    public void userNotificationTrackerHandlesSecondaryUsersAndSwitches() {
        VoiceIsolationPolicy.UserNotificationTracker tracker =
                new VoiceIsolationPolicy.UserNotificationTracker();
        assertEquals(VoiceIsolationPolicy.USER_NONE, tracker.postedUserId());

        // Inactive initially produces no action.
        VoiceIsolationPolicy.NotificationAction idle = tracker.update(false, 10);
        assertEquals(VoiceIsolationPolicy.USER_NONE, idle.cancelUserId);
        assertEquals(VoiceIsolationPolicy.USER_NONE, idle.showUserId);

        // Activating on secondary user 10 posts only to user 10 (never user 0).
        VoiceIsolationPolicy.NotificationAction show10 = tracker.update(true, 10);
        assertEquals(VoiceIsolationPolicy.USER_NONE, show10.cancelUserId);
        assertEquals(10, show10.showUserId);
        assertEquals(10, tracker.postedUserId());

        // Repeating active on user 10 is a no-op.
        VoiceIsolationPolicy.NotificationAction same10 = tracker.update(true, 10);
        assertEquals(VoiceIsolationPolicy.USER_NONE, same10.cancelUserId);
        assertEquals(VoiceIsolationPolicy.USER_NONE, same10.showUserId);

        // Switching to user 0 while still active cancels user 10 and posts to user 0.
        VoiceIsolationPolicy.NotificationAction switchTo0 = tracker.update(true, 0);
        assertEquals(10, switchTo0.cancelUserId);
        assertEquals(0, switchTo0.showUserId);
        assertEquals(0, tracker.postedUserId());

        // Explicit clear on user switch returns user 0 and resets state.
        assertEquals(0, tracker.clear());
        assertEquals(VoiceIsolationPolicy.USER_NONE, tracker.postedUserId());
        assertEquals(VoiceIsolationPolicy.USER_NONE, tracker.clear());

        // markPosted + deactivate cancels that exact user.
        tracker.markPosted(11);
        VoiceIsolationPolicy.NotificationAction off11 = tracker.update(false, 11);
        assertEquals(11, off11.cancelUserId);
        assertEquals(VoiceIsolationPolicy.USER_NONE, off11.showUserId);
        assertEquals(VoiceIsolationPolicy.USER_NONE, tracker.postedUserId());
    }

    @Test
    public void firstHeadsetPrefKeyKeepsStockKeyForUser0AndIsolatesSecondaryUsers() {
        assertEquals(
                "first_headset_show",
                VoiceIsolationPolicy.firstHeadsetPrefKey("first_headset_show", 0));
        assertEquals(
                "first_headset_show_10",
                VoiceIsolationPolicy.firstHeadsetPrefKey("first_headset_show", 10));
        assertEquals(
                "first_headset_show_11",
                VoiceIsolationPolicy.firstHeadsetPrefKey("first_headset_show", 11));
    }
}
