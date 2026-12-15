// SPDX-License-Identifier: Apache-2.0
package com.oplus.os;

import android.os.SystemProperties;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code OplusBuild}.
 *
 * <p>Defaults {@link VERSION#SDK_VERSION} to 40 ({@link OsdkVersionCodes#OS_17_0},
 * matching stock macan's {@code ro.build.version.oplus.api=40}) so
 * {@code ApsUtils.getMetadataPtrForJni} uses the direct wrapper path
 * ({@code SDK_VERSION >= 34}).
 */
public class OplusBuild {
    public static final int UNKNOWN = 0;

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
                SystemProperties.get("ro.build.version.oplusrom", "V17.0.0");
        public static final int SDK_VERSION =
                SystemProperties.getInt("ro.build.version.oplus.api", OsdkVersionCodes.OS_17_0);
        public static final int SDK_SUB_VERSION =
                SystemProperties.getInt("ro.build.version.oplus.sub_api", 25);
    }

    public static int getOplusOSVERSION() {
        return VERSION.SDK_VERSION;
    }
}
