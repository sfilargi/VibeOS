// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

/**
 * Plain-Java rules for wake on pickup ({@link PickupToWake}), shared with host unit tests.
 *
 * <p>macan's only pickup sensor is OnePlus's {@code pick_up_motion} (vendor {@code sensors.qsh.so},
 * ADSP {@code sns_pickup_detect_sensor}), a wake-up sensor that reports as
 * {@code android.sensor.tilt_detector} (type 22). It sends {@value #LIFTED} when the phone is
 * lifted and 1.0 when it is put down (stock OplusGestureUI {@code ScreenOffGestureService}). AOSP's
 * own paths need {@code TYPE_WAKE_GESTURE} or {@code TYPE_PICK_UP_GESTURE}, which macan does not
 * have, so this shim does what LineageOS {@code hardware/oplus/packages/Doze} {@code PickupSensor}
 * does: listen while the screen is off, at most one wake per {@value #MIN_INTERVAL_MS} ms, and
 * wake after a proximity check as AOSP {@code DozeTriggers.proximityCheckThenCall} does for pickup.
 */
final class PickupToWakeLogic {
    private PickupToWakeLogic() {}

    /** Sensor value for "lifted" (stock); 1.0 is "put down". */
    static final float LIFTED = 0f;
    /** LineageOS PickupSensor MIN_PULSE_INTERVAL_MS. */
    static final long MIN_INTERVAL_MS = 2_500L;
    /** AOSP DozeTriggers PROXIMITY_TIMEOUT_DELAY_MS: no answer by then counts as not near. */
    static final long PROXIMITY_TIMEOUT_MS = 500L;
    /** Sensor.TYPE_TILT_DETECTOR (hidden in the SDK). */
    static final int TYPE_TILT_DETECTOR = 22;
    static final String PICKUP_SENSOR_NAME = "pick_up_motion";

    /** What to do with a sensor event. */
    enum Decision { CHECK_PROXIMITY_THEN_WAKE, IGNORE_NOT_LIFTED, IGNORE_TOO_SOON, IGNORE_OFF, IGNORE_SCREEN_ON }

    /** The sensor is registered only while this holds. */
    static boolean shouldListen(boolean enabled, boolean interactive, boolean haveSensor) {
        return enabled && !interactive && haveSensor;
    }

    /**
     * Index of the pickup sensor among the device's sensors, or -1: the wake-up type-22 sensor
     * named {@value #PICKUP_SENSOR_NAME}, else any wake-up type-22 sensor. A non-wake-up sensor
     * could not wake a suspended phone, so it is never chosen.
     */
    static int selectPickupSensor(int[] types, boolean[] wakeUp, String[] names) {
        int any = -1;
        for (int i = 0; i < types.length; i++) {
            if (types[i] != TYPE_TILT_DETECTOR || !wakeUp[i]) continue;
            if (names[i] != null && names[i].contains(PICKUP_SENSOR_NAME)) return i;
            if (any < 0) any = i;
        }
        return any;
    }

    /**
     * True when a proximity reading says the phone is covered (in a pocket): the wake is dropped.
     * {@code gestureProx}: Qualcomm's gesture proximity sensor (as {@link TapToWake} uses), far only
     * when its values are non-zero; otherwise AOSP {@code TYPE_PROXIMITY}, near below its range.
     * No reading (timeout) is not near, as in AOSP DozeTriggers.
     */
    static boolean near(float[] values, boolean gestureProx, float maxRange) {
        if (values == null || values.length == 0) return false;
        if (gestureProx) return !(values[0] != 0 && (values.length <= 1 || values[1] != 0));
        return values[0] < maxRange;
    }

    /** Rate limit and rules for one listener (not thread-safe: one handler thread). */
    static final class Decider {
        private long mLast = Long.MIN_VALUE;

        Decision onEvent(float value, long nowMs, boolean enabled, boolean interactive) {
            if (!enabled) return Decision.IGNORE_OFF;
            if (interactive) return Decision.IGNORE_SCREEN_ON;
            if (value != LIFTED) return Decision.IGNORE_NOT_LIFTED;
            if (mLast != Long.MIN_VALUE && nowMs - mLast < MIN_INTERVAL_MS) return Decision.IGNORE_TOO_SOON;
            mLast = nowMs;
            return Decision.CHECK_PROXIMITY_THEN_WAKE;
        }
    }
}
