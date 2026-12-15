// SPDX-License-Identifier: Apache-2.0
package android.hardware;
public class SensorEvent {
    public final float[] values;
    public long timestamp;
    public SensorEvent(float[] values, long timestamp) {
        this.values = values;
        this.timestamp = timestamp;
    }
}
