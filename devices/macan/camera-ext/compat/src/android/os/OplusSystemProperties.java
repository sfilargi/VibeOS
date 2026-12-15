// SPDX-License-Identifier: Apache-2.0
package android.os;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code OplusSystemProperties}.
 * Delegates directly to {@link android.os.SystemProperties} without stock's
 * debuggable-build OplusPropertyList whitelist enforcement.
 */
public class OplusSystemProperties {
    private static final OplusSystemProperties INSTANCE = new OplusSystemProperties();

    private OplusSystemProperties() {}

    public static OplusSystemProperties getInstance() {
        return INSTANCE;
    }

    public static String get(String key) {
        return SystemProperties.get(key);
    }

    public static String get(String key, String def) {
        return SystemProperties.get(key, def);
    }

    public static int getInt(String key, int def) {
        return SystemProperties.getInt(key, def);
    }

    public static long getLong(String key, long def) {
        return SystemProperties.getLong(key, def);
    }

    public static boolean getBoolean(String key, boolean def) {
        return SystemProperties.getBoolean(key, def);
    }

    public static void set(String key, String val) {
        SystemProperties.set(key, val);
    }
}
