/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.keyguard

import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.Face
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.WallpaperSurfaceColors

/** Semantics test tags for [RamsLockscreen] instrumentation and host Robolectric tests. */
object RamsLockscreenTags {
    const val ROOT = "rams_lockscreen_root"
    const val FACE_SECTION = "rams_lockscreen_face_section"
    const val LEDGER_SENTENCE = "rams_lockscreen_ledger_sentence"
    const val UDFPS_RING = "rams_lockscreen_udfps_ring"
    const val PAIR_ROW = "rams_lockscreen_pair_row"
    const val TORCH_BUTTON = "rams_lockscreen_torch"
    const val CAMERA_BUTTON = "rams_lockscreen_camera"
    const val FOOTER = "rams_lockscreen_footer"
    const val UNLOCK_BUTTON = "rams_lockscreen_unlock"
}

/**
 * Snapshot rendered by [RamsLockscreen] and [RamsLockscreenContent].
 *
 * Matches `LockMockup` (`Screens.kt:70-82`) and Owner `DECISION-8 = B`:
 *  - Identical `Face` position to Home (`Grid.Band + 66.dp` below `Grid.Top`) so nothing
 *    moves when the phone unlocks.
 *  - [nextEvent] is populated ONLY when FBE is unlocked AND private lockscreen notifications
 *    are allowed; otherwise `null`.
 *  - [ledgerCounts] is rendered strictly as a count sentence in words (never names or text).
 *  - [udfpsState] draws ONLY a single 8 dp unlit ink ring (`Light(false)`) centred on the
 *    ultrasonic sensor when [UdfpsLockState.Armed] (no icon, no animation, no ripple).
 */
@Immutable
data class RamsLockscreenUiState(
    val time: String,
    val date: String,
    val nextEvent: String? = null,
    val ledgerCounts: RamsLockscreenLedgerCounts = RamsLockscreenLedgerCounts(),
    val showLedgerSentence: Boolean = true,
    val hasTorch: Boolean = true,
    val torchOn: Boolean = false,
    val cameraAvailable: Boolean = true,
    val udfpsState: UdfpsLockState = UdfpsLockState.NotArmed,
    val supportsDarkText: Boolean = true,
    val isDozing: Boolean = false,
) {
    val ledgerSentence: String get() = ledgerCounts.toLockSentence()
}

private const val MAX_CLOCK_FONT_SCALE = 1.3f

/**
 * Caps font scaling for display-scale numerals (the 88 sp lock clock) so 1.5x–2.0x
 * accessibility font scales stay legible without pushing controls off-screen or into
 * the ultrasonic UDFPS band. At 1.0x font scale this is a strict no-op.
 */
@Composable
private fun WithCappedFontScale(
    maxScale: Float,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    if (density.fontScale <= maxScale) {
        content()
    } else {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, maxScale),
            content = content,
        )
    }
}

/**
 * Production RamsOS keyguard face (`Scenes.Lockscreen` replacement in SystemUI).
 *
 * - Status line time/date is omitted (SystemUI's `RamsStatusLine(isLockscreenVisible = true)`
 *   shows only notices such as Flight mode, low battery, or an ongoing call in the 0..47 dp band).
 * - Vertical upward swipe anywhere exceeding 120 dp invokes [onUnlock] (unless disabled by
 *   [enableInternalSwipeUp] when Flexiglass handles the scene gesture directly).
 * - `KEYCODE_BACK` is consumed as a no-op on the lock face.
 * - While [RamsLockscreenUiState.udfpsState] is [UdfpsLockState.Armed], draws a single 8 dp
 *   unlit ink ring (`Light(false)`) centred on the ultrasonic sensor (Owner DECISION-8 = B).
 */
@Composable
fun RamsLockscreen(
    state: RamsLockscreenUiState,
    onToggleTorch: () -> Unit,
    onOpenCamera: () -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    enableInternalSwipeUp: Boolean = true,
) {
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val surfaceColors = remember(state.supportsDarkText, state.isDozing, density) {
        WallpaperSurfaceColors.forLockscreen(
            supportsDarkText = state.supportsDarkText,
            isDozing = state.isDozing,
            density = density,
        )
    }

    val gestureModifier = if (enableInternalSwipeUp) {
        Modifier.detectSwipeUpUnlock(
            density = density,
            touchSlop = touchSlop,
            onUnlock = onUnlock,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK
            }
            .then(gestureModifier)
            .semantics { testTag = RamsLockscreenTags.ROOT },
    ) {
        RamsScreen(
            status = null,
            background = Color.Transparent,
        ) {
            RamsLockscreenContent(
                state = state,
                onToggleTorch = onToggleTorch,
                onOpenCamera = onOpenCamera,
                onUnlock = onUnlock,
                colors = surfaceColors,
                showInteractiveControls = !state.isDozing,
            )
        }
        RamsLockscreenUdfpsOverlay(
            udfpsState = state.udfpsState,
            ringColor = surfaceColors.primaryText,
        )
    }
}

/**
 * Pure slot-map body of the lock face, composable inside either [RamsScreen] (production)
 * or `MockScreen` (host RNG golden screenshot tests against `StorybookScreens["lock"]`).
 */
@Composable
fun ColumnScope.RamsLockscreenContent(
    state: RamsLockscreenUiState,
    onToggleTorch: () -> Unit,
    onOpenCamera: () -> Unit,
    onUnlock: () -> Unit,
    colors: WallpaperSurfaceColors = WallpaperSurfaceColors.Paper,
    showInteractiveControls: Boolean = true,
) {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { testTag = RamsLockscreenTags.FACE_SECTION },
    ) {
        WithCappedFontScale(maxScale = MAX_CLOCK_FONT_SCALE) {
            Face(
                time = state.time,
                date = state.date,
                nextEvent = state.nextEvent,
                textColor = colors.primaryText,
                quietColor = colors.secondaryText,
                hairlineColor = colors.hairline,
                textShadow = colors.textShadow,
            )
        }
        if (state.showLedgerSentence) {
            Spacer(Modifier.height(RamsLockscreenLogic.LEDGER_TOP_GAP_DP.dp))
            Label(
                text = state.ledgerSentence,
                modifier = Modifier.semantics { testTag = RamsLockscreenTags.LEDGER_SENTENCE },
                size = 15.sp,
                color = colors.secondaryText,
                shadow = colors.textShadow,
            )
        }
    }
    Spacer(Modifier.weight(1f))
    if (showInteractiveControls) {
        PairRow(
            left = {
                if (state.hasTorch) {
                    LightButton(
                        text = "Torch",
                        on = state.torchOn,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = RamsLockscreenTags.TORCH_BUTTON },
                        onClick = onToggleTorch,
                    )
                }
            },
            right = {
                if (state.cameraAvailable) {
                    HairlineButton(
                        text = "Camera",
                        onClick = onOpenCamera,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = RamsLockscreenTags.CAMERA_BUTTON },
                    )
                }
            },
            modifier = Modifier.semantics { testTag = RamsLockscreenTags.PAIR_ROW },
        )
        Footer(
            modifier = Modifier.semantics { testTag = RamsLockscreenTags.FOOTER },
        ) {
            Spacer(Modifier.weight(1f))
            ForwardButton(
                text = "Unlock",
                arrow = "↑",
                onClick = onUnlock,
                modifier = Modifier.semantics { testTag = RamsLockscreenTags.UNLOCK_BUTTON },
            )
        }
    }
}

/**
 * Owner DECISION-8 Option B: while ultrasonic fingerprint listening is armed on the lock
 * face, draws ONLY a single 8 dp unlit ink ring (`Light(false)`) centred on the sensor
 * (`macan` `[636, 2089, 98]` px). No fingerprint icon, no animation, no ripple, and zero
 * touch interception (`UdfpsControllerOverlay` / ultrasonic HAL owns touch handling).
 */
@Composable
fun RamsLockscreenUdfpsOverlay(
    udfpsState: UdfpsLockState,
    modifier: Modifier = Modifier,
    ringColor: Color = Rams.Ink,
) {
    val armed = udfpsState as? UdfpsLockState.Armed ?: return
    val density = LocalDensity.current.density
    val (xDp, yDp) = armed.sensor.ringTopLeftDp(density = density)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
    ) {
        Light(
            on = false,
            ringColor = ringColor,
            modifier = Modifier
                .offset(x = xDp.dp, y = yDp.dp)
                .semantics {
                    testTag = RamsLockscreenTags.UDFPS_RING
                    contentDescription = "Fingerprint sensor"
                },
        )
    }
}

/**
 * Stateful SystemUI-ready [RamsLockscreen] backed by [RamsLockscreenController] and an
 * optional [RamsLockscreenBridgeState] injected by P3.7 `LockscreenScene` / `LockscreenContent`.
 */
@Composable
fun LiveRamsLockscreen(
    bridge: RamsLockscreenBridgeState,
    modifier: Modifier = Modifier,
    locale: Locale = Locale.getDefault(),
    enableInternalSwipeUp: Boolean = true,
    userContext: Context? = null,
    userId: Int? = null,
    controller: RamsLockscreenController? = null,
) {
    val activeController = controller ?: if (userContext != null) {
        rememberRamsLockscreenController(
            userContext = userContext,
            userId = userId ?: userContext.userId,
        )
    } else {
        rememberRamsLockscreenController()
    }
    LaunchedEffect(activeController, bridge.showLockscreenNotifications, bridge.allowPrivateNotifications) {
        activeController.setBridgePolicyOverrides(
            showLockscreenNotifications = bridge.showLockscreenNotifications,
            allowPrivateNotifications = bridge.allowPrivateNotifications,
        )
    }
    val systemState by activeController.state.collectAsStateWithLifecycle()

    val effectiveShowNotifications =
        bridge.showLockscreenNotifications ?: systemState.showLockscreenNotifications
    val effectiveDpmDisableSecure =
        if (bridge.showLockscreenNotifications != null) {
            !bridge.showLockscreenNotifications
        } else {
            systemState.dpmDisableSecureNotifications
        }
    val showLedgerSentence = RamsLockscreenLogic.canShowLedgerCounts(
        showLockscreenNotifications = effectiveShowNotifications,
        dpmDisableSecureNotifications = effectiveDpmDisableSecure,
    )
    val effectiveNextEvent = if (bridge.allowPrivateNotifications == false || !effectiveShowNotifications) {
        null
    } else {
        systemState.nextEvent
    }
    val effectiveCounts = bridge.ledgerCounts ?: systemState.ledgerCounts
    // Torch is wired exclusively through SystemUI's FlashlightInteractor (preserving Oplus
    // multi-level strength & thermal lockout). Never fall back to raw CameraManager.
    val effectiveHasTorch = bridge.hasTorch == true && bridge.onToggleTorch != null
    val effectiveTorchOn = if (effectiveHasTorch) bridge.torchOn == true else false
    val effectiveCameraAvailable = bridge.cameraAvailable ?: systemState.cameraAvailable

    val uiState = RamsLockscreenUiState(
        time = RamsLockscreenLogic.formatLockTime(systemState.now),
        date = RamsLockscreenLogic.formatLockDate(systemState.now, locale),
        nextEvent = effectiveNextEvent,
        ledgerCounts = effectiveCounts,
        showLedgerSentence = showLedgerSentence,
        hasTorch = effectiveHasTorch,
        torchOn = effectiveTorchOn,
        cameraAvailable = effectiveCameraAvailable,
        udfpsState = bridge.udfpsState,
        supportsDarkText = bridge.supportsDarkText ?: true,
        isDozing = bridge.isDozing,
    )

    RamsLockscreen(
        state = uiState,
        onToggleTorch = bridge.onToggleTorch ?: {},
        onOpenCamera = bridge.onOpenCamera ?: {
            activeController.launchSecureCamera()
            Unit
        },
        onUnlock = bridge.onUnlock,
        modifier = modifier,
        enableInternalSwipeUp = enableInternalSwipeUp,
    )
}

/**
 * Convenience factory for P3.7 SystemUI integration when mounting [LiveRamsLockscreen] in a
 * [ComposeView] host (Flexiglass Compose scenes can invoke [LiveRamsLockscreen] directly).
 */
object RamsLockscreenViewFactory {
    fun create(
        context: Context,
        bridgeState: StateFlow<RamsLockscreenBridgeState>,
        enableInternalSwipeUp: Boolean = true,
        rootModifier: Modifier = Modifier,
    ): ComposeView = ComposeView(context).apply {
        setContent {
            val bridge by bridgeState.collectAsStateWithLifecycle()
            LiveRamsLockscreen(
                bridge = bridge,
                modifier = rootModifier,
                enableInternalSwipeUp = enableInternalSwipeUp,
            )
        }
    }
}

/**
 * Detects a vertical upward swipe exceeding [RamsLockscreenLogic.SWIPE_UNLOCK_THRESHOLD_DP]
 * anywhere on the lock face and invokes [onUnlock].
 *
 * - Leaves taps on `Torch`, `Camera`, and `Unlock` completely untouched (`upwardDy <= touchSlop`).
 * - Leaves stationary touches over the ultrasonic UDFPS sensor completely untouched.
 * - Once upward vertical drag exceeds [touchSlop], consumes remaining drag events so a button
 *   underneath does not also fire a click on release.
 */
private fun Modifier.detectSwipeUpUnlock(
    density: Float,
    touchSlop: Float,
    onUnlock: () -> Unit,
): Modifier = pointerInput(density, touchSlop, onUnlock) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var lastDx = 0f
        var lastUpwardDy = 0f
        var draggingUp = false
        do {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
            val dx = change.position.x - down.position.x
            val upwardDy = down.position.y - change.position.y
            lastDx = dx
            lastUpwardDy = upwardDy
            if (!draggingUp && upwardDy > touchSlop && upwardDy > abs(dx)) {
                draggingUp = true
            }
            if (draggingUp) {
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })

        if (RamsLockscreenLogic.shouldTriggerSwipeUpUnlock(
                deltaXRawPx = lastDx,
                upwardDeltaYPx = lastUpwardDy,
                density = density,
            )
        ) {
            onUnlock()
        }
    }
}
