// SPDX-License-Identifier: Apache-2.0
package org.vibeos.updater;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.UpdateEngine.UpdateStatusConstants;
import android.util.Log;

import java.util.concurrent.TimeUnit;

/** Daily check: notify when a release is available or a reboot is pending. */
public class CheckJobService extends JobService {
    private static final String TAG = "VibeOSUpdater";
    private static final int JOB_ID = 1;
    private static final String CHANNEL = "updates";

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(JOB_ID) != null) {
            return;
        }
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, CheckJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(TimeUnit.DAYS.toMillis(1))
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Engine engine = Engine.get();
        new Thread(() -> {
            try {
                // update_engine reports its status right after we bind.
                for (int i = 0; i < 50 && engine.status() < 0; i++) {
                    Thread.sleep(100);
                }
                if (engine.status() == UpdateStatusConstants.UPDATED_NEED_REBOOT) {
                    notify(getString(R.string.notify_reboot), null);
                } else if (engine.status() == UpdateStatusConstants.IDLE) {
                    Releases.Release r = Releases.check(this);
                    if (r != null) {
                        notify(getString(R.string.notify_available),
                                getString(R.string.available, Long.toString(r.build),
                                        getString(r.incremental ? R.string.kind_incremental
                                                : R.string.kind_full)));
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "update check failed", e);
            } finally {
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }

    private void notify(String title, String text) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.channel_name), NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(1, new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build());
    }
}
