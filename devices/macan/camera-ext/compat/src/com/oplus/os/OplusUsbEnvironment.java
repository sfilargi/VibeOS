// SPDX-License-Identifier: Apache-2.0
package com.oplus.os;

import android.content.Context;
import android.os.Environment;

import java.io.File;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code OplusUsbEnvironment}.
 * Macan has no removable SD slot ({@code nosdcard}), so internal storage is the
 * standard AOSP external storage directory and external SD is absent.
 */
public class OplusUsbEnvironment extends Environment {
    public static final int NONE = -1;
    public static final int INTERNAL = 1;
    public static final int EXTERNAL = 2;
    public static final int OTG = 3;

    private static final String DEFAULT_INTERNAL_PATH = "/storage/emulated/0";

    public static File getInternalSdDirectory(Context context) {
        File dir = Environment.getExternalStorageDirectory();
        return dir != null ? dir : new File(DEFAULT_INTERNAL_PATH);
    }

    public static File getExternalSdDirectory(Context context) {
        return null;
    }

    public static String getInternalSdState(Context context) {
        return Environment.getExternalStorageState();
    }

    public static String getExternalSdState(Context context) {
        return Environment.MEDIA_REMOVED;
    }

    public static boolean isVolumeMounted(Context context, String path) {
        if (path == null) {
            return false;
        }
        File internal = getInternalSdDirectory(context);
        return internal != null
                && path.equals(internal.getPath())
                && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState());
    }
}
