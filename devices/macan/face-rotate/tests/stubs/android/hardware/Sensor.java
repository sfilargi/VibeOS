// SPDX-License-Identifier: Apache-2.0
package android.hardware;
public class Sensor {
    public static final int TYPE_ACCELEROMETER = 1;
    public static final int TYPE_GYROSCOPE = 4;
    public static final int TYPE_GRAVITY = 9;
    private final int mType;
    private final String mName;
    public Sensor(int type, String name) { mType = type; mName = name; }
    public int getType() { return mType; }
    public String getName() { return mName; }
}
