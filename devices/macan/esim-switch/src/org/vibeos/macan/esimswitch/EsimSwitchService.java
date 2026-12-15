// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

/**
 * Short-lived foreground service ({@code shortService}) keeping the process active and
 * unfrozen while an eSIM / SIM 2 hardware mux switch is in flight (profile disable, SN220U
 * OMAPI wake, GPIO mux, and modem slot mapping).
 */
public final class EsimSwitchService extends Service {
    private static final String TAG = HalBinder.TAG;
    private static final String CHANNEL_ID = "esim_switch_progress";
    private static final int NOTIFICATION_ID = 1001;
    private static final String EXTRA_TARGET_GPIO = "target_gpio";

    static void start(Context context, int targetGpio) {
        Intent intent = new Intent(context, EsimSwitchService.class);
        intent.putExtra(EXTRA_TARGET_GPIO, targetGpio);
        context.startForegroundService(intent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int targetGpio = intent != null
                ? intent.getIntExtra(EXTRA_TARGET_GPIO, EsimSwitchContract.GPIO_UNKNOWN)
                : EsimSwitchContract.GPIO_UNKNOWN;

        ensureNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification(targetGpio),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);

        boolean dispatched = EsimSwitchController.get(this).runForegroundSwitch(
                targetGpio, () -> {
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf(startId);
                });
        if (!dispatched) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        Log.w(TAG, "EsimSwitchService hit shortService timeout (startId=" + startId + ")");
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf(startId);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void ensureNotificationChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.esim_switch_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification(int targetGpio) {
        int textRes = targetGpio == EsimSwitchContract.GPIO_ESIM
                ? R.string.sim_enabler_enabling
                : R.string.sim_enabler_disabling;
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_esim_switch)
                .setContentTitle(getString(R.string.esim_setting_title))
                .setContentText(getString(textRes))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .build();
    }
}
