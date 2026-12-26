/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.keyguard

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.onClick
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

/** Semantics test tags for [VibeLockscreen] instrumentation and host Robolectric tests. */
object VibeLockscreenTags {
    const val ROOT = "vibe_lockscreen_root"
    const val FACE_SECTION = "vibe_lockscreen_face_section"
    const val NOTIFICATION_ICONS = "vibe_lockscreen_notification_icons"
    const val UDFPS_RING = "vibe_lockscreen_udfps_ring"
    const val LOCK_ICON = "vibe_lockscreen_lock_icon"
    const val PAIR_ROW = "vibe_lockscreen_pair_row"
    const val TORCH_BUTTON = "vibe_lockscreen_torch"
    const val CAMERA_BUTTON = "vibe_lockscreen_camera"
    const val FOOTER = "vibe_lockscreen_footer"
}

/** Weather line shown beneath the v5 lock clock when a weather provider supplies data. */
@Immutable
data class VibeLockWeather(
    val icon: ImageVector = VibeIcons.CloudSun,
    val temperature: String,
    val condition: String,
)

/**
 * One lock-screen notification icon: the app's own status-bar icon, drawn in the v5 accent.
 * [pulsing]: the app's notification is waking the dozing screen (a doze pulse); its icon pulses
 * instead of a notification card (owner 2026-12-24).
 */
@Immutable
data class VibeLockNotificationIcon(
    val key: String,
    val appName: String,
    val icon: android.graphics.drawable.Icon,
    val pulsing: Boolean = false,
)

/**
 * Snapshot rendered by [VibeLockscreen] (VibeOS v5 mockups `Main` & `Fingerprint`).
 *
 *  - [time] renders at `96 sp` ExtraLight (`VibeTheme.type.clockHero`) at `top = 96.dp`.
 *  - [weather] (when supplied) renders the v5 weather glance at `top = 212.dp`; otherwise [date]
 *    and optional CE-gated [nextEvent] render cleanly without inventing fake weather data.
 *  - [notificationIcons] render at `top = 252.dp` as a centred row of the apps' own status-bar
 *    icons in the v5 accent, at most [VibeLockscreenLogic.MAX_LOCK_NOTIFICATION_ICONS] and an
 *    overflow dot, as AOSP's always-on display does (owner 2026-12-19: "small icons in orange
 *    under the clock and weather"; human notifications only, see
 *    [VibeLockscreenLogic.isHumanNotification]).
 *  - [udfpsState] renders the v5 `96 dp` dashed ring centred on HAL-reported ultrasonic UDFPS
 *    bounds when [UdfpsLockState.Armed] (or at mockup `top = 494.dp` when
 *    [useMockupFingerprintPosition] is true); nothing when [UdfpsLockState.NotArmed] (a swipe
 *    up anywhere unlocks; the v5 `Main` unlock groove was removed by the owner 2026-12-21).
 */
@Immutable
data class VibeLockscreenUiState(
    val time: String,
    val date: String,
    val nextEvent: String? = null,
    val notificationIcons: List<VibeLockNotificationIcon> = emptyList(),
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

/** AOSP lock icon's accessibility click label (SystemUI `accessibility_enter_hint`). */
const val ENTER_DEVICE_ACTION_LABEL = "enter device"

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
 *   [VibeLockscreenUiState.udfpsState] is [UdfpsLockState.Armed] (kept visible on AOD/doze);
 *   nothing otherwise. There is no unlock control: a swipe up anywhere unlocks, as on AOSP
 *   (owner 2026-12-21: "swipe up without slider"). In SystemUI the scene framework's
 *   Swipe.Up user action does it; [enableInternalSwipeUp] is for hosts without one.
 *   Accessibility services get the AOSP lock icon's "enter device" click action on the face
 *   (`DeviceEntryIconView` `AccessibilityHintType.ENTER`), wired to [onUnlock].
 * - Bottom: two `174 x 60 dp` `SwipeTrack` grooves, both `SwipeDirection.Right` (owner
 *   2026-12-21: same direction, left to right): left wired to the real torch
 *   ([onToggleTorch]), right to the real secure camera ([onOpenCamera]). Hidden while dozing.
 * - `KEYCODE_BACK` is consumed as a no-op on the lock face.
 */
@Composable
fun VibeLockscreen(
    state: VibeLockscreenUiState,
    onToggleTorch: () -> Unit,
    onOpenCamera: () -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    enableInternalSwipeUp: Boolean = true,
    onControlPointerDown: () -> Unit = {},
    onLockIconLongPress: () -> Boolean = { false },
) {
    val density = LocalDensity.current.density
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val torchKnob = rememberSwipeKnobState()
    val cameraKnob = rememberSwipeKnobState()

    // The swipe tracks are dedicated controls: their fixed track length is the intent check,
    // and a track drag (174 dp torch/camera) can never meet BrightLine's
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
                .semantics {
                    testTag = VibeLockscreenTags.ROOT
                    onClick(label = ENTER_DEVICE_ACTION_LABEL) {
                        onUnlock()
                        true
                    }
                },
        ) {
            LockGlanceContent(state = state)

            when (val udfps = state.udfpsState) {
                is UdfpsLockState.Armed -> {
                    VibeLockscreenUdfpsOverlay(
                        udfpsState = udfps,
                        useMockupPosition = state.useMockupFingerprintPosition,
                    )
                }

                is UdfpsLockState.Locked -> {
                    VibeLockscreenLockIcon(locked = udfps, onLongPress = onLockIconLongPress)
                }

                // Nothing to show: a swipe up anywhere unlocks.
                UdfpsLockState.NotArmed -> Unit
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
private fun BoxScope.LockGlanceContent(state: VibeLockscreenUiState) {
    WithCappedFontScale(maxScale = MAX_CLOCK_FONT_SCALE) {
        VibeText(
            text = state.time,
            style = VibeTheme.type.clockHero,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 96.dp)
                .fillMaxWidth()
                .semantics { testTag = VibeLockscreenTags.FACE_SECTION },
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
private fun LockNotificationIcons(icons: List<VibeLockNotificationIcon>, modifier: Modifier = Modifier) {
    val shown = VibeLockscreenLogic.pulsingFirst(icons) { it.pulsing }
        .take(VibeLockscreenLogic.MAX_LOCK_NOTIFICATION_ICONS)
    val accent = VibeTheme.colors.accent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                testTag = VibeLockscreenTags.NOTIFICATION_ICONS
                contentDescription = VibeLockscreenLogic.notificationIconsDescription(icons.map { it.appName })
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
private fun LockNotificationIcon(item: VibeLockNotificationIcon, tint: Color) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { LockNotificationIconSize.roundToPx() }.coerceAtLeast(1)
    val bitmap = remember(item.icon, sizePx) {
        runCatching { item.icon.loadDrawable(context) }
            .onFailure { Log.w("VibeLockscreen", "Cannot load the notification icon of ${item.appName}", it) }
            .getOrNull()
            ?.toBitmap(sizePx, sizePx)
            ?.asImageBitmap()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier
                .size(LockNotificationIconSize)
                .then(if (item.pulsing) Modifier.lockIconPulse() else Modifier),
        )
    }
}

/**
 * The slow breathing of a pulsing notification's icon for as long as the pulse keeps the screen
 * on: scale and alpha eased up and down ([rememberInfiniteTransition], reversing), the way AOSP's
 * always-on display grows and fades in a new notification's icon (`NotificationIconContainer`
 * appear animation), repeated.
 */
@Composable
private fun Modifier.lockIconPulse(): Modifier {
    val transition = rememberInfiniteTransition(label = "lockIconPulse")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(LOCK_ICON_PULSE_HALF_PERIOD_MS, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "lockIconPulseProgress",
    )
    return graphicsLayer {
        val scale = 1f + (LOCK_ICON_PULSE_MAX_SCALE - 1f) * t
        scaleX = scale
        scaleY = scale
        alpha = 1f - (1f - LOCK_ICON_PULSE_MIN_ALPHA) * t
    }
}

private const val LOCK_ICON_PULSE_HALF_PERIOD_MS = 900
private const val LOCK_ICON_PULSE_MAX_SCALE = 1.35f
private const val LOCK_ICON_PULSE_MIN_ALPHA = 0.45f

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
    BottomFloating(Modifier.fillMaxWidth().semantics { testTag = VibeLockscreenTags.FOOTER }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { testTag = VibeLockscreenTags.PAIR_ROW },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (hasTorch) {
                Box {
                    SwipeTrack(
                        direction = SwipeDirection.Right,
                        length = 174.dp,
                        goalIcon = VibeIcons.Flashlight,
                        contentDescription = if (torchOn) {
                            "Swipe right to turn off the torch"
                        } else {
                            "Swipe right to turn on the torch"
                        },
                        knobSize = 48.dp,
                        goalIconSize = 22.dp,
                        state = torchKnob,
                        modifier = controlModifier.semantics { testTag = VibeLockscreenTags.TORCH_BUTTON },
                        onComplete = onToggleTorch,
                    )
                    if (torchOn) {
                        // Over the torch icon, which waits at the groove's right end.
                        AccentDot(
                            size = 6.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 27.dp, top = 7.dp),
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
                    modifier = controlModifier.semantics { testTag = VibeLockscreenTags.CAMERA_BUTTON },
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
fun VibeLockscreenUdfpsOverlay(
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
                    .padding(top = VibeLockscreenLogic.V5_FINGERPRINT_MOCKUP_TOP_DP.dp)
                    .semantics { testTag = VibeLockscreenTags.UDFPS_RING },
            )
        }
    } else {
        val (xDp, yDp) = armed.sensor.ringTopLeftDp(
            density = density,
            ringDiameterDp = VibeLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP,
        )
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.TopStart,
        ) {
            VibeFingerprintRing(
                color = resolvedColor,
                modifier = Modifier
                    .offset(x = xDp.dp, y = yDp.dp)
                    .semantics { testTag = VibeLockscreenTags.UDFPS_RING },
            )
        }
    }
}

/**
 * Lock on the fingerprint sensor while fingerprint is unavailable ([UdfpsLockState.Locked]),
 * as AOSP's `DeviceEntryIconView` (`IconType.LOCK`) on UDFPS devices: a press held for
 * [UdfpsLockState.Locked.longPressMillis] calls [onLongPress] (AOSP `TouchHandlingView` long
 * press -> `DeviceEntryIconViewBinder.onLongPressDetected`), with the CONFIRM haptic when it is
 * accepted. Accessibility enters through the lock face's "enter device" action, as before.
 */
@Composable
fun VibeLockscreenLockIcon(
    locked: UdfpsLockState.Locked,
    onLongPress: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val (xDp, yDp) = locked.sensor.ringTopLeftDp(
        density = density,
        ringDiameterDp = VibeLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP,
    )
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = xDp.dp, y = yDp.dp)
                .size(VibeLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP.dp)
                .pointerInput(locked.longPressMillis, onLongPress) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val slop = viewConfiguration.touchSlop
                        // Ends early (non-null) on release, on a move past the touch slop or
                        // when another handler (a swipe) takes the pointer: no long press then,
                        // as AOSP's TouchHandlingView cancels it.
                        val endedEarly = withTimeoutOrNull(locked.longPressMillis) {
                            do {
                                val change = awaitPointerEvent().changes
                                    .firstOrNull { it.id == down.id } ?: break
                            } while (change.pressed && !change.isConsumed &&
                                (change.position - down.position).getDistance() <= slop
                            )
                            true
                        }
                        if (endedEarly == null && onLongPress()) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        }
                    }
                }
                .semantics {
                    testTag = VibeLockscreenTags.LOCK_ICON
                    contentDescription = "Locked"
                },
            contentAlignment = Alignment.Center,
        ) {
            VibeIcon(VibeIcons.Lock, VibeLockscreenLogic.V5_LOCK_ICON_SIZE_DP.dp)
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
            .size(VibeLockscreenLogic.V5_FINGERPRINT_RING_DIAMETER_DP.dp)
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
 * Stateful SystemUI-ready [VibeLockscreen] backed by [VibeLockscreenController] and an
 * optional [VibeLockscreenBridgeState] injected by `VibeLockscreenHost`.
 */
@Composable
fun LiveVibeLockscreen(
    bridge: VibeLockscreenBridgeState,
    modifier: Modifier = Modifier,
    locale: Locale = Locale.getDefault(),
    enableInternalSwipeUp: Boolean = true,
    userContext: Context? = null,
    userId: Int? = null,
    controller: VibeLockscreenController? = null,
) {
    val activeController = controller ?: if (userContext != null) {
        rememberVibeLockscreenController(
            userContext = userContext,
            userId = userId ?: userContext.userId,
        )
    } else {
        rememberVibeLockscreenController()
    }
    LaunchedEffect(activeController, bridge.showLockscreenNotifications, bridge.allowPrivateNotifications) {
        activeController.setBridgePolicyOverrides(
            showLockscreenNotifications = bridge.showLockscreenNotifications,
            allowPrivateNotifications = bridge.allowPrivateNotifications,
        )
    }
    LaunchedEffect(activeController, bridge.timeUpdates) {
        if (bridge.timeUpdates != 0) activeController.refreshClock()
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
    val showNotificationIcons = VibeLockscreenLogic.canShowLockscreenNotifications(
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

    val uiState = VibeLockscreenUiState(
        time = VibeLockscreenLogic.formatV5Clock(systemState.now),
        date = VibeLockscreenLogic.formatV5Date(systemState.now, locale),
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

    VibeLockscreen(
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
        onLockIconLongPress = bridge.onLockIconLongPress,
    )
}

/**
 * Convenience factory for SystemUI integration when mounting [LiveVibeLockscreen] in a
 * [ComposeView] host (Flexiglass Compose scenes can invoke [LiveVibeLockscreen] directly).
 */
object VibeLockscreenViewFactory {
    fun create(
        context: Context,
        bridgeState: StateFlow<VibeLockscreenBridgeState>,
        enableInternalSwipeUp: Boolean = true,
        rootModifier: Modifier = Modifier,
    ): ComposeView = ComposeView(context).apply {
        setContent {
            val bridge by bridgeState.collectAsStateWithLifecycle()
            LiveVibeLockscreen(
                bridge = bridge,
                modifier = rootModifier,
                enableInternalSwipeUp = enableInternalSwipeUp,
            )
        }
    }
}

/**
 * Detects a vertical upward swipe exceeding [VibeLockscreenLogic.SWIPE_UNLOCK_THRESHOLD_DP]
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

        if (VibeLockscreenLogic.shouldTriggerSwipeUpUnlock(
                deltaXRawPx = lastDx,
                upwardDeltaYPx = lastUpwardDy,
                density = density,
            )
        ) {
            onUnlock()
        }
    }
}
