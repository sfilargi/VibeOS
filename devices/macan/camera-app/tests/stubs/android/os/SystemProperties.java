package android.os;

import java.util.HashMap;
import java.util.Map;

public class SystemProperties {
    private static final Map<String, String> sProps = new HashMap<>();

    static {
        sProps.put("ro.oplus.system.camera.name", "com.oplus.camera");
    }

    public static String get(String key, String def) {
        return sProps.getOrDefault(key, def);
    }
}
