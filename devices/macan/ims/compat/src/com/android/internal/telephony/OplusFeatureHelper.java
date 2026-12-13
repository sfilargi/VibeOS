// SPDX-License-Identifier: Apache-2.0
// Part of vibeos-oplus-compat: stand-ins for OnePlus framework classes that the
// ported QTI IMS app (devices/macan/ports.txt) links against. See ../../../../README.
package com.android.internal.telephony;

/** Stock: a telephony wrapper of OnePlus's feature list. ims.apk only asks for the tablet feature. */
public class OplusFeatureHelper {
    private static final OplusFeatureHelper sInstance = new OplusFeatureHelper();

    public static OplusFeatureHelper getInstance() {
        return sInstance;
    }

    public boolean hasFeature(String name) {
        return false;
    }
}
