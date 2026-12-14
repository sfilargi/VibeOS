// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * The "Bypass charging" Quick Settings tile (stock BypassChargeTile): active while
 * bypass_charge_state is 1, unavailable unless an AC or USB charger is plugged in.
 * Not in the default tile list, as stock.
 */
public final class BypassTileService extends TileService {
    private boolean pluggedAcUsb() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int p = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        return p == BatteryManager.BATTERY_PLUGGED_AC || p == BatteryManager.BATTERY_PLUGGED_USB;
    }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) {
            return;
        }
        if (!pluggedAcUsb()) {
            t.setState(Tile.STATE_UNAVAILABLE);
        } else {
            t.setState(Bypass.on(this) ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        }
        t.setLabel(getString(R.string.bypass_charge_mode_title));
        t.updateTile();
    }

    @Override
    public void onStartListening() {
        refresh();
    }

    @Override
    public void onClick() {
        if (!pluggedAcUsb()) {
            refresh();
            return;
        }
        Keys.put(this, Keys.BYPASS_STATE, Bypass.on(this) ? 0 : 1);
        refresh();
    }
}
