// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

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
 * The "OTG connection" switch in Settings > Connected devices > Connection preferences
 * (stock: Settings > Accessibility & care, which AOSP does not have). Settings finds this
 * provider through its IA_SETTINGS intent filter and talks to it with call(), which content
 * providers do not permission-check; only Settings (app id 1000, as we are) may use it, in user 0.
 */
public final class OtgSwitchProvider extends EntriesProvider {
    static final String AUTHORITY = "org.vibeos.macan.charging.otg";
    static final String KEY = "otg_switch";
    /** CategoryKey.CATEGORY_DEVICE: AdvancedConnectedDeviceDashboardFragment. */
    static final String CATEGORY = "com.android.settings.category.ia.device";

    @Override
    protected List<? extends EntryController> createEntryControllers() {
        return List.of(new OtgController());
    }

    @Override
    public Bundle call(String method, String uri, Bundle extras) {
        // Settings in user N runs as uid N*100000+1000, and the provider is instantiated in
        // that user too: compare the app id, and never throw, because Settings (TileUtils)
        // does not catch a SecurityException from call() and would crash on every open.
        // The switch is for user 0 only (README); elsewhere there is no tile (null).
        if (UserHandle.getAppId(Binder.getCallingUid()) != Process.SYSTEM_UID) {
            Log.w(ChargerHal.TAG, "otg: call from uid " + Binder.getCallingUid() + " refused");
            return null;
        }
        if (UserHandle.myUserId() != 0) {
            return null;
        }
        return super.call(method, uri, extras);
    }

    /** Settings re-reads isChecked and the summary when these URIs change. */
    static void notifyChanged(Context c) {
        ContentResolver cr = c.getContentResolver();
        cr.notifyChange(uri(EntriesProvider.METHOD_IS_CHECKED), null);
        cr.notifyChange(uri(EntriesProvider.METHOD_GET_DYNAMIC_SUMMARY), null);
    }

    private static Uri uri(String method) {
        return new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(AUTHORITY)
                .appendPath(method).appendPath(KEY).build();
    }

    private final class OtgController extends EntryController implements ProviderSwitch, DynamicSummary {
        @Override
        public String getKey() {
            return KEY;
        }

        @Override
        protected MetaData getMetaData() {
            return new MetaData(CATEGORY)
                    .setTitle(R.string.otg_title)
                    .setIcon(R.drawable.ic_usb)
                    .setOrder(-10);
        }

        @Override
        public boolean isSwitchChecked() {
            return Otg.isChecked(getContext());
        }

        @Override
        public boolean onSwitchCheckedChanged(boolean checked) {
            if (Otg.deviceAttached()) {
                // Stock greys the switch out while a device is attached; a provider switch
                // cannot stay disabled, so the change is refused instead (README).
                Log.i(ChargerHal.TAG, "otg: refused while a device is attached");
                return false;
            }
            Otg.setChecked(getContext(), checked);
            return true;
        }

        @Override
        public String getSwitchErrorMessage(boolean attemptedChecked) {
            return getContext().getString(R.string.otg_busy_vibeos);
        }

        @Override
        public String getDynamicSummary() {
            return getContext().getString(Keys.global(getContext(), Keys.GLOBAL_OTG, 0) == 1
                    ? R.string.otg_summary_on : R.string.otg_summary_off);
        }
    }
}
