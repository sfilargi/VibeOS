// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.fp;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.android.settingslib.drawer.EntriesProvider;
import com.android.settingslib.drawer.EntryController;
import com.android.settingslib.drawer.ProviderSwitch;

import java.util.List;

/**
 * Injects the screen-off volume-key camera shortcut switch (W4.19, stock
 * {@code StrategyVolumeKeyLaunchCamera}, {@code Settings.Secure["com.oplus.camera quick launch"]})
 * into Settings > System > Gestures ({@code com.android.settings.category.ia.gestures}).
 * Restricted to system UID callers.
 */
public final class VolumeKeyCameraSwitchProvider extends EntriesProvider {
    private static final String TAG = "VibeOSMacanFp";
    static final String CATEGORY = "com.android.settings.category.ia.gestures";
    static final String KEY = "vibeos_volume_key_camera_quick_launch";

    @Override
    protected List<? extends EntryController> createEntryControllers() {
        return List.of(new VolumeKeyCameraController());
    }

    @Override
    public Bundle call(String method, String uri, Bundle extras) {
        if (UserHandle.getAppId(Binder.getCallingUid()) != Process.SYSTEM_UID) {
            Log.w(TAG, "volumeKeyCamera: call from uid " + Binder.getCallingUid() + " refused");
            return null;
        }
        return super.call(method, uri, extras);
    }

    private final class VolumeKeyCameraController extends EntryController
            implements ProviderSwitch {
        @Override
        public String getKey() {
            return KEY;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(CATEGORY)
                    .setTitle(R.string.volume_key_camera_title)
                    .setSummary(R.string.volume_key_camera_summary)
                    .setOrder(105);
        }

        @Override
        public boolean isSwitchChecked() {
            Context c = getContext();
            if (c == null) {
                return false;
            }
            ContentResolver cr = c.getContentResolver();
            return Settings.Secure.getIntForUser(
                    cr,
                    VolumeKeyCameraLogic.SETTING_KEY,
                    VolumeKeyCameraLogic.DEFAULT_SETTING,
                    UserHandle.USER_CURRENT) == 1;
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            Context c = getContext();
            if (c == null) {
                return false;
            }
            return Settings.Secure.putIntForUser(
                    c.getContentResolver(),
                    VolumeKeyCameraLogic.SETTING_KEY,
                    checked ? 1 : 0,
                    UserHandle.USER_CURRENT);
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return null;
        }
    }
}
