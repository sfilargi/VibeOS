// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.fp;

/**
 * Pure-Java contract helpers for Oplus AIDL V3 ultrasonic UDFPS sensor props and
 * HAL command payloads on OnePlus 15R (macan).
 *
 * <p>Mirrors the resolution logic in our {@code frameworks/base} fingerprint patch
 * so every parsing edge case and wire encoding is covered by host JUnit tests.
 */
public final class UdfpsPropsLogic {
    /** AIDL FingerprintSensorType values (hardware/interfaces/biometrics/fingerprint). */
    public static final byte SENSOR_TYPE_UNKNOWN = 0;
    public static final byte SENSOR_TYPE_REAR = 1;
    public static final byte SENSOR_TYPE_UDFPS_ULTRASONIC = 2;
    public static final byte SENSOR_TYPE_UDFPS_OPTICAL = 3;
    public static final byte SENSOR_TYPE_POWER_BUTTON = 4;
    public static final byte SENSOR_TYPE_HOME_BUTTON = 5;

    /** Stock vendor HAL custom binder transaction and command IDs. */
    public static final int TX_SEND_FINGERPRINT_CMD = 1019;
    public static final int CMD_SET_SCREEN_STATE = 1011;
    public static final int CMD_SET_FP_ACTIVE_FLAG = 1020;
    public static final int CB_TX_ON_FINGERPRINT_CMD = 1001;
    public static final int CB_TX_ON_ENGINEERING_INFO = 1002;
    public static final int CB_CMD_TOUCH_DOWN = 1201;
    public static final int CB_CMD_TOUCH_UP = 1202;

    /** Stock macan vendor property names. */
    public static final String PROP_SENSOR_TYPE = "persist.vendor.fingerprint.sensor_type";
    public static final String PROP_SENSOR_LOCATION =
            "persist.vendor.fingerprint.optical.sensorlocation";
    public static final String PROP_ICON_SIZE = "persist.vendor.fingerprint.optical.iconsize";
    public static final String FEATURE_UNLOCK_WITHOUT_ICON =
            "oplus.hardware.fingerprint.unlock_without_icon.support";

    private UdfpsPropsLogic() {}

    /** Immutable resolved UDFPS geometry in panel pixels. */
    public static final class ResolvedLocation {
        public final int x;
        public final int y;
        public final int radius;

        public ResolvedLocation(int x, int y, int radius) {
            this.x = x;
            this.y = y;
            this.radius = radius;
        }
    }

    /** Returns true if {@code sensorType} is already an under-display type. */
    public static boolean isUdfpsType(byte sensorType) {
        return sensorType == SENSOR_TYPE_UDFPS_ULTRASONIC
                || sensorType == SENSOR_TYPE_UDFPS_OPTICAL;
    }

    /**
     * Resolves the effective AIDL {@code FingerprintSensorType} when the vendor HAL
     * reports a placeholder type (macan Goodix HAL hardcodes {@code POWER_BUTTON = 4}).
     */
    public static byte resolveSensorType(byte halSensorType, String vendorSensorTypeProp) {
        if (isUdfpsType(halSensorType)) {
            return halSensorType;
        }
        if ("ultrasonic".equals(vendorSensorTypeProp)) {
            return SENSOR_TYPE_UDFPS_ULTRASONIC;
        }
        if ("optical".equals(vendorSensorTypeProp)) {
            return SENSOR_TYPE_UDFPS_OPTICAL;
        }
        return halSensorType;
    }

    /**
     * Whether the framework must keep display touches away from the HAL (AIDL
     * {@code SensorProps.halHandlesDisplayTouches}: "If the value is true, the framework will
     * not notify the HAL about touch events").
     *
     * <p>The macan Goodix ultrasonic HAL reads finger touches from the touch panel itself
     * ({@code FP_EVENT_TP_TOUCHDOWN}); its {@code ISession#onPointerDown} handler
     * ({@code UltraSonicCore_default::touchdown}, 0x2a168 in
     * {@code vendor.oplus.hardware.biometrics.fingerprint@2.1-service_uff}) only runs factory
     * test 2002 and resets the work mode to idle, which aborts enrollment. Stock SystemUI never
     * forwards pointer events for it (its {@code OplusBiometricAuthController} replaces the
     * AOSP UDFPS touch overlay). The HAL still reports {@code false}, so a placeholder sensor
     * the vendor props resolve to ultrasonic is treated as handling its own touches.
     */
    public static boolean resolveHalHandlesDisplayTouches(
            byte halSensorType, boolean halHandlesDisplayTouches, String vendorSensorTypeProp) {
        if (halHandlesDisplayTouches) {
            return true;
        }
        return !isUdfpsType(halSensorType) && "ultrasonic".equals(vendorSensorTypeProp);
    }

    /**
     * Ultrasonic sensors never require display HBM illumination; optical preserves HAL flag.
     */
    public static boolean resolveHalControlsIllumination(
            byte resolvedSensorType, boolean halControlsIllumination) {
        if (resolvedSensorType == SENSOR_TYPE_UDFPS_ULTRASONIC) {
            return false;
        }
        return halControlsIllumination;
    }

    /**
     * Parses Oplus vendor props {@code persist.vendor.fingerprint.optical.sensorlocation}
     * ({@code "<x>::<y>"}) and {@code persist.vendor.fingerprint.optical.iconsize}
     * (diameter in px, radius = {@code (diameter + 1) / 2}). Falls back to
     * {@code fallbackProps} ({@code config_udfps_sensor_props = [x, y, radius]}) if vendor
     * props are empty or malformed.
     */
    public static ResolvedLocation resolveLocation(
            String sensorLocationProp, String iconSizeProp, int[] fallbackProps) {
        if (sensorLocationProp != null && !sensorLocationProp.isEmpty()) {
            String[] parts = sensorLocationProp.split("::");
            if (parts.length >= 2) {
                try {
                    int x = Integer.parseInt(parts[0].trim());
                    int y = Integer.parseInt(parts[1].trim());
                    int radius = 0;
                    if (iconSizeProp != null && !iconSizeProp.isEmpty()) {
                        int diameter = Integer.parseInt(iconSizeProp.trim());
                        if (diameter > 0) {
                            radius = (diameter + 1) / 2;
                        }
                    }
                    if (radius <= 0 && fallbackProps != null && fallbackProps.length == 3
                            && fallbackProps[2] > 0) {
                        radius = fallbackProps[2];
                    }
                    if (x > 0 && y > 0 && radius > 0) {
                        return new ResolvedLocation(x, y, radius);
                    }
                } catch (NumberFormatException ignored) {
                    // Fall through to overlay fallback.
                }
            }
        }
        if (fallbackProps != null && fallbackProps.length == 3
                && fallbackProps[0] > 0 && fallbackProps[1] > 0 && fallbackProps[2] > 0) {
            return new ResolvedLocation(fallbackProps[0], fallbackProps[1], fallbackProps[2]);
        }
        return null;
    }

    /**
     * Exact 4-byte little-endian encoding matching stock
     * {@code OplusFingerAidlUtils.intToByteArray2(int)} for {@code sendFingerprintCmd(1011)}.
     */
    public static byte[] encodeIntLe(int value) {
        return new byte[] {
            (byte) (value & 0xff),
            (byte) ((value >> 8) & 0xff),
            (byte) ((value >> 16) & 0xff),
            (byte) ((value >> 24) & 0xff),
        };
    }

    /**
     * Exact 1-byte boolean encoding matching stock
     * {@code OplusFingerprintUnlockSettingMonitor.booleanToByteArray(boolean)} for cmd 1020.
     */
    public static byte[] encodeBool(boolean enabled) {
        return new byte[] { enabled ? (byte) 1 : (byte) 0 };
    }

    /** Mirrors AOSP {@code UdfpsOverlayInteractor.calculateIconSize()}. */
    public static int calculateIconSizePx(float udfpsIconSizeUm, float pixelPitchUmPerPx) {
        if (pixelPitchUmPerPx <= 0f) {
            return -1;
        }
        return (int) (udfpsIconSizeUm / pixelPitchUmPerPx);
    }
}
