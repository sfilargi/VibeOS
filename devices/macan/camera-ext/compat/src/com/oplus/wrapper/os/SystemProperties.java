// SPDX-License-Identifier: Apache-2.0
package com.oplus.wrapper.os;

/**
 * Clean-room VibeOS pass-through to {@link android.os.SystemProperties}.
 * Stock's lab-mode OplusFrameworkStatsLog telemetry hook is intentionally omitted.
 */
public class SystemProperties {
    public static String get(String key) {
        return android.os.SystemProperties.get(key);
    }

    public static String get(String key, String def) {
        return android.os.SystemProperties.get(key, def);
    }

    public static boolean getBoolean(String key, boolean def) {
        return android.os.SystemProperties.getBoolean(key, def);
    }

    public static int getInt(String key, int def) {
        return android.os.SystemProperties.getInt(key, def);
    }

    public static long getLong(String key, long def) {
        return android.os.SystemProperties.getLong(key, def);
    }

    public static void set(String key, String val) {
        android.os.SystemProperties.set(key, val);
    }
}
