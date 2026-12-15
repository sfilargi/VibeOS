// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2.marshal;

import android.hardware.camera2.utils.TypeReference;

import java.nio.ByteBuffer;

public class MarshalRegistry {
    @SuppressWarnings("unchecked")
    public static <T> Marshaler<T> getMarshaler(TypeReference<T> typeRef, int nativeType) {
        return (ByteBuffer buf) -> {
            Class<T> raw = typeRef.getRawType();
            if (raw == Integer.class) {
                return (T) Integer.valueOf(buf.getInt());
            }
            if (raw == byte[].class) {
                byte[] out = new byte[buf.remaining()];
                buf.get(out);
                return (T) out;
            }
            throw new UnsupportedOperationException("unsupported type: " + raw);
        };
    }
}
