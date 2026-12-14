// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SteplessVolumeMathTest {

    @Test
    public void macanStreamRangesAndDefaultsMatchStock() {
        assertEquals(9, SteplessVolumeMath.maxStreamVolume(SteplessVolumeMath.STREAM_VOICE_CALL, 9, true));
        assertEquals(6, SteplessVolumeMath.defaultStreamVolume(SteplessVolumeMath.STREAM_VOICE_CALL, 9, true));
        assertEquals(160, SteplessVolumeMath.maxStreamVolume(SteplessVolumeMath.STREAM_MUSIC, 9, true));
        assertEquals(100, SteplessVolumeMath.defaultStreamVolume(SteplessVolumeMath.STREAM_MUSIC, 9, true));
        assertEquals(16, SteplessVolumeMath.maxStreamVolume(2 /*RING*/, 9, true));
        assertEquals(14, SteplessVolumeMath.defaultStreamVolume(2 /*RING*/, 9, true));
    }

    @Test
    public void steplessPersistenceFlagRoundTripAndLegacyMigration() {
        // Stepless round-trip (including 0 and 160)
        int encZero = SteplessVolumeMath.encodePersistedIndex(0, 1600, true);
        assertEquals(0x1000, encZero);
        assertEquals(0, SteplessVolumeMath.decodePersistedIndex(encZero, 100, 1600, true));

        int enc135 = SteplessVolumeMath.encodePersistedIndex(135, 1600, true);
        assertEquals(135 | 0x1000, enc135);
        assertEquals(135, SteplessVolumeMath.decodePersistedIndex(enc135, 100, 1600, true));

        // Legacy 0..16 persisted value without 0x1000 flag scales by 10
        assertEquals(100, SteplessVolumeMath.decodePersistedIndex(10, 100, 1600, true));
        assertEquals(0, SteplessVolumeMath.decodePersistedIndex(0, 100, 1600, true));

        // Unset (-1) returns default directly (100, not 1000)
        assertEquals(100, SteplessVolumeMath.decodePersistedIndex(-1, 100, 1600, true));
    }

    @Test
    public void keyStepAndSafeMediaVolumeScaleByTenWhenStepless() {
        assertEquals(100, SteplessVolumeMath.keyStepVss(1600, true));
        assertEquals(10, SteplessVolumeMath.keyStepVss(160, true));
        assertEquals(1000, SteplessVolumeMath.safeMediaVolumeVss(10, true));
        assertEquals(100, SteplessVolumeMath.safeMediaVolumeVss(10, false));
    }
}
