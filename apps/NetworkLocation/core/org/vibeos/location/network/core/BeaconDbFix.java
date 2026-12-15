// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

/** Geolocation result returned by BeaconDB (coordinates in WGS84, accuracy in meters). */
public final class BeaconDbFix {
    public final double latitude;
    public final double longitude;
    public final float accuracyMeters;

    public BeaconDbFix(double latitude, double longitude, float accuracyMeters) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracyMeters = accuracyMeters;
    }
}
