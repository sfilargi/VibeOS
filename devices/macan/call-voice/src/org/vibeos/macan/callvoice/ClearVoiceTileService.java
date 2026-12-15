// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice;

import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings "Clear Voice" tile matching stock PhoneManager VoiceCallNcTileService.
 *
 * On first click before the detail page has ever been viewed
 * ({@code Settings.System.has_show_voice_call_nc_detail == 0}), opens ClearVoiceSettingsActivity
 * (stock behavior). On subsequent clicks, toggles {@code Settings.System.op_voice_call_nc_enabled}
 * directly. Long-press opens ClearVoiceSettingsActivity via QS_TILE_PREFERENCES.
 */
public final class ClearVoiceTileService extends TileService {

    private final ContentObserver mObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    refreshTile();
                }
            };

    @Override
    public void onStartListening() {
        super.onStartListening();
        ContentResolver cr = getContentResolver();
        cr.registerContentObserver(
                Settings.System.getUriFor(Keys.SYS_VOICE_CALL_NC_ENABLED),
                false,
                mObserver,
                UserHandle.USER_ALL);
        cr.registerContentObserver(
                Settings.Global.getUriFor(Keys.GLOBAL_VOICE_CALL_NC_STATE),
                false,
                mObserver);
        refreshTile();
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        getContentResolver().unregisterContentObserver(mObserver);
    }

    @Override
    public void onClick() {
        super.onClick();
        ContentResolver cr = getContentResolver();
        boolean seenDetail = Settings.System.getIntForUser(
                cr, Keys.SYS_HAS_SHOW_VOICE_CALL_NC_DETAIL, 0, UserHandle.USER_CURRENT) == 1;
        if (!seenDetail) {
            Intent intent = new Intent(this, ClearVoiceSettingsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            startActivityAndCollapse(pi);
            return;
        }
        boolean currentlyOn = Settings.System.getIntForUser(
                cr, Keys.SYS_VOICE_CALL_NC_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
        Settings.System.putIntForUser(
                cr, Keys.SYS_VOICE_CALL_NC_ENABLED, currentlyOn ? 0 : 1, UserHandle.USER_CURRENT);
        refreshTile();
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        ContentResolver cr = getContentResolver();
        boolean enabled = Settings.System.getIntForUser(
                cr, Keys.SYS_VOICE_CALL_NC_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
        boolean working = Settings.Global.getInt(
                cr, Keys.GLOBAL_VOICE_CALL_NC_STATE, 0) == 1;

        tile.setLabel(getString(R.string.clear_voice_title));
        if (enabled) {
            tile.setState(Tile.STATE_ACTIVE);
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_clear_voice_on));
            tile.setSubtitle(getString(working ? R.string.clear_voice_working : R.string.clear_voice_on));
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_clear_voice_off));
            tile.setSubtitle(getString(R.string.clear_voice_off));
        }
        tile.updateTile();
    }
}
