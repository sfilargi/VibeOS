// SPDX-License-Identifier: Apache-2.0
package android.os;

import java.util.HashMap;
import java.util.Map;

public class Bundle {
    private final Map<String, Object> mValues = new HashMap<>();

    public void putInt(String key, int value) {
        mValues.put(key, value);
    }

    public int getInt(String key, int def) {
        Object v = mValues.get(key);
        return v instanceof Integer ? (Integer) v : def;
    }
}
