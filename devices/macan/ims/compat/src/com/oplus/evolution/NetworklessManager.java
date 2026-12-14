// SPDX-License-Identifier: Apache-2.0
package com.oplus.evolution;

import android.content.Context;

/**
 * Stand-in for OnePlus's NetworklessManager (oplus-framework), the satellite
 * ("networkless") calling service. QtiTelephonyService hands every call-audio string
 * to it as well as to AudioManager; VibeOS has no satellite calling (China-region,
 * excluded), so it does nothing. Only the members QtiTelephonyService references
 * (dexdump of the stock APK): the constructor and setAudioParameters(String).
 */
public class NetworklessManager {
    public static final String SERVICE_NAME = "networkless";

    public NetworklessManager(Context context) {
    }

    public void setAudioParameters(String parameters) {
    }
}
