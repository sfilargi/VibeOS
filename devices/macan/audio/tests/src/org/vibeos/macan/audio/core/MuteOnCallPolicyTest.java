// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MuteOnCallPolicyTest {

    @Test
    public void speakerRingingMutesAfter500MsAndUnmutesImmediatelyInNormalMode() {
        MuteOnCallPolicy p = new MuteOnCallPolicy();
        MuteOnCallPolicy.Decision d = p.onCallStateChanged(
                true, MuteOnCallPolicy.CALL_STATE_RINGING, true, false, false, false, 0);
        assertEquals(MuteOnCallPolicy.ActionType.MUTE_DELAYED, d.action);
        assertEquals(500L, d.delayMs);
        assertTrue(p.commitMute(true, false));
        assertTrue(p.isMutedByPolicy());

        MuteOnCallPolicy.Decision idle = p.onCallStateChanged(
                true, MuteOnCallPolicy.CALL_STATE_IDLE, false, true, false, false,
                MuteOnCallPolicy.MODE_NORMAL);
        assertEquals(MuteOnCallPolicy.ActionType.UNMUTE_NOW, idle.action);
        assertTrue(p.commitUnmute());
        assertFalse(p.isMutedByPolicy());
    }

    @Test
    public void idleInNonNormalModeDelaysUnmuteBy200Ms() {
        MuteOnCallPolicy p = new MuteOnCallPolicy();
        p.onCallStateChanged(true, MuteOnCallPolicy.CALL_STATE_OFFHOOK, true, false, true, false, 2);
        assertTrue(p.commitMute(true, false));

        MuteOnCallPolicy.Decision idle = p.onCallStateChanged(
                true, MuteOnCallPolicy.CALL_STATE_IDLE, false, true, true, false, 2);
        assertEquals(MuteOnCallPolicy.ActionType.UNMUTE_DELAYED, idle.action);
        assertEquals(200L, idle.delayMs);
    }

    @Test
    public void headsetExemptDuringRingingButMutedImmediatelyDuringOffhook() {
        MuteOnCallPolicy p = new MuteOnCallPolicy();
        MuteOnCallPolicy.Decision ringing = p.onCallStateChanged(
                true, MuteOnCallPolicy.CALL_STATE_RINGING, true, false, true, false, 1);
        assertEquals(MuteOnCallPolicy.ActionType.NONE, ringing.action);

        MuteOnCallPolicy.Decision offhook = p.onCallStateChanged(
                true, MuteOnCallPolicy.CALL_STATE_OFFHOOK, true, false, true, false, 2);
        assertEquals(MuteOnCallPolicy.ActionType.MUTE_NOW, offhook.action);
        assertEquals(0L, offhook.delayMs);
    }

    @Test
    public void bluetoothExemptDuringBothRingingAndOffhook() {
        MuteOnCallPolicy p = new MuteOnCallPolicy();
        assertEquals(
                MuteOnCallPolicy.ActionType.NONE,
                p.onCallStateChanged(
                        true, MuteOnCallPolicy.CALL_STATE_RINGING, true, false, false, true, 1).action);
        assertEquals(
                MuteOnCallPolicy.ActionType.NONE,
                p.onCallStateChanged(
                        true, MuteOnCallPolicy.CALL_STATE_OFFHOOK, true, false, false, true, 2).action);
    }

    @Test
    public void featureDisabledOrAlreadyMutedDoesNothing() {
        MuteOnCallPolicy p = new MuteOnCallPolicy();
        assertEquals(
                MuteOnCallPolicy.ActionType.NONE,
                p.onCallStateChanged(
                        false, MuteOnCallPolicy.CALL_STATE_OFFHOOK, true, false, false, false, 2).action);
        assertEquals(
                MuteOnCallPolicy.ActionType.NONE,
                p.onCallStateChanged(
                        true, MuteOnCallPolicy.CALL_STATE_OFFHOOK, true, true, false, false, 2).action);
    }
}
