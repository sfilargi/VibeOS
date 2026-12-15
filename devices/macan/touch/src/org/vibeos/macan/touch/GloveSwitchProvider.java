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

import com.android.settingslib.drawer.DynamicSummary;
import com.android.settingslib.drawer.EntriesProvider;
import com.android.settingslib.drawer.EntryController;
import com.android.settingslib.drawer.ProviderSwitch;

import java.util.List;

/**
 * Injects the stock OnePlus "Gloves mode" switch into Settings > System > Gestures (AOSP's
 * closest match to stock ColorOS Special features > Gestures). Only system Settings (app id
 * 1000) may query/toggle it, and it is hidden if the touch HAL does not support node 192.
 */
public final class GloveSwitchProvider extends EntriesProvider {
    static final String AUTHORITY = "org.vibeos.macan.touch.glove";
    static final String KEY = "oplus_glove_mode";
    /** CategoryKey.CATEGORY_GESTURES: Settings > System > Gestures. */
    static final String CATEGORY = "com.android.settings.category.ia.gestures";

    @Override
    protected List<? extends EntryController> createEntryControllers() {
        return List.of(new GloveController());
    }

    @Override
    public Bundle call(String method, String uri, Bundle extras) {
        if (UserHandle.getAppId(Binder.getCallingUid()) != Process.SYSTEM_UID) {
            Log.w(TouchHal.TAG, "glove: call from uid " + Binder.getCallingUid() + " refused");
            return null;
        }
        TouchModes modes = TouchModes.get();
        if (modes == null || (modes.isProbed() && !modes.isGloveSupported())) {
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

    private final class GloveController extends EntryController
            implements ProviderSwitch, DynamicSummary {
        @Override
        public String getKey() {
            return KEY;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(CATEGORY)
                    .setTitle(R.string.smart_glove_mode_title)
                    .setOrder(100);
        }

        @Override
        public boolean isSwitchChecked() {
            TouchModes modes = TouchModes.get();
            return modes != null && modes.isGloveModeOn();
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            TouchModes modes = TouchModes.get();
            if (modes == null || !modes.isGloveSupported()) {
                return false;
            }
            modes.setGloveMode(checked);
            return true;
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return null;
        }

        @Override
        public String getDynamicSummary() {
            return getContext().getString(R.string.glove_mode_summary);
        }
    }
}
