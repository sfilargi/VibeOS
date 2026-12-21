/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

/**
 * Core domain models for VibeAppStore: F-Droid Index v2 entries, reach permissions,
 * update candidates, and unified Delete / Put back / Erase records.
 */

/**
 * Fixed F-Droid Index v2 repository specification.
 *
 * Modeled after `f-droid/fdroidclient`:
 *  - `libs/database/src/main/java/org/fdroid/database/Repository.kt` (per-repo pinned certificate
 *    fingerprint and `RepositoryPreferences.weight` priority).
 *  - `libs/database/src/main/java/org/fdroid/database/AppPrefs.kt` & `DbUpdateChecker.kt`
 *    (preferred repository selection and signer-matched updates).
 */
data class StoreRepoSpec(
    val id: String,
    val displayName: String,
    val url: String,
    val certSha256: String,
    /** Higher priority wins when multiple repositories carry the same package (`RepositoryPreferences.weight`). */
    val priority: Int,
    /** True when the repository is only reachable over the owner's VPN. */
    val requiresVpn: Boolean = false,
)

object FDroidRepoConfig {
    const val ENTRY_JAR_PATH = "/entry.jar"
    const val ENTRY_JSON_NAME = "entry.json"

    const val REPO_ID_STAVSTORE = "stavstore"
    const val REPO_ID_FDROID = "fdroid"

    /**
     * StavStore (github.com/sfilargi/StavStore), the owner's F-Droid repository.
     * URL and pinned SHA-256 fingerprint match `StavStore/docs/DEPLOYMENT.md` and
     * `vendor/vibeos/tools/apks/__main__.py` (`STAVSTORE_REPO` / `STAVSTORE_REPO_KEY`).
     * Reachable only over the owner's VPN; takes higher priority than F-Droid.
     */
    val STAVSTORE = StoreRepoSpec(
        id = REPO_ID_STAVSTORE,
        displayName = "StavStore",
        url = "https://apk.lan.stavros.fi/fdroid/repo",
        certSha256 = "2f9c44a8723ffc0af49fadc2cd111746bdb9571a0fde05db0720d92af47225b4",
        priority = 200,
        requiresVpn = true,
    )

    /**
     * Official F-Droid repository (`f-droid.org/repo`).
     * Pinned SHA-256 fingerprint matches `vendor/vibeos/tools/apks/__main__.py` (`REPO` / `REPO_KEY`).
     */
    val FDROID = StoreRepoSpec(
        id = REPO_ID_FDROID,
        displayName = "F-Droid",
        url = "https://f-droid.org/repo",
        certSha256 = "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab",
        priority = 100,
        requiresVpn = false,
    )

    /** Fixed list of store repositories, ordered highest priority first. */
    val DEFAULT_REPOS: List<StoreRepoSpec> = listOf(STAVSTORE, FDROID)
}

/**
 * What an app asks to reach, shown in plain English both before installing and after.
 * Install switches none of these on; the user controls every toggle independently.
 */
enum class ReachKind(
    val title: String,
    val androidPermissions: List<String>,
) {
    Internet(
        title = "Internet",
        androidPermissions = listOf("android.permission.INTERNET"),
    ),
    Notifications(
        title = "Notifications",
        androidPermissions = listOf("android.permission.POST_NOTIFICATIONS"),
    ),
    Location(
        title = "Location",
        androidPermissions = listOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
        ),
    ),
    Camera(
        title = "Camera",
        androidPermissions = listOf("android.permission.CAMERA"),
    ),
    Microphone(
        title = "Microphone",
        androidPermissions = listOf("android.permission.RECORD_AUDIO"),
    ),
    People(
        title = "People",
        androidPermissions = listOf(
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
        ),
    ),
    ;

    companion object {
        /**
         * Extracts requested reach categories in stable canonical order from raw Android
         * permissions. Apps targeting SDK <= 32 do not declare `POST_NOTIFICATIONS` yet can still
         * post notifications, so [Notifications] is exposed whenever [targetSdkVersion] is in
         * `1..32`.
         */
        fun fromPermissions(
            usesPermissions: Collection<String>,
            targetSdkVersion: Int? = null,
        ): List<ReachKind> {
            val implicitNotifications = targetSdkVersion != null && targetSdkVersion in 1..32
            if (usesPermissions.isEmpty() && !implicitNotifications) return emptyList()
            val set = usesPermissions.toSet()
            return entries.filter { kind ->
                (kind == Notifications && implicitNotifications) ||
                    kind.androidPermissions.any { it in set }
            }
        }

        /** Decodes a persisted reach kind name, migrating pre-release-30 legacy rows. */
        fun fromStoredName(name: String): ReachKind? = when (name) {
            "Ledger" -> Notifications
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

/** Parsed F-Droid Index v2 `entry.json` (verified inside signed `entry.jar`). */
data class FDroidEntry(
    val timestamp: Long,
    val version: Long,
    val maxAge: Int,
    val indexName: String,
    val indexSha256: String,
    val indexSize: Long,
    val numPackages: Int,
)

/** One installable APK release inside an F-Droid Index v2 package entry. */
data class FDroidVersion(
    val versionCode: Long,
    val versionName: String,
    val apkName: String,
    val sha256: String,
    val sizeBytes: Long,
    val minSdkVersion: Int = 1,
    val maxSdkVersion: Int? = null,
    val nativeCode: List<String> = emptyList(),
    val signerSha256: String = "",
    val usesPermissions: List<String> = emptyList(),
    val addedMillis: Long = 0L,
    val whatsNew: String = "",
    val targetSdkVersion: Int? = null,
) {
    val reachKinds: List<ReachKind>
        get() = ReachKind.fromPermissions(usesPermissions, targetSdkVersion)
}

/** One app entry from F-Droid Index v2, tagged with the repository it came from. */
data class FDroidPackage(
    val packageName: String,
    val name: String,
    val summary: String,
    val description: String,
    val authorName: String,
    val license: String = "",
    val antiFeatures: List<String> = emptyList(),
    val versions: List<FDroidVersion> = emptyList(),
    val addedMillis: Long = 0L,
    val lastUpdatedMillis: Long = 0L,
    val repoId: String = "",
    val repoDisplayName: String = "",
)

/** Verified F-Droid Index v2 catalog snapshot for a single repository. */
data class FDroidIndex(
    val repoName: String,
    val repoAddress: String,
    val timestamp: Long,
    val packages: Map<String, FDroidPackage>,
    val repoId: String = "",
)

/** A user-installed app visible in the store counter. */
data class InstalledAppRecord(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val totalSizeBytes: Long,
    val apkSizeBytes: Long = totalSizeBytes,
    val dataSizeBytes: Long = 0L,
    val signerSha256: String = "",
    val summary: String = "",
    val description: String = "",
    val authorName: String = "",
    val antiFeatures: List<String> = emptyList(),
    val requestedReach: List<ReachKind> = emptyList(),
    val reachStates: Map<ReachKind, Boolean?> = emptyMap(),
    val sourceRepoId: String? = null,
    val sourceRepoName: String? = null,
    val signerMismatchRepos: List<String> = emptyList(),
    val update: UpdateCandidate? = null,
)

/** An available update for an installed user app, bound to the verified repository that supplies it. */
data class UpdateCandidate(
    val packageName: String,
    val name: String,
    val fromVersionName: String,
    val toVersionName: String,
    val toVersionCode: Long,
    val downloadSizeBytes: Long,
    val apkName: String,
    val sha256: String,
    val signerSha256: String,
    val newReach: List<ReachKind>,
    val allTargetReach: List<ReachKind> = emptyList(),
    val repoId: String = "",
    val repoDisplayName: String = "",
) {
    /** Updates asking for new reach always wait for the person, even when automatic updates are on. */
    val autoUpdateEligible: Boolean
        get() = newReach.isEmpty()
}

/** A soft-deleted app kept disabled with its APK and user data until put back or erased. */
data class DeletedAppRecord(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val apkSizeBytes: Long,
    val dataSizeBytes: Long,
    val keptSummary: String,
    val reachStates: Map<ReachKind, Boolean>,
    val deletedAtMillis: Long,
) {
    val totalSizeBytes: Long
        get() = apkSizeBytes + dataSizeBytes
}

/** Live install/update transfer progress for one package. */
data class InstallProgress(
    val packageName: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val stage: Stage = Stage.Downloading,
) {
    enum class Stage {
        Downloading,
        Verifying,
        Installing,
    }
}

/** A reach row rendered on an app's page (pre-install, installing, or installed). */
data class ReachRowItem(
    val kind: ReachKind,
    val stateLine: String,
    val enabled: Boolean?,
)

/** Complete presentation model for an app detail screen (not installed, installing, or installed). */
data class AppDetailState(
    val packageName: String,
    val name: String,
    val installed: Boolean,
    val versionName: String,
    val sizeBytes: Long,
    val description: String,
    val authorName: String,
    val antiFeatures: List<String>,
    val reachRows: List<ReachRowItem>,
    val sourceRepoId: String? = null,
    val sourceRepoName: String? = null,
    val signerMismatchNote: String? = null,
    val update: UpdateCandidate? = null,
    val progress: InstallProgress? = null,
    val errorMessage: String? = null,
)
