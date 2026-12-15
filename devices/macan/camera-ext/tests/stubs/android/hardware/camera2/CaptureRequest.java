// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import java.util.HashMap;
import java.util.Map;

public class CaptureRequest {
    public static final class Key<T> {
        private final String mName;
        private final Class<T> mType;

        public Key(String name, Class<T> type) {
            mName = name;
            mType = type;
        }

        public String getName() {
            return mName;
        }

        @Override
        public boolean equals(Object o) {
            return (o instanceof Key) && mName.equals(((Key<?>) o).mName);
        }

        @Override
        public int hashCode() {
            return mName.hashCode();
        }
    }

    private final Map<Key<?>, Object> mValues = new HashMap<>();

    public <T> void put(Key<T> key, T value) {
        mValues.put(key, value);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(Key<T> key) {
        return (T) mValues.get(key);
    }
}
