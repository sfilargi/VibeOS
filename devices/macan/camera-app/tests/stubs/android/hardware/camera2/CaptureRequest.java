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

        public Class<T> getType() {
            return mType;
        }
    }

    private final Map<String, Object> mValues = new HashMap<>();
    private RuntimeException mThrowOnGet;

    public <T> void putForTest(String name, T value) {
        mValues.put(name, value);
    }

    public void setThrowOnGetForTest(RuntimeException e) {
        mThrowOnGet = e;
    }

    @SuppressWarnings("unchecked")
    public <T> T get(Key<T> key) {
        if (mThrowOnGet != null) {
            throw mThrowOnGet;
        }
        return (T) mValues.get(key.getName());
    }
}
