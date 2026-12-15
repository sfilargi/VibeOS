// SPDX-License-Identifier: Apache-2.0
package com.oplus.wrapper.hardware.camera2.impl;

/**
 * Clean-room VibeOS wrapper exposing {@code CameraMetadataNative.getMetadataPtr()}
 * and {@code getTag(String, long)} for APS native metadata handoff.
 */
public class CameraMetadataNative {
    private final android.hardware.camera2.impl.CameraMetadataNative mCameraMetadataNative;

    public CameraMetadataNative(
            android.hardware.camera2.impl.CameraMetadataNative cameraMetadataNative) {
        mCameraMetadataNative = cameraMetadataNative;
    }

    public long getMetadataPtr() {
        if (mCameraMetadataNative == null) {
            return 0L;
        }
        return mCameraMetadataNative.getMetadataPtr();
    }

    public static int getTag(String key, long vendorId) {
        return android.hardware.camera2.impl.CameraMetadataNative.getTag(key, vendorId);
    }
}
