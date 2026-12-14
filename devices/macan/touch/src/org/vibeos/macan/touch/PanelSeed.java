// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.display.ColorDisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import android.os.UserHandle;
import android.util.Log;

/**
 * Sets the panel's DDIC colour register set ("seed", panel feature 4) for the colour
 * mode, as stock SurfaceFlinger does (ColorMangerStrategyWcg: colour mode -> seed, set
 * when it changes): Natural (render intent 303) 102, Pro (301) 101, Vivid (307) 100.
 * The vendor calibration of each mode was measured in that state. Applied at start,
 * when the colour mode changes, and at screen-on if the panel does not have it (the
 * kernel refuses the write while the panel is off or in HBM).
 */
final class PanelSeed {
    private static final String TAG = HalBinder.TAG;

    private final Context mContext;
    private final PanelHal mHal = new PanelHal();
    private final Handler mHandler;

    PanelSeed(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("panelseed");
        t.start();
        mHandler = new Handler(t.getLooper());
    }

    /** Stock's seed for a render intent, or -1 for a mode stock sets none for. */
    static int seedFor(int intent) {
        switch (intent) {
            case 303: return 102;
            case 301: return 101;
            case 307: return 100;
            default: return -1;
        }
    }

    void start() {
        // Settings writes the user's mode; ColorDisplayService applies it (or its default).
        mContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.DISPLAY_COLOR_MODE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        apply("mode changed");
                    }
                }, UserHandle.USER_ALL);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                final String why = Intent.ACTION_SCREEN_ON.equals(intent.getAction())
                        ? "screen on" : "user switched";
                mHandler.post(() -> apply(why));
            }
        }, f, Context.RECEIVER_NOT_EXPORTED);
        mHandler.post(() -> apply("start"));
    }

    private void apply(String why) {
        try {
            applyOrThrow(why);
        } catch (RuntimeException e) {
            // A persistent app must not crash-loop over the panel seed.
            Log.w(TAG, "seed (" + why + "): " + e);
        }
    }

    private void applyOrThrow(String why) {
        // The mode in effect: ColorDisplayService resolves the setting (or its absence)
        // against config_availableColorModes.
        int mode = mContext.getSystemService(ColorDisplayManager.class).getColorMode();
        int seed = seedFor(mode);
        if (seed < 0) {
            Log.i(TAG, "seed (" + why + "): colour mode " + mode + " has none");
            return;
        }
        Integer now = mHal.get(PanelHal.FEATURE_SEED);
        if (now != null && now == seed) {
            return;
        }
        Integer r = mHal.set(PanelHal.FEATURE_SEED, seed);
        Log.i(TAG, "seed (" + why + "): mode " + mode + ", " + now + " <- " + seed
                + ": result " + r + ", reads " + mHal.get(PanelHal.FEATURE_SEED));
    }
}
