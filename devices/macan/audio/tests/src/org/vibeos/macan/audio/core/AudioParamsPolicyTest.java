// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class AudioParamsPolicyTest {

    @Test
    public void bootDefaultsMatchStockOrderAndValues() {
        AudioParamsPolicy.Snapshot snap = new AudioParamsPolicy.Snapshot(
                false, 2, false, false, false, true);
        List<String> params = AudioParamsPolicy.bootParameters(snap);
        assertEquals(
                Arrays.asList(
                        "speaker_mute=Off",
                        "ringer_mode=2",
                        "ring_not_duplicate_output=0",
                        "op_voice_call_nc_enabled=0",
                        "update_voice_call_nc_state=0",
                        "audio_det_enable=1",
                        "init_atlas=1"),
                params);
    }

    @Test
    public void restartOmitsAudioDetectForDelayedResync() {
        AudioParamsPolicy.Snapshot snap = new AudioParamsPolicy.Snapshot(
                true, 0, true, true, true, true);
        List<String> params = AudioParamsPolicy.audioServerRestartImmediateParameters(snap);
        assertEquals(
                Arrays.asList(
                        "speaker_mute=On",
                        "ringer_mode=0",
                        "ring_not_duplicate_output=1",
                        "op_voice_call_nc_enabled=1",
                        "update_voice_call_nc_state=1",
                        "init_atlas=1"),
                params);
    }

    @Test
    public void voiceIsolationActiveOnlyInCallOrVoipOnEarpieceOrSpeaker() {
        assertTrue(AudioParamsPolicy.computeVoiceIsolationActive(
                true, false, AudioParamsPolicy.MODE_IN_CALL, AudioParamsPolicy.DEVICE_BUILTIN_EARPIECE));
        assertTrue(AudioParamsPolicy.computeVoiceIsolationActive(
                true, false, AudioParamsPolicy.MODE_IN_COMMUNICATION, AudioParamsPolicy.DEVICE_BUILTIN_SPEAKER));

        assertFalse(AudioParamsPolicy.computeVoiceIsolationActive(
                false, false, AudioParamsPolicy.MODE_IN_CALL, AudioParamsPolicy.DEVICE_BUILTIN_EARPIECE));
        assertFalse(AudioParamsPolicy.computeVoiceIsolationActive(
                true, true, AudioParamsPolicy.MODE_IN_CALL, AudioParamsPolicy.DEVICE_BUILTIN_EARPIECE));
        assertFalse(AudioParamsPolicy.computeVoiceIsolationActive(
                true, false, AudioParamsPolicy.MODE_NORMAL, AudioParamsPolicy.DEVICE_BUILTIN_SPEAKER));
        assertFalse(AudioParamsPolicy.computeVoiceIsolationActive(
                true, false, AudioParamsPolicy.MODE_IN_CALL, /*BLUETOOTH_SCO=*/7));
    }

    @Test
    public void ringerModeClampsOutOfRangeValues() {
        assertEquals("ringer_mode=0", AudioParamsPolicy.ringerModeParam(-1));
        assertEquals("ringer_mode=2", AudioParamsPolicy.ringerModeParam(99));
    }
}
