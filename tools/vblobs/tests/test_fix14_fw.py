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
    def test_a1_vibration_effect_segment_no_beating_fallthrough(self) -> None:
        src = _read("frameworks/base/core/java/android/os/vibrator/VibrationEffectSegment.java")
        idx_oplus = src.index("case PARCEL_TOKEN_OPLUS_PREBAKED:")
        idx_pwle = src.index("case PARCEL_TOKEN_PWLE:")
        idx_beating = src.index("case PARCEL_TOKEN_BEATING:")
        idx_default = src.index("default:")
        self.assertLess(idx_oplus, idx_pwle)
        self.assertLess(idx_beating, idx_default)
        between = src[idx_beating:idx_default]
        self.assertNotIn("PARCEL_TOKEN_OPLUS_PREBAKED", between)

    def test_a2_b1_linearmotor_service_privileges_and_tokens(self) -> None:
        src = _read(
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusLinearmotorService.java"
        )
        self.assertIn('enforceSystemUid("vibrateEffect")', src)
        self.assertIn('enforceSystemUid("cancelPreview")', src)
        self.assertIn('enforceSystemUid("getSupportFeatures")', src)
        self.assertIn("vibrateEffect requires non-null token", src)
        self.assertIn("cancelPreview requires non-null token", src)
        self.assertIn("mService.isCurrentSessionOwnedBy(callingUid)", src)
        self.assertIn("UserHandle.getAppId(uid)", src)
        self.assertNotIn("(token != null) ? token : this", src)

    def test_a7_b12_haptics_controller_repeat_index_and_user_switch(self) -> None:
        src = _read(
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusHapticsController.java"
        )
        self.assertIn("int mappedRepeatIndex = -1;", src)
        self.assertIn("if (i == srcRepeatIndex)", src)
        self.assertIn("return new VibrationEffect.Composed(out, mappedRepeatIndex);", src)
        self.assertIn("Intent.ACTION_USER_SWITCHED", src)

    def test_a8_vibrator_hal_non_blocking_connect(self) -> None:
        src = _read(
            "frameworks/base/services/core/java/com/android/server/vibrator/OplusVibratorHal.java"
        )
        self.assertNotIn("waitForDeclaredService", src)
        self.assertIn("ServiceManager.checkService(IVIBRATOR_INSTANCE)", src)

    def test_a9_audio_service_multi_sounds_dedup(self) -> None:
        src = _read("frameworks/base/services/core/java/com/android/server/audio/AudioService.java")
        self.assertIn("private void updateMultiSoundsPlay(boolean force)", src)
        self.assertIn("if (!force && enabled == mMultiSoundsPlayEnabled)", src)
        self.assertIn("updateMultiSoundsPlay(/* force= */ true)", src)
        self.assertIn("updateMultiSoundsPlay(/* force= */ false)", src)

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

    def test_a12_b5_phone_window_manager_volume_camera_proximity_and_wakelock(self) -> None:
        src = _read("frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java")
        self.assertIn("mVolumeKeyCameraWakeLock.setReferenceCounted(false);", src)
        unreg_idx = src.index("private void unregisterVolumeCameraProximity()")
        launch_idx = src.index("private void launchVolumeKeyCamera()")
        self.assertIn("mVolumeCameraProximityNear = false;", src[unreg_idx:launch_idx])
        self.assertIn("mVolumeKeyCameraWakeLock.acquire(VOLUME_CAMERA_PROXIMITY_DELAY_MS + 200L);", src)

    def test_a4_b4_a13_b9_fusion_light_sensor_and_backoff_math(self) -> None:
        cpp = _read("frameworks/native/services/sensorservice/OplusFusionLightSensor.cpp")
        act_idx = cpp.index("status_t OplusFusionLightSensor::activate(")
        self.assertNotIn(".join()", cpp[act_idx:])
        self.assertIn("mCwbWakeRequested", cpp)
        self.assertIn("isDisplayStateCwbAllowed(", cpp)
        self.assertIn("registerForNotifications(", cpp)
        self.assertIn("unregisterForNotifications(", cpp)
        self.assertNotIn("computeCwbPollDelayMs(", cpp)
        self.assertNotIn("kMaxDeviceCalRetries", cpp)

        # Compile and run a C++ host unit test for display-state CWB gating & RGB mode routing.
        cxx = shutil.which("g++")
        if not cxx:
            clangs = sorted((TREE_ROOT / "prebuilts" / "clang" / "host" / "linux-x86").glob("clang-r*/bin/clang++"))
            self.assertTrue(clangs, "No C++ host compiler found")
            cxx = str(clangs[-1])

        ss_dir = TREE_ROOT / "frameworks" / "native" / "services" / "sensorservice"
        test_src = r"""
#include <cassert>
#include "OplusFusionLightMath.h"

int main() {
    using android::fusionRgbNeedsCwbPath;
    using android::isDisplayStateCwbAllowed;
    assert(isDisplayStateCwbAllowed(android::kDisplayStateOn));
    assert(isDisplayStateCwbAllowed(android::kDisplayStateVr));
    assert(!isDisplayStateCwbAllowed(android::kDisplayStateOff));
    assert(!isDisplayStateCwbAllowed(android::kDisplayStateDoze));
    assert(!isDisplayStateCwbAllowed(android::kDisplayStateDozeSuspend));
    assert(!fusionRgbNeedsCwbPath(0, 1));
    assert(fusionRgbNeedsCwbPath(0, android::kHighPwmCctAlgoFusion));
    assert(fusionRgbNeedsCwbPath(1, 0));
    assert(fusionRgbNeedsCwbPath(2, 1));
    return 0;
}
"""
        with tempfile.TemporaryDirectory() as tmp:
            src_path = pathlib.Path(tmp) / "fusion_gate_test.cpp"
            bin_path = pathlib.Path(tmp) / "fusion_gate_test"
            src_path.write_text(test_src, encoding="utf-8")
            subprocess.run(
                [
                    cxx,
                    "-std=c++17",
                    "-Wall",
                    "-Wextra",
                    "-Werror",
                    f"-I{ss_dir}",
                    str(ss_dir / "OplusFusionLightMath.cpp"),
                    str(src_path),
                    "-o",
                    str(bin_path),
                    "-lm",
                ],
                check=True,
            )
            subprocess.run([str(bin_path)], check=True)

    def test_a5_a6_a14_c10_secure_element_fixes(self) -> None:
        manifest = _read("packages/apps/SecureElement/AndroidManifest.xml")
        compat = _read("packages/apps/SecureElement/src/com/android/se/OplusSeCompat.java")
        service = _read("packages/apps/SecureElement/src/com/android/se/SecureElementService.java")
        terminal = _read("packages/apps/SecureElement/src/com/android/se/Terminal.java")

        self.assertIn("android.permission.WRITE_SECURE_SETTINGS", manifest)
        self.assertIn("public static boolean isReaderAllowed(PackageManager pm,", compat)
        self.assertIn("public static String[] filterReaders(PackageManager pm,", compat)
        self.assertIn("public static boolean isEsimUpgradeSystemApp(PackageManager pm,", compat)
        self.assertIn("public static boolean checkNfceeAccess(PackageManager pm,", compat)
        self.assertIn("OplusSeCompat.isReaderAllowed(", service)
        self.assertNotIn("OplusSeCompat.queryEseCplcAsync(terminal);", service)
        self.assertIn("OplusSeCompat.queryEseCplcAsync(this);", terminal)

        # Ensure isEsimUpgradeSystemApp runs after isRestrictedAid in UICC guard.
        setup_idx = terminal.index("private ChannelAccess setUpChannelAccess(")
        setup_body = terminal[setup_idx:]
        self.assertLess(
            setup_body.index("IccUtils.isRestrictedAid(aid)"),
            setup_body.index("OplusSeCompat.isEsimUpgradeSystemApp("),
        )
        # Ensure checkNfceeAccess fallback requires ESE_TERMINAL and isNoRuleFound().
        catch_idx = setup_body.index("OplusSeCompat.checkNfceeAccess(")
        catch_ctx = setup_body[catch_idx - 250 : catch_idx + 120]
        self.assertIn("SecureElementService.ESE_TERMINAL", catch_ctx)
        self.assertIn("mAccessControlEnforcer.isNoRuleFound()", catch_ctx)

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
