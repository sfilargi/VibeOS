package android.os;

import java.util.HashMap;
import java.util.Map;

public class ServiceManager {
    private static final Map<String, IBinder> sServices = new HashMap<>();
    public static int sGetServiceCalls = 0;

    public static void setServiceForTest(String name, IBinder binder) {
        if (binder == null) {
            sServices.remove(name);
        } else {
            sServices.put(name, binder);
        }
    }

    public static IBinder getService(String name) {
        sGetServiceCalls++;
        return sServices.get(name);
    }
}
