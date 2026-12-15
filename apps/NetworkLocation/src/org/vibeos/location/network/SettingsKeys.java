// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network;

import android.content.Context;
import android.location.SettingInjectorService;
import android.net.Uri;
import android.provider.Settings;

/** Secure settings key for the user's BeaconDB network location toggle (off by default). */
final class SettingsKeys {
    static final String KEY_ENABLED = "vibeos_network_location_enabled";

    private SettingsKeys() {}

    static Uri enabledUri() {
        return Settings.Secure.getUriFor(KEY_ENABLED);
    }

    static boolean isEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), KEY_ENABLED, 0) != 0;
    }

    static void setEnabled(Context context, boolean enabled) {
        Settings.Secure.putInt(context.getContentResolver(), KEY_ENABLED, enabled ? 1 : 0);
        SettingInjectorService.refreshSettings(context);
    }
}
