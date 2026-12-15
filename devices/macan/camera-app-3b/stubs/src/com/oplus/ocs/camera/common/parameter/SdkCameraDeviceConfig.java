// SPDX-License-Identifier: Apache-2.0
// Compile-time stub matching stock com.oplus.camera.unit.sdk.jar (NOT packaged in APK).
package com.oplus.ocs.camera.common.parameter;

import android.util.Size;
import com.oplus.ocs.camera.common.surface.SurfaceWrapper;
import java.util.List;

public final class SdkCameraDeviceConfig {
    private SdkCameraDeviceConfig() {
        throw new RuntimeException("stub");
    }

    public static final class Builder {
        public Builder() {
            throw new RuntimeException("stub");
        }

        public void setModeName(String modeName) {
            throw new RuntimeException("stub");
        }

        public void setPreviewSurfaces(List<SurfaceWrapper> list) {
            throw new RuntimeException("stub");
        }

        public void setPictureSurfaces(List<SurfaceWrapper> list) {
            throw new RuntimeException("stub");
        }

        public void setVideoSize(Size size) {
            throw new RuntimeException("stub");
        }

        public void setVideoSurface(SurfaceWrapper surfaceWrapper) {
            throw new RuntimeException("stub");
        }

        public void setParameter(String key, Object value) {
            throw new RuntimeException("stub");
        }

        public SdkCameraDeviceConfig build() {
            throw new RuntimeException("stub");
        }
    }
}
