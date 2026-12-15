// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Client for stock vendor QTI AIDL Alarm HAL:
 *   vendor.qti.hardware.alarm.IAlarm/default
 *
 * Verified against /vendor/lib64/vendor.qti.hardware.alarm-V1-ndk.so and
 * /vendor/lib64/hw/vendor.qti.hardware.alarm-impl.so on CPH2771 17.0.1.200EX01:
 *   Version: 1
 *   Hash:    98d3fdcc5eae476e36d9932240c2f3c4fc6fc22f
 *   Tx 1:    int32 cancelAlarm()
 *   Tx 2:    int64 getAlarm()
 *   Tx 3:    int64 getRtcTime()
 *   Tx 4:    int32 setAlarm(int64 rtcEpochSec)
 */
final class PowerOffAlarmHal {
    static final String TAG = "VibeOSScreenshotAlarm";

    static final String DESCRIPTOR = "vendor.qti.hardware.alarm.IAlarm";
    static final int VERSION = 1;
    static final String HASH = "98d3fdcc5eae476e36d9932240c2f3c4fc6fc22f";

    static final int TX_CANCEL_ALARM = IBinder.FIRST_CALL_TRANSACTION;      // 1
    static final int TX_GET_ALARM = IBinder.FIRST_CALL_TRANSACTION + 1;     // 2
    static final int TX_GET_RTC_TIME = IBinder.FIRST_CALL_TRANSACTION + 2;  // 3
    static final int TX_SET_ALARM = IBinder.FIRST_CALL_TRANSACTION + 3;     // 4

    private final HalBinder mHal = new HalBinder(DESCRIPTOR, VERSION, HASH);

    /** Returns current PMIC /dev/rtc0 epoch seconds, or < 0 on error. */
    long getRtcTime() {
        return transactLong(TX_GET_RTC_TIME, "getRtcTime");
    }

    /** Returns currently armed PMIC /dev/rtc0 alarm epoch seconds (0 if cleared), or < 0 on error. */
    long getAlarm() {
        return transactLong(TX_GET_ALARM, "getAlarm");
    }

    /** Programs /dev/rtc0 wake alarm (RTC_WKALM_SET enabled=1) to raw RTC epoch seconds. */
    int setAlarm(long rtcEpochSec) {
        IBinder b = mHal.get();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeLong(rtcEpochSec);
            b.transact(TX_SET_ALARM, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setAlarm(" + rtcEpochSec + ") failed: " + e);
            mHal.invalidate(b);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Clears /dev/rtc0 wake alarm (RTC_WKALM_SET enabled=0, 1970-01-01 00:00:00 UTC). */
    int cancelAlarm() {
        IBinder b = mHal.get();
        if (b == null) {
            return -1;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            b.transact(TX_CANCEL_ALARM, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "cancelAlarm() failed: " + e);
            mHal.invalidate(b);
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private long transactLong(int code, String name) {
        IBinder b = mHal.get();
        if (b == null) {
            return -1L;
        }
        Parcel data = Parcel.obtain(b);
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            b.transact(code, data, reply, 0);
            reply.readException();
            return reply.readLong();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, name + "() failed: " + e);
            mHal.invalidate(b);
            return -1L;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}
