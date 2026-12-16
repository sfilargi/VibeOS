/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.updater

import android.os.Bundle
import android.os.PowerManager
import android.os.SystemProperties
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.FactRow
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.Section
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * RamsOS Compose UI for System update.
 * Preserves [CheckJobService], [Engine] update_engine Binder calls, and [Releases] protocol.
 */
open class UpdaterActivity : ComponentActivity(), Engine.Listener {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var release: Releases.Release? = null
    private var uiState by mutableStateOf(
        UpdaterUiState(
            currentBuild = "",
            channel = "Stable",
        ),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val currentBuild = UpdaterFormat.currentBuild(
            version = SystemProperties.get("ro.vibeos.version", "?"),
            build = Releases.currentBuildString(),
            slot = SystemProperties.get("ro.boot.slot_suffix", "?"),
        )
        val channel = UpdaterFormat.channel(getString(R.string.update_channel))

        val restoredRelease = if (savedInstanceState != null && savedInstanceState.containsKey(KEY_RELEASE_URL)) {
            val url = savedInstanceState.getString(KEY_RELEASE_URL)
            if (!url.isNullOrEmpty()) {
                Releases.Release(
                    savedInstanceState.getLong(KEY_RELEASE_BUILD, 0L),
                    url,
                    savedInstanceState.getBoolean(KEY_RELEASE_INCREMENTAL, false),
                )
            } else {
                null
            }
        } else {
            null
        }
        release = restoredRelease

        val restoredPhase = savedInstanceState?.getString(KEY_PHASE)
            ?.let { runCatching { UpdaterPhase.valueOf(it) }.getOrNull() }
            ?: UpdaterPhase.IDLE
        val safePhase = when (restoredPhase) {
            UpdaterPhase.AVAILABLE -> if (restoredRelease != null) UpdaterPhase.AVAILABLE else UpdaterPhase.IDLE
            UpdaterPhase.UP_TO_DATE, UpdaterPhase.ERROR -> restoredPhase
            else -> UpdaterPhase.IDLE
        }

        uiState = UpdaterUiState(
            currentBuild = currentBuild,
            channel = channel,
            phase = safePhase,
            availableBuild = restoredRelease?.build,
            availableIncremental = restoredRelease?.incremental ?: false,
            totalBytes = lastPayloadSizeBytes,
            errorMessage = if (safePhase == UpdaterPhase.ERROR) {
                savedInstanceState?.getString(KEY_ERROR_MESSAGE)
            } else {
                null
            },
        )

        CheckJobService.schedule(this)

        setContent {
            RamsScreen {
                UpdaterScreenContent(
                    state = uiState,
                    onBack = { finish() },
                    onAction = ::handleAction,
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PHASE, uiState.phase.name)
        uiState.errorMessage?.let { outState.putString(KEY_ERROR_MESSAGE, it) }
        release?.let {
            outState.putLong(KEY_RELEASE_BUILD, it.build)
            outState.putString(KEY_RELEASE_URL, it.url)
            outState.putBoolean(KEY_RELEASE_INCREMENTAL, it.incremental)
        }
    }

    override fun onResume() {
        super.onResume()
        Engine.get().addListener(this)
    }

    override fun onPause() {
        Engine.get().removeListener(this)
        super.onPause()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun handleAction() {
        when (uiState.phase) {
            UpdaterPhase.NEED_REBOOT -> {
                getSystemService(PowerManager::class.java)?.reboot(null)
            }
            UpdaterPhase.AVAILABLE -> install()
            UpdaterPhase.ERROR -> if (release != null) install() else check()
            else -> check()
        }
    }

    private fun check() {
        uiState = uiState.copy(
            phase = UpdaterPhase.CHECKING,
            errorMessage = null,
        )
        executor.execute {
            try {
                val found = Releases.check(this)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    release = found
                    uiState = if (found == null) {
                        uiState.copy(
                            phase = UpdaterPhase.UP_TO_DATE,
                            availableBuild = null,
                            availableIncremental = false,
                            errorMessage = null,
                        )
                    } else {
                        uiState.copy(
                            phase = UpdaterPhase.AVAILABLE,
                            availableBuild = found.build,
                            availableIncremental = found.incremental,
                            errorMessage = null,
                        )
                    }
                }
            } catch (e: Exception) {
                val reason = e.message?.ifBlank { null } ?: e.javaClass.simpleName
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    uiState = uiState.copy(
                        phase = UpdaterPhase.ERROR,
                        errorMessage = "Could not check for updates: $reason",
                    )
                }
            }
        }
    }

    private fun install() {
        val target = release ?: return
        uiState = uiState.copy(
            phase = UpdaterPhase.PREPARING,
            progressFraction = 0f,
            errorMessage = null,
        )
        executor.execute {
            try {
                val payload = Releases.payload(target)
                lastPayloadSizeBytes = payload.size
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    uiState = uiState.copy(totalBytes = payload.size)
                    try {
                        Engine.get().apply(payload)
                    } catch (e: Exception) {
                        val reason = e.message?.ifBlank { null } ?: e.javaClass.simpleName
                        uiState = UpdaterReducer.onStartError(uiState, reason)
                    }
                }
            } catch (e: Exception) {
                val reason = e.message?.ifBlank { null } ?: e.javaClass.simpleName
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    uiState = UpdaterReducer.onStartError(uiState, reason)
                }
            }
        }
    }

    override fun onStatus(status: Int, percent: Float) {
        uiState = UpdaterReducer.onEngineStatus(
            state = uiState,
            status = status,
            percent = percent,
            knownTotalBytes = lastPayloadSizeBytes,
        )
    }

    override fun onComplete(errorCode: Int) {
        uiState = UpdaterReducer.onEngineComplete(uiState, errorCode)
    }

    companion object {
        private const val KEY_PHASE = "updater_phase"
        private const val KEY_ERROR_MESSAGE = "updater_error_message"
        private const val KEY_RELEASE_BUILD = "updater_release_build"
        private const val KEY_RELEASE_URL = "updater_release_url"
        private const val KEY_RELEASE_INCREMENTAL = "updater_release_incremental"

        @Volatile
        internal var lastPayloadSizeBytes: Long = -1L
    }
}

/** Manifest entry point kept as .MainActivity so CheckJobService and intents stay unchanged. */
class MainActivity : UpdaterActivity()

@Composable
fun ColumnScope.UpdaterScreenContent(
    state: UpdaterUiState,
    onBack: () -> Unit = {},
    onAction: () -> Unit = {},
) {
    Header(
        title = "System update",
        back = "About the phone",
        close = false,
        onBack = onBack,
    )
    Section("This phone")
    FactRow(title = "Current build", value = state.currentBuild)
    Hairline()
    FactRow(title = "Channel", value = state.channel, tabular = false)
    Hairline()
    Section("Update")
    Spacer(Modifier.height(16.dp))
    val statusColor = when {
        state.isError -> Rams.Red
        state.isQuietStatus -> Rams.QuietInk
        else -> Rams.Ink
    }
    Label(
        text = state.statusText,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        size = 17.sp,
        color = statusColor,
        tabular = true,
    )
    val note = state.secondaryNote
    if (note != null) {
        Spacer(Modifier.height(12.dp))
        Label(
            text = note,
            size = 15.sp,
            color = Rams.QuietInk,
        )
    }
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = state.actionLabel,
            onClick = onAction,
            color = if (state.actionEnabled) Rams.Ink else Rams.QuietInk,
            enabled = state.actionEnabled,
        )
    }
}
