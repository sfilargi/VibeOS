// SPDX-License-Identifier: Apache-2.0
// Part of vibeos-oplus-compat: stand-ins for OnePlus framework classes that the
// ported QTI IMS app (devices/macan/ports.txt) links against. See ../../../../README.
package com.oplus.content;

/**
 * Stock: OnePlus's feature list (my_product/etc/extension/com.oplus.oplus-feature.xml).
 * ims.apk asks for "oplus.hardware.type.tablet" and, only when that is true,
 * "oplus.software.radio.virtualmodem_support". Stock does not declare the tablet
 * feature on this phone, so answering false for every name gives stock's results.
 */
public class OplusFeatureConfigManager {
    private static final OplusFeatureConfigManager sInstance = new OplusFeatureConfigManager();

    public static OplusFeatureConfigManager getInstance() {
        return sInstance;
    }

    public boolean hasFeature(String name) {
        return false;
    }
}
