// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2.impl;

import android.hardware.camera2.utils.TypeReference;

public class CameraMetadataNative {
    public static final class Key<T> {
        private final String mName;
        private final Class<T> mType;
        private final long mVendorId;
        private final int mTag;

        public Key(String name, Class<T> type, long vendorId) {
            this(name, type, vendorId, 0x80000001);
        }

        public Key(String name, Class<T> type, long vendorId, int tag) {
            mName = name;
            mType = type;
            mVendorId = vendorId;
            mTag = tag;
        }

        public int getTag() {
            return mTag;
        }

        public long getVendorId() {
            return mVendorId;
        }

        public TypeReference<T> getTypeReference() {
            return new TypeReference<>(mType);
        }
    }

    public static long sNextMetadataPtr = 0x12345678L;
    private final long mMetadataPtr;

    public CameraMetadataNative() {
        mMetadataPtr = sNextMetadataPtr;
    }

    public CameraMetadataNative(long ptr) {
        mMetadataPtr = ptr;
    }

    public long getMetadataPtr() {
        return mMetadataPtr;
    }

    public static int getTag(String key, long vendorId) {
        return key.hashCode() ^ (int) vendorId;
    }
}
