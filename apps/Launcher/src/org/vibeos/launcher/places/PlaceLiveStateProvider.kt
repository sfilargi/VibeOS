/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.places

import android.Manifest
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.launcher.InstalledApp
import org.vibeos.launcher.KnownTool
import org.vibeos.rams.design.Glyph
import org.vibeos.rams.design.Place
import org.vibeos.rams.ledger.LedgerEntry
import org.vibeos.rams.ledger.LedgerRepository
import org.vibeos.rams.ledger.LedgerSnapshot

/** One row displayed inside a Place detail page (`Communication`, `Entertainment`, `Tools`). */
@Immutable
data class PlaceAppRowModel(
    val name: String,
    val glyph: Glyph,
    val subtitle: String,
    val isNew: Boolean = false,
    val monogram: Char = name.firstOrNull() ?: ' ',
    val app: InstalledApp? = null,
    val specialAction: PlaceSpecialAction? = null,
)

/** Snapshot of a Place detail page. */
@Immutable
data class PlacePageUiState(
    val place: Place,
    val rows: List<PlaceAppRowModel>,
    val footerCount: String? = null,
    val showTorchFooter: Boolean = false,
    val torchOn: Boolean = false,
)

/**
 * Hardware torch controller backed by [CameraManager.setTorchMode] (requires no permission).
 *
 * Resolves the rear flash camera ID off the main thread and only caches non-null IDs so
 * transient `cameraserver` failures during Direct Boot or service restart retry cleanly.
 */
class TorchController(private val context: Context) {
    private val cameraManager: CameraManager? =
        context.getSystemService(CameraManager::class.java)

    @Volatile
    private var cachedBackFlashCameraId: String? = null

    fun resolveBackFlashCameraId(): String? {
        cachedBackFlashCameraId?.let { return it }
        val cm = cameraManager ?: return null
        val found = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
        if (found != null) {
            cachedBackFlashCameraId = found
        }
        return found
    }

    fun register(targetId: String, onChanged: (Boolean) -> Unit): AutoCloseable {
        val cm = cameraManager ?: return AutoCloseable {}
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == targetId) {
                    onChanged(enabled)
                }
            }

            override fun onTorchModeUnavailable(cameraId: String) {
                if (cameraId == targetId) {
                    onChanged(false)
                }
            }
        }
        val registered = runCatching {
            cm.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
            true
        }.getOrDefault(false)
        return AutoCloseable {
            if (registered) {
                runCatching { cm.unregisterTorchCallback(callback) }
            }
        }
    }

    fun setEnabled(enabled: Boolean): Boolean {
        val cm = cameraManager ?: return false
        val targetId = resolveBackFlashCameraId() ?: return false
        return runCatching {
            cm.setTorchMode(targetId, enabled)
            true
        }.getOrDefault(false)
    }
}

/**
 * Remembers live rear torch state and returns `(torchOn, toggleTorch)` without polling or
 * main-thread `CameraManager` startup IPC. Callback registration is scoped to
 * [Lifecycle.State.STARTED].
 */
@Composable
fun rememberTorchState(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val controller = remember(context) { TorchController(context) }
    var torchOn by remember { mutableStateOf(false) }

    LaunchedEffect(controller, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val targetId = withContext(Dispatchers.IO) {
                controller.resolveBackFlashCameraId()
            } ?: return@repeatOnLifecycle
            val handle = controller.register(targetId) { enabled -> torchOn = enabled }
            try {
                awaitCancellation()
            } finally {
                handle.close()
            }
        }
    }

    val toggle: () -> Unit = remember(controller, scope, torchOn) {
        {
            val next = !torchOn
            scope.launch {
                val applied = withContext(Dispatchers.IO) { controller.setEnabled(next) }
                if (applied) {
                    torchOn = next
                }
            }
        }
    }
    return torchOn to toggle
}

/** Real-time system summaries queried on demand when a Place page is opened/resumed (zero polling). */
@Immutable
private data class SystemPlaceSnapshot(
    val peopleCount: Int? = null,
    val photosCount: Int? = null,
    val isMusicPlaying: Boolean = false,
    val nextAlarmTime: String? = null,
    val flightMode: Boolean = false,
    val ringerLabel: String = "Sound on",
    val networkState: ControlsNetworkState = ControlsNetworkState.Offline,
)

private val ALARM_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/**
 * Computes the live [PlacePageUiState] for [place] on open, on every [Lifecycle.State.RESUMED]
 * transition, on `ACTION_USER_UNLOCKED`, and whenever [allApps], [nextEvent], [torchOn], or the
 * in-process [LedgerRepository] snapshot updates. Never polls in the background.
 */
@Composable
fun rememberPlacePageState(
    place: Place,
    allApps: List<InstalledApp>,
    nextEvent: String?,
    torchOn: Boolean,
    ledgerRepository: LedgerRepository = LedgerRepository.getInstance(LocalContext.current),
): PlacePageUiState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ledgerSnapshot by ledgerRepository.snapshot.collectAsState()
    var systemSnapshot by remember(place) { mutableStateOf(SystemPlaceSnapshot()) }

    LaunchedEffect(place, context, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            suspend fun refreshSnapshot() {
                systemSnapshot = withContext(Dispatchers.IO) {
                    querySystemPlaceSnapshot(context, place)
                }
            }
            refreshSnapshot()

            val unlockReceiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_USER_UNLOCKED) {
                        launch { refreshSnapshot() }
                    }
                }
            }
            val registered = runCatching {
                context.registerReceiver(
                    unlockReceiver,
                    IntentFilter(Intent.ACTION_USER_UNLOCKED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
                true
            }.getOrDefault(false)
            try {
                awaitCancellation()
            } finally {
                if (registered) {
                    runCatching { context.unregisterReceiver(unlockReceiver) }
                }
            }
        }
    }

    return remember(place, allApps, nextEvent, torchOn, ledgerSnapshot, systemSnapshot) {
        buildPlacePageUiState(
            place = place,
            allApps = allApps,
            nextEvent = nextEvent,
            torchOn = torchOn,
            ledgerSnapshot = ledgerSnapshot,
            systemSnapshot = systemSnapshot,
        )
    }
}

private fun buildPlacePageUiState(
    place: Place,
    allApps: List<InstalledApp>,
    nextEvent: String?,
    torchOn: Boolean,
    ledgerSnapshot: LedgerSnapshot,
    systemSnapshot: SystemPlaceSnapshot,
): PlacePageUiState {
    val byKey = allApps.associateBy { it.storageKey }
    val canonical = PlacesSpec.canonicalPersonalApps(allApps.map { it.toSpec() })
        .mapValues { (_, spec) -> byKey[spec.storageKey] }

    return when (place) {
        Place.Communication -> {
            val allEntries = ledgerSnapshot.people + ledgerSnapshot.machines
            val newPhone = newEntriesForTool(
                allEntries,
                "Phone",
                setOfNotNull(canonical[KnownTool.Phone]?.packageName, "com.android.server.telecom", "com.android.phone"),
            )
            val newMessages = newEntriesForTool(
                allEntries,
                "Messages",
                setOfNotNull(canonical[KnownTool.Messages]?.packageName),
            )
            val newMail = newEntriesForTool(
                allEntries,
                "Mail",
                setOfNotNull(canonical[KnownTool.Mail]?.packageName),
            )

            val rows = mutableListOf<PlaceAppRowModel>()
            canonical[KnownTool.Phone]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Phone,
                        subtitle = PlacesSpec.summarizeMissedCalls(
                            newPhone.map { entry ->
                                MissedCallNotice(
                                    packageName = entry.packageName,
                                    from = entry.from,
                                    text = entry.text,
                                )
                            },
                        ),
                        isNew = newPhone.isNotEmpty(),
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Messages]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Messages,
                        subtitle = PlacesSpec.formatNewCountSummary(newMessages.size),
                        isNew = newMessages.isNotEmpty(),
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Mail]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Mail,
                        subtitle = PlacesSpec.formatNewCountSummary(newMail.size),
                        isNew = newMail.isNotEmpty(),
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.People]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.People,
                        subtitle = PlacesSpec.formatPeopleSummary(systemSnapshot.peopleCount),
                        isNew = false,
                        app = app,
                    ),
                )
            }
            val totalNew = newPhone.size + newMessages.size + newMail.size
            PlacePageUiState(
                place = Place.Communication,
                rows = rows,
                footerCount = PlacesSpec.formatFooterNewCount(totalNew),
            )
        }

        Place.Entertainment -> {
            val rows = mutableListOf<PlaceAppRowModel>()
            canonical[KnownTool.Listen]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Listen,
                        subtitle = PlacesSpec.formatListenSummary(
                            isPlaying = systemSnapshot.isMusicPlaying,
                            trackTitle = null,
                        ),
                        app = app,
                    ),
                )
            }
            // Watch and Read are intentionally omitted until their storybooks & apps land (Rule 7).
            canonical[KnownTool.Photos]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Photos,
                        subtitle = PlacesSpec.formatPhotosSummary(systemSnapshot.photosCount),
                        app = app,
                    ),
                )
            }
            PlacePageUiState(
                place = Place.Entertainment,
                rows = rows,
            )
        }

        Place.Tools -> {
            val rows = mutableListOf<PlaceAppRowModel>()
            canonical[KnownTool.Maps]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Maps,
                        subtitle = "Offline maps",
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Camera]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Camera,
                        subtitle = "Photo",
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Clock]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Clock,
                        subtitle = PlacesSpec.formatAlarmSummary(systemSnapshot.nextAlarmTime),
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Calendar]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Calendar,
                        subtitle = PlacesSpec.formatCalendarSummary(nextEvent),
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Notes]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Notes,
                        subtitle = "Notes",
                        app = app,
                    ),
                )
            }
            canonical[KnownTool.Calculator]?.let { app ->
                rows.add(
                    PlaceAppRowModel(
                        name = app.label,
                        glyph = Glyph.Calculator,
                        subtitle = "Calculator",
                        app = app,
                    ),
                )
            }
            rows.add(
                PlaceAppRowModel(
                    name = "Controls",
                    glyph = Glyph.Settings,
                    subtitle = PlacesSpec.formatControlsSummary(
                        flightMode = systemSnapshot.flightMode,
                        ringerLabel = systemSnapshot.ringerLabel,
                        networkState = systemSnapshot.networkState,
                    ),
                    specialAction = PlaceSpecialAction.Controls,
                ),
            )
            // Standalone tools stay reachable in Tools per DECISION-1 Option A.
            for (tool in PlacesSpec.TOOLS_STANDALONE_ORDER) {
                canonical[tool]?.let { app ->
                    rows.add(
                        PlaceAppRowModel(
                            name = app.label,
                            glyph = app.glyph,
                            subtitle = standaloneSubtitle(tool),
                            app = app,
                        ),
                    )
                }
            }
            PlacePageUiState(
                place = Place.Tools,
                rows = rows,
                showTorchFooter = true,
                torchOn = torchOn,
            )
        }

        // Machine is hidden in production per DECISION-2.
        Place.Machine -> PlacePageUiState(place = Place.Machine, rows = emptyList())
    }
}

private fun standaloneSubtitle(tool: KnownTool): String = when (tool) {
    KnownTool.Browser -> "Pages and bookmarks"
    KnownTool.Files -> "Folders and files"
    KnownTool.AppStore -> "Installed apps and updates"
    KnownTool.Settings -> "Phone settings"
    else -> ""
}

private fun newEntriesForTool(
    entries: List<LedgerEntry>,
    targetAppName: String,
    packages: Set<String>,
): List<LedgerEntry> = entries
    .filter { it.isNew && (it.targetAppName == targetAppName || it.packageName in packages) }
    .sortedByDescending { it.postedAtMillis }

private fun querySystemPlaceSnapshot(context: Context, place: Place): SystemPlaceSnapshot {
    val userUnlocked = context.getSystemService(UserManager::class.java)
        ?.isUserUnlocked ?: true

    return when (place) {
        Place.Communication -> {
            val peopleCount = if (
                userUnlocked &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                runCatching {
                    context.contentResolver.query(
                        ContactsContract.Contacts.CONTENT_URI,
                        arrayOf(ContactsContract.Contacts._ID),
                        null,
                        null,
                        null,
                    )?.use { it.count }
                }.getOrNull()
            } else {
                null
            }
            SystemPlaceSnapshot(peopleCount = peopleCount)
        }

        Place.Entertainment -> {
            val audioManager = context.getSystemService(AudioManager::class.java)
            val playing = runCatching { audioManager?.isMusicActive == true }.getOrDefault(false)
            val photosCount = if (
                userUnlocked &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                runCatching {
                    context.contentResolver.query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        arrayOf(MediaStore.Images.Media._ID),
                        "${MediaStore.MediaColumns.IS_TRASHED} = 0 AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
                        null,
                        null,
                    )?.use { it.count }
                }.getOrNull()
            } else {
                null
            }
            SystemPlaceSnapshot(
                photosCount = photosCount,
                isMusicPlaying = playing,
            )
        }

        Place.Tools -> {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            val nextAlarm = runCatching {
                alarmManager?.nextAlarmClock?.triggerTime?.let { triggerMs ->
                    Instant.ofEpochMilli(triggerMs)
                        .atZone(ZoneId.systemDefault())
                        .toLocalTime()
                        .format(ALARM_TIME_FORMATTER)
                }
            }.getOrNull()

            val flightMode = runCatching {
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
            }.getOrDefault(false)

            val ringerLabel = runCatching {
                when (context.getSystemService(AudioManager::class.java)?.ringerMode) {
                    AudioManager.RINGER_MODE_SILENT -> "Silent"
                    AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                    else -> "Sound on"
                }
            }.getOrDefault("Sound on")

            val networkState = runCatching {
                val cm = context.getSystemService(ConnectivityManager::class.java)
                val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                when {
                    caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ->
                        ControlsNetworkState.Offline
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                        ControlsNetworkState.Wifi
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                        ControlsNetworkState.MobileData
                    else ->
                        ControlsNetworkState.Connected
                }
            }.getOrDefault(ControlsNetworkState.Offline)

            SystemPlaceSnapshot(
                nextAlarmTime = nextAlarm,
                flightMode = flightMode,
                ringerLabel = ringerLabel,
                networkState = networkState,
            )
        }

        Place.Machine -> SystemPlaceSnapshot()
    }
}
