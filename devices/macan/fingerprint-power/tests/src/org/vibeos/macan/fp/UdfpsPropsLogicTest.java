// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.fp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UdfpsPropsLogicTest {
    private static final int[] MACAN_FALLBACK = new int[] { 636, 2089, 98 };

    @Test
    public void resolveSensorType_macanPowerButtonOverriddenToUltrasonic() {
        assertEquals(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_ULTRASONIC,
                UdfpsPropsLogic.resolveSensorType(
                        UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON, "ultrasonic"));
    }

    @Test
    public void resolveSensorType_opticalPropMapsToOptical() {
        assertEquals(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_OPTICAL,
                UdfpsPropsLogic.resolveSensorType(
                        UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON, "optical"));
    }

    @Test
    public void resolveSensorType_preservesExistingUdfpsType() {
        assertEquals(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_OPTICAL,
                UdfpsPropsLogic.resolveSensorType(
                        UdfpsPropsLogic.SENSOR_TYPE_UDFPS_OPTICAL, "ultrasonic"));
        assertEquals(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_ULTRASONIC,
                UdfpsPropsLogic.resolveSensorType(
                        UdfpsPropsLogic.SENSOR_TYPE_UDFPS_ULTRASONIC, "optical"));
    }

    @Test
    public void resolveSensorType_unknownPropPreservesHalType() {
        assertEquals(
                UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON,
                UdfpsPropsLogic.resolveSensorType(
                        UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON, ""));
        assertEquals(
                UdfpsPropsLogic.SENSOR_TYPE_REAR,
                UdfpsPropsLogic.resolveSensorType(
                        UdfpsPropsLogic.SENSOR_TYPE_REAR, null));
    }

    @Test
    public void resolveHalControlsIllumination_falseForUltrasonic() {
        assertFalse(UdfpsPropsLogic.resolveHalControlsIllumination(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_ULTRASONIC, true));
        assertFalse(UdfpsPropsLogic.resolveHalControlsIllumination(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_ULTRASONIC, false));
        assertTrue(UdfpsPropsLogic.resolveHalControlsIllumination(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_OPTICAL, true));
    }

    @Test
    public void resolveHalHandlesDisplayTouches_macanUltrasonicPlaceholder() {
        // macan: HAL reports POWER_BUTTON + halHandlesDisplayTouches=false, vendor prop ultrasonic.
        assertTrue(UdfpsPropsLogic.resolveHalHandlesDisplayTouches(
                UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON, false, "ultrasonic"));
    }

    @Test
    public void resolveHalHandlesDisplayTouches_keepsFrameworkTouchesOtherwise() {
        // Real UDFPS HALs (grizzly QFP: type 2 reported by the HAL) keep AOSP pointer events.
        assertFalse(UdfpsPropsLogic.resolveHalHandlesDisplayTouches(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_ULTRASONIC, false, "ultrasonic"));
        assertFalse(UdfpsPropsLogic.resolveHalHandlesDisplayTouches(
                UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON, false, "optical"));
        assertFalse(UdfpsPropsLogic.resolveHalHandlesDisplayTouches(
                UdfpsPropsLogic.SENSOR_TYPE_POWER_BUTTON, false, ""));
        assertTrue(UdfpsPropsLogic.resolveHalHandlesDisplayTouches(
                UdfpsPropsLogic.SENSOR_TYPE_UDFPS_OPTICAL, true, ""));
    }

    @Test
    public void resolveLocation_stockMacanProps() {
        UdfpsPropsLogic.ResolvedLocation loc =
                UdfpsPropsLogic.resolveLocation("636::2089", "195", MACAN_FALLBACK);
        assertNotNull(loc);
        assertEquals(636, loc.x);
        assertEquals(2089, loc.y);
        assertEquals(98, loc.radius);
    }

    @Test
    public void resolveLocation_evenIconSizeRoundsExactHalf() {
        UdfpsPropsLogic.ResolvedLocation loc =
                UdfpsPropsLogic.resolveLocation("636::2089", "200", MACAN_FALLBACK);
        assertNotNull(loc);
        assertEquals(100, loc.radius);
    }

    @Test
    public void resolveLocation_missingIconSizeUsesFallbackRadius() {
        UdfpsPropsLogic.ResolvedLocation loc =
                UdfpsPropsLogic.resolveLocation("640::2100", "", MACAN_FALLBACK);
        assertNotNull(loc);
        assertEquals(640, loc.x);
        assertEquals(2100, loc.y);
        assertEquals(98, loc.radius);
    }

    @Test
    public void resolveLocation_emptyOrMalformedVendorPropUsesFallback() {
        UdfpsPropsLogic.ResolvedLocation fromEmpty =
                UdfpsPropsLogic.resolveLocation("", "", MACAN_FALLBACK);
        assertNotNull(fromEmpty);
        assertEquals(636, fromEmpty.x);
        assertEquals(2089, fromEmpty.y);
        assertEquals(98, fromEmpty.radius);

        UdfpsPropsLogic.ResolvedLocation fromBad =
                UdfpsPropsLogic.resolveLocation("bad::value", "nan", MACAN_FALLBACK);
        assertNotNull(fromBad);
        assertEquals(636, fromBad.x);
        assertEquals(2089, fromBad.y);
        assertEquals(98, fromBad.radius);

        UdfpsPropsLogic.ResolvedLocation fromZero =
                UdfpsPropsLogic.resolveLocation("0::0", "0", MACAN_FALLBACK);
        assertNotNull(fromZero);
        assertEquals(636, fromZero.x);
        assertEquals(2089, fromZero.y);
        assertEquals(98, fromZero.radius);
    }

    @Test
    public void resolveLocation_noVendorPropAndNoFallbackReturnsNull() {
        assertNull(UdfpsPropsLogic.resolveLocation("", "", null));
        assertNull(UdfpsPropsLogic.resolveLocation("0::0", "0", new int[] { 0, 0, 0 }));
        assertNull(UdfpsPropsLogic.resolveLocation("636", "195", new int[] { 1, 2 }));
    }

    @Test
    public void encodeIntLe_matchesStockScreenStatePayloads() {
        assertArrayEquals(new byte[] { 0, 0, 0, 0 }, UdfpsPropsLogic.encodeIntLe(0));
        assertArrayEquals(new byte[] { 1, 0, 0, 0 }, UdfpsPropsLogic.encodeIntLe(1));
        assertArrayEquals(
                new byte[] { 0x78, 0x56, 0x34, 0x12 },
                UdfpsPropsLogic.encodeIntLe(0x12345678));
    }

    @Test
    public void encodeBool_matchesStockActiveNodePayloads() {
        assertArrayEquals(new byte[] { 1 }, UdfpsPropsLogic.encodeBool(true));
        assertArrayEquals(new byte[] { 0 }, UdfpsPropsLogic.encodeBool(false));
    }

    @Test
    public void calculateIconSizePx_matchesStockPixelPitch50() {
        // AOSP SystemUI udfps_icon_size = 6000; stock macan pixel_pitch = 50 -> 120 px.
        assertEquals(120, UdfpsPropsLogic.calculateIconSizePx(6000f, 50f));
        assertEquals(-1, UdfpsPropsLogic.calculateIconSizePx(6000f, 0f));
    }
}
