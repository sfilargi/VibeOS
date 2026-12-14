// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The setChgConfig (ICharger 127) / getChgConfig (128) flags and the extra strings the stock
 * Battery app builds for them, character for character (spec H.5, A.1-A.4, A.7). Plain Java,
 * so the host tests (tests/run.sh) check the strings.
 */
final class ChgConfig {
    private ChgConfig() {}

    // setChgConfig flags (the HAL's ChgFuncFlag).
    static final int SET_CHG_UP_LIMIT_VALUE = 5;
    static final int SET_BATT_FIRST_USAGE_DATE = 11;
    static final int SET_RECHG_SOC_EN = 13;
    static final int SET_CHG_UP_LIMIT_STATE = 14;
    static final int SET_CHG_BYPASS = 25;

    // getChgConfig flags.
    static final int GET_DEVICE_POWER = 2;
    static final int GET_CPA_POWER = 4;
    static final int GET_ECO_DESIGN = 8;
    static final int GET_BATT_MANU_DATE = 9;
    static final int GET_BATT_FIRST_USAGE_DATE = 10;
    static final int GET_BATT_UI_CC = 20;
    static final int GET_PLC = 24;

    /** callerName of every Battery-app call (t6.g.K/h): the kernel's chg_up_limit slot and plc tag. */
    static final int CALLER_BATTERY = 2;

    /** First argument of t6.n.T2: which hold flag 5 carries (0 Smart charging, 1 the limit). */
    static final int SLOT_SMART = 0;
    static final int SLOT_REGULAR = 1;
    /** Smart charging holds at 80 % (T2 with slot 0). */
    static final int SMART_LEVEL = 80;

    /** setPsySlowChgEn's percent and wattage (t6.g.E, t6.g.F). */
    static final int SLOW_PERCENT = 60;
    static final int SLOW_WATT = 33;

    /**
     * Flag 5, t6.n.T2(slot, hold): "4++<hold>+<level>+<slot>+<level>", the level being the
     * charging limit for slot 1 and 80 for slot 0.
     */
    static String chgUpLimit(int slot, boolean hold, int level) {
        return "4++" + (hold ? 1 : 0) + "+" + level + "+" + slot + "+" + level;
    }

    /** Flag 5 for Smart charging: "4++1+80+0+80" holds, "4++0+80+0+80" releases. */
    static String smartHold(boolean hold) {
        return chgUpLimit(SLOT_SMART, hold, SMART_LEVEL);
    }

    /** Flag 5 for the charging limit: "4++1+<lvl>+1+<lvl>" holds, "4++0+<lvl>+1+<lvl>" releases. */
    static String regularHold(boolean hold, int level) {
        return chgUpLimit(SLOT_REGULAR, hold, level);
    }

    /** Flag 14, the persistent limit: "2++<switch>+<level>". */
    static String chgUpLimitState(int sw, int level) {
        return "2++" + sw + "+" + level;
    }

    /** Flag 13, t6.g.P: "3++1+95" on, "3++0+100" off. */
    static String rechgSoc(boolean on) {
        return on ? "3++1+95" : "3++0+100";
    }

    /** Flag 25, a9/a.C: "1+switch=1" / "1+switch=0". */
    static String bypass(boolean on) {
        return on ? "1+switch=1" : "1+switch=0";
    }

    /** Flag 11, x8/k msg 120: "1+<today>:<other date>". */
    static String firstUsageDate(String today, String other) {
        return "1+" + today + ":" + other;
    }

    /** setPsySlowChgEn's string, which oplus-services builds from three ints: "60,33,<status>". */
    static String slowChg(int percent, int watt, int status) {
        return percent + "," + watt + "," + status;
    }

    /**
     * t6.g.T: SimpleDateFormat("YYYY-MM-dd", Locale.getDefault()). "YYYY" is the week-based
     * year, so the last days of December can carry the next year's number; stock sends that
     * to the kernel and so do we.
     */
    static String date(long millis, Locale locale, TimeZone tz) {
        SimpleDateFormat f = new SimpleDateFormat("YYYY-MM-dd", locale);
        f.setTimeZone(tz);
        return f.format(Long.valueOf(millis));
    }

    /** t6.g.G: getChgConfig(8) is exactly "1". */
    static boolean ecoDesign(String flag8) {
        return "1".equals(flag8);
    }

    /** ChargeUtil.u(): getChgConfig(2) as an int, or 0 when it is not a number. */
    static int devicePower(String flag2) {
        try {
            return flag2 == null ? 0 : Integer.parseInt(flag2.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** An int getChgConfig answer (cpa_power, plc status), or the fallback. */
    static int intOr(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
