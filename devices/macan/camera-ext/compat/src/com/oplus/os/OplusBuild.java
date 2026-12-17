// SPDX-License-Identifier: Apache-2.0
package com.oplus.os;

import android.os.SystemProperties;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code OplusBuild}.
 *
 * <p>Reads {@code ro.build.version.oplusrom}, {@code ro.build.version.oplus.api}, and
 * {@code ro.build.version.oplus.sub_api} set by {@code camera-ext.mk} to match stock
 * CPH2771 ({@code V17.0.0} / {@code 40} / {@code 25}), falling back to stock's unknown
 * defaults ({@code "unknown"} / {@link #UNKNOWN} / {@code 1}) when unset.
 */
public class OplusBuild {
    public static final int UNKNOWN = 0;
    private static final String UNKNOWN_RELEASE = "unknown";

    public static final class OsdkVersionCodes {
        public static final int OS_13_0 = 26;
        public static final int OS_13_1 = 27;
        public static final int OS_13_1_1 = 28;
        public static final int OS_13_2 = 29;
        public static final int OS_14_0 = 30;
        public static final int OS_14_0_1 = 31;
        public static final int OS_14_0_2 = 32;
        public static final int OS_14_1_0 = 33;
        public static final int OS_15_0_0 = 34;
        public static final int OS_15_0_1 = 35;
        public static final int OS_15_0_2 = 36;
        public static final int OS_16_0 = 37;
        public static final int OS_16_1 = 38;
        public static final int OS_17_0 = 40;
    }

    public static class VERSION {
        public static final String RELEASE =
                SystemProperties.get("ro.build.version.oplusrom", UNKNOWN_RELEASE);
        public static final int SDK_VERSION =
                SystemProperties.getInt("ro.build.version.oplus.api", UNKNOWN);
        public static final int SDK_SUB_VERSION =
                SystemProperties.getInt("ro.build.version.oplus.sub_api", 1);
    }

    public static int getOplusOSVERSION() {
        return VERSION.SDK_VERSION;
    }
}
