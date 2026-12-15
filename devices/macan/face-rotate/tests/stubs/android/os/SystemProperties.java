// SPDX-License-Identifier: Apache-2.0
package android.os;
import java.util.HashMap;
import java.util.Map;
public class SystemProperties {
    public static final Map<String, Boolean> BOOLS = new HashMap<>();
    public static boolean getBoolean(String key, boolean def) {
        Boolean v = BOOLS.get(key);
        return v != null ? v : def;
    }
}
