# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan face-unlock screen fill light (face-filllight)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
TRACK_DIR = os.path.join(TOP, "vendor/vibeos/devices/macan/face-filllight")
DEVICE_MK = os.path.join(TOP, "vendor/vibeos/devices/macan/device.mk")
RAMS_SYSUI_RES = os.path.join(TOP, "vendor/vibeos/ui/overlays/systemui-res/res")
SYSUI_DIR = os.path.join(TOP, "frameworks/base/packages/SystemUI")
SETTINGS_DIR = os.path.join(TOP, "packages/apps/Settings")
FACE_SERVICE = os.path.join(
    TOP,
    "frameworks/base/services/core/java/com/android/server/biometrics/"
    "sensors/face/FaceService.java",
)
FACE_PROVIDER = os.path.join(
    TOP,
    "frameworks/base/services/core/java/com/android/server/biometrics/"
    "sensors/face/aidl/FaceProvider.java",
)
RUN = os.path.join(TRACK_DIR, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
SETTINGS_NS = "{http://schemas.android.com/apk/res-auto}"


class FaceFillLightContractTests(unittest.TestCase):
    def test_device_mk_and_track_mk_wiring(self):
        with open(DEVICE_MK, encoding="utf-8") as f:
            device_mk = f.read()
        self.assertIn(
            "vendor/vibeos/devices/macan/face-filllight/face-filllight.mk",
            device_mk,
        )
        with open(os.path.join(TRACK_DIR, "face-filllight.mk"), encoding="utf-8") as f:
            track_mk = f.read()
        self.assertIn("ro.vibeos.face.fill_light=true", track_mk)

    def test_settings_fill_light_removed(self):
        # OnePlus face fill light toggle (patch 0002) removed from shared Settings.
        face_xml = os.path.join(SETTINGS_DIR, "res/xml/security_settings_face.xml")
        root = ET.parse(face_xml).getroot()
        manage_cat = None
        for cat in root.findall("PreferenceCategory"):
            if cat.attrib.get(ANDROID_NS + "key") == "security_settings_face_manage_category":
                manage_cat = cat
                break
        self.assertIsNotNone(manage_cat)
        keys = [el.attrib.get(ANDROID_NS + "key") for el in list(manage_cat)]
        self.assertNotIn("face_screen_light", keys)
        self.assertIn("security_settings_face_require_attention", keys)

        ctrl_path = os.path.join(
            SETTINGS_DIR,
            "src/com/android/settings/biometrics/face/"
            "FaceSettingsFillLightPreferenceController.java",
        )
        self.assertFalse(os.path.exists(ctrl_path), ctrl_path)

    def test_systemui_fill_light_removed(self):
        # Face fill light (patches 0031/0043/0060 and 0034 hunks) removed from SystemUI.
        for rel in (
            "res/values/vibeos_face_fill_light.xml",
            "res/layout/vibeos_face_fill_light_view.xml",
            "res/drawable/vibeos_face_fill_light_icon.xml",
            "src/com/android/systemui/deviceentry/ui/filllight/FaceFillLightController.java",
            "src/com/android/systemui/deviceentry/ui/filllight/FaceFillLightPolicy.java",
            "src/com/android/systemui/deviceentry/ui/filllight/FaceFillLightView.java",
        ):
            self.assertFalse(os.path.exists(os.path.join(SYSUI_DIR, rel)), rel)

    def test_hal_compat_ambient_lux_bridge_removed_and_face_hal_kept(self):
        with open(FACE_SERVICE, encoding="utf-8") as f:
            fs_txt = f.read()
        with open(FACE_PROVIDER, encoding="utf-8") as f:
            fp_txt = f.read()
        self.assertNotIn("OPLUS_TX_SEND_FACE_CMD", fs_txt)
        self.assertNotIn("scheduleOplusAmbientLux", fs_txt)
        self.assertNotIn("OPLUS_CMD_AMBIENT_LUX", fp_txt)
        self.assertNotIn("scheduleOplusAmbientLux", fp_txt)
        # Hardware IFace HAL compat (0025 + trimmed 0034) remains intact.
        self.assertIn('PROP_OPLUS_HAL_COMPAT = "ro.vibeos.face.oplus_hal_compat"', fp_txt)
        self.assertIn("pushOplusEyesOpenIfChanged", fp_txt)
