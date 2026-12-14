// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Hand-written binder plumbing for the stock charger HAL,
 * vendor.oplus.hardware.charger.ICharger/default (stable AIDL V12, NDK backend on the odm
 * side). Descriptor, version, hash and transaction codes come from {@link ChargerContract},
 * generated from the stock stub, which also checked every signature and Parcel call used here.
 *
 * Each method returns what stock's wrapper (OplusBatteryManager via t6.g ChargeUtil) returns
 * when the call itself fails; a missing sysfs node is not a failure of the call: the HAL
 * answers {@link #ERR_FILE_ACCESS}, which callers treat like any other value, as stock does.
 * Every set call is logged with its arguments and result. The two calls that return
 * identifiers (getPsyBatterySN 125, queryChargeInfo 79) are deliberately not wrapped.
 */
final class ChargerHal {
    static final String TAG = HalBinder.TAG;

    /** The HAL's ERR_FILE_FAILURE_ACCESS, returned when a node is missing or unreadable. */
    static final int ERR_FILE_ACCESS = Integer.MIN_VALUE;
    /** callerName of every Battery-app call. */
    static final int CALLER = ChgConfig.CALLER_BATTERY;

    private static ChargerHal sInstance;

    static synchronized ChargerHal get() {
        if (sInstance == null) {
            sInstance = new ChargerHal();
        }
        return sInstance;
    }

    private final HalBinder mHal =
            new HalBinder(ChargerContract.DESCRIPTOR, ChargerContract.VERSION, ChargerContract.HASH);

    private ChargerHal() {}

    private interface Args {
        void write(Parcel p);
    }

    private interface Result<T> {
        T read(Parcel p);
    }

    /** One synchronous call; null when it could not be made. */
    private <T> T call(String name, int code, Args args, Result<T> result) {
        IBinder b = mHal.get();
        if (b == null) {
            return null;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(ChargerContract.DESCRIPTOR);
            if (args != null) {
                args.write(data);
            }
            if (!b.transact(code, data, reply, 0)) {
                Log.w(TAG, name + ": unimplemented");
                return null;
            }
            reply.readException();
            return result.read(reply);
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, name + ": " + e);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private int setter(String name, int code, String shown, Args args) {
        Integer r = call(name, code, args, Parcel::readInt);
        int v = r == null ? -1 : r;
        Log.i(TAG, name + "(" + shown + ") = " + v + (r == null ? " (call failed)" : ""));
        return v;
    }

    /** setChgConfig(flag, extra, 2) (127). */
    int setChgConfig(int flag, String extra) {
        return setter("setChgConfig", ChargerContract.TX_SET_CHG_CONFIG, flag + ", \"" + extra + "\", " + CALLER,
                p -> {
                    p.writeInt(flag);
                    p.writeString(extra);
                    p.writeInt(CALLER);
                });
    }

    /** getChgConfig(flag, extra, 2) (128); "-1" when the call fails, as t6.g.g. */
    String getChgConfig(int flag, String extra) {
        String r = call("getChgConfig", ChargerContract.TX_GET_CHG_CONFIG, p -> {
            p.writeInt(flag);
            p.writeString(extra);
            p.writeInt(CALLER);
        }, Parcel::readString);
        return r == null ? "-1" : r;
    }

    String getChgConfig(int flag) {
        return getChgConfig(flag, "");
    }

    /** setCustomSelectChgMode(mode, on) (88). */
    int setCustomSelectChgMode(int mode, boolean on) {
        return setter("setCustomSelectChgMode", ChargerContract.TX_SET_CUSTOM_SELECT_CHG_MODE, mode + ", " + on,
                p -> {
                    p.writeInt(mode);
                    p.writeBoolean(on);
                });
    }

    /** setPsySlowChgEn("percent,watt,status") (119). */
    int setPsySlowChgEn(String value) {
        return setter("setPsySlowChgEn", ChargerContract.TX_SET_PSY_SLOW_CHG_EN, "\"" + value + "\"",
                p -> p.writeString(value));
    }

    /** setSmartCoolDown(cool, normal, pkg) (95). */
    int setSmartCoolDown(int cool, int normal, String pkg) {
        String shown = cool + ", " + normal + ", " + pkg;
        return setter("setSmartCoolDown", ChargerContract.TX_SET_SMART_COOL_DOWN, shown, p -> {
            p.writeInt(cool);
            p.writeInt(normal);
            p.writeString(pkg);
        });
    }

    /** setChargerCycle(value) (84). */
    int setChargerCycle(String value) {
        return setter("setChargerCycle", ChargerContract.TX_SET_CHARGER_CYCLE, "\"" + value + "\"",
                p -> p.writeString(value));
    }

    /** setPsyOtgSwitch("1"/"0") (91). */
    int setPsyOtgSwitch(String value) {
        return setter("setPsyOtgSwitch", ChargerContract.TX_SET_PSY_OTG_SWITCH, "\"" + value + "\"",
                p -> p.writeString(value));
    }

    private int getter(String name, int code, int fail) {
        Integer r = call(name, code, null, Parcel::readInt);
        return r == null ? fail : r;
    }

    /** getPsyOtgSwitch (44); 0 when the call fails (OplusUsbManager). */
    int getPsyOtgSwitch() {
        return getter("getPsyOtgSwitch", ChargerContract.TX_GET_PSY_OTG_SWITCH, 0);
    }

    /** getPsyOtgOnline (43); -1 when the call fails. */
    int getPsyOtgOnline() {
        return getter("getPsyOtgOnline", ChargerContract.TX_GET_PSY_OTG_ONLINE, -1);
    }

    /** getUIsohValue (58), the health percentage; 100 when the call fails, as t6.g.x. */
    int getUIsohValue() {
        return getter("getUIsohValue", ChargerContract.TX_GET_U_ISOH_VALUE, 100);
    }

    /** getPsyBatteryNotify (32), the kernel notify code bits; 0 when the call fails. */
    int getPsyBatteryNotify() {
        return getter("getPsyBatteryNotify", ChargerContract.TX_GET_PSY_BATTERY_NOTIFY, 0);
    }

    /** getBmsHeatingStatus (16); 0 when the call fails. */
    int getBmsHeatingStatus() {
        return getter("getBmsHeatingStatus", ChargerContract.TX_GET_BMS_HEATING_STATUS, 0);
    }
}
