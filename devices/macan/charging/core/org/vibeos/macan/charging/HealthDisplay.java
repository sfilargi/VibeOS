// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * How the battery health and information pages show getUIsohValue (ICharger 58) and the
 * getChgConfig info strings, as stock's BatteryHealthDataPreference.o(),
 * BatteryHealthWarningPreference.r() and BatteryHealthSecretCodeActivity (spec A.7).
 */
final class HealthDisplay {
    private HealthDisplay() {}

    /** The "Maximum capacity" value. */
    enum Value {
        /** >= 80: percent, normal colour. */
        PERCENT,
        /** 1..79: percent in red (#DB382C, dark #FF6C61). */
        PERCENT_LOW,
        /** 0: "Calculating..." in blue (#2D40E9, dark #5476FF). */
        CALCULATING,
        /** < 0: "Not obtained" in red. */
        NOT_OBTAINED,
    }

    /** The top tip; macan uses the "_old" strings (one_key_power_save). */
    enum Warning {
        NONE,
        /** 1..79: battery_health_value_too_low_old. */
        LOW,
        /** -3: battery_health_obtain_unknown_content_old. */
        UNKNOWN,
        /** -2: battery_health_obtain_abnormal_content_old. */
        ABNORMAL,
        /** -1: battery_health_obtain_fail_content_old. */
        THIRD_PARTY,
        /** 0: battery_health_calculate_content. */
        CALCULATING,
    }

    static Value value(int soh) {
        if (soh >= 80) {
            return Value.PERCENT;
        }
        if (soh > 0) {
            return Value.PERCENT_LOW;
        }
        if (soh == 0) {
            return Value.CALCULATING;
        }
        return Value.NOT_OBTAINED;
    }

    static Warning warning(int soh) {
        if (soh > 0) {
            return soh < 80 ? Warning.LOW : Warning.NONE;
        }
        switch (soh) {
            case -3:
                return Warning.UNKNOWN;
            case -2:
                return Warning.ABNORMAL;
            case -1:
                return Warning.THIRD_PARTY;
            case 0:
                return Warning.CALCULATING;
            default:
                return Warning.NONE;
        }
    }

    /**
     * A row of the battery information page: the getChgConfig answer, or null for "Not
     * obtained" (also whenever the capacity is not > 0, as stock does).
     */
    static String info(int soh, String value) {
        if (soh <= 0 || value == null || value.isEmpty() || "-1".equals(value)) {
            return null;
        }
        return value;
    }

    /** The "First use" row: null means "Not obtained", "" means the needs-internet text. */
    static String firstUse(int soh, String value) {
        if (soh <= 0) {
            return null;
        }
        if (value == null || value.isEmpty() || "-1".equals(value) || "NA".equals(value)) {
            return "";
        }
        return value;
    }

    /** x8/k msg 120's precondition: eco-design and no first-use date yet ("NA" or "-1"). */
    static boolean needsFirstUseDate(boolean ecoDesign, String flag10) {
        return ecoDesign && ("NA".equals(flag10) || "-1".equals(flag10));
    }
}
