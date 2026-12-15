// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

import com.android.settingslib.drawer.EntriesProvider;
import com.android.settingslib.drawer.EntryController;
import com.android.settingslib.drawer.ProviderSwitch;

import java.util.List;

/**
 * Injects stock OnePlus "Raise to wake" (W4.7, {@code oplus_customize_gesture_wake_up_arouse})
 * into Settings > System > Gestures ({@code com.android.settings.category.ia.gestures}).
 * Always shown on macan (matching stock {@code oplus.software.wake_up_arouse_support});
 * restricted to system UID callers.
 */
public final class LiftToWakeSwitchProvider extends EntriesProvider {
    static final String AUTHORITY = "org.vibeos.macan.touch.lifttowake";
    static final String KEY = TouchKeys.SECURE_WAKE_UP_AROUSE;

    @Override
    protected List<? extends EntryController> createEntryControllers() {
        return List.of(new LiftToWakeController());
    }

    @Override
    public Bundle call(String method, String uri, Bundle extras) {
        if (UserHandle.getAppId(Binder.getCallingUid()) != Process.SYSTEM_UID) {
            Log.w(TouchHal.TAG, "liftToWake: call from uid " + Binder.getCallingUid() + " refused");
            return null;
        }
        LiftToWake ltw = LiftToWake.get();
        if (ltw == null || !ltw.isSupported()) {
            Log.w(TouchHal.TAG, "liftToWake: call " + method + " skipped (instance=" + ltw + ")");
            return null;
        }
        return super.call(method, uri, extras);
    }

    static void notifyChanged(Context c) {
        ContentResolver cr = c.getContentResolver();
        Uri u = new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(AUTHORITY)
                .appendPath(EntriesProvider.METHOD_IS_CHECKED).appendPath(KEY).build();
        cr.notifyChange(u, null, 0, UserHandle.USER_ALL);
    }

    private final class LiftToWakeController extends EntryController implements ProviderSwitch {
        @Override
        public String getKey() {
            return KEY;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(GloveSwitchProvider.CATEGORY)
                    .setTitle(R.string.wake_up_arouse_title)
                    .setOrder(102);
        }

        @Override
        public boolean isSwitchChecked() {
            LiftToWake ltw = LiftToWake.get();
            return ltw != null && ltw.isEnabled();
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            LiftToWake ltw = LiftToWake.get();
            if (ltw == null || !ltw.isSupported()) {
                return false;
            }
            ltw.setEnabled(checked);
            return true;
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return null;
        }
    }
}
