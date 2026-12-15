// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network;

import android.annotation.Nullable;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import java.io.FileDescriptor;
import java.io.PrintWriter;

/** Non-exported service bound by LocationManagerService for NETWORK_PROVIDER. */
public final class NetworkLocationService extends Service {
    @Nullable private BeaconDbLocationProvider mProvider;

    @Override
    public IBinder onBind(Intent intent) {
        if (mProvider == null) {
            mProvider = new BeaconDbLocationProvider(this);
            mProvider.start();
        }
        return mProvider.getBinder();
    }

    @Override
    public void onDestroy() {
        if (mProvider != null) {
            mProvider.stop();
            mProvider = null;
        }
        super.onDestroy();
    }

    @Override
    protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        if (mProvider != null) {
            mProvider.dump(writer);
        }
    }
}
