// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2.utils;

public class TypeReference<T> {
    private final Class<T> mType;

    public TypeReference(Class<T> type) {
        mType = type;
    }

    public Class<T> getRawType() {
        return mType;
    }
}
