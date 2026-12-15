// SPDX-License-Identifier: Apache-2.0
package android.os;

import java.io.File;

public class Environment {
    public static final String MEDIA_MOUNTED = "mounted";
    public static final String MEDIA_REMOVED = "removed";

    public static File sExternalStorageDir = new File("/storage/emulated/0");
    public static String sExternalStorageState = MEDIA_MOUNTED;

    public static File getExternalStorageDirectory() {
        return sExternalStorageDir;
    }

    public static String getExternalStorageState() {
        return sExternalStorageState;
    }
}
