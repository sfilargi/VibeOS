// SPDX-License-Identifier: Apache-2.0
package com.oplus.camera.jni;

import android.hardware.HardwareBuffer;

/**
 * JNI binding for the stock libFormatConverter.so (ported byte-identical from OplusCamera.apk,
 * see devices/macan/ports.txt). Package, class and method signatures match stock
 * com.oplus.camera.jni.FormatConverter so the library's static JNI symbols bind. Only the two
 * methods stock uses to save an APS JPEG are declared.
 */
public final class FormatConverter {
    static {
        System.loadLibrary("FormatConverter");
    }

    private FormatConverter() {}

    /** Copies the first {@code dataSize} bytes of a BLOB HardwareBuffer (the encoded JPEG). */
    public static native byte[] getDataFromHardwareBuffer(HardwareBuffer buffer, long dataSize);

    public static native int closeHardwareBuffer(HardwareBuffer buffer);
}
