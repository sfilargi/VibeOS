/*
 * Copyright (C) 2026 The VibeOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.providers.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OplusNaturalToneUpgradeTest {

    @Test
    public void testGateDisabledIsCompleteNoOp() {
        OplusNaturalToneUpgrade.Decision d =
                OplusNaturalToneUpgrade.evaluate(false, null, null);
        assertFalse(d.recordMarker);
        assertFalse(d.shouldWriteSetting());
        assertNull(d.valueToWrite);
    }

    @Test
    public void testFreshInstallOrOtaFromR18EnablesNaturalToneOnce() {
        OplusNaturalToneUpgrade.Decision dNull =
                OplusNaturalToneUpgrade.evaluate(true, null, null);
        assertTrue(dNull.recordMarker);
        assertTrue(dNull.shouldWriteSetting());
        assertEquals("1", dNull.valueToWrite);

        OplusNaturalToneUpgrade.Decision dEmpty =
                OplusNaturalToneUpgrade.evaluate(true, null, "   ");
        assertTrue(dEmpty.recordMarker);
        assertTrue(dEmpty.shouldWriteSetting());
        assertEquals("1", dEmpty.valueToWrite);
    }

    @Test
    public void testPreservesPreExistingUserChoiceBeforeMigration() {
        OplusNaturalToneUpgrade.Decision dOff =
                OplusNaturalToneUpgrade.evaluate(true, null, "0");
        assertTrue(dOff.recordMarker);
        assertFalse(dOff.shouldWriteSetting());
        assertNull(dOff.valueToWrite);

        OplusNaturalToneUpgrade.Decision dOn =
                OplusNaturalToneUpgrade.evaluate(true, null, "1");
        assertTrue(dOn.recordMarker);
        assertFalse(dOn.shouldWriteSetting());
        assertNull(dOn.valueToWrite);
    }

    @Test
    public void testMarkerPreventsReEnablingAfterUserTurnsItOff() {
        OplusNaturalToneUpgrade.Decision dAfterOff =
                OplusNaturalToneUpgrade.evaluate(true, "1", "0");
        assertFalse(dAfterOff.recordMarker);
        assertFalse(dAfterOff.shouldWriteSetting());

        OplusNaturalToneUpgrade.Decision dAfterCleared =
                OplusNaturalToneUpgrade.evaluate(true, "1", null);
        assertFalse(dAfterCleared.recordMarker);
        assertFalse(dAfterCleared.shouldWriteSetting());
    }
}
