// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network;

import android.location.SettingInjectorService;

/**
 * Injects "Wi-Fi & mobile network location" into Settings > Location > Location services
 * via AOSP's {@link SettingInjectorService} API.
 */
public final class BeaconDbSettingInjectorService extends SettingInjectorService {
    public BeaconDbSettingInjectorService() {
        super("VibeOSNetworkLocation");
    }

    @Override
    protected String onGetSummary() {
        boolean on = SettingsKeys.isEnabled(this);
        return getString(on ? R.string.network_location_summary_on
                : R.string.network_location_summary_off);
    }

    @Override
    protected boolean onGetEnabled() {
        return true;
    }
}
