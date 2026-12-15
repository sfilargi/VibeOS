// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2.marshal;

import java.nio.ByteBuffer;

public interface Marshaler<T> {
    T unmarshal(ByteBuffer buffer);
}
