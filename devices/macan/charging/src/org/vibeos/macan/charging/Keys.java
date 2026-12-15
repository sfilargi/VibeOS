// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.provider.Settings;

/**
 * The stock settings keys, verbatim (spec C.2.2): System namespace, user 0, unless the
 * name says Global. Stock's Battery app reads and writes them with
 * Settings.System.*ForUser(..., 0); so do we. Our uid is 1000, which SettingsProvider lets
 * write System keys that are not in its public list.
 */
final class Keys {
    private Keys() {}

    static final int USER = 0;

    // Smart charging (A.1a).
    static final String SMART_PROTECT_SWITCH = "smart_charge_protection_switch_state";
    static final String SMART_PROTECT_STATUS = "smart_charge_protection_status";
    static final String SMART_PROTECT_END = "smart_charge_protection_end_time";
    static final String PROTECT_CURRENT = "charge_protection_current_state";
    static final String SMART_NOTIFY_END_TIMES = "smart_long_charge_protection_notify_end_times";
    static final String IGNORE_AI_TIMEZONE = "charge_protect_ignore_ai_timezone";
    static final String PROTECT_RUS = "project_support_charge_protection_rus";
    /** VibeOS only: the fixed schedule's "ready by" time, minutes after midnight. */
    static final String SMART_READY_BY = "vibeos_smart_charge_ready_by_minute";

    // Custom charging limit, resume at 95 % (A.2, A.3).
    static final String LIMIT_SWITCH = "regular_charge_protection_switch_state";
    static final String LIMIT_LEVEL = "regular_charge_protection_open_power_level";
    static final String LIMIT_STATUS = "regular_charge_protection_status";
    static final String LIMIT_RECOMMEND = "regular_charge_protect_recommend_open";
    static final String RESUME_SWITCH = "resume_charge_switch_state";

    // Smart rapid charging (A.1b).
    static final String RAPID_SWITCH = "smart_charge_switch_state";
    static final String RAPID_OPENED = "smart_charge_switch_opened_flag";
    static final String SINGLE_SPEED = "single_speed_charge_state";

    // Bypass charging (A.4).
    static final String BYPASS_STATE = "bypass_charge_state";
    static final String BYPASS_VALUE = "bypass_charge_value";

    // BMS heating, first use (A.7, A.8).
    static final String BMS_HEAT = "oplus_battery_settings_bms_heat_status";
    static final String FIRST_INTERNET = "phone_first_internet_time";

    // High-temperature protection (A.5; torch-heat).
    static final String HIGHTEMP_PROTECT = "oplus_settings_hightemp_protect";
    static final String THERMAL_HIGH = "settings_thermal_high";
    static final String HIGHTEMP_SAFETY = "oplus_settings_hightemp_safety_state";
    static final String CAMERA_TORCH = "oplus.camera.torch";
    static final String FLASHLIGHT_HIDE_ICON = "flashlight_hide_icon";

    // OTG (A.12): a Global setting despite its name.
    static final String GLOBAL_OTG = "persist.sys.oplus.otg_support";

    static int get(Context c, String key, int def) {
        return Settings.System.getIntForUser(c.getContentResolver(), key, def, USER);
    }

    static long getLong(Context c, String key, long def) {
        return Settings.System.getLongForUser(c.getContentResolver(), key, def, USER);
    }

    static String getString(Context c, String key) {
        return Settings.System.getStringForUser(c.getContentResolver(), key, USER);
    }

    static void put(Context c, String key, int value) {
        Settings.System.putIntForUser(c.getContentResolver(), key, value, USER);
    }

    static void putLong(Context c, String key, long value) {
        Settings.System.putLongForUser(c.getContentResolver(), key, value, USER);
    }

    static void putString(Context c, String key, String value) {
        Settings.System.putStringForUser(c.getContentResolver(), key, value, USER);
    }

    static boolean on(Context c, String key) {
        return get(c, key, 0) == 1;
    }

    static Uri uri(String key) {
        return Settings.System.getUriFor(key);
    }

    static int global(Context c, String key, int def) {
        return Settings.Global.getInt(c.getContentResolver(), key, def);
    }

    static void putGlobal(Context c, String key, int value) {
        Settings.Global.putInt(c.getContentResolver(), key, value);
    }

    static Uri globalUri(String key) {
        return Settings.Global.getUriFor(key);
    }

    /**
     * Smart charging's switch as stock's n.X0 reads it: unset falls back to the older keys,
     * and the legacy value 2 means on.
     */
    static boolean smartProtectOn(Context c) {
        ContentResolver cr = c.getContentResolver();
        int legacy = Settings.System.getIntForUser(cr, "charge_protection_switch_state", 0, USER) == 1 ? 1 : 0;
        int longSw = Settings.System.getIntForUser(cr, "smart_long_charge_protection_switch_state", legacy, USER);
        int v = Settings.System.getIntForUser(cr, SMART_PROTECT_SWITCH, longSw, USER);
        return v == 1 || v == 2;
    }

    /** The charging-limit switch (stock n.H0), with VibeOS's default for a missing key. */
    static int limitSwitch(Context c) {
        return ChargeLimit.resolveSwitch(get(c, LIMIT_SWITCH, ChargeLimit.MISSING), smartProtectOn(c));
    }

    static boolean limitOn(Context c) {
        return limitSwitch(c) == 1;
    }

    /** The charging-limit level (stock n.F0), with VibeOS's default for a missing key. */
    static int limitLevel(Context c) {
        return ChargeLimit.resolveLevel(get(c, LIMIT_LEVEL, ChargeLimit.MISSING));
    }

    /**
     * VibeOS default (owner decision 2026-12-14): on at 80 %. Writes each key only if it is
     * missing (first start, or an upgrade from a release without this app).
     */
    static void writeLimitDefaults(Context c) {
        if (get(c, LIMIT_SWITCH, ChargeLimit.MISSING) == ChargeLimit.MISSING) {
            put(c, LIMIT_SWITCH, limitSwitch(c));
        }
        if (get(c, LIMIT_LEVEL, ChargeLimit.MISSING) == ChargeLimit.MISSING) {
            put(c, LIMIT_LEVEL, limitLevel(c));
        }
    }
}
