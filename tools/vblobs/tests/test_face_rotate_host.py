# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan Face Unlock (W6.20) and Smart Auto-Rotate (W6.23)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
FACE_ROTATE = os.path.join(TOP, "vendor/vibeos/devices/macan/face-rotate")
DEVICE_MK = os.path.join(TOP, "vendor/vibeos/devices/macan/device.mk")
CAM_TE = os.path.join(TOP, "vendor/vibeos/devices/macan/sepolicy/local/private/cameraserver.te")
RUN = os.path.join(FACE_ROTATE, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class FaceRotateContractTests(unittest.TestCase):
    def test_device_mk_includes_face_rotate(self):
        with open(DEVICE_MK, encoding="utf-8") as f:
            txt = f.read()
        self.assertIn("vendor/vibeos/devices/macan/face-rotate/face-rotate.mk", txt)

    def test_face_feature_xml(self):
        path = os.path.join(FACE_ROTATE, "vibeos-macan-face.xml")
        root = ET.parse(path).getroot()
        features = [el.attrib.get("name") for el in root.findall("feature")]
        self.assertEqual(features, ["android.hardware.biometrics.face"])

    def test_stock_sensor_orientation_config(self):
        path = os.path.join(FACE_ROTATE, "oplus_sys_sensor_config.xml")
        root = ET.parse(path).getroot()
        oel = root.find("OrientationEventListener")
        self.assertIsNotNone(oel)
        self.assertEqual(oel.findtext("version"), "20251024")
        self.assertEqual(oel.findtext("solution"), "0")
        self.assertEqual(oel.findtext("sample_rate"), "-1")
        self.assertEqual(oel.findtext("filter_param"), "0.8")
        self.assertEqual(oel.findtext("resample_delay"), "100")
        items = {
            el.attrib["app"]: el.attrib
            for el in oel.findall("solutions_override/item")
        }
        self.assertEqual(set(items.keys()), {"com.tencent.mm", "com.youku.phone"})
        for app in ("com.tencent.mm", "com.youku.phone"):
            self.assertEqual(items[app]["solution"], "1")
            self.assertEqual(items[app]["sample_rate"], "3")
            self.assertEqual(items[app]["filter_param"], "0.6")
            self.assertEqual(items[app]["resample_delay"], "100")

    def test_framework_overlay_values(self):
        path = os.path.join(FACE_ROTATE, "overlay/framework-res/res/values/config.xml")
        root = ET.parse(path).getroot()
        ints = {el.attrib["name"]: el.text for el in root.findall("integer")}
        bools = {el.attrib["name"]: el.text for el in root.findall("bool")}
        arrays = {
            el.attrib["name"]: [i.text for i in el.findall("item")]
            for el in root.findall("integer-array")
        }
        self.assertEqual(ints["config_faceMaxTemplatesPerUser"], "5")
        self.assertEqual(bools["config_faceAuthDismissesKeyguard"], "true")
        self.assertEqual(bools["config_faceAuthSupportsSelfIllumination"], "false")
        for key in (
            "config_face_acquire_vendor_enroll_ignorelist",
            "config_face_acquire_vendor_keyguard_ignorelist",
            "config_face_acquire_vendor_biometricprompt_ignorelist",
        ):
            self.assertEqual(arrays[key], ["1001", "1002", "1003"])

    def test_cameraserver_sepolicy_has_hal_face_callback(self):
        with open(CAM_TE, encoding="utf-8") as f:
            txt = f.read()
        self.assertIn("allow cameraserver hal_face_server:binder { call transfer };", txt)
        self.assertIn("allow cameraserver hal_face_server:fd use;", txt)

    def test_face_patches_do_not_elevate_strength(self):
        face_provider = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/biometrics/"
            "sensors/face/aidl/FaceProvider.java",
        )
        face_sensor = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/biometrics/"
            "sensors/face/aidl/Sensor.java",
        )
        with open(face_provider, encoding="utf-8") as f:
            fp_txt = f.read()
        with open(face_sensor, encoding="utf-8") as f:
            fs_txt = f.read()
        self.assertIn('PROP_OPLUS_HAL_COMPAT = "ro.vibeos.face.oplus_hal_compat"', fp_txt)
        self.assertNotIn("STRENGTH_STRONG", fs_txt)
        self.assertNotIn("STRENGTH_WEAK", fs_txt)

    def test_orientation_solution_removed_and_face_callback_hardened(self):
        # OplusOrientationSolution (patch 0026 + 0034 hunk) removed; standard AOSP OrientationEventListener used.
        self.assertFalse(
            os.path.exists(
                os.path.join(TOP, "frameworks/base/core/java/android/view/OplusOrientationSolution.java")
            )
        )
        oel_path = os.path.join(
            TOP, "frameworks/base/core/java/android/view/OrientationEventListener.java"
        )
        with open(oel_path, encoding="utf-8") as f:
            self.assertNotIn("OplusOrientationSolution", f.read())

        # Hardware IFace AidlResponseHandler callback fix from trimmed 0034 remains intact.
        handler_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/biometrics/"
            "sensors/face/aidl/AidlResponseHandler.java",
        )
        with open(handler_path, encoding="utf-8") as f:
            src = f.read()
        tx_block = src[src.index("public boolean onTransact("):]
        self.assertLess(
            tx_block.index("data.enforceInterface(ISessionCallback.DESCRIPTOR);"),
            tx_block.index("return super.onTransact(code, data, reply, flags);"),
        )
