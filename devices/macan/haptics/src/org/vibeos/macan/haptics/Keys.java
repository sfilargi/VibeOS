// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import android.content.Context;
import android.net.Uri;
import android.os.UserHandle;
import android.provider.Settings;

/** Settings.System and Settings.Secure accessors using exact stock OxygenOS keys and defaults. */
final class Keys {
    static final int USER = UserHandle.USER_CURRENT;

    private Keys() {}

    static int getSystemInt(Context ctx, String key, int def) {
        return Settings.System.getIntForUser(ctx.getContentResolver(), key, def, USER);
    }

    static void putSystemInt(Context ctx, String key, int value) {
        Settings.System.putIntForUser(ctx.getContentResolver(), key, value, USER);
    }

    static int getSecureInt(Context ctx, String key, int def) {
        return Settings.Secure.getIntForUser(ctx.getContentResolver(), key, def, USER);
    }

    static void putSecureInt(Context ctx, String key, int value) {
        Settings.Secure.putIntForUser(ctx.getContentResolver(), key, value, USER);
    }

    static Uri systemUri(String key) {
        return Settings.System.getUriFor(key);
    }

    static Uri secureUri(String key) {
        return Settings.Secure.getUriFor(key);
    }
}
