/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.keyguard

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.SwipeDirection
import com.vibeos.ui.components.SwipeTrack
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.rememberSwipeKnobState
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Semantics test tags for [RamsLockscreen] instrumentation and host Robolectric tests. */
object RamsLockscreenTags {
    const val ROOT = "rams_lockscreen_root"
    const val FACE_SECTION = "rams_lockscreen_face_section"
    const val NOTIFICATION_ICONS = "rams_lockscreen_notification_icons"
    const val UDFPS_RING = "rams_lockscreen_udfps_ring"
    const val PAIR_ROW = "rams_lockscreen_pair_row"
    const val TORCH_BUTTON = "rams_lockscreen_torch"
    const val CAMERA_BUTTON = "rams_lockscreen_camera"
    const val FOOTER = "rams_lockscreen_footer"
    const val UNLOCK_BUTTON = "rams_lockscreen_unlock"
}

/** Weather line shown beneath the v5 lock clock when a weather provider supplies data. */
@Immutable
data class VibeLockWeather(
    val icon: ImageVector = VibeIcons.CloudSun,
    val temperature: String,
    val condition: String,
)

/** One lock-screen notification icon: the app's own status-bar icon, drawn in the v5 accent. */
@Immutable
data class RamsLockNotificationIcon(
    val key: String,
    val appName: String,
    val icon: android.graphics.drawable.Icon,
)

/**
 * Snapshot rendered by [RamsLockscreen] (VibeOS v5 mockups `Main` & `Fingerprint`).
 *
 *  - [time] renders at `96 sp` ExtraLight (`VibeTheme.type.clockHero`) at `top = 96.dp`.
 *  - [weather] (when supplied) renders the v5 weather glance at `top = 212.dp`; otherwise [date]
 *    and optional CE-gated [nextEvent] render cleanly without inventing fake weather data.
 *  - [notificationIcons] render at `top = 252.dp` as a centred row of the apps' own status-bar
 *    icons in the v5 accent, at most [RamsLockscreenLogic.MAX_LOCK_NOTIFICATION_ICONS] and an
 *    overflow dot, as AOSP's always-on display does (owner 2026-12-19: "small icons in orange
 *    under the clock and weather"; human notifications only, see
 *    [RamsLockscreenLogic.isHumanNotification]).
 *  - [udfpsState] renders the v5 `96 dp` dashed ring centred on HAL-reported ultrasonic UDFPS
 *    bounds when [UdfpsLockState.Armed] (or at mockup `top = 494.dp` when
 *    [useMockupFingerprintPosition] is true), or the `300 dp` vertical `SwipeTrack` (`Main`)
 *    when [UdfpsLockState.NotArmed].
 */
@Immutable
data class RamsLockscreenUiState(
    val time: String,
    val date: String,
    val nextEvent: String? = null,
    val notificationIcons: List<RamsLockNotificationIcon> = emptyList(),
    val showNotificationIcons: Boolean = true,
    val hasTorch: Boolean = true,
    val torchOn: Boolean = false,
    val cameraAvailable: Boolean = true,
    val udfpsState: UdfpsLockState = UdfpsLockState.NotArmed,
    val supportsDarkText: Boolean = false,
    val isDozing: Boolean = false,
    /** The bouncer overlay is open over the lock screen (Flexiglass `Overlays.Bouncer`). */
    val isBouncerOpen: Boolean = false,
    val weather: VibeLockWeather? = null,
    val useMockupFingerprintPosition: Boolean = false,
)

private const val MAX_CLOCK_FONT_SCALE = 1.3f

/** Lock-screen glance text: 18 / 24, Light (300), tabular numbers (`Main.dc.html:22,27`). */
private val LockLine: TextStyle =
    vibeTextStyle(18.sp, FontWeight.Light, 24.sp, tabularNumbers = true)

/**
 * Caps font scaling for display-scale numerals (the 96 sp lock clock) so 1.5x–2.0x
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
 * Production VibeOS v5 keyguard face (`Scenes.Lockscreen` replacement in SystemUI).
 *
 * Ports `MainScreen.kt`, `FingerprintScreen.kt`, and `LockParts.kt` from the v5 handover onto
 * real keyguard state:
 * - Pure black `#000000` canvas, `#F4ECDB` cream typography and grooves, `#F26B1F` orange dots.
 * - Top glance: 96 sp clock, weather/date/next-event line, and aggregate notification count row.
 * - Centre: `96 dp` dashed `FingerprintRing` at real HAL ultrasonic sensor coordinates when
 *   [RamsLockscreenUiState.udfpsState] is [UdfpsLockState.Armed] (kept visible on AOD/doze),
 *   or vertical `92 x 300 dp` `SwipeTrack` (`SwipeDirection.Up`) wired to [onUnlock] when
 *   not armed.
 * - Bottom: two `174 x 60 dp` `SwipeTrack` grooves — left `SwipeDirection.Left` wired to real
 *   torch ([onToggleTorch]) and right `SwipeDirection.Right` wired to real secure camera
 *   ([onOpenCamera]). Hidden while dozing.
 * - `KEYCODE_BACK` is consumed as a no-op on the lock face.
 */
@Composable
fun RamsLockscreen(
    state: RamsLockscreenUiState,
    onToggleTorch: () -> Unit,
    onOpenCamera: () -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    enableInternalSwipeUp: Boolean = true,
    onControlPointerDown: () -> Unit = {},
) {
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val unlockKnob = rememberSwipeKnobState()
    val torchKnob = rememberSwipeKnobState()
    val cameraKnob = rememberSwipeKnobState()
    // The unlock knob stays locked at the end from the swipe until the lock screen goes away.
    // On an unlock the lock-screen scene leaves composition; when it stays (the bouncer opened
    // over it and was closed, or the screen dozed) the knob goes back, as AOSP keyguard resets
    // its views when it is shown again.
    var unlockRequested by remember { mutableStateOf(false) }
    LaunchedEffect(state.isBouncerOpen, state.isDozing) {
        if (unlockRequested && (!state.isBouncerOpen || state.isDozing)) {
            unlockRequested = false
            unlockKnob.reset()
        }
    }

    // The swipe tracks are dedicated controls: their fixed track length is the intent check,
    // and a track drag (92 x 300 dp unlock, 174 dp torch/camera) can never meet BrightLine's
    // free-swipe distance rule (DistanceClassifier: 3 in, or a 1.5 in fling). Like AOSP's PIN
    // keys (PinBouncerViewModel.onDigitButtonDown -> FalsingInteractor.avoidGesture), a down
    // on a track is reported before the track consumes it so the falsing collector skips the
    // gesture. Unreported, every track drag counted as an unclassified (false) gesture; with a
    // secure lock the false belief passed 0.9 and SceneContainerStartable hid the bouncer.
    // Touches elsewhere on the lock face stay classified, as in AOSP.
    val controlDown = Modifier.pointerInput(onControlPointerDown) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onControlPointerDown()
        }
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

    VibeTheme {
        VibeScreen(
            modifier = modifier
                .onPreviewKeyEvent { event ->
                    event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK
                }
                .then(gestureModifier)
                .semantics { testTag = RamsLockscreenTags.ROOT },
        ) {
            LockGlanceContent(state = state)

            when (val udfps = state.udfpsState) {
                is UdfpsLockState.Armed -> {
                    RamsLockscreenUdfpsOverlay(
                        udfpsState = udfps,
                        useMockupPosition = state.useMockupFingerprintPosition,
                    )
                }

                UdfpsLockState.NotArmed -> {
                    if (!state.isDozing) {
                        // 92 x 300 groove, top 392, centred (`Main.dc.html:37`).
                        SwipeTrack(
                            direction = SwipeDirection.Up,
                            length = 300.dp,
                            goalIcon = VibeIcons.LockOpen,
                            contentDescription = "Swipe up to unlock",
                            state = unlockKnob,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 392.dp)
                                .then(controlDown)
                                .semantics { testTag = RamsLockscreenTags.UNLOCK_BUTTON },
                            // Unlock as the knob locks, not after its 320 ms settle.
                            completionDelayMillis = 0L,
                            onComplete = {
                                unlockRequested = true
                                onUnlock()
                            },
                        )
                    }
                }
            }

            if (!state.isDozing) {
                LockShortcutsRow(
                    hasTorch = state.hasTorch,
                    torchOn = state.torchOn,
                    cameraAvailable = state.cameraAvailable,
                    torchKnob = torchKnob,
                    cameraKnob = cameraKnob,
                    controlModifier = controlDown,
                    onToggleTorch = {
                        onToggleTorch()
                        scope.launch { torchKnob.reset() }
                    },
                    onOpenCamera = {
                        onOpenCamera()
                        scope.launch { cameraKnob.reset() }
                    },
                )
            }
        }
    }
}

/** Clock (top 96), weather/date (top 212), and notification counts (top 252). */
@Composable
private fun BoxScope.LockGlanceContent(state: RamsLockscreenUiState) {
    WithCappedFontScale(maxScale = MAX_CLOCK_FONT_SCALE) {
        VibeText(
            text = state.time,
            style = VibeTheme.type.clockHero,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 96.dp)
                .fillMaxWidth()
                .semantics { testTag = RamsLockscreenTags.FACE_SECTION },
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }

    val weather = state.weather
    if (weather != null) {
        GlanceLine(
            icon = weather.icon,
            iconSize = 22.dp,
            gap = 10.dp,
            style = LockLine,
            text = weather.temperature,
            detail = weather.condition,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 212.dp),
        )
    } else {
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 212.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(state.date, LockLine, alpha = VibeAlpha.Soft, maxLines = 1)
            val next = state.nextEvent
            if (!next.isNullOrBlank()) {
                VibeText("·", LockLine, alpha = VibeAlpha.Muted, maxLines = 1)
                VibeText(next, LockLine, maxLines = 1)
            }
        }
    }

    if (state.showNotificationIcons && state.notificationIcons.isNotEmpty()) {
        LockNotificationIcons(
            icons = state.notificationIcons,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 252.dp),
        )
    }
}

/**
 * The apps' own small icons, tinted with the v5 accent, as AOSP's always-on display shows
 * notification icons (`NotificationIconContainerAlwaysOnDisplayViewModel`: the status-bar icon,
 * at most `max_notif_icons_on_aod` = 3, then an overflow dot).
 */
@Composable
private fun LockNotificationIcons(icons: List<RamsLockNotificationIcon>, modifier: Modifier = Modifier) {
    val shown = icons.take(RamsLockscreenLogic.MAX_LOCK_NOTIFICATION_ICONS)
    val accent = VibeTheme.colors.accent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                testTag = RamsLockscreenTags.NOTIFICATION_ICONS
                contentDescription = RamsLockscreenLogic.notificationIconsDescription(icons.map { it.appName })
            },
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.forEach { item -> LockNotificationIcon(item, accent) }
        if (icons.size > shown.size) {
            Canvas(Modifier.size(6.dp)) { drawCircle(accent) }
        }
    }
}

@Composable
private fun LockNotificationIcon(item: RamsLockNotificationIcon, tint: Color) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { LockNotificationIconSize.roundToPx() }.coerceAtLeast(1)
    val bitmap = remember(item.icon, sizePx) {
        runCatching { item.icon.loadDrawable(context) }
            .onFailure { Log.w("RamsLockscreen", "Cannot load the notification icon of ${item.appName}", it) }
            .getOrNull()
            ?.toBitmap(sizePx, sizePx)
            ?.asImageBitmap()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(LockNotificationIconSize),
        )
    }
}

/** AOSP's status-bar notification icon size (`status_bar_icon_size_sp`, 17 sp) at v5's 20 dp line. */
private val LockNotificationIconSize = 20.dp

@Composable
private fun GlanceLine(
    icon: ImageVector,
    iconSize: Dp,
    gap: Dp,
    style: TextStyle,
    text: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(icon, iconSize)
        VibeText(text, style)
        VibeText(detail, style, alpha = VibeAlpha.Soft)
    }
}

/** Torch (swipe left) and camera (swipe right): two 174 x 60 grooves, 48 above the bottom. */
@Composable
private fun BoxScope.LockShortcutsRow(
    hasTorch: Boolean,
    torchOn: Boolean,
    cameraAvailable: Boolean,
    torchKnob: com.vibeos.ui.components.SwipeKnobState,
    cameraKnob: com.vibeos.ui.components.SwipeKnobState,
    controlModifier: Modifier,
    onToggleTorch: () -> Unit,
    onOpenCamera: () -> Unit,
) {
    BottomFloating(Modifier.fillMaxWidth().semantics { testTag = RamsLockscreenTags.FOOTER }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { testTag = RamsLockscreenTags.PAIR_ROW },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (hasTorch) {
                Box {
                    SwipeTrack(
                        direction = SwipeDirection.Left,
                        length = 174.dp,
                        goalIcon = VibeIcons.Flashlight,
                        contentDescription = if (torchOn) {
                            "Swipe left to turn off the torch"
                        } else {
                            "Swipe left to turn on the torch"
                        },
                        knobSize = 48.dp,
                        goalIconSize = 22.dp,
                        state = torchKnob,
                        modifier = controlModifier.semantics { testTag = RamsLockscreenTags.TORCH_BUTTON },
                        onComplete = onToggleTorch,
                    )
                    if (torchOn) {
                        AccentDot(
                            size = 6.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 27.dp, top = 7.dp),
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(174.dp))
            }
            if (cameraAvailable) {
                SwipeTrack(
                    direction = SwipeDirection.Right,
                    length = 174.dp,
                    goalIcon = VibeIcons.Camera,
                    contentDescription = "Swipe right to open the camera",
                    knobSize = 48.dp,
                    goalIconSize = 22.dp,
                    state = cameraKnob,
                    modifier = controlModifier.semantics { testTag = RamsLockscreenTags.CAMERA_BUTTON },
                    onComplete = onOpenCamera,
                    completionDelayMillis = 260L,
                    keyboardEnabled = true,
                )
            } else {
                Spacer(Modifier.width(174.dp))
            }
        }
    }
}

/**
 * VibeOS v5 dashed fingerprint ring (`96 dp`, `r = 47.25 dp`, `1.5 dp` stroke, round caps,
 * dashes `4 / 6.238 dp`, from `Fingerprint.dc.html:37`).
 *
 * In live keyguard mode, centres the ring on HAL-reported UDFPS sensor bounds from
 * `FingerprintManager` / `UdfpsOverlayInteractor` with zero touch interception
 * (`UdfpsControllerOverlay` / fingerprint HAL owns touch handling). When [useMockupPosition] is
 * true, places the ring at `Alignment.TopCenter` + `top = 494.dp` matching `Fingerprint.dc.html`.
 */
@Composable
fun RamsLockscreenUdfpsOverlay(
    udfpsState: UdfpsLockState,
    modifier: Modifier = Modifier,
    ringColor: Color = Color.Unspecified,
    useMockupPosition: Boolean = false,
) {
    val armed = udfpsState as? UdfpsLockState.Armed ?: return
    val resolvedColor = if (ringColor == Color.Unspecified) VibeTheme.colors.content else ringColor
    val density = LocalDensity.current.density

    if (useMockupPosition) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            VibeFingerprintRing(
                color = resolvedColor,
                modifier = Modifier
                    .padding(top = RamsLockscreenLogic.V5_FINGERPRINT_MOCKUP_TOP_DP.dp)
                    .semantics { testTag = RamsLockscreenTags.UDFPS_RING },
            )
        }
    } else {
        val (xDp, yDp) = armed.sensor.ringTopLeftDp(
            density = density,
            ringDiameterDp = RamsLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP,
        )
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.TopStart,
        ) {
            VibeFingerprintRing(
                color = resolvedColor,
                modifier = Modifier
                    .offset(x = xDp.dp, y = yDp.dp)
                    .semantics { testTag = RamsLockscreenTags.UDFPS_RING },
            )
        }
    }
}

/** The v5 sensor mark: circle r 47.25 in a 96 box, 1.5 stroke, round caps, dashes 4 / 6.238. */
@Composable
internal fun VibeFingerprintRing(
    color: Color = VibeTheme.colors.content,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier
            .size(RamsLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP.dp)
            .semantics {
                contentDescription = "Fingerprint sensor"
                role = Role.Image
            },
    ) {
        drawCircle(
            color = color,
            radius = 47.25.dp.toPx(),
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.238.dp.toPx())),
            ),
        )
    }
}

/**
 * Stateful SystemUI-ready [RamsLockscreen] backed by [RamsLockscreenController] and an
 * optional [RamsLockscreenBridgeState] injected by `RamsLockscreenHost`.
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
    val showNotificationIcons = RamsLockscreenLogic.canShowLockscreenNotifications(
        showLockscreenNotifications = effectiveShowNotifications,
        dpmDisableSecureNotifications = effectiveDpmDisableSecure,
    )
    val effectiveNextEvent = if (bridge.allowPrivateNotifications == false || !effectiveShowNotifications) {
        null
    } else {
        systemState.nextEvent
    }
    // Torch is wired exclusively through SystemUI's FlashlightInteractor (preserving Camera2
    // multi-level torch strength). Never fall back to raw CameraManager.
    val effectiveHasTorch = bridge.hasTorch == true && bridge.onToggleTorch != null
    val effectiveTorchOn = if (effectiveHasTorch) bridge.torchOn == true else false
    val effectiveCameraAvailable = bridge.cameraAvailable ?: systemState.cameraAvailable

    val uiState = RamsLockscreenUiState(
        time = RamsLockscreenLogic.formatV5Clock(systemState.now),
        date = RamsLockscreenLogic.formatV5Date(systemState.now, locale),
        nextEvent = effectiveNextEvent,
        notificationIcons = bridge.notificationIcons,
        showNotificationIcons = showNotificationIcons,
        hasTorch = effectiveHasTorch,
        torchOn = effectiveTorchOn,
        cameraAvailable = effectiveCameraAvailable,
        udfpsState = bridge.udfpsState,
        supportsDarkText = bridge.supportsDarkText ?: false,
        isDozing = bridge.isDozing,
        isBouncerOpen = bridge.isBouncerOpen,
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
        onControlPointerDown = bridge.onControlPointerDown,
    )
}

/**
 * Convenience factory for SystemUI integration when mounting [LiveRamsLockscreen] in a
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
 * - Leaves taps and horizontal shortcut drags untouched.
 * - Leaves stationary touches over the ultrasonic UDFPS sensor completely untouched.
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
