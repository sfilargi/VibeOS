# SPDX-License-Identifier: Apache-2.0
"""Host regression tests for Release 14 fix14-fw framework, SystemUI, and SE fixes."""

from __future__ import annotations

import os
import pathlib
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
MACAN_DIR = VIBEOS_ROOT / "devices" / "macan"


def _read(rel: str) -> str:
    return (TREE_ROOT / rel).read_text(encoding="utf-8")


class Fix14FwRegressionTest(unittest.TestCase):
    def test_a9_audio_service_zero_oplus_policies_and_device_ringer_mode(self) -> None:
        # Audio/volume policies (patches 0007/0016) removed from frameworks/base;
        # macan ringer_mode HAL parameter forwarding lives in devices/macan/audio.
        src = _read("frameworks/base/services/core/java/com/android/server/audio/AudioService.java")
        self.assertNotIn("multi_sounds_play", src)
        self.assertNotIn("macan_volume_tables", src)
        self.assertNotIn("stepless_volume", src)
        self.assertNotIn("oplus_customize_default_volume_type", src)
        focus = _read("frameworks/base/services/core/java/com/android/server/audio/MediaFocusControl.java")
        self.assertNotIn("mMultiSoundsPlay", focus)
        audio_ctrl = _read("vendor/vibeos/devices/macan/audio/src/org/vibeos/macan/audio/AudioController.java")
        self.assertIn("INTERNAL_RINGER_MODE_CHANGED_ACTION", audio_ctrl)
        self.assertIn("AudioParamsPolicy.ringerModeParam(", audio_ctrl)

    def test_a3_a11_b7_fingerprint_session_arm_and_safe_parcel_reads(self) -> None:
        provider = _read(
            "frameworks/base/services/core/java/com/android/server/biometrics/sensors/fingerprint/aidl/FingerprintProvider.java"
        )
        sensor = _read(
            "frameworks/base/services/core/java/com/android/server/biometrics/sensors/fingerprint/aidl/Sensor.java"
        )
        handler = _read(
            "frameworks/base/services/core/java/com/android/server/biometrics/sensors/fingerprint/aidl/AidlResponseHandler.java"
        )
        self.assertIn("void onOplusSessionStarted()", provider)
        self.assertIn("mProvider.onOplusSessionStarted();", sensor)
        self.assertNotIn("ServiceManager.getService(", provider)
        self.assertIn("ServiceManager.checkService(", provider)
        self.assertIn("data.createByteArray()", handler)
        self.assertIn("data.createIntArray()", handler)
        self.assertIn("data.createStringArray()", handler)
        self.assertNotIn("readByteArray(new byte[", handler)
        self.assertNotIn("readIntArray(new int[", handler)
        self.assertNotIn("readStringArray(new String[", handler)

    def test_a12_b5_phone_window_manager_zero_oplus_volume_camera(self) -> None:
        # Volume-key camera launch (patches 0013/0018) removed; AOSP double-press power handles it.
        src = _read("frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java")
        self.assertNotIn("SETTING_VOLUME_KEY_QUICK_LAUNCH", src)
        self.assertNotIn("mVolumeKeyCameraWakeLock", src)
        self.assertNotIn("handleVolumeKeyQuickLaunchCamera", src)
        cfg = _read("frameworks/base/core/res/res/values/config.xml")
        self.assertNotIn("config_volumeKeyQuickLaunchCameraEnabled", cfg)

    def test_a4_b4_a13_b9_macan_sensors_plugin_and_zero_oplus_in_sensorservice(self) -> None:
        # SensorService in frameworks/native must contain no Oplus virtual sensor code;
        # macan's light & ambient colour calibration lives in devices/macan/sensors/.
        ss_dir = TREE_ROOT / "frameworks" / "native" / "services" / "sensorservice"
        self.assertFalse((ss_dir / "OplusFusionLightSensor.cpp").exists())
        self.assertFalse((ss_dir / "OplusFusionLightMath.cpp").exists())
        self.assertFalse((ss_dir / "OplusFusionRgbSensor.cpp").exists())
        ss_cpp = _read("frameworks/native/services/sensorservice/SensorService.cpp")
        self.assertNotIn("OplusFusion", ss_cpp)

        plugin_cpp = _read(
            "vendor/vibeos/devices/macan/sensors/src/MacanSensorPlugin.cpp"
        )
        act_idx = plugin_cpp.index("int32_t MacanSensorPlugin::activate(")
        self.assertNotIn(".join()", plugin_cpp[act_idx:])
        self.assertIn("mCwbWakeRequested", plugin_cpp)
        self.assertIn("isDisplayStateCwbAllowed(", plugin_cpp)

        binder_cpp = _read(
            "vendor/vibeos/devices/macan/sensors/src/BinderCwbAndCalClient.cpp"
        )
        self.assertIn("registerForNotifications(", binder_cpp)
        self.assertIn("unregisterForNotifications(", binder_cpp)

    def test_a5_a6_a14_c10_secure_element_unmodified_aosp(self) -> None:
        # OplusSeCompat patches (SecureElement/0001..0003) removed in favour of unmodified AOSP SecureElement.
        compat_path = TREE_ROOT / "packages/apps/SecureElement/src/com/android/se/OplusSeCompat.java"
        self.assertFalse(compat_path.exists())
        service = _read("packages/apps/SecureElement/src/com/android/se/SecureElementService.java")
        terminal = _read("packages/apps/SecureElement/src/com/android/se/Terminal.java")
        self.assertNotIn("OplusSeCompat", service)
        self.assertNotIn("OplusSeCompat", terminal)

    def test_known_system_packages_match_shipped_vibeos_packages(self) -> None:
        ksp = _read("frameworks/base/core/java/android/ext/KnownSystemPackages.java")
        self.assertIn('launcher = "org.vibeos.launcher";', ksp)
        self.assertIn('setupWizard = "org.vibeos.setup";', ksp)
        self.assertNotIn("com.android.launcher3", ksp)
        self.assertNotIn("app.grapheneos.setupwizard", ksp)

    def test_a10_b6_and_torch_heat_systemui_gating_and_macan_overlay(self) -> None:
        sysui_cfg = _read("frameworks/base/packages/SystemUI/res/values/config.xml")
        self.assertIn('<bool name="config_flashlightOplusCompat">false</bool>', sysui_cfg)

        repo = _read(
            "frameworks/base/packages/SystemUI/src/com/android/systemui/flashlight/data/repository/FlashlightRepository.kt"
        )
        mapper = _read(
            "frameworks/base/packages/SystemUI/src/com/android/systemui/qs/tiles/impl/flashlight/ui/mapper/FlashlightTileMapper.kt"
        )
        interactor = _read(
            "frameworks/base/packages/SystemUI/src/com/android/systemui/qs/tiles/impl/flashlight/domain/interactor/FlashlightTileUserActionInteractor.kt"
        )
        self.assertIn("config_flashlightOplusCompat", repo)
        self.assertIn("config_flashlightOplusCompat", mapper)
        self.assertIn("config_flashlightOplusCompat", interactor)
        self.assertIn("SETTING_FLASHLIGHT_HIDE_ICON", repo)
        self.assertIn("UserHandle.USER_SYSTEM", repo)
        self.assertIn("FlashlightModel.Unavailable.Temporarily.HighTemperature", repo)
        self.assertIn("userSecureSettings.getIntForUser(", repo)
        self.assertIn("userSecureSettings.putIntForUser(", repo)

        overlay_cfg = MACAN_DIR / "flashlight" / "overlay" / "systemui-res" / "res" / "values" / "config.xml"
        root = ET.parse(overlay_cfg).getroot()
        bools = {el.attrib["name"]: el.text for el in root.findall("bool")}
        self.assertEqual(bools.get("config_flashlightOplusCompat"), "true")

        device_mk = (MACAN_DIR / "device.mk").read_text(encoding="utf-8")
        self.assertIn("vendor/vibeos/devices/macan/flashlight/flashlight.mk", device_mk)


if __name__ == "__main__":
    unittest.main()
