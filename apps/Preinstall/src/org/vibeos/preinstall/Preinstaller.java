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
 * user uninstalls is never installed again, and newer versions are the app store's
 * job (F-Droid / Google Play).
 *
 * Supported layouts in /product/etc/preinstall:
 *   - Single-APK app: <Name>.preinstall
 *   - Split-APK bundle: <Name>/base.preinstall + <Name>/*.preinstall
 *
 * The files are named *.preinstall, not *.apk: release signing refuses APK files
 * it has no key entry for (they are verified when staged, see vos apks fetch).
 */
final class Preinstaller {
    static final String TAG = "VibeOSPreinstall";
    static final String DIR = "/product/etc/preinstall";
    static final String EXTRA_PACKAGE = "org.vibeos.preinstall.PACKAGE";
    private static final String SUFFIX = ".preinstall";
    private static final String BASE_NAME = "base" + SUFFIX;
    private static final String PKG_FDROID = "org.fdroid.fdroid";
    private static final String PKG_VIBE_APPSTORE = "org.vibeos.appstore";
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
        File[] entries = new File(DIR).listFiles((d, n) ->
                n.endsWith(SUFFIX) || new File(d, n).isDirectory());
        if (entries == null || entries.length == 0) {
            Log.i(TAG, "nothing in " + DIR);
            return;
        }
        Arrays.sort(entries);
        Set<String> done = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_DONE, new HashSet<>());
        PackageManager pm = context.getPackageManager();
        for (File entry : entries) {
            File[] apks;
            File base;
            if (entry.isDirectory()) {
                base = new File(entry, BASE_NAME);
                if (!base.isFile()) {
                    Log.w(TAG, entry + ": missing " + BASE_NAME);
                    continue;
                }
                apks = entry.listFiles((d, n) -> n.endsWith(SUFFIX));
                if (apks == null || apks.length == 0) {
                    continue;
                }
                Arrays.sort(apks);
            } else {
                base = entry;
                apks = new File[] { entry };
            }
            PackageInfo archive = pm.getPackageArchiveInfo(base.getPath(), 0);
            if (archive == null) {
                Log.w(TAG, base + ": not a readable package");
                continue;
            }
            String pkg = archive.packageName;
            if (done.contains(pkg)) {
                continue;
            }
            if (PKG_FDROID.equals(pkg) && installed(pm, PKG_VIBE_APPSTORE)) {
                Log.i(TAG, pkg + ": skipped on clean install because " + PKG_VIBE_APPSTORE + " is present");
                markDone(context, pkg);
                continue;
            }
            if (installed(pm, pkg)) {
                Log.i(TAG, pkg + ": already installed");
                markDone(context, pkg);
                continue;
            }
            try {
                install(context, apks, pkg);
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

    private static String splitStreamName(File f, boolean singleFile) {
        if (singleFile) {
            return "base.apk";
        }
        String name = f.getName();
        if (name.endsWith(SUFFIX)) {
            return name.substring(0, name.length() - SUFFIX.length()) + ".apk";
        }
        return name + ".apk";
    }

    private static void install(Context context, File[] apks, String pkg) throws IOException {
        long totalBytes = 0;
        for (File f : apks) {
            totalBytes += f.length();
        }
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(pkg);
        params.setSize(totalBytes);
        params.setInstallReason(PackageManager.INSTALL_REASON_DEVICE_SETUP);
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            boolean single = apks.length == 1;
            for (File f : apks) {
                String streamName = splitStreamName(f, single);
                try (InputStream in = new FileInputStream(f);
                        OutputStream out = session.openWrite(streamName, 0, f.length())) {
                    in.transferTo(out);
                    session.fsync(out);
                }
            }
            Intent result = new Intent(context, ResultReceiver.class)
                    .putExtra(EXTRA_PACKAGE, pkg);
            PendingIntent pi = PendingIntent.getBroadcast(context, id, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pi.getIntentSender());
            Log.i(TAG, pkg + ": installing (" + apks.length + " APK(s), " + totalBytes + " bytes)");
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }
}
