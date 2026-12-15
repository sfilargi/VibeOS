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

    def test_settings_xml_strings_and_controller_contract(self):
        face_xml = os.path.join(SETTINGS_DIR, "res/xml/security_settings_face.xml")
        root = ET.parse(face_xml).getroot()
        manage_cat = None
        for cat in root.findall("PreferenceCategory"):
            if cat.attrib.get(ANDROID_NS + "key") == "security_settings_face_manage_category":
                manage_cat = cat
                break
        self.assertIsNotNone(manage_cat)
        keys = [el.attrib.get(ANDROID_NS + "key") for el in list(manage_cat)]
        self.assertIn("face_screen_light", keys)
        self.assertIn("security_settings_face_require_attention", keys)
        # Matches stock order: face_screen_light (order 5) directly before eyes-open (order 6)
        self.assertLess(
            keys.index("face_screen_light"),
            keys.index("security_settings_face_require_attention"),
        )
        pref = manage_cat[keys.index("face_screen_light")]
        self.assertEqual(pref.attrib.get(ANDROID_NS + "defaultValue"), "false")
        self.assertIsNone(pref.attrib.get(ANDROID_NS + "summary"))
        self.assertEqual(
            pref.attrib.get(SETTINGS_NS + "controller"),
            "com.android.settings.biometrics.face.FaceSettingsFillLightPreferenceController",
        )

        strings_xml = os.path.join(SETTINGS_DIR, "res/values/strings.xml")
        strings_root = ET.parse(strings_xml).getroot()
        strings = {el.attrib["name"]: el.text for el in strings_root.findall("string")}
        self.assertEqual(
            strings.get("vibeos_face_fill_light_title"),
            "Brighten screen in dim light",
        )
        self.assertEqual(
            strings.get("vibeos_face_fill_light_keywords"),
            "brighten the screen,brighten screen,increase brightness in low light",
        )

        ctrl_path = os.path.join(
            SETTINGS_DIR,
            "src/com/android/settings/biometrics/face/"
            "FaceSettingsFillLightPreferenceController.java",
        )
        with open(ctrl_path, encoding="utf-8") as f:
            ctrl_txt = f.read()
        self.assertIn('SETTING_KEY = "oplus_customize_face_unlock_screen_fill_light"', ctrl_txt)
        self.assertIn('PROP_FACE_FILL_LIGHT = "ro.vibeos.face.fill_light"', ctrl_txt)

    def test_systemui_resources_and_rams_non_collision(self):
        res_xml = os.path.join(SYSUI_DIR, "res/values/vibeos_face_fill_light.xml")
        root = ET.parse(res_xml).getroot()
        strings = {el.attrib["name"]: el.text for el in root.findall("string")}
        dimens = {el.attrib["name"]: el.text for el in root.findall("dimen")}
        self.assertEqual(strings["vibeos_face_fill_light_title"], "Brightness Compensation")
        self.assertEqual(
            strings["vibeos_face_fill_light_content"],
            r"Brightening the screen for face recognition\u2026",
        )
        self.assertEqual(strings["vibeos_face_fill_light_button"], "Cancel")
        self.assertEqual(dimens["vibeos_face_fill_light_title_font_size"], "30dp")
        self.assertEqual(dimens["vibeos_face_fill_light_button_margin_top"], "520dp")
        self.assertEqual(dimens["vibeos_face_fill_light_button_udfps_offset"], "150dp")

        # Verify RamsOS SystemUI overlay does not collide with any vibeos_face_fill_light resource
        for dirpath, _, filenames in os.walk(RAMS_SYSUI_RES):
            for fn in filenames:
                if fn.endswith(".xml"):
                    with open(os.path.join(dirpath, fn), encoding="utf-8") as f:
                        self.assertNotIn("vibeos_face_fill_light", f.read())

    def test_hal_compat_ambient_lux_bridge(self):
        with open(FACE_SERVICE, encoding="utf-8") as f:
            fs_txt = f.read()
        with open(FACE_PROVIDER, encoding="utf-8") as f:
            fp_txt = f.read()
        self.assertIn("OPLUS_TX_SEND_FACE_CMD = 1002", fs_txt)
        self.assertIn("FaceProvider.isOplusHalCompatEnabled()", fs_txt)
        self.assertIn("OPLUS_CMD_AMBIENT_LUX = 0", fp_txt)
        self.assertIn("scheduleOplusAmbientLux", fp_txt)

    @unittest.skipUnless(
        os.path.exists(JAVAC) and os.path.exists(RUN),
        "needs the source tree's JDK",
    )
    def test_face_fill_light_policy_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)
