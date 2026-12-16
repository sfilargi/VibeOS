// SPDX-License-Identifier: Apache-2.0
package org.vibeos.preinstall;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Installs each package in /product/etc/preinstall once, as a user app. A package
 * counts as done once installed (by us or anyone else); a done package that the
 * user uninstalls is never installed again, and newer versions are F-Droid's job.
 * The files are named *.preinstall, not *.apk: release signing refuses APK files
 * it has no key entry for (they are verified when staged, see vos apks fetch).
 */
final class Preinstaller {
    static final String TAG = "VibeOSPreinstall";
    static final String DIR = "/product/etc/preinstall";
    static final String EXTRA_PACKAGE = "org.vibeos.preinstall.PACKAGE";
    private static final String PKG_FDROID = "org.fdroid.fdroid";
    private static final String PKG_RAMS_APPSTORE = "org.vibeos.appstore";
    private static final String PREFS = "state";
    private static final String KEY_DONE = "done";

    private Preinstaller() {}

    static synchronized void markDone(Context context, String pkg) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> done = new HashSet<>(p.getStringSet(KEY_DONE, new HashSet<>()));
        if (done.add(pkg)) {
            p.edit().putStringSet(KEY_DONE, done).commit();
        }
    }

    static void run(Context context) {
        File[] files = new File(DIR).listFiles((d, n) -> n.endsWith(".preinstall"));
        if (files == null || files.length == 0) {
            Log.i(TAG, "nothing in " + DIR);
            return;
        }
        Arrays.sort(files);
        Set<String> done = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_DONE, new HashSet<>());
        PackageManager pm = context.getPackageManager();
        for (File f : files) {
            PackageInfo archive = pm.getPackageArchiveInfo(f.getPath(), 0);
            if (archive == null) {
                Log.w(TAG, f + ": not a readable package");
                continue;
            }
            String pkg = archive.packageName;
            if (done.contains(pkg)) {
                continue;
            }
            if (PKG_FDROID.equals(pkg) && installed(pm, PKG_RAMS_APPSTORE)) {
                Log.i(TAG, pkg + ": skipped on clean install because " + PKG_RAMS_APPSTORE + " is present");
                markDone(context, pkg);
                continue;
            }
            if (installed(pm, pkg)) {
                Log.i(TAG, pkg + ": already installed");
                markDone(context, pkg);
                continue;
            }
            try {
                install(context, f, pkg);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, pkg + ": install failed, will retry at next boot", e);
            }
        }
    }

    private static boolean installed(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static void install(Context context, File f, String pkg) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(pkg);
        params.setSize(f.length());
        params.setInstallReason(PackageManager.INSTALL_REASON_DEVICE_SETUP);
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(f);
                    OutputStream out = session.openWrite("base.apk", 0, f.length())) {
                in.transferTo(out);
                session.fsync(out);
            }
            Intent result = new Intent(context, ResultReceiver.class)
                    .putExtra(EXTRA_PACKAGE, pkg);
            PendingIntent pi = PendingIntent.getBroadcast(context, id, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pi.getIntentSender());
            Log.i(TAG, pkg + ": installing from " + f);
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }
}
