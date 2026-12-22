# SPDX-License-Identifier: Apache-2.0
"""Host integration, security-parity, and patch-hygiene tests for P3.7 SystemUI wiring."""

from __future__ import annotations

import pathlib
import re
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
FW_ROOT = TREE_ROOT / "frameworks/base"
SYSUI_ROOT = FW_ROOT / "packages/SystemUI"
VIBE_SYSUI_HOSTS = SYSUI_ROOT / "src/com/android/systemui/vibe"
SYSUI_RRO_CONFIG = VIBEOS_ROOT / "ui/overlays/systemui-res/res/values/config.xml"
VIBE_MK = VIBEOS_ROOT / "ui/vibe.mk"
LAUNCHER_DIR = VIBEOS_ROOT / "apps/Launcher"
PATCH_PATH = (
    VIBEOS_ROOT
    / "patches/frameworks/base/0055-SystemUI-optional-VibeOS-surfaces-and-keyguard-integ.patch"
)


class VibeSystemUiIntegrationHostTests(unittest.TestCase):
    def test_config_gate_false_in_aosp_and_true_in_vibe_overlay(self) -> None:
        aosp_root = ET.parse(SYSUI_ROOT / "res/values/config.xml").getroot()
        aosp_vals = {
            e.attrib.get("name"): (e.text or "").strip()
            for e in aosp_root.findall("bool")
        }
        self.assertEqual(
            aosp_vals.get("config_vibeosVibeUiEnabled"),
            "false",
            "Base AOSP SystemUI config_vibeosVibeUiEnabled must default to false",
        )

        rro_root = ET.parse(SYSUI_RRO_CONFIG).getroot()
        rro_vals = {
            e.attrib.get("name"): (e.text or "").strip()
            for e in rro_root.findall("bool")
        }
        self.assertEqual(
            rro_vals.get("config_vibeosVibeUiEnabled"),
            "true",
            "VibeOSSystemUIRes must enable config_vibeosVibeUiEnabled",
        )

    def test_systemui_core_links_vibe_libraries(self) -> None:
        bp = (SYSUI_ROOT / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('"VibeDesignSystem"', bp)
        self.assertIn('"VibeSystemUILib"', bp)

    def test_all_systemui_hooks_are_config_gated_and_preserve_aod_scrim(self) -> None:
        hook_files = [
            SYSUI_ROOT / "src/com/android/systemui/statusbar/pipeline/shared/ui/composable/StatusBarRoot.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/qs/ui/composable/QuickSettingsScene.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/shade/ui/composable/ShadeScene.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/qs/ui/composable/QuickSettingsShadeOverlay.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/notifications/ui/composable/NotificationsShadeOverlay.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/keyguard/ui/composable/LockscreenContent.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/keyguard/ui/composable/AuthRippleScrim.kt",
            SYSUI_ROOT / "src/com/android/systemui/biometrics/AuthRippleController.kt",
            SYSUI_ROOT / "src/com/android/systemui/scene/ui/view/SceneWindowRootViewBinder.kt",
            SYSUI_ROOT / "compose/features/src/com/android/systemui/bouncer/ui/composable/BouncerOverlay.kt",
            SYSUI_ROOT / "src/com/android/systemui/volume/dialog/VolumeDialog.kt",
            SYSUI_ROOT / "src/com/android/systemui/volume/dialog/VolumeDialogPlugin.kt",
            SYSUI_ROOT / "src/com/android/systemui/globalactions/GlobalActionsImpl.java",
        ]
        for path in hook_files:
            text = path.read_text(encoding="utf-8")
            self.assertIn(
                "VibeUiConfig.isEnabled(",
                text,
                f"Expected VibeUiConfig.isEnabled gate in {path}",
            )

        # LockscreenContent must keep LockscreenFrontScrim and LockscreenBehindScrim intact so
        # AOD / screen-off dims cleanly to black.
        lock_content = (
            SYSUI_ROOT / "compose/features/src/com/android/systemui/keyguard/ui/composable/LockscreenContent.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("LockscreenBehindScrim(", lock_content)
        self.assertIn("LockscreenFrontScrim(", lock_content)

        # StatusBarRoot must keep a 0 dp View.GONE PhoneStatusBarView anchor so
        # HomeStatusBarComponent initializes cleanly without drawing stock icons.
        status_root = (
            SYSUI_ROOT / "src/com/android/systemui/statusbar/pipeline/shared/ui/composable/StatusBarRoot.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("visibility = View.GONE", status_root)
        self.assertIn("andThen(this)", status_root)

        # SceneWindowRootViewBinder must NOT suppress stock NSSL and must mount VibeOS v5
        # floating notification shade chrome above SharedNotificationContainer.
        binder = (
            SYSUI_ROOT / "src/com/android/systemui/scene/ui/view/SceneWindowRootViewBinder.kt"
        ).read_text(encoding="utf-8")
        self.assertNotIn("sharedNotificationContainer.isVisible = false", binder)
        self.assertIn("VibeNotificationsShadeChromeProvider", binder)

        # Dual Shade split: 50/50 split ratio in systemui-res, dual_shade aconfig flag enabled,
        # heads-up re-enabled in settingsprovider-res, and Ledger listener removed from framework-res.
        dimens_root = ET.parse(VIBEOS_ROOT / "ui/overlays/systemui-res/res/values/dimens.xml").getroot()
        split_item = dimens_root.find("./item[@name='config_invocationGestureSplitRatio']")
        self.assertIsNotNone(split_item)
        self.assertEqual((split_item.text or "").strip(), "0.5")

        dual_flag = (
            VIBEOS_ROOT / "release/aconfig/cp4a/com.android.systemui/dual_shade_flag_values.textproto"
        ).read_text(encoding="utf-8")
        self.assertIn('name: "dual_shade"', dual_flag)
        self.assertIn("state: ENABLED", dual_flag)

        defs_root = ET.parse(
            VIBEOS_ROOT / "ui/overlays/settingsprovider-res/res/values/defaults.xml"
        ).getroot()
        heads_up = defs_root.find("./integer[@name='def_heads_up_enabled']")
        self.assertIsNotNone(heads_up)
        self.assertEqual((heads_up.text or "").strip(), "1")
        snooze = defs_root.find("./bool[@name='def_show_notification_snooze']")
        self.assertIsNotNone(snooze)
        self.assertEqual((snooze.text or "").strip(), "true")

        # Horizontal paging between Notifications and Control center via AOSP SceneTransitionLayout
        # Swipe.Start / Swipe.End -> UserActionResult.ReplaceByOverlay + HorizontalPager nested scroll.
        transitions_kt = (
            SYSUI_ROOT
            / "compose/features/src/com/android/systemui/scene/ui/composable/SceneContainerTransitions.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("notificationsShadeToQuickSettingsShadeTransition()", transitions_kt)
        qs_overlay = (
            SYSUI_ROOT
            / "compose/features/src/com/android/systemui/qs/ui/composable/QuickSettingsShadeOverlay.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("QuickSettingsShade.Elements.Panel", qs_overlay)
        self.assertIn("UserActionResult.ReplaceByOverlay(Overlays.NotificationsShade)", qs_overlay)
        self.assertIn("disableSwipesWhenScrolling()", qs_overlay)
        notif_overlay_src = (
            SYSUI_ROOT
            / "compose/features/src/com/android/systemui/notifications/ui/composable/NotificationsShadeOverlay.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("UserActionResult.ReplaceByOverlay(Overlays.QuickSettingsShade)", notif_overlay_src)
        self.assertNotIn("vibeShadeHorizontalPager", notif_overlay_src)
        self.assertFalse(
            (VIBEOS_ROOT / "ui/systemui/src/org/vibeos/systemui/notifications/VibeShadePager.kt").exists()
        )

        # AOSP dark-mode notification inflation (no OxygenOS MaterialColorApplier port).
        self.assertFalse((VIBE_SYSUI_HOSTS / "VibeNotificationColorApplier.kt").exists())
        self.assertTrue((VIBE_SYSUI_HOSTS / "VibeNotificationDarkMode.kt").is_file())
        binder_kt = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/row/NotificationRowContentBinderImpl.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("VibeNotificationDarkMode.toNightContext(", binder_kt)

        # Owner decisions (2026-12-20): PEEK only for calls & alarms, toasts off everywhere,
        # notification dots off by default.
        suppressors_kt = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/interruption/CommonVisualInterruptionSuppressors.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("class PeekCallsAndAlarmsOnlySuppressor", suppressors_kt)
        self.assertIn("config_headsUpCallsAndAlarmsOnly", suppressors_kt)
        provider_kt = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/interruption/VisualInterruptionDecisionProviderImpl.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("addFilter(PeekCallsAndAlarmsOnlySuppressor(context))", provider_kt)
        sysui_base_cfg = ET.parse(SYSUI_ROOT / "res/values/config.xml").getroot()
        sysui_base_bools = {
            e.attrib.get("name"): (e.text or "").strip()
            for e in sysui_base_cfg.findall("bool")
        }
        self.assertEqual(sysui_base_bools.get("config_headsUpCallsAndAlarmsOnly"), "false")
        sysui_rro_bools = {
            e.attrib.get("name"): (e.text or "").strip()
            for e in ET.parse(SYSUI_RRO_CONFIG).getroot().findall("bool")
        }
        self.assertEqual(sysui_rro_bools.get("config_headsUpCallsAndAlarmsOnly"), "true")

        nms_java = (
            TREE_ROOT
            / "frameworks/base/services/core/java/com/android/server/notification/NotificationManagerService.java"
        ).read_text(encoding="utf-8")
        self.assertIn("com.android.internal.R.bool.config_enableToasts", nms_java)
        fw_base_cfg = ET.parse(TREE_ROOT / "frameworks/base/core/res/res/values/config.xml").getroot()
        fw_base_bools = {
            e.attrib.get("name"): (e.text or "").strip()
            for e in fw_base_cfg.findall("bool")
        }
        self.assertEqual(fw_base_bools.get("config_enableToasts"), "true")

        fw_root = ET.parse(
            VIBEOS_ROOT / "ui/overlays/framework-res/res/values/config.xml"
        ).getroot()
        fw_rro_bools = {
            e.attrib.get("name"): (e.text or "").strip()
            for e in fw_root.findall("bool")
        }
        self.assertEqual(fw_rro_bools.get("config_enableToasts"), "false")
        self.assertEqual(fw_rro_bools.get("config_notificationBadging"), "false")
        self.assertIsNone(fw_root.find("./string[@name='config_defaultListenerAccessPackages']"))

        # VibeStatusBarHost routes left half to NotificationsShade and right half to QuickSettingsShade.
        status_host = (VIBE_SYSUI_HOSTS / "VibeStatusBarHost.kt").read_text(encoding="utf-8")
        self.assertIn("expandNotificationsShade(", status_host)
        self.assertIn("expandQuickSettingsShade(", status_host)

        # NotificationsShadeOverlay hosts real ScrollingNotificationPanel + VibeNotificationsShadeHost.
        notif_overlay = (
            SYSUI_ROOT
            / "compose/features/src/com/android/systemui/notifications/ui/composable/NotificationsShadeOverlay.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("VibeNotificationsShadeHost", notif_overlay)
        self.assertNotIn("vibeControlsHost", notif_overlay)

        # NotificationBackgroundView & ActivatableNotificationView apply v5 card styling.
        bg_view = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/row/NotificationBackgroundView.java"
        ).read_text(encoding="utf-8")
        self.assertIn("VibeNotificationsStyle", bg_view)
        self.assertIn("CARD_OUTLINE_ARGB", bg_view)
        self.assertIn("CARD_BACKGROUND_ARGB", bg_view)

        # Lockscreen uses ActiveNotificationsInteractor (real pipeline) with no Ledger.
        lock_host = (VIBE_SYSUI_HOSTS / "VibeLockscreenHost.kt").read_text(encoding="utf-8")
        self.assertIn("ActiveNotificationsInteractor", lock_host)
        self.assertNotIn("LedgerCountProvider", lock_host)
        self.assertNotIn("ledgerCounts", lock_host)

    def test_security_invariants_in_vibe_systemui_hosts(self) -> None:
        bouncer = (VIBE_SYSUI_HOSTS / "VibeBouncerHost.kt").read_text(encoding="utf-8")
        # Must delegate credential checks to BouncerInteractor.authenticate (applicationScope)
        # so onEarlyMatched bouncer disposal cannot cancel credential.zeroize() / userPresent().
        self.assertIn("bouncerInteractor.authenticate(", bouncer)
        self.assertNotIn("authenticationInteractor.authenticate(", bouncer)
        self.assertIn("bouncerInteractor.onIntentionalUserInput()", bouncer)
        # Release 19 review A-5: user interaction must call onIntentionalUserInput (screen
        # timeout, face auth), not onDown. onDown (falsing avoidGesture) belongs only to pointer
        # downs, as in AOSP PinBouncerViewModel.onDigitButtonDown (release 36 PIN lock-out fix).
        interaction = re.search(
            r"override fun onUserInteraction\(\) \{(.*?)\n                \}", bouncer, re.S
        )
        self.assertIsNotNone(interaction)
        self.assertNotIn("onDown()", interaction.group(1))
        pointer_down = re.search(
            r"override fun onPointerDown\(\) \{(.*?)\n                \}", bouncer, re.S
        )
        self.assertIsNotNone(pointer_down)
        self.assertIn("bouncerInteractor.onDown()", pointer_down.group(1))
        self.assertEqual(1, bouncer.count("bouncerInteractor.onDown()"))
        self.assertIn("authenticationInteractor.triggerAuthWarmUp()", bouncer)
        self.assertIn("authTickFlow.update", bouncer)
        self.assertIn("it !is AuthenticationMethodModel.Biometric", bouncer)
        self.assertIn("keyguardDismissActionInteractor.clearDismissAction()", bouncer)
        self.assertIn("VibeBouncerLogic.zeroizeChars(password)", bouncer)
        self.assertIn("authenticationInteractor.lockoutEndTime", bouncer)
        self.assertIn("lockPatternUtils.getStrongAuthForUser(", bouncer)
        self.assertIn("supplyIccLockPin(", bouncer)
        self.assertIn("supplyIccLockPuk(", bouncer)
        self.assertIn("keyguardUpdateMonitor.reportSimUnlocked(", bouncer)
        self.assertIn("bouncerActionButtonInteractor.onEmergencyButtonClicked()", bouncer)
        self.assertIn("bouncerActionButtonInteractor.onReturnToCallButtonClicked()", bouncer)
        self.assertNotIn("getSharedPreferences(", bouncer, "Bouncer must remain Direct-Boot safe")

        # BouncerOverlay must check VibeUiConfig.isEnabled before instantiating stock ViewModel.
        bouncer_overlay = (
            SYSUI_ROOT / "compose/features/src/com/android/systemui/bouncer/ui/composable/BouncerOverlay.kt"
        ).read_text(encoding="utf-8")
        self.assertLess(
            bouncer_overlay.index("VibeUiConfig.isEnabled("),
            bouncer_overlay.index('rememberViewModel("BouncerOverlay")'),
            "BouncerOverlay must short-circuit into VibeBouncerHost before creating stock ViewModel",
        )

        # VibeStatusBarHost must not do synchronous runningTask Binder IPC on main thread.
        status_bar_host = (VIBE_SYSUI_HOSTS / "VibeStatusBarHost.kt").read_text(encoding="utf-8")
        self.assertIn("withContext(backgroundDispatcher)", status_bar_host)
        self.assertIn("refreshRequests.tryEmit(Unit)", status_bar_host)

        lockscreen = (VIBE_SYSUI_HOSTS / "VibeLockscreenHost.kt").read_text(encoding="utf-8")
        # DECISION-8: armed single 8 dp unlit ink ring while listening and bouncer is closed.
        # Listening follows AOSP's lock icon (DeviceEntryIconViewModel.iconType == FINGERPRINT),
        # not the raw interactor, so the ring never flashes during the unlock transition (0186).
        self.assertIn("deviceEntryIconViewModel.get().iconType", lockscreen)
        self.assertIn("iconType == DeviceEntryIconView.IconType.FINGERPRINT", lockscreen)
        self.assertNotIn("deviceEntryUdfpsInteractor.isListeningForUdfps", lockscreen)
        self.assertIn("Overlays.Bouncer in sceneInteractor.get().currentOverlaysAsState", lockscreen)
        self.assertIn("UdfpsLockState.Armed(", lockscreen)
        self.assertIn("UdfpsLockState.NotArmed", lockscreen)
        # Multi-user isolation: observes UserTracker and passes userContext/userId into LiveVibeLockscreen.
        self.assertIn("userTracker.addCallback(", lockscreen)
        self.assertIn("userContext = activeUserContext", lockscreen)
        self.assertIn("userId = activeUserId", lockscreen)
        # W-09/W-57: authoritative NotificationLockscreenUserManager privacy wiring + no pre-HAL UDFPS guess.
        self.assertIn("NotificationLockscreenUserManager", lockscreen)
        self.assertIn("userAllowsNotificationsInPublic(", lockscreen)
        self.assertIn("userAllowsPrivateNotificationsInPublic(", lockscreen)
        self.assertNotIn("else -> UdfpsSensorPixels()", lockscreen)
        # Secure camera occlusion and DPM checks.
        self.assertIn("cameraGestureHelper", lockscreen)
        self.assertIn("KEYGUARD_DISABLE_SECURE_CAMERA", lockscreen)
        self.assertIn("deviceEntryInteractor.get().attemptDeviceEntry(", lockscreen)
        self.assertIn("enableInternalSwipeUp = false", lockscreen)

        # W-10/W-37: VibeControlsHost wires real SystemUI interactors without Oplus flashlight gate.
        controls = (VIBE_SYSUI_HOSTS / "VibeControlsHost.kt").read_text(encoding="utf-8")
        self.assertIn("airplaneModeInteractor", controls)
        self.assertIn("systemSettings", controls)
        self.assertIn("volumeDialogStateInteractor", controls)
        self.assertIn("volumeDialogController", controls)
        self.assertNotIn("config_flashlightOplusCompat", controls)

        # W-37: VibeUiConfig no longer registers redundant broadcast expand fallback.
        ui_config = (VIBE_SYSUI_HOSTS / "VibeUiConfig.kt").read_text(encoding="utf-8")
        self.assertNotIn("VibeControlsExpandReceiver", ui_config)

        global_actions = (VIBE_SYSUI_HOSTS / "VibeGlobalActionsHost.kt").read_text(encoding="utf-8")
        self.assertIn("STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN", global_actions)
        self.assertIn("lockNow(null)", global_actions)
        self.assertIn("createLaunchEmergencyDialerIntent(", global_actions)
        self.assertIn("VibePowerMenuLogic.shouldShowLockNow(", global_actions)
        # W-20: fail-safe logged catches on isSecure and profile lockdown.
        self.assertNotIn("runCatching { lockPatternUtils.isSecure(", global_actions)
        lockdown_body = global_actions.split("fun performLockdown()")[1].split(
            "fun launchEmergencyDialer"
        )[0]
        self.assertNotIn("runCatching", lockdown_body)
        self.assertIn("Failed to lock profile", global_actions)

        # W-20: VibeBouncerHost logs and fails closed on StrongAuth / SIM IPC errors.
        self.assertNotIn("runCatching { lockPatternUtils.getStrongAuthForUser(", bouncer)
        self.assertNotIn("runCatching {\n                                telephonyManager", bouncer)
        self.assertIn("STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN", bouncer)
        self.assertIn("Failed to supply SIM PIN", bouncer)
        self.assertIn("Failed to supply SIM PUK", bouncer)

        volume = (VIBE_SYSUI_HOSTS / "VibeVolumeDialogHost.kt").read_text(encoding="utf-8")
        self.assertIn("audioManager.disableSafeMediaVolume()", volume)
        self.assertIn("volumeDialogController.setStreamVolume(", volume)
        # W-20: real dismiss-timeout hold state replaces the 2 s delay() keep-alive loop.
        self.assertNotIn("delay(2_000L)", volume)
        self.assertIn("setDismissTimeoutHeld(", volume)
        vol_vis = (
            SYSUI_ROOT
            / "src/com/android/systemui/volume/dialog/domain/interactor/"
            "VolumeDialogVisibilityInteractor.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("fun setDismissTimeoutHeld(", vol_vis)

        # Zero Material imports in any VibeOS SystemUI glue file.
        for kt in sorted(VIBE_SYSUI_HOSTS.glob("*.kt")):
            src = kt.read_text(encoding="utf-8")
            self.assertNotIn(
                "androidx.compose.material",
                src,
                f"Material import forbidden in VibeOS host {kt.name}",
            )
            self.assertNotIn(
                "com.google.android.material",
                src,
                f"Material import forbidden in VibeOS host {kt.name}",
            )

    def test_launcher_removes_ledger_shows_status_bar_and_pulls_notifications(self) -> None:
        self.assertFalse((VIBEOS_ROOT / "ui/ledger").exists(), "ui/ledger must be removed")
        main_act = (LAUNCHER_DIR / "src/org/vibeos/launcher/MainActivity.kt").read_text(
            encoding="utf-8"
        )
        root_kt = (LAUNCHER_DIR / "src/org/vibeos/launcher/LauncherRoot.kt").read_text(
            encoding="utf-8"
        )
        manifest = (LAUNCHER_DIR / "AndroidManifest.xml").read_text(encoding="utf-8")
        bp = (LAUNCHER_DIR / "Android.bp").read_text(encoding="utf-8")
        self.assertNotIn("VibeLedgerLib", bp)
        self.assertNotIn("LedgerNotificationService", manifest)
        self.assertNotIn("LedgerCountProvider", manifest)
        self.assertNotIn("org.vibeos.ledger", main_act)
        self.assertNotIn("ledgerSheet", root_kt)
        self.assertIn("show(WindowInsetsCompat.Type.statusBars())", main_act)
        self.assertNotIn("hide(WindowInsetsCompat.Type.statusBars())", main_act)
        self.assertIn("expandNotificationsPanel()", main_act)
        self.assertIn("onExpandNotifications()", root_kt)

    def test_exported_patch_hygiene_and_vibe_mk_phase3_exclusions(self) -> None:
        self.assertTrue(PATCH_PATH.is_file(), f"Missing exported patch {PATCH_PATH}")
        patch_text = PATCH_PATH.read_text(encoding="utf-8")
        self.assertTrue(
            patch_text.startswith("From 0000000000000000000000000000000000000000"),
            "Patch must be exported with --zero-commit",
        )
        self.assertIn("From: VibeOS <vibeos@users.noreply.github.com>", patch_text)
        self.assertIn("config_vibeosVibeUiEnabled", patch_text)
        self.assertNotRegex(patch_text, r"(?i)Co-Authored-By:")

        code_lines = [
            line
            for line in VIBE_MK.read_text(encoding="utf-8").splitlines()
            if not line.lstrip().startswith("#")
        ]
        code = "\n".join(code_lines)
        for forbidden in (
            "VibeLedgerRoboApp",
            "VibeLedgerRoboTests",
            "VibeStatusLineRoboApp",
            "VibeStatusLineRoboTests",
            "VibeControlsRoboApp",
            "VibeControlsRoboTests",
            "VibeLockscreenRoboApp",
            "VibeLockscreenRoboTests",
            "VibeBouncerRoboApp",
            "VibeBouncerRoboTests",
            "VibeDialogsRoboApp",
            "VibeDialogsRoboTests",
        ):
            self.assertNotIn(
                forbidden,
                code,
                f"Host/test-only module {forbidden} must never appear in vibe.mk",
            )

    def test_owner_decisions_no_popups_no_toasts_no_dots(self) -> None:
        # 1. Heads-up (PEEK) calls and alarms only filter + SystemUI overlay.
        suppressors = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/interruption/"
            "CommonVisualInterruptionSuppressors.kt"
        ).read_text(encoding="utf-8")
        provider = (
            SYSUI_ROOT
            / "src/com/android/systemui/statusbar/notification/interruption/"
            "VisualInterruptionDecisionProviderImpl.kt"
        ).read_text(encoding="utf-8")
        sysui_default_cfg = (SYSUI_ROOT / "res/values/config.xml").read_text(encoding="utf-8")
        sysui_overlay_cfg = (
            VIBEOS_ROOT / "ui/overlays/systemui-res/res/values/config.xml"
        ).read_text(encoding="utf-8")

        self.assertIn("class PeekCallsAndAlarmsOnlySuppressor", suppressors)
        self.assertIn("R.bool.config_headsUpCallsAndAlarmsOnly", suppressors)
        self.assertIn("PeekCallsAndAlarmsOnlySuppressor(context)", provider)
        self.assertIn(
            '<bool name="config_headsUpCallsAndAlarmsOnly">false</bool>',
            sysui_default_cfg,
        )
        self.assertIn(
            '<bool name="config_headsUpCallsAndAlarmsOnly">true</bool>',
            sysui_overlay_cfg,
        )

        # 2. Toasts gated at NotificationManagerService.checkCanEnqueueToast + framework overlay.
        nms = (
            FW_ROOT
            / "services/core/java/com/android/server/notification/NotificationManagerService.java"
        ).read_text(encoding="utf-8")
        fw_default_cfg = (FW_ROOT / "core/res/res/values/config.xml").read_text(encoding="utf-8")
        fw_symbols = (FW_ROOT / "core/res/res/values/symbols.xml").read_text(encoding="utf-8")
        fw_overlay_cfg = (
            VIBEOS_ROOT / "ui/overlays/framework-res/res/values/config.xml"
        ).read_text(encoding="utf-8")

        self.assertIn("com.android.internal.R.bool.config_enableToasts", nms)
        self.assertIn("Suppressing toast from package ", nms)
        self.assertIn('<bool name="config_enableToasts">true</bool>', fw_default_cfg)
        self.assertIn('<java-symbol type="bool" name="config_enableToasts" />', fw_symbols)
        self.assertIn('<bool name="config_enableToasts">false</bool>', fw_overlay_cfg)

        # 3. Notification dots off by default in framework-res overlay.
        self.assertIn('<bool name="config_notificationBadging">false</bool>', fw_overlay_cfg)


if __name__ == "__main__":
    unittest.main()
