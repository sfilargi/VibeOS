/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.deviceentry.ui.filllight;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FaceFillLightPolicyTest {

    @Test
    public void targetBrightnessMatchesStockMacanAndGammaFlag() {
        assertEquals(0.4f, FaceFillLightPolicy.computeTargetBrightness(false), 1e-6f);
        assertEquals(0.425f, FaceFillLightPolicy.computeTargetBrightness(true), 1e-6f);
    }

    @Test
    public void brightnessRampAndBlackMaskAlphaMatchStockFormulas() {
        final float target = 0.4f;

        // Dim screen (<= 0.4f): ramp up to 0.4f, black mask stays invisible (< 0)
        assertEquals(0.4f, FaceFillLightPolicy.computeAnimEndBrightness(0.05f, target), 1e-6f);
        assertTrue(FaceFillLightPolicy.computeBlackMaskAlpha(0.05f, target) < 0.0f);
        assertEquals(0.4f, FaceFillLightPolicy.computeAnimEndBrightness(0.4f, target), 1e-6f);
        assertTrue(FaceFillLightPolicy.computeBlackMaskAlpha(0.4f, target) < 0.0f);

        // Bright screen (> 0.4f): keep current brightness, mask alpha maps (0.4..1.0] -> (0.25..0.60]
        assertEquals(0.7f, FaceFillLightPolicy.computeAnimEndBrightness(0.7f, target), 1e-6f);
        assertEquals(0.425f, FaceFillLightPolicy.computeBlackMaskAlpha(0.7f, target), 1e-5f);
        assertEquals(1.0f, FaceFillLightPolicy.computeAnimEndBrightness(1.0f, target), 1e-6f);
        assertEquals(0.6f, FaceFillLightPolicy.computeBlackMaskAlpha(1.0f, target), 1e-5f);

        // NaN / negative clamped safely to 0.0f
        assertEquals(0.0f, FaceFillLightPolicy.clampBrightness(Float.NaN), 1e-6f);
        assertEquals(0.0f, FaceFillLightPolicy.clampBrightness(-0.5f), 1e-6f);
        assertEquals(1.0f, FaceFillLightPolicy.clampBrightness(2.0f), 1e-6f);
    }

    @Test
    public void sensorGateRequiresProximityFarAndDimLuxWithin350Ms() {
        FaceFillLightPolicy.SensorTriggerGate gate =
                new FaceFillLightPolicy.SensorTriggerGate(true);

        // Proximity far at t=1000, light 3.0 lux (exact inclusive boundary) at t=1349 -> trigger
        assertFalse(gate.onProximitySample(5.0f, 1000L));
        assertTrue(gate.onLightSample(3.0f, 1349L));

        // After trigger, gate resets; next dim light alone without fresh proximity must not trigger
        assertFalse(gate.onLightSample(0.0f, 1360L));

        // Lux > 3.0 does not trigger
        assertFalse(gate.onProximitySample(5.0f, 2000L));
        assertFalse(gate.onLightSample(3.01f, 2050L));

        // Proximity near (0.0) blocks dark light
        assertFalse(gate.onProximitySample(0.0f, 3000L));
        assertFalse(gate.onLightSample(0.0f, 3050L));

        // Timestamp skew >= 350 ms does not trigger
        assertFalse(gate.onProximitySample(5.0f, 4000L));
        assertFalse(gate.onLightSample(1.0f, 4350L));
    }

    @Test
    public void sensorGateResetsStaleDarkLightOnProximityChange() {
        FaceFillLightPolicy.SensorTriggerGate gate =
                new FaceFillLightPolicy.SensorTriggerGate(true);

        // Pocket scenario: covered (near) + dark light, then uncovered (far) before new light arrives
        assertFalse(gate.onProximitySample(0.0f, 1000L));
        assertFalse(gate.onLightSample(0.0f, 1050L));
        // Uncovering resets stale mLightCheckOk so it does NOT flash on stale 0 lux
        assertFalse(gate.onProximitySample(5.0f, 1100L));
        // Fresh bright reading does not trigger
        assertFalse(gate.onLightSample(200.0f, 1150L));
        // Fresh dark reading within 350 ms triggers
        assertFalse(gate.onProximitySample(5.0f, 2000L));
        assertTrue(gate.onLightSample(2.5f, 2100L));
    }

    @Test
    public void sensorGateWithoutProximityTriggersOnDimLightOnly() {
        FaceFillLightPolicy.SensorTriggerGate gate =
                new FaceFillLightPolicy.SensorTriggerGate(false);

        assertFalse(gate.onLightSample(5.0f, 1000L));
        assertTrue(gate.onLightSample(3.0f, 1050L));
        assertFalse(gate.onLightSample(4.0f, 1100L));
    }

    @Test
    public void startPreconditionsAndErrorTeardownRules() {
        // Happy path (keyguard showing, not occluded, not in bouncer, face auth running, awake)
        assertTrue(FaceFillLightPolicy.canStartFillLight(
                true, true, true, false, false, false, true));

        // Any single violated precondition blocks start (including keyguardOccluded = true)
        assertFalse(FaceFillLightPolicy.canStartFillLight(false, true, true, false, false, false, true));
        assertFalse(FaceFillLightPolicy.canStartFillLight(true, false, true, false, false, false, true));
        assertFalse(FaceFillLightPolicy.canStartFillLight(true, true, false, false, false, false, true));
        assertFalse(FaceFillLightPolicy.canStartFillLight(true, true, true, true, false, false, true));
        assertFalse(FaceFillLightPolicy.canStartFillLight(true, true, true, false, true, false, true));
        assertFalse(FaceFillLightPolicy.canStartFillLight(true, true, true, false, false, true, true));
        assertFalse(FaceFillLightPolicy.canStartFillLight(true, true, true, false, false, false, false));

        // Stock window flags: FLAG_LAYOUT_IN_SCREEN | FLAG_FULLSCREEN (0x500), no FLAG_NOT_FOCUSABLE (0x8)
        assertEquals(0x500, FaceFillLightPolicy.WINDOW_FLAGS_STOCK);
        assertEquals(0, FaceFillLightPolicy.WINDOW_FLAGS_STOCK & 0x8);

        // Keyguard state action: occlusion stops immediately; dismissal uses stock delayed stop
        assertEquals(FaceFillLightPolicy.KEYGUARD_ACTION_KEEP,
                FaceFillLightPolicy.resolveKeyguardStateAction(true, false));
        assertEquals(FaceFillLightPolicy.KEYGUARD_ACTION_STOP_IMMEDIATE,
                FaceFillLightPolicy.resolveKeyguardStateAction(true, true));
        assertEquals(FaceFillLightPolicy.KEYGUARD_ACTION_STOP_IMMEDIATE,
                FaceFillLightPolicy.resolveKeyguardStateAction(false, true));
        assertEquals(FaceFillLightPolicy.KEYGUARD_ACTION_STOP_DELAYED,
                FaceFillLightPolicy.resolveKeyguardStateAction(false, false));

        // On FACE_ERROR_CANCELED (5), defer only when fingerprint unlocked or keyguard going away
        assertTrue(FaceFillLightPolicy.shouldDeferStopOnError(5, true, false));
        assertTrue(FaceFillLightPolicy.shouldDeferStopOnError(5, false, true));
        assertFalse(FaceFillLightPolicy.shouldDeferStopOnError(5, false, false));
        assertFalse(FaceFillLightPolicy.shouldDeferStopOnError(7 /* LOCKOUT */, true, true));

        // On authenticated: stay-on-keyguard stops immediately; bypass defers to keyguard hide
        assertTrue(FaceFillLightPolicy.shouldStopImmediatelyOnAuthenticated(false));
        assertFalse(FaceFillLightPolicy.shouldStopImmediatelyOnAuthenticated(true));
    }

    @Test
    public void colorInversionUdfpsOffsetWindowSizeAndLuxEncoding() {
        // Color inversion: invert unless both UDFPS supported and fingerprint unlock enabled
        assertFalse(FaceFillLightPolicy.shouldInvertColors(false, true, true));
        assertFalse(FaceFillLightPolicy.shouldInvertColors(true, true, true));
        assertTrue(FaceFillLightPolicy.shouldInvertColors(true, true, false));
        assertTrue(FaceFillLightPolicy.shouldInvertColors(true, false, true));

        // UDFPS dismiss button offset (macan iconlocation = 711 >= 375)
        assertTrue(FaceFillLightPolicy.shouldApplyDismissButtonOffset(true, 711));
        assertTrue(FaceFillLightPolicy.shouldApplyDismissButtonOffset(true, 375));
        assertFalse(FaceFillLightPolicy.shouldApplyDismissButtonOffset(true, 374));
        assertFalse(FaceFillLightPolicy.shouldApplyDismissButtonOffset(false, 711));

        // Portrait normalization for non-rotating phones
        assertArrayEquals(new int[] {1272, 2800},
                FaceFillLightPolicy.computeWindowSize(1272, 2800, false));
        assertArrayEquals(new int[] {1272, 2800},
                FaceFillLightPolicy.computeWindowSize(2800, 1272, false));
        assertArrayEquals(new int[] {2800, 1272},
                FaceFillLightPolicy.computeWindowSize(2800, 1272, true));

        // Big-endian 4-byte ambient lux encoding matching ODM HAL 0x371ec..0x371f8
        assertArrayEquals(new byte[] {0x00, 0x00, 0x00, 0x03},
                FaceFillLightPolicy.encodeAmbientLuxPayload(3.9f));
        assertArrayEquals(new byte[] {0x00, 0x00, 0x01, 0x2c},
                FaceFillLightPolicy.encodeAmbientLuxPayload(300.0f));
        assertArrayEquals(new byte[] {0x00, 0x00, 0x00, 0x00},
                FaceFillLightPolicy.encodeAmbientLuxPayload(0.0f));
    }
}
