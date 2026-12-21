/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.usage.StorageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Snapshot of a user-installed package queried from Android's `PackageManager` and
 * `StorageStatsManager`.
 */
data class InstalledSystemPackage(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val apkSizeBytes: Long,
    val dataSizeBytes: Long,
    val signerSha256: String,
    val requestedPermissions: List<String>,
    val targetSdkVersion: Int = 35,
) {
    val totalSizeBytes: Long
        get() = apkSizeBytes + dataSizeBytes
}

/**
 * Privileged package management boundary so all install/update/soft-delete/restore/erase
 * flows run cleanly on device and remain directly testable under Robolectric.
 */
interface PackageController {
    fun listUserInstalledPackages(excludedPackages: Set<String>): List<InstalledSystemPackage>
    fun getInstalledPackage(packageName: String): InstalledSystemPackage?
    fun installApk(
        packageName: String,
        apkFile: File,
        expectedSignerSha256: String,
        isCancelled: () -> Boolean = { false },
    )
    fun softDeletePackage(packageName: String)
    fun restorePackage(packageName: String)
    fun uninstallPackagePermanently(packageName: String)
    fun supportedAbis(): List<String>
    fun sdkInt(): Int
}

class AndroidPackageController(
    private val context: Context,
) : PackageController {

    private val pm: PackageManager = context.packageManager

    override fun listUserInstalledPackages(excludedPackages: Set<String>): List<InstalledSystemPackage> {
        val packages = pm.getInstalledPackages(
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES,
        )
        val out = ArrayList<InstalledSystemPackage>()
        for (pi in packages) {
            val appInfo = pi.applicationInfo ?: continue
            if (isSystemApp(appInfo)) continue
            if (pi.packageName == context.packageName) continue
            if (pi.packageName in excludedPackages) continue
            if (!appInfo.enabled &&
                pm.getApplicationEnabledSetting(pi.packageName) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            ) {
                continue
            }
            out.add(toInstalledSystemPackage(pi, appInfo))
        }
        out.sortWith(compareBy<InstalledSystemPackage> { it.label.lowercase() }.thenBy { it.packageName })
        return out
    }

    override fun getInstalledPackage(packageName: String): InstalledSystemPackage? {
        return try {
            val pi = pm.getPackageInfo(
                packageName,
                PackageManager.GET_PERMISSIONS or
                    PackageManager.GET_SIGNING_CERTIFICATES or
                    PackageManager.MATCH_DISABLED_COMPONENTS,
            )
            val appInfo = pi.applicationInfo ?: return null
            toInstalledSystemPackage(pi, appInfo)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    override fun installApk(
        packageName: String,
        apkFile: File,
        expectedSignerSha256: String,
        isCancelled: () -> Boolean,
    ) {
        if (isCancelled()) throw CancelledDownloadException()
        verifyArchiveMatchesExpected(apkFile, packageName, expectedSignerSha256)

        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apkFile.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        val action = "org.vibeos.appstore.INSTALL_RESULT.$sessionId"
        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<Pair<Int, String?>>()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val status = intent.getIntExtra(
                    PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE,
                )
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                resultRef.set(status to msg)
                latch.countDown()
            }
        }
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)

        try {
            installer.openSession(sessionId).use { session ->
                FileInputStream(apkFile).use { input ->
                    session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (isCancelled()) throw CancelledDownloadException()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                        }
                        session.fsync(output)
                    }
                }
                if (isCancelled()) throw CancelledDownloadException()
                val callbackIntent = Intent(action).setPackage(context.packageName)
                val pi = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pi.intentSender)
            }
            if (!latch.await(INSTALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw IOException("Timed out installing $packageName")
            }
            val (status, msg) = resultRef.get() ?: (PackageInstaller.STATUS_FAILURE to "No result")
            if (status != PackageInstaller.STATUS_SUCCESS) {
                throw IOException("PackageInstaller failed ($status): ${msg ?: "unknown error"}")
            }
        } catch (t: Throwable) {
            runCatching { installer.abandonSession(sessionId) }
            throw t
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    override fun softDeletePackage(packageName: String) {
        try {
            val am = context.getSystemService(ActivityManager::class.java)
            am?.forceStopPackage(packageName)
        } catch (t: Throwable) {
            Log.w(TAG, "forceStopPackage failed for $packageName", t)
        }
        pm.setApplicationEnabledSetting(
            packageName,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            0,
        )
    }

    override fun restorePackage(packageName: String) {
        pm.setApplicationEnabledSetting(
            packageName,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            0,
        )
    }

    override fun uninstallPackagePermanently(packageName: String) {
        val installer = pm.packageInstaller
        val action = "org.vibeos.appstore.UNINSTALL_RESULT.${packageName.hashCode()}.${System.nanoTime()}"
        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<Pair<Int, String?>>()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val status = intent.getIntExtra(
                    PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE,
                )
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                resultRef.set(status to msg)
                latch.countDown()
            }
        }
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        try {
            val callbackIntent = Intent(action).setPackage(context.packageName)
            val pi = PendingIntent.getBroadcast(
                context,
                packageName.hashCode(),
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            installer.uninstall(packageName, pi.intentSender)
            if (!latch.await(INSTALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw IOException("Timed out erasing $packageName")
            }
            val (status, msg) = resultRef.get() ?: (PackageInstaller.STATUS_FAILURE to "No result")
            if (status != PackageInstaller.STATUS_SUCCESS) {
                throw IOException("PackageInstaller uninstall failed ($status): ${msg ?: "unknown error"}")
            }
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    override fun supportedAbis(): List<String> = Build.SUPPORTED_ABIS.toList()

    override fun sdkInt(): Int = Build.VERSION.SDK_INT

    fun verifyArchiveMatchesExpected(
        apkFile: File,
        expectedPackage: String,
        expectedSignerSha256: String,
    ) {
        val expectedNorm = FDroidSignatureVerifier.normalizeHex(expectedSignerSha256)
        if (!FDroidSignatureVerifier.isValidSha256Hex(expectedNorm)) {
            throw FDroidSignatureVerifier.VerificationException(
                "Missing or invalid expected APK signer SHA-256 for $expectedPackage",
            )
        }
        val archive = pm.getPackageArchiveInfo(
            apkFile.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES,
        ) ?: throw FDroidSignatureVerifier.VerificationException("Downloaded APK is not a valid package")
        if (archive.packageName != expectedPackage) {
            throw FDroidSignatureVerifier.VerificationException(
                "APK package mismatch: got ${archive.packageName}, expected $expectedPackage",
            )
        }
        val gotSigner = extractSignerSha256(archive)
        if (gotSigner.isEmpty() || !FDroidSignatureVerifier.constantTimeEquals(gotSigner, expectedNorm)) {
            throw FDroidSignatureVerifier.VerificationException(
                "APK signer mismatch for $expectedPackage: got $gotSigner, expected $expectedNorm",
            )
        }
    }

    private fun toInstalledSystemPackage(
        pi: PackageInfo,
        appInfo: ApplicationInfo,
    ): InstalledSystemPackage {
        val label = runCatching { pm.getApplicationLabel(appInfo)?.toString() }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: pi.packageName
        val (apkBytes, dataBytes) = queryStorageSizes(pi.packageName, appInfo)
        return InstalledSystemPackage(
            packageName = pi.packageName,
            label = label,
            versionName = pi.versionName ?: pi.longVersionCode.toString(),
            versionCode = pi.longVersionCode,
            apkSizeBytes = apkBytes,
            dataSizeBytes = dataBytes,
            signerSha256 = extractSignerSha256(pi),
            requestedPermissions = pi.requestedPermissions?.toList().orEmpty(),
            targetSdkVersion = appInfo.targetSdkVersion,
        )
    }

    private fun queryStorageSizes(packageName: String, appInfo: ApplicationInfo): Pair<Long, Long> {
        try {
            val ssm = context.getSystemService(StorageStatsManager::class.java)
            if (ssm != null) {
                val stats = ssm.queryStatsForPackage(
                    StorageManager.UUID_DEFAULT,
                    packageName,
                    Process.myUserHandle(),
                )
                return stats.appBytes to (stats.dataBytes + stats.cacheBytes)
            }
        } catch (_: Throwable) {
            // Fall back to APK file length when StorageStatsManager is unavailable.
        }
        val apkSize = appInfo.sourceDir?.let { File(it).length() } ?: 0L
        return apkSize to 0L
    }

    private fun extractSignerSha256(pi: PackageInfo): String =
        extractCurrentSignerSha256(pi.signingInfo)

    private fun isSystemApp(info: ApplicationInfo): Boolean =
        (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

    companion object {
        private const val TAG = "VibeAppStorePkg"
        private const val INSTALL_TIMEOUT_SECONDS = 120L

        /**
         * Returns the SHA-256 of the APK's current active signing certificate.
         * In APK Signature Scheme v3 key rotation, `signingCertificateHistory` is ordered
         * oldest-to-newest so the current signer is `apkContentsSigners.firstOrNull()` (or
         * `signingCertificateHistory.lastOrNull()` as fallback), never `firstOrNull()`.
         */
        fun extractCurrentSignerSha256(info: SigningInfo?): String {
            if (info == null) return ""
            val current = info.apkContentsSigners?.firstOrNull()
                ?: info.signingCertificateHistory?.lastOrNull()
                ?: return ""
            return FDroidSignatureVerifier.sha256Hex(current.toByteArray())
        }
    }
}
