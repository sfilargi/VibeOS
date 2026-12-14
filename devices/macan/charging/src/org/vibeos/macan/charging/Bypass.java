// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.content.ComponentName;
import android.content.Context;
import android.os.UserHandle;
import android.service.quicksettings.TileService;

/**
 * Bypass charging (a9/a.java BypassChargeController; spec A.4): the Android side of
 * {@link BypassLogic}. setChgConfig(25, "1+switch=1|0") reaches common/plc; the switch and
 * threshold are bypass_charge_state and bypass_charge_value (20/40/60/80, default 20).
 */
final class Bypass implements BypassLogic.Out {
    static final int DEFAULT_VALUE = 20;

    private final Charging mC;
    private final Context mCtx;
    final BypassLogic logic;
    private final Runnable mWatchdog;

    Bypass(Charging c) {
        mC = c;
        mCtx = c.context;
        logic = new BypassLogic(this, Keys.get(mCtx, Keys.BYPASS_STATE, 0), value(mCtx),
                c.context.getSystemService(android.os.PowerManager.class).isInteractive(),
                android.app.ActivityManager.getCurrentUser() == 0);
        mWatchdog = () -> logic.onWatchdog();
    }

    static int value(Context c) {
        return Keys.get(c, Keys.BYPASS_VALUE, DEFAULT_VALUE);
    }

    static boolean on(Context c) {
        return Keys.get(c, Keys.BYPASS_STATE, 0) == 1;
    }

    void start() {
        mC.observe(Keys.BYPASS_STATE, () -> {
            logic.onState(Keys.get(mCtx, Keys.BYPASS_STATE, 0));
            refreshTile();
        });
        mC.observe(Keys.BYPASS_VALUE, () -> logic.onValue(value(mCtx)));
        logic.start();
    }

    /** EapConfigReceiver at BOOT_COMPLETED: the kernel and the switch start off. */
    void boot() {
        mC.hal.setChgConfig(ChgConfig.SET_CHG_BYPASS, ChgConfig.bypass(false));
        Keys.put(mCtx, Keys.BYPASS_STATE, 0);
    }

    void refreshTile() {
        TileService.requestListeningState(mCtx, new ComponentName(mCtx, BypassTileService.class));
    }

    @Override
    public void send(boolean on, String reason) {
        android.util.Log.i(Charging.TAG, "bypass " + (on ? "on" : "off") + ": " + reason);
        mC.hal.setChgConfig(ChgConfig.SET_CHG_BYPASS, ChgConfig.bypass(on));
    }

    @Override
    public void stateOff() {
        Keys.put(mCtx, Keys.BYPASS_STATE, 0);
    }

    @Override
    public void postNotification() {
        mC.notifier.bypass();
    }

    @Override
    public void cancelNotification() {
        mC.notifier.cancel(Notifier.ID_BYPASS);
    }

    @Override
    public void armWatchdog(long delayMs) {
        mC.handler.postDelayed(mWatchdog, delayMs);
    }

    @Override
    public void cancelWatchdog() {
        mC.handler.removeCallbacks(mWatchdog);
    }

    @Override
    public void couplingChanged(boolean bypassOn) {
        mC.protection.onBypassChanged(bypassOn);
        mC.rapid.onBypassChanged();
    }

    static boolean user0() {
        return UserHandle.myUserId() == 0;
    }
}
