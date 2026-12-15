// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import android.hardware.camera2.impl.CameraMetadataNative;

public class CaptureResult {
    public static final class Key<T> {
        private final CameraMetadataNative.Key<T> mNativeKey;

        public Key(String name, Class<T> type) {
            mNativeKey = new CameraMetadataNative.Key<>(name, type, 0L);
        }

        public Key(String name, Class<T> type, long vendorId) {
            mNativeKey = new CameraMetadataNative.Key<>(name, type, vendorId);
        }

        public Key(String name, String fallbackName, Class<T> type) {
            mNativeKey = new CameraMetadataNative.Key<>(name, type, 0L);
        }

        public Key(CameraMetadataNative.Key<T> nativeKey) {
            mNativeKey = nativeKey;
        }

        public CameraMetadataNative.Key<T> getNativeKey() {
            return mNativeKey;
        }

        public long getVendorId() {
            return mNativeKey.getVendorId();
        }
    }

    private final CameraMetadataNative mMetadata;
    private final long mFrameNumber;

    public CaptureResult(CameraMetadataNative metadata, int sequenceId) {
        mMetadata = metadata;
        mFrameNumber = -1L;
    }

    public long getFrameNumber() {
        return mFrameNumber;
    }

    public CameraMetadataNative getNativeMetadata() {
        return mMetadata;
    }

    public CameraMetadataNative getNativeCopy() {
        return mMetadata;
    }
}
