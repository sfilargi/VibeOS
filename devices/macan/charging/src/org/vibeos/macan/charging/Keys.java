// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.Context;
import android.net.Uri;
import android.provider.Settings;

/** Settings keys for macan hardware charging limit and OTG switch (user 0 only). */
final class Keys {
    private Keys() {}

    static final int USER = 0;

    static final String LIMIT_SWITCH = "regular_charge_protection_switch_state";
    static final String LIMIT_LEVEL = "regular_charge_protection_open_power_level";
    static final String LIMIT_STATUS = "regular_charge_protection_status";
    static final String GLOBAL_OTG = "persist.sys.oplus.otg_support";

    static int get(Context c, String key, int def) {
        return Settings.System.getIntForUser(c.getContentResolver(), key, def, USER);
    }

    static void put(Context c, String key, int value) {
        Settings.System.putIntForUser(c.getContentResolver(), key, value, USER);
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

    static int limitSwitch(Context c) {
        return ChargeLimit.resolveSwitch(get(c, LIMIT_SWITCH, ChargeLimit.MISSING), false);
    }

    static boolean limitOn(Context c) {
        return limitSwitch(c) == 1;
    }

    static int limitLevel(Context c) {
        return ChargeLimit.resolveLevel(get(c, LIMIT_LEVEL, ChargeLimit.MISSING));
    }

    /** VibeOS default (owner decision 2026-12-14): on at 80%. Writes only when missing. */
    static void writeLimitDefaults(Context c) {
        if (get(c, LIMIT_SWITCH, ChargeLimit.MISSING) == ChargeLimit.MISSING) {
            put(c, LIMIT_SWITCH, limitSwitch(c));
        }
        if (get(c, LIMIT_LEVEL, ChargeLimit.MISSING) == ChargeLimit.MISSING) {
            put(c, LIMIT_LEVEL, limitLevel(c));
        }
    }
}
