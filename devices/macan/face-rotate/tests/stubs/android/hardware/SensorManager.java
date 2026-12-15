// SPDX-License-Identifier: Apache-2.0
package android.hardware;
import java.util.HashMap;
import java.util.Map;
public class SensorManager {
    private final Map<Integer, Sensor> mSensors = new HashMap<>();
    public void putSensor(Sensor s) { mSensors.put(s.getType(), s); }
    public Sensor getDefaultSensor(int type) { return mSensors.get(type); }
}
