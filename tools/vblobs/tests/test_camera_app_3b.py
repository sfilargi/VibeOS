# SPDX-License-Identifier: Apache-2.0
"""Host tests for the macan VibeOS Camera app (option 3b, CameraUnit SDK)."""
import os
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
MACAN = os.path.abspath(os.path.join(HERE, "../../../devices/macan"))
CAM3B = os.path.join(MACAN, "camera-app-3b")
SEPOL = os.path.join(MACAN, "sepolicy/local/private")
RUN_JAVA = os.path.join(CAM3B, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class MacanCameraApp3bTest(unittest.TestCase):
    def test_manifest_identity_permissions_and_intents(self):
        root = ET.parse(os.path.join(CAM3B, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.attrib["package"], "com.oplus.camera")

        perms = {
            e.attrib[ANDROID_NS + "name"]
            for e in root.findall("uses-permission")
        }
        self.assertIn("android.permission.CAMERA", perms)
        self.assertIn("android.permission.RECORD_AUDIO", perms)
        self.assertIn("com.oplus.permission.safe.CAMERA", perms)
        self.assertNotIn("android.permission.WAKE_LOCK", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        libs = {
            e.attrib[ANDROID_NS + "name"]: e.attrib.get(ANDROID_NS + "required", "true")
            for e in app.findall("uses-library")
        }
        # Must remain optional in manifest for host/non-SDK builds, even though runtime uses
        # only the stock CameraUnit SDK (zero Camera2 fallback).
        self.assertEqual(libs.get("com.oplus.camera.unit.sdk"), "false")

        actions = {
            a.attrib[ANDROID_NS + "name"]
            for act in app.findall("activity")
            for flt in act.findall("intent-filter")
            for a in flt.findall("action")
        }
        for required_action in (
            "android.intent.action.MAIN",
            "android.media.action.STILL_IMAGE_CAMERA",
            "android.media.action.STILL_IMAGE_CAMERA_SECURE",
            "android.media.action.VIDEO_CAMERA",
            "android.media.action.IMAGE_CAPTURE",
            "android.media.action.IMAGE_CAPTURE_SECURE",
            "android.media.action.VIDEO_CAPTURE",
        ):
            self.assertIn(required_action, actions)

        # Normal CameraActivity must NOT declare showWhenLocked; only SecureCameraActivity may.
        activities = {act.attrib[ANDROID_NS + "name"]: act for act in app.findall("activity")}
        cam_act = activities["org.vibeos.camera.CameraActivity"]
        sec_act = activities["org.vibeos.camera.SecureCameraActivity"]
        self.assertNotEqual(cam_act.attrib.get(ANDROID_NS + "showWhenLocked"), "true")
        self.assertEqual(sec_act.attrib.get(ANDROID_NS + "showWhenLocked"), "true")
        sec_actions = {
            a.attrib[ANDROID_NS + "name"]
            for flt in sec_act.findall("intent-filter")
            for a in flt.findall("action")
        }
        self.assertEqual(
            sec_actions,
            {
                "android.media.action.STILL_IMAGE_CAMERA_SECURE",
                "android.media.action.IMAGE_CAPTURE_SECURE",
            },
        )

    def test_sdk_optional_isolation_and_lifecycle_guards(self):
        # C-3: ExtCamCmdDispatcher must not reference IOplusCameraManager directly.
        with open(os.path.join(CAM3B, "src/org/vibeos/camera/ExtCamCmdDispatcher.java")) as f:
            disp = f.read()
        self.assertNotIn("IOplusCameraManager", disp)
        self.assertNotIn("OplusCameraManager.getInstance", disp)
        self.assertIn("ExtCamCmdCompatBridge.send", disp)

        # Release 22: zero fallback paths exist — PlainCamera2Engine and CaptureFallbackController
        # are deleted; app runs exclusively on CameraUnit SDK / APS with visible error surfacing
        # and CameraManager.AvailabilityCallback recovery.
        self.assertFalse(os.path.exists(os.path.join(CAM3B, "src/org/vibeos/camera/PlainCamera2Engine.java")))
        self.assertFalse(os.path.exists(os.path.join(CAM3B, "core/org/vibeos/camera/core/CaptureFallbackController.java")))

        # C-5 & R21/R22: OplusCameraUnitEngine reuses generation-bound preview callback, keeps
        # the process-scoped CameraUnitImpl singleton (no mCameraUnit.release(), no reflective
        # ContextHolder pre-seeding), removes all fallback triggers, and sets stock Qualcomm ZSL
        # + capture parameters.
        with open(os.path.join(CAM3B, "src/org/vibeos/camera/OplusCameraUnitEngine.java")) as f:
            eng = f.read()
        self.assertNotIn("mRepeatingRefreshNoopCallback", eng)
        self.assertIn("mActivePreviewCallback", eng)
        self.assertNotIn("mCameraUnit.release()", eng)
        self.assertNotIn("triggerFallbackLocked", eng)
        self.assertNotIn("PlainCamera2Engine", eng)
        self.assertNotIn("invokeStaticSetContext", eng)
        self.assertIn("CAPTURE_TIMEOUT_MS", eng)
        self.assertIn("CaptureRequest.CONTROL_ENABLE_ZSL", eng)
        self.assertIn("buildTakePictureParameters", eng)
        self.assertIn("KEY_VIDEO_EIS_RECORD_STATE", eng)
        self.assertIn("getSupportPreviewSize(SURFACE_TYPE_PREVIEW_IMAGE)", eng)
        self.assertIn("getSupportVideoSize(features)", eng)
        self.assertIn("CameraConfigHelper.getConfigValue", eng)
        self.assertIn("CameraAdapterUtils.initConfigData(mAppContext)", eng)
        self.assertIn("ShutterGatingController", eng)
        self.assertIn("mDevice.abortCaptures()", eng)
        self.assertIn("safeCloseHardwareBuffer", eng)
        self.assertNotIn("MACAN_SUPPORT_MASK", disp)
        self.assertNotIn("MACAN_SAT_MIN_ZOOM", eng)

        # C-11: HardwareBufferPresenter must not call awaitForever() on SF release callback thread.
        with open(os.path.join(CAM3B, "src/org/vibeos/camera/HardwareBufferPresenter.java")) as f:
            pres = f.read()
        self.assertNotIn("awaitForever", pres)
        self.assertIn("fence.await(", pres)

        # C-4, C-5, C-12 & R22: onNewIntent, keyguard dismissal, capture reset, service restart
        # recovery via CameraManager.AvailabilityCallback, and zero fallback references.
        with open(os.path.join(CAM3B, "src/org/vibeos/camera/CameraActivity.java")) as f:
            act = f.read()
        self.assertNotIn("CaptureFallbackController", act)
        self.assertNotIn("PlainCamera2Engine", act)
        self.assertNotIn("onSdkFallbackNeeded", act)
        self.assertNotIn("using macan defaults", act)
        self.assertNotIn("defaultMacanLensOptions", act)
        self.assertNotIn("detectPhysicalLenses", act)
        self.assertIn("onLensesDetected", act)
        self.assertIn("CameraServiceLifecycle", act)
        self.assertIn("AvailabilityCallback", act)
        self.assertIn("void onNewIntent(Intent", act)
        self.assertIn("requestDismissKeyguard", act)
        self.assertIn("mAutoRequestedPermissions", act)
        self.assertIn("RejectedExecutionException", act)
        self.assertIn("resetCaptureState()", act)
        self.assertIn("refreshStorageEstimateAsync()", act)
        self.assertIn("volatile Uri mExplicitOutputUri", act)
        self.assertIn("SCREEN_ON_IDLE_TIMEOUT_MS", act)
        self.assertIn("hasAudioPermission()", act)
        self.assertIn("EXTRA_USE_FRONT_CAMERA", act)
        self.assertIn("EXTRA_CAMERA_FACING", act)
        self.assertIn("onCaptureRejectedNotReady", act)

    def test_android_bp_replaces_camera2_and_does_not_bundle_stubs(self):
        with open(os.path.join(CAM3B, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('name: "VibeOSCamera"', bp)
        self.assertIn('overrides: ["Camera2"]', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn("enforce_uses_libs: false", bp)
        # Stubs must be compile-only (libs), never packaged in APK (static_libs).
        for static_match in re.finditer(r"static_libs:\s*\[([^\]]*)\]", bp, re.DOTALL):
            self.assertNotIn("VibeOSCameraUnitSdkStubs", static_match.group(1))
            self.assertNotIn("vibeos-oplus-camera-compat", static_match.group(1))

        # Rust ExtCamCmd rewrite invariants: Java ExtCamCmdProtocol removed, JNI lib wired via jni_libs.
        self.assertFalse(os.path.exists(
            os.path.join(CAM3B, "core/org/vibeos/camera/core/ExtCamCmdProtocol.java")))
        self.assertFalse(os.path.exists(
            os.path.join(CAM3B, "tests/src/org/vibeos/camera/core/ExtCamCmdProtocolTest.java")))
        self.assertIn("libvibeos_extcamcmd_jni", bp)
        self.assertIn("libvibeos_extcamcmd_core", bp)
        self.assertIn("libvibeos_extcamcmd_core_test", bp)

    def test_rams_compose_reskin_has_zero_material_and_uses_design_system(self):
        with open(os.path.join(CAM3B, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"RamsDesignSystem"', bp)
        self.assertIn('"VibeOSCameraUiLib"', bp)
        self.assertNotIn("com.google.android.material", bp)
        self.assertNotIn("androidx.appcompat", bp)

        with open(os.path.join(CAM3B, "res/values/themes.xml")) as f:
            themes = f.read()
        self.assertIn('parent="Theme.VibeOS"', themes)
        self.assertNotIn("Theme.RamsOS", themes)
        self.assertNotIn("Material", themes)

        with open(os.path.join(CAM3B, "camera-app-3b.mk")) as f:
            mk = f.read()
        self.assertNotIn("VibeOSCameraRoboApp", mk)
        self.assertNotIn("VibeOSCameraRoboTests", mk)

        for subdir in ("src", "ui", "core"):
            base = os.path.join(CAM3B, subdir)
            for dirpath, _, filenames in os.walk(base):
                for fn in filenames:
                    if fn.endswith((".java", ".kt")):
                        with open(os.path.join(dirpath, fn)) as f:
                            body = f.read()
                        self.assertNotIn("com.google.android.material", body, fn)
                        self.assertNotIn("androidx.compose.material", body, fn)
                        self.assertNotIn("androidx.appcompat", body, fn)
                        if subdir == "ui":
                            self.assertNotIn("org.vibeos.rams.design", body, fn)

        robo_run = os.path.join(CAM3B, "robotests/run.sh")
        self.assertTrue(os.path.isfile(robo_run))
        self.assertTrue(os.access(robo_run, os.X_OK))

    def test_default_permissions_match_requested_stock_grants(self):
        root = ET.parse(os.path.join(CAM3B, "vibeos-camera-default-permissions.xml")).getroot()
        exc = root.findall("exception")
        self.assertEqual([e.attrib["package"] for e in exc], ["com.oplus.camera"])
        perms = {p.attrib["name"]: p.attrib.get("fixed") for p in exc[0].findall("permission")}
        self.assertEqual(perms, {"android.permission.CAMERA": "false",
                                 "android.permission.RECORD_AUDIO": "false"})
        with open(os.path.join(CAM3B, "AndroidManifest.xml")) as f:
            manifest = f.read()
        for p in perms:
            self.assertIn('android:name="%s"' % p, manifest)
        with open(os.path.join(CAM3B, "camera-app-3b.mk")) as f:
            self.assertIn("vibeos-camera-default-permissions.xml", f.read())

    def test_sysconfig_and_seapp_contexts(self):
        root = ET.parse(os.path.join(CAM3B, "vibeos-camera-app-sysconfig.xml")).getroot()
        hidden = {e.attrib["package"] for e in root.findall("hidden-api-whitelisted-app")}
        self.assertEqual(hidden, {"com.oplus.camera"})

        with open(os.path.join(SEPOL, "seapp_contexts")) as f:
            seapp = f.read()
        self.assertIn(
            "user=_app seinfo=platform name=com.oplus.camera "
            "domain=opluscamera_app type=opluscamera_app_data_file",
            seapp,
        )

    def test_under_water_camera_status_not_driven(self):
        # Verified in stock OplusCamera (dl/b.java) that under_water_camera_status is only
        # written by under_water_mode, which is not shipped in this release.
        for subdir in ("src", "core"):
            base = os.path.join(CAM3B, subdir)
            for dirpath, _, filenames in os.walk(base):
                for fn in filenames:
                    if fn.endswith(".java"):
                        with open(os.path.join(dirpath, fn)) as f:
                            self.assertNotIn("under_water_camera_status", f.read(), fn)

    @unittest.skipUnless(
        os.path.exists(JAVAC) and os.path.exists(RUN_JAVA),
        "needs the source tree's JDK",
    )
    def test_core_junit(self):
        r = subprocess.run(["bash", RUN_JAVA], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)
        self.assertIn("test result: ok.", r.stdout)
        self.assertIn("0 failed", r.stdout)
