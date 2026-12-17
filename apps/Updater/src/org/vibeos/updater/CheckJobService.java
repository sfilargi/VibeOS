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

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Daily check: notify when a release is available or a reboot is pending. */
public class CheckJobService extends JobService {
    private static final String TAG = "VibeOSUpdater";
    private static final int JOB_ID = 1;
    private static final String CHANNEL = "updates";
    static final long BIND_TIMEOUT_SECONDS = 5L;

    /** Functional hook allowing host tests to substitute Releases.check(Context). */
    public interface ReleaseChecker {
        Releases.Release check(Context context) throws Exception;
    }

    private volatile Thread mWorkerThread;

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
        Thread worker = new Thread(() -> {
            boolean wantsReschedule = false;
            try {
                wantsReschedule = runCheck(engine, Releases::check, BIND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } finally {
                mWorkerThread = null;
                jobFinished(params, wantsReschedule);
            }
        }, "VibeOSUpdaterCheck");
        mWorkerThread = worker;
        worker.start();
        return true;
    }

    /**
     * Awaits update_engine's initial bind callback on its readiness latch and checks for updates.
     * Returns true when JobScheduler should reschedule due to a transient failure (timeout or
     * IOException).
     */
    public boolean runCheck(
            Engine engine,
            ReleaseChecker checker,
            long bindTimeout,
            TimeUnit bindTimeoutUnit) {
        try {
            if (!engine.awaitReady(bindTimeout, bindTimeoutUnit)) {
                Log.w(TAG, "update_engine did not report initial status before timeout; rescheduling");
                return true;
            }
            int status = engine.status();
            if (status == UpdateStatusConstants.UPDATED_NEED_REBOOT) {
                notify(getString(R.string.notify_reboot), null);
                return false;
            }
            if (status == UpdateStatusConstants.IDLE) {
                Releases.Release r = checker.check(this);
                if (r != null) {
                    notify(getString(R.string.notify_available),
                            getString(R.string.available, Long.toString(r.build),
                                    getString(r.incremental ? R.string.kind_incremental
                                            : R.string.kind_full)));
                }
            }
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "update check interrupted; rescheduling", e);
            return true;
        } catch (IOException e) {
            Log.w(TAG, "update check failed with transient I/O error; rescheduling", e);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "update check failed", e);
            return false;
        }
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread worker = mWorkerThread;
        if (worker != null) {
            worker.interrupt();
        }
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
