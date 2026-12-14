// SPDX-License-Identifier: Apache-2.0
package org.vibeos.preinstall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;

/** The outcome of one install session. */
public final class ResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String pkg = intent.getStringExtra(Preinstaller.EXTRA_PACKAGE);
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Log.i(Preinstaller.TAG, pkg + ": installed");
            Preinstaller.markDone(context, pkg);
        } else {
            Log.w(Preinstaller.TAG, pkg + ": install failed, status " + status + ": "
                    + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    + "; will retry at next boot");
        }
    }
}
