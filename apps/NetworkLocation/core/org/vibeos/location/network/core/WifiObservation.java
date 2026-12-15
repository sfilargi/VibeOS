// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

/** Single Wi-Fi access point observation from a platform scan. */
public final class WifiObservation {
    public final String bssid;
    public final String ssid;
    public final int signalStrengthDbm;
    public final long ageMs;

    public WifiObservation(String bssid, String ssid, int signalStrengthDbm, long ageMs) {
        this.bssid = bssid;
        this.ssid = ssid;
        this.signalStrengthDbm = signalStrengthDbm;
        this.ageMs = ageMs;
    }
}
