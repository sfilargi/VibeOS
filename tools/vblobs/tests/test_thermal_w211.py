# SPDX-License-Identifier: Apache-2.0
"""Host regression tests for macan thermal-w211 (IOplusThermalService & broadcasts)."""

from __future__ import annotations

import pathlib
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
MACAN_DIR = VIBEOS_ROOT / "devices" / "macan"
THERMAL_DIR = MACAN_DIR / "thermal-w211"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class ThermalW211Test(unittest.TestCase):
    def test_framework_extension_contract_and_gating(self) -> None:
        src = (
            TREE_ROOT
            / "frameworks/base/services/core/java/com/android/server/power/thermal/"
              "ThermalManagerService.java"
        ).read_text(encoding="utf-8")

        # Gated off by default on non-macan devices.
        self.assertIn(
            'SystemProperties.getBoolean(PROP_OPLUS_THERMAL_EXTENSION, false)', src
        )
        self.assertIn('"ro.vibeos.thermal.oplus_extension"', src)
        self.assertIn("mService.setExtension(mOplusThermalExt)", src)

        # Exact stock binder descriptor, sensor name, and transaction codes.
        self.assertIn('"android.os.IOplusThermalService"', src)
        self.assertIn('"shell_skin"', src)
        self.assertIn("OPLUS_TX_UPDATE_SKIN_STATUS = IBinder.FIRST_CALL_TRANSACTION", src)
        self.assertIn("OPLUS_TX_UPDATE_SKIN_STATUS_NATIVE = 10001", src)

        # Caller UID enforcement (horae runs as system / uid 1000).
        self.assertIn("Binder.getCallingUid() != Process.SYSTEM_UID", src)

        # Clamping horae's status=-1 (< gear 4) to THROTTLING_NONE and guarding > SHUTDOWN.
        self.assertIn("status > Temperature.THROTTLING_SHUTDOWN", src)
        self.assertIn("Math.max(status, Temperature.THROTTLING_NONE)", src)

        # Multi-skin-sensor precedence so sys-therm-0 never clobbers shell_skin.
        self.assertIn("getHighestStatusSkinTemperatureLocked()", src)

    def test_thermal_permissions_manifest(self) -> None:
        manifest = THERMAL_DIR / "permissions" / "AndroidManifest.xml"
        root = ET.parse(manifest).getroot()
        perms = {
            el.attrib[ANDROID_NS + "name"]: el.attrib[ANDROID_NS + "protectionLevel"]
            for el in root.findall("permission")
        }
        self.assertEqual(
            perms,
            {"oplus.permission.OPLUS_COMPONENT_SAFE": "signature"},
        )

    def test_charging_manifest_declares_thermal_protected_broadcasts(self) -> None:
        manifest = MACAN_DIR / "charging" / "AndroidManifest.xml"
        root = ET.parse(manifest).getroot()
        protected = {
            el.attrib[ANDROID_NS + "name"]
            for el in root.findall("protected-broadcast")
        }
        self.assertTrue(
            {
                "oplus.intent.action.THERMAL_LEVEL_CHANGE",
                "oplus.intent.action.THERMAL_THROTTLING_PW",
            }.issubset(protected),
            f"missing protected thermal broadcasts: {protected}",
        )

    def test_device_mk_and_thermal_mk_wiring(self) -> None:
        thermal_mk = (THERMAL_DIR / "thermal-w211.mk").read_text(encoding="utf-8")
        self.assertIn("PRODUCT_PACKAGES += VibeOSOplusThermalPermissions", thermal_mk)
        self.assertIn("ro.vibeos.thermal.oplus_extension=true", thermal_mk)

        device_mk = (MACAN_DIR / "device.mk").read_text(encoding="utf-8")
        self.assertIn("vendor/vibeos/devices/macan/thermal-w211/thermal-w211.mk", device_mk)

    def test_horae_sepolicy_permits_thermal_extension(self) -> None:
        horae_te = (
            MACAN_DIR / "sepolicy" / "local" / "private" / "horae.te"
        ).read_text(encoding="utf-8")
        self.assertIn("thermal_service", horae_te)
        self.assertIn("binder_call(horae, system_server)", horae_te)
        self.assertIn("binder_call(system_server, horae)", horae_te)


if __name__ == "__main__":
    unittest.main()
