// SPDX-License-Identifier: Apache-2.0
package android.os;

import java.util.HashMap;
import java.util.Map;

public class ServiceManager {
    public static final Map<String, IBinder> sServices = new HashMap<>();

    public static IBinder getService(String name) {
        return sServices.get(name);
    }
}
