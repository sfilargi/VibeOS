// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;

public class HapticsPolicyTest {

    @Test
    public void strengthClampingAndStepSnapping() {
        // Touch: 1200..2400 step 100
        assertEquals(1200, HapticsPolicy.clampTouchStrength(0));
        assertEquals(1200, HapticsPolicy.clampTouchStrength(1199));
        assertEquals(1300, HapticsPolicy.clampTouchStrength(1260));
        assertEquals(2000, HapticsPolicy.clampTouchStrength(2000));
        assertEquals(2400, HapticsPolicy.clampTouchStrength(3000));

        // Ringtone: 700..2400 step 100
        assertEquals(700, HapticsPolicy.clampRingStrength(100));
        assertEquals(800, HapticsPolicy.clampRingStrength(750));
        assertEquals(2400, HapticsPolicy.clampRingStrength(2400));

        // Notification: 700..2400 step 100
        assertEquals(700, HapticsPolicy.clampNotificationStrength(699));
        assertEquals(1800, HapticsPolicy.clampNotificationStrength(1800));
        assertEquals(2400, HapticsPolicy.clampNotificationStrength(2500));
    }

    @Test
    public void vmaxRoundingMatchesStock() {
        assertEquals(0, HapticsPolicy.roundVmax(-50));
        assertEquals(700, HapticsPolicy.roundVmax(749));
        assertEquals(800, HapticsPolicy.roundVmax(750));
        assertEquals(2000, HapticsPolicy.roundVmax(2040));
        assertEquals(2400, HapticsPolicy.roundVmax(2900));
    }

    @Test
    public void hapticConstantMappingMatchesStock() {
        // Long press, virtual key, keyboard tap/release, confirm -> effect 1
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(0));
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(1));
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(3));
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(7));
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(8));
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(16));

        // Clock tick, context click, text handle move -> effect 0
        assertEquals(0, HapticsPolicy.mapHapticConstantToEffectId(4));
        assertEquals(0, HapticsPolicy.mapHapticConstantToEffectId(6));
        assertEquals(0, HapticsPolicy.mapHapticConstantToEffectId(9));

        // Calendar date -> 2, edge squeeze -> 68, reject -> 3
        assertEquals(2, HapticsPolicy.mapHapticConstantToEffectId(5));
        assertEquals(68, HapticsPolicy.mapHapticConstantToEffectId(14));
        assertEquals(3, HapticsPolicy.mapHapticConstantToEffectId(17));

        // Oplus custom constants
        assertEquals(0, HapticsPolicy.mapHapticConstantToEffectId(302));
        assertEquals(1, HapticsPolicy.mapHapticConstantToEffectId(303));
        assertEquals(3, HapticsPolicy.mapHapticConstantToEffectId(304));
        assertEquals(152, HapticsPolicy.mapHapticConstantToEffectId(305));
        assertEquals(154, HapticsPolicy.mapHapticConstantToEffectId(306));
        assertEquals(68, HapticsPolicy.mapHapticConstantToEffectId(307));
        assertEquals(0, HapticsPolicy.mapHapticConstantToEffectId(308));
        assertEquals(69, HapticsPolicy.mapHapticConstantToEffectId(309));
        assertEquals(70, HapticsPolicy.mapHapticConstantToEffectId(10001));

        // Unknown constant returns -1
        assertEquals(-1, HapticsPolicy.mapHapticConstantToEffectId(999));
    }

    @Test
    public void imeAndStepConversionMatchStock() {
        // IME effect transfer: 0/68 -> 157, 1 -> 158, 69 -> 159
        assertEquals(157, HapticsPolicy.transferImeEffectId(0));
        assertEquals(157, HapticsPolicy.transferImeEffectId(68));
        assertEquals(158, HapticsPolicy.transferImeEffectId(1));
        assertEquals(159, HapticsPolicy.transferImeEffectId(69));
        assertEquals(3, HapticsPolicy.transferImeEffectId(3));

        // Step timing buckets: <=12, <=52, <=102
        assertEquals(-1, HapticsPolicy.mapStepDurationToEffectId(0, false));
        assertEquals(68, HapticsPolicy.mapStepDurationToEffectId(1, false));
        assertEquals(68, HapticsPolicy.mapStepDurationToEffectId(12, false));
        assertEquals(157, HapticsPolicy.mapStepDurationToEffectId(12, true));
        assertEquals(1, HapticsPolicy.mapStepDurationToEffectId(13, false));
        assertEquals(1, HapticsPolicy.mapStepDurationToEffectId(52, false));
        assertEquals(158, HapticsPolicy.mapStepDurationToEffectId(52, true));
        assertEquals(69, HapticsPolicy.mapStepDurationToEffectId(53, false));
        assertEquals(69, HapticsPolicy.mapStepDurationToEffectId(102, false));
        assertEquals(159, HapticsPolicy.mapStepDurationToEffectId(102, true));
        assertEquals(-1, HapticsPolicy.mapStepDurationToEffectId(103, false));

        // Strength conversions
        assertEquals(800, HapticsPolicy.convertPrebakedStrength(0));
        assertEquals(1600, HapticsPolicy.convertPrebakedStrength(1));
        assertEquals(2400, HapticsPolicy.convertPrebakedStrength(2));
        assertEquals(-1, HapticsPolicy.convertStepAmplitude(-1.0f));
        assertEquals(800, HapticsPolicy.convertStepAmplitude(0.1f));
        assertEquals(1200, HapticsPolicy.convertStepAmplitude(0.5f));
        assertEquals(2400, HapticsPolicy.convertStepAmplitude(1.0f));
    }

    @Test
    public void ringtonePatternsAndTouchStyle() {
        assertTrue(HapticsPolicy.isValidRingtonePattern(HapticsPolicy.RINGTONE_SYNC));
        assertTrue(HapticsPolicy.isValidRingtonePattern(HapticsPolicy.RINGTONE_WALTZ));
        assertTrue(HapticsPolicy.isValidRingtonePattern(HapticsPolicy.RINGTONE_NONE));
        assertFalse(HapticsPolicy.isValidRingtonePattern(99));

        assertEquals(-1, HapticsPolicy.previewEffectForRingtonePattern(
                HapticsPolicy.RINGTONE_NONE, 185));
        assertEquals(4, HapticsPolicy.previewEffectForRingtonePattern(
                HapticsPolicy.RINGTONE_WALTZ, 185));
        assertEquals(185, HapticsPolicy.previewEffectForRingtonePattern(
                HapticsPolicy.RINGTONE_SYNC, 185));
        assertEquals(7, HapticsPolicy.previewEffectForRingtonePattern(
                HapticsPolicy.RINGTONE_SYNC, -1));

        assertEquals(0, HapticsPolicy.normalizeTouchStyle(0));
        assertEquals(1, HapticsPolicy.normalizeTouchStyle(1));
        assertEquals(0, HapticsPolicy.normalizeTouchStyle(42));
        assertEquals("oplus.hardware.vibrator_style_switch",
                HapticsPolicy.FEATURE_VIBRATOR_STYLE_SWITCH);
    }

    @Test
    public void supportFeaturesParser() {
        String payload = "vibrator_lmvibrator=1\n"
                + "vibrator_qcom_lmvibrator=0\n"
                + "vibrator_xlinear_type=1\n"
                + "vibrator_richctap=1\n";
        Map<String, Boolean> map = HapticsPolicy.parseSupportFeatures(payload);
        assertEquals(Boolean.TRUE, map.get("vibrator_lmvibrator"));
        assertEquals(Boolean.FALSE, map.get("vibrator_qcom_lmvibrator"));
        assertEquals(Boolean.TRUE, map.get("vibrator_xlinear_type"));
        assertEquals(Boolean.TRUE, map.get("vibrator_richctap"));
    }
}
