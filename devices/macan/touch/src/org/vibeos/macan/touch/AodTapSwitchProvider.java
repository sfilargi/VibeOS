// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.android.settingslib.drawer.DynamicSummary;
import com.android.settingslib.drawer.EntriesProvider;
import com.android.settingslib.drawer.EntryController;
import com.android.settingslib.drawer.ProviderSwitch;

import java.util.List;

/**
 * Injects "Tap to check phone" (W4.6, single tap on AOD / ambient display pulse, gesture
 * type 16) into Settings > System > Gestures ({@code com.android.settings.category.ia.gestures}).
 * Hidden if node 39 ({@code sportify_aod}) does not advertise single-tap support; restricted to
 * system UID callers.
 */
public final class AodTapSwitchProvider extends EntriesProvider {
    static final String AUTHORITY = "org.vibeos.macan.touch.aodtap";
    static final String KEY = Settings.Secure.DOZE_TAP_SCREEN_GESTURE;

    @Override
    protected List<? extends EntryController> createEntryControllers() {
        return List.of(new AodTapController());
    }

    @Override
    public Bundle call(String method, String uri, Bundle extras) {
        if (UserHandle.getAppId(Binder.getCallingUid()) != Process.SYSTEM_UID) {
            Log.w(TouchHal.TAG, "aodTap: call from uid " + Binder.getCallingUid() + " refused");
            return null;
        }
        TapToWake ttw = TapToWake.get();
        if (ttw == null || (ttw.isProbed() && !ttw.isAodSingleTapSupported())) {
            return null;
        }
        return super.call(method, uri, extras);
    }

    static void notifyChanged(Context c) {
        ContentResolver cr = c.getContentResolver();
        cr.notifyChange(uri(EntriesProvider.METHOD_IS_CHECKED), null, 0, UserHandle.USER_ALL);
        cr.notifyChange(uri(EntriesProvider.METHOD_GET_DYNAMIC_SUMMARY), null, 0,
                UserHandle.USER_ALL);
    }

    private static Uri uri(String method) {
        return new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(AUTHORITY)
                .appendPath(method).appendPath(KEY).build();
    }

    private final class AodTapController extends EntryController
            implements ProviderSwitch, DynamicSummary {
        @Override
        public String getKey() {
            return KEY;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(GloveSwitchProvider.CATEGORY)
                    .setTitle(R.string.aod_tap_to_show_title)
                    .setOrder(103);
        }

        @Override
        public boolean isSwitchChecked() {
            TapToWake ttw = TapToWake.get();
            return ttw != null && ttw.isAodSingleTapActive();
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            TapToWake ttw = TapToWake.get();
            if (ttw == null || !ttw.isAodSingleTapSupported()) {
                return false;
            }
            ttw.setAodSingleTapEnabled(checked);
            return true;
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return null;
        }

        @Override
        public String getDynamicSummary() {
            return getContext().getString(R.string.aod_tap_to_show_summary);
        }
    }
}
