// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.database.ContentObserver;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings "Rain touch mode" tile (stock SmartTouchRainstormTileService).
 * Hard-coded disabled on macan via {@link TouchModes#ENABLE_RAINSTORM} and
 * {@code android:enabled="false"} in the manifest, matching stock OnePlus.
 */
public final class RainstormTileService extends TileService {
    private final ContentObserver mObserver = new ContentObserver(
            new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            refreshTile();
        }
    };

    @Override
    public void onStartListening() {
        super.onStartListening();
        getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(TouchKeys.GLOBAL_RAINSTORM_SWITCH),
                false, mObserver, UserHandle.USER_ALL);
        refreshTile();
    }

    @Override
    public void onStopListening() {
        getContentResolver().unregisterContentObserver(mObserver);
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        TouchModes modes = TouchModes.get();
        if (modes == null || !modes.isRainstormSupported()) {
            return;
        }
        modes.setRainstorm(!modes.isRainstormOn());
        refreshTile();
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        TouchModes modes = TouchModes.get();
        boolean supported = modes != null && modes.isRainstormSupported();
        boolean on = supported && modes.isRainstormOn();
        tile.setLabel(getString(R.string.oplus_smart_touch_rainstorm_new));
        tile.setIcon(Icon.createWithResource(getApplicationContext(), R.drawable.ic_rainstorm));
        tile.setState(!supported ? Tile.STATE_UNAVAILABLE
                : (on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE));
        tile.updateTile();
    }
}
