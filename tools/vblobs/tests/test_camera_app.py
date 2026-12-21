# SPDX-License-Identifier: Apache-2.0
"""Host verification tests for the shared VibeOS CameraX app (apps/Camera)."""
import os
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
CAM = os.path.abspath(os.path.join(HERE, "../../../apps/Camera"))
RUN_KOTLIN = os.path.join(CAM, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class SharedCameraAppTest(unittest.TestCase):
    def test_manifest_package_permissions_and_intents(self):
        root = ET.parse(os.path.join(CAM, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.attrib["package"], "org.vibeos.camera")

        perms = {
            e.attrib[ANDROID_NS + "name"]
            for e in root.findall("uses-permission")
        }
        self.assertIn("android.permission.CAMERA", perms)
        self.assertIn("android.permission.RECORD_AUDIO", perms)
        self.assertIn("android.permission.WRITE_SECURE_SETTINGS", perms)
        for p in perms:
            self.assertNotIn("oplus", p.lower())

        app = root.find("application")
        self.assertIsNotNone(app)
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

        activities = {act.attrib[ANDROID_NS + "name"]: act for act in app.findall("activity")}
        cam_act = activities["org.vibeos.camera.CameraActivity"]
        sec_act = activities["org.vibeos.camera.SecureCameraActivity"]
        self.assertNotEqual(cam_act.attrib.get(ANDROID_NS + "showWhenLocked"), "true")
        self.assertEqual(sec_act.attrib.get(ANDROID_NS + "showWhenLocked"), "true")

    def test_android_bp_uses_camerax_and_replaces_camera2(self):
        with open(os.path.join(CAM, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('name: "VibeOSCamera"', bp)
        self.assertIn('overrides: ["Camera2"]', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("product_specific: true", bp)
        for dep in (
            "androidx.camera_camera-core",
            "androidx.camera_camera-camera2",
            "androidx.camera_camera-lifecycle",
            "androidx.camera_camera-video",
            "androidx.camera_camera-extensions",
            "androidx.camera_camera-compose",
            "RamsDesignSystem",
            "VibeOSCameraUiLib",
        ):
            self.assertIn(f'"{dep}"', bp)
        self.assertNotIn("com.google.android.material", bp)
        self.assertNotIn("androidx.appcompat", bp)

    def test_zero_device_or_vendor_coupling_in_shared_camera(self):
        forbidden = re.compile(r"oplus|oneplus|oxygen|macan|cph2771", re.IGNORECASE)
        for subdir in ("core", "src", "ui", "res", "etc", "tests", "robotests"):
            base = os.path.join(CAM, subdir)
            for dirpath, _, filenames in os.walk(base):
                for fn in filenames:
                    if fn.endswith((".kt", ".java", ".xml", ".bp")):
                        path = os.path.join(dirpath, fn)
                        with open(path) as f:
                            body = f.read()
                        self.assertIsNone(
                            forbidden.search(body),
                            f"Shared apps/Camera file contains device/vendor reference: {path}",
                        )
                        self.assertNotIn("com.google.android.material", body, path)
                        self.assertNotIn("androidx.compose.material", body, path)
                        self.assertNotIn("androidx.appcompat", body, path)

    def test_default_permissions_match_org_vibeos_camera(self):
        root = ET.parse(
            os.path.join(CAM, "etc/vibeos-camera-default-permissions.xml")
        ).getroot()
        exc = root.findall("exception")
        self.assertEqual([e.attrib["package"] for e in exc], ["org.vibeos.camera"])
        perms = {p.attrib["name"]: p.attrib.get("fixed") for p in exc[0].findall("permission")}
        self.assertEqual(
            perms,
            {
                "android.permission.CAMERA": "false",
                "android.permission.RECORD_AUDIO": "false",
            },
        )

    def test_camera_robo_run_script_is_executable(self):
        robo_run = os.path.join(CAM, "robotests/run.sh")
        self.assertTrue(os.path.isfile(robo_run))
        self.assertTrue(os.access(robo_run, os.X_OK))

    @unittest.skipUnless(
        os.path.exists(JAVAC) and os.path.exists(RUN_KOTLIN),
        "needs the source tree's JDK",
    )
    def test_core_kotlin_junit(self):
        r = subprocess.run(["bash", RUN_KOTLIN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)
