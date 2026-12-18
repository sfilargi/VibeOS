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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * VibeOS v5 Compose UI for System update.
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
            VibeTheme {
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
fun UpdaterScreenContent(
    state: UpdaterUiState,
    onBack: () -> Unit = {},
    onAction: () -> Unit = {},
) {
    val colors = VibeTheme.colors
    val type = VibeTheme.type
    ListScreen(
        header = {
            ScreenHeader(
                title = "System update",
                nav = HeaderNav.back(onBack, label = "Back"),
                titleStyle = type.titleLarge,
            )
        },
        bottomPadding = 120.dp,
        overlay = {
            BottomFloating(alignment = Alignment.BottomEnd) {
                PillButton(
                    text = state.actionLabel,
                    onClick = if (state.actionEnabled) onAction else null,
                    filled = state.actionEnabled,
                    modifier = Modifier
                        .blackHalo(RoundedCornerShape(24.dp), blur = 16.dp, spread = 10.dp)
                        .graphicsLayer { alpha = if (state.actionEnabled) 1f else VibeAlpha.Placeholder }
                        .semantics(mergeDescendants = true) { if (!state.actionEnabled) disabled() },
                )
            }
        },
    ) {
        // Summary block (follows SetSecurity / SetAbout / SetBattery SettingsBSummary pattern).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 4.dp, bottom = 24.dp + VibeTheme.dimens.divider),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VibeText(
                text = state.heroHeadline,
                style = type.displayLarge,
                color = if (state.isError) colors.accent else colors.content,
            )
            VibeText(
                text = state.statusText,
                style = type.label.copy(fontFeatureSettings = "tnum"),
                color = if (state.isError) colors.accent else colors.content,
                alpha = when {
                    state.isError -> 1f
                    state.isQuietStatus -> VibeAlpha.Muted
                    else -> VibeAlpha.Quiet
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (state.showProgressMeter) {
                UpdateProgressMeter(fraction = state.progressFraction)
            }
            val note = state.secondaryNote
            if (note != null) {
                VibeText(
                    text = note,
                    style = type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }
        }

        // Device details (follows SetAbout / SetSecurity section + list row pattern).
        SectionLabel("This phone", top = 20.dp)
        ListRow(
            height = 76.dp,
            leading = { IconBadge(VibeIcons.Info) },
        ) {
            RowTitle("Current build")
            RowSubtitle(
                text = state.currentBuild,
                style = type.supporting.copy(fontFeatureSettings = "tnum"),
            )
        }
        ListRow(
            title = "Channel",
            leading = { IconBadge(VibeIcons.Refresh) },
            trailing = { RowValue(state.channel) },
        )
    }
}

/**
 * 16 dp outlined capsule with orange fill (follows FilesHome storage meter pattern).
 * Only shown while UpdateEngine reports active download/verify/finalize progress.
 */
@Composable
private fun UpdateProgressMeter(fraction: Float) {
    val barShape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .vibeOutline(barShape)
            .padding(2.dp + cssBorderInset()),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(VibeTheme.colors.accent, barShape),
        )
    }
}
