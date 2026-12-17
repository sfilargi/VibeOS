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

    def test_surfaceflinger_virtual_display_privacy_flag_and_gating(self):
        sf_layer_state = os.path.join(
            TOP, "frameworks/native/libs/gui/include/gui/LayerState.h"
        )
        sf_header = os.path.join(
            TOP, "frameworks/native/services/surfaceflinger/SurfaceFlinger.h"
        )
        sc_java = os.path.join(
            TOP, "frameworks/base/core/java/android/view/SurfaceControl.java"
        )
        wm_ctrl = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/wm/"
            "OplusScreenshotPrivacyController.java",
        )
        with open(sf_layer_state) as f:
            self.assertIn("eLayerSkipVirtualDisplay = 0x20", f.read())
        with open(sf_header) as f:
            sf_h = f.read()
        self.assertIn("ro.vibeos.screenshot_alarm.enabled", sf_h)
        self.assertIn("isVirtualDisplayId(displayId)", sf_h)
        with open(sc_java) as f:
            self.assertIn("SKIP_VIRTUAL_DISPLAY = 0x00000020", f.read())
        with open(wm_ctrl) as f:
            ctrl = f.read()
        self.assertIn("setSkipVirtualDisplay", ctrl)
        self.assertNotIn("setSkipScreenshot", ctrl)
        # W-21: 3-finger no-pilfer allowlist is parsed dynamically from stock XML.
        self.assertIn("loadNoPilferPackages(", ctrl)
        det_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/wm/"
            "OplusThreeFingerGestureDetector.java",
        )
        with open(det_path) as f:
            det = f.read()
        self.assertNotIn("NO_PILFER_PACKAGES", det)
        self.assertNotIn("com.mugzone.malody", det)
        self.assertIn("/system_ext/etc/oplus/sys_input_gesture_package_list.xml", det)
        # W-19: OplusLongshotController logs all catch sites and aborts with StopReason.ERROR.
        ls_path = os.path.join(
            TOP,
            "frameworks/base/packages/SystemUI/src/com/android/systemui/screenshot/scroll/"
            "OplusLongshotController.kt",
        )
        with open(ls_path) as f:
            ls = f.read()
        self.assertNotIn("catch (_: Exception)", ls)
        self.assertNotIn("catch (_: RuntimeException)", ls)
        self.assertIn("StopReason.ERROR", ls)
