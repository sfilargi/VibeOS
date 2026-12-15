// SPDX-License-Identifier: Apache-2.0
package android.os;

import java.util.HashMap;
import java.util.Map;

public class SystemProperties {
    public static final Map<String, String> sProps = new HashMap<>();

    public static String get(String key) {
        return sProps.getOrDefault(key, "");
    }

    public static String get(String key, String def) {
        return sProps.getOrDefault(key, def);
    }

    public static boolean getBoolean(String key, boolean def) {
        String v = sProps.get(key);
        if (v == null) {
            return def;
        }
        return "true".equals(v) || "1".equals(v);
    }

    public static int getInt(String key, int def) {
        String v = sProps.get(key);
        if (v == null) {
            return def;
        }
        return Integer.parseInt(v);
    }

    public static long getLong(String key, long def) {
        String v = sProps.get(key);
        if (v == null) {
            return def;
        }
        return Long.parseLong(v);
    }

    public static void set(String key, String val) {
        sProps.put(key, val);
    }
}
