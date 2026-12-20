# SPDX-License-Identifier: Apache-2.0
"""Runs screenshot-alarm Java host tests and verifies manifest/SELinux/gating contracts."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
TRACK = os.path.join(TOP, "vendor/vibeos/devices/macan/screenshot-alarm")
RUN = os.path.join(TRACK, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class ScreenshotAlarmHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC), "tree JDK not present")
    def test_java_unit_tests(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_wiring_and_direct_boot(self):
        root = ET.parse(os.path.join(TRACK, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.get("package"), "org.vibeos.macan.screenshotalarm")
        self.assertEqual(root.get(ANDROID_NS + "sharedUserId"), "android.uid.system")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.get(ANDROID_NS + "persistent"), "true")
        self.assertEqual(app.get(ANDROID_NS + "directBootAware"), "true")

        activities = {a.get(ANDROID_NS + "name"): a for a in app.findall("activity")}
        self.assertIn(".ScreenshotSettingsActivity", activities)
        self.assertIn(".PowerOffAlarmSettingsActivity", activities)
        self.assertNotIn(".AlarmBootConfirmActivity", activities)

        ss_actions = {
            el.get(ANDROID_NS + "name")
            for el in activities[".ScreenshotSettingsActivity"].findall("intent-filter/action")
        }
        self.assertIn("com.android.settings.action.IA_SETTINGS", ss_actions)
        self.assertIn("oplus.intent.action.SCREENSHOT_SETTINGS", ss_actions)

        rx = app.find("receiver")
        self.assertIsNotNone(rx)
        self.assertEqual(rx.get(ANDROID_NS + "directBootAware"), "true")
        rx_actions = {
            el.get(ANDROID_NS + "name")
            for el in rx.findall("intent-filter/action")
        }
        self.assertIn("android.intent.action.LOCKED_BOOT_COMPLETED", rx_actions)
        self.assertIn("android.app.action.NEXT_ALARM_CLOCK_CHANGED", rx_actions)
        self.assertIn("android.intent.action.ACTION_SHUTDOWN", rx_actions)

    def test_system_user_guard_and_hal_contract(self):
        with open(os.path.join(
                TRACK, "src/org/vibeos/macan/screenshotalarm/ScreenshotAlarmApp.java")) as f:
            self.assertIn("UserHandle.USER_SYSTEM", f.read())

        with open(os.path.join(
                TRACK, "src/org/vibeos/macan/screenshotalarm/PowerOffAlarmHal.java")) as f:
            hal = f.read()
        self.assertIn("vendor.qti.hardware.alarm.IAlarm", hal)
        self.assertIn("98d3fdcc5eae476e36d9932240c2f3c4fc6fc22f", hal)

        with open(os.path.join(TRACK, "screenshot-alarm.mk")) as f:
            mk = f.read()
        self.assertIn("ro.vibeos.screenshot_alarm.enabled=true", mk)
        self.assertIn("VibeOSMacanScreenshotAlarm", mk)

    def test_surfaceflinger_and_framework_oplus_screenshot_privacy_removed(self):
        # OxygenOS 3-finger screenshot, Longshot, and SKIP_VIRTUAL_DISPLAY privacy
        # patches (frameworks/base row 80 + frameworks/native/0004..0005) removed in
        # favour of unmodified AOSP ScreenshotController / ScrollCapture / ScreenRecord.
        for deleted in (
            "frameworks/base/services/core/java/com/android/server/wm/OplusScreenshotPrivacyController.java",
            "frameworks/base/services/core/java/com/android/server/wm/OplusScreenRecordPrivacyPolicy.java",
            "frameworks/base/services/core/java/com/android/server/wm/OplusThreeFingerGestureDetector.java",
            "frameworks/base/packages/SystemUI/src/com/android/systemui/screenshot/scroll/OplusLongshotController.kt",
            "frameworks/base/packages/SystemUI/src/com/android/systemui/screenshot/scroll/OplusLongshotPolicy.java",
            "frameworks/base/packages/SystemUI/src/com/android/systemui/screenshot/scroll/OplusLongshotStitcher.java",
            "frameworks/base/packages/SystemUI/src/com/android/systemui/screenshot/scroll/OplusTiledSlicesDrawable.java",
        ):
            self.assertFalse(os.path.exists(os.path.join(TOP, deleted)), deleted)

        for rel, token in (
            ("frameworks/native/libs/gui/include/gui/LayerState.h", "eLayerSkipVirtualDisplay"),
            ("frameworks/native/services/surfaceflinger/SurfaceFlinger.h", "ro.vibeos.screenshot_alarm.enabled"),
            ("frameworks/base/core/java/android/view/SurfaceControl.java", "SKIP_VIRTUAL_DISPLAY"),
        ):
            with open(os.path.join(TOP, rel), encoding="utf-8") as f:
                self.assertNotIn(token, f.read(), rel)
