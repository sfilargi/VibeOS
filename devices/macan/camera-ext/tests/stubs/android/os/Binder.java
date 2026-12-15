// SPDX-License-Identifier: Apache-2.0
package android.os;

public class Binder implements IBinder {
    public static int sCallingUid = 10123;
    public static int sCallingPid = 4567;

    public static int getCallingUid() {
        return sCallingUid;
    }

    public static int getCallingPid() {
        return sCallingPid;
    }

    @Override
    public boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        return false;
    }

    @Override
    public void linkToDeath(DeathRecipient recipient, int flags) throws RemoteException {}
}
