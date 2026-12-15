// SPDX-License-Identifier: Apache-2.0
package com.oplus.wrapper.hardware.camera2;

import com.oplus.wrapper.hardware.camera2.impl.CameraMetadataNative;

/**
 * Clean-room VibeOS wrapper for {@code android.hardware.camera2.CaptureResult}
 * hidden metadata accessors (used by {@code ApsUtils.getMetadataPtrForJni}).
 */
public class CaptureResult {
    private final android.hardware.camera2.CaptureResult mCaptureResult;

    public CaptureResult(android.hardware.camera2.CaptureResult captureResult) {
        mCaptureResult = captureResult;
    }

    public CameraMetadataNative getNativeMetadata() {
        if (mCaptureResult == null) {
            return null;
        }
        android.hardware.camera2.impl.CameraMetadataNative metadataNative =
                mCaptureResult.getNativeMetadata();
        if (metadataNative == null) {
            return null;
        }
        return new CameraMetadataNative(metadataNative);
    }

    public CameraMetadataNative getNativeCopy() {
        if (mCaptureResult == null) {
            return null;
        }
        android.hardware.camera2.impl.CameraMetadataNative metadataNative =
                mCaptureResult.getNativeCopy();
        if (metadataNative == null) {
            return null;
        }
        return new CameraMetadataNative(metadataNative);
    }

    public static final class Key<T> {
        private final android.hardware.camera2.CaptureResult.Key<T> mKey;

        public Key(android.hardware.camera2.CaptureResult.Key<T> key) {
            mKey = key;
        }

        public Key(String name, Class<T> type, long vendorId) {
            mKey = new android.hardware.camera2.CaptureResult.Key<>(name, type, vendorId);
        }

        public Key(String name, Class<T> type) {
            mKey = new android.hardware.camera2.CaptureResult.Key<>(name, type);
        }

        public Key(String name, String fallbackName, Class<T> type) {
            mKey = new android.hardware.camera2.CaptureResult.Key<>(name, fallbackName, type);
        }

        public android.hardware.camera2.CaptureResult.Key<T> getKey() {
            return mKey;
        }

        public long getVendorId() {
            return mKey.getVendorId();
        }
    }
}
