# SPDX-License-Identifier: Apache-2.0
"""Mock second-device (Pixel 11 Pro / grizzly) tests for parameterised VibeOS tools.

Verifies that vblobs (config, overlays, sepolicy, release, vendors), pixelmatch,
and tools/release/source-bundle.sh work cleanly for a non-OnePlus device defined
strictly by devices/<codename>/device.json.
"""

import importlib.util
import json
import os
import pathlib
import subprocess
import tempfile
import unittest

from vblobs import overlays, release, sepolicy, vendors
from vblobs.config import Device, load_device

VDIR = pathlib.Path(__file__).resolve().parents[3]
PIXELMATCH_PY = VDIR / "tools" / "pixelmatch" / "pixelmatch.py"
SOURCE_BUNDLE_SH = VDIR / "tools" / "release" / "source-bundle.sh"


def _mock_grizzly_json() -> dict:
    return {
        "codename": "grizzly",
        "oem": "google",
        "vendor_name": "Google",
        "name": "Pixel 11 Pro",
        "models": ["GRZ1"],
        "soc": "laguna",
        "arch": "arm64",
        "stock": {
            "source": "factory",
            "build": "CP4A.260605.001",
            "kernel_source_url": "https://android.googlesource.com/kernel/manifest",
        },
        "display": {
            "pixelmatch": {
                "size": [1280, 2856],
                "dpr": 3.0,
                "status_bar": [0, 0, 1280, 144],
                "nav_bar": [0, 2784, 1280, 2856],
            },
        },
        "overlays": {
            "sources": [
                ["product", "/overlay/PixelFrameworkRes.apk"],
                ["product", "/overlay/PixelWifiRes.apk"],
            ],
            "names": {
                "com.google.android.custom": "CustomRes",
            },
        },
        "release": {
            "stock_dynamic": ["vendor", "odm", "vendor_dlkm", "system_dlkm"],
            "stock_static": ["boot", "init_boot", "vendor_boot", "dtbo", "vbmeta_vendor"],
            "ours_dynamic": [],
            "dropped": [],
            "super_size": 12884901888,
            "super_group": "google_dynamic_partitions",
            "super_group_size": 12880707584,
            "vbmeta": {"chain": {"boot": 4}, "include": ["init_boot"]},
            "vbmeta_system": {"include": ["system", "system_ext", "product"]},
            "vintf": {
                "vendor_sku": "G1",
            },
        },
    }


def _load_pixelmatch_module():
    spec = importlib.util.spec_from_file_location("vibeos_pixelmatch_under_test", PIXELMATCH_PY)
    mod = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(mod)
    return mod


class TestMockGrizzlyTools(unittest.TestCase):
    def test_config_out_dir_uses_device_oem_and_codename(self):
        with tempfile.TemporaryDirectory() as tmp:
            dev = Device(_mock_grizzly_json(), tmp)
            self.assertTrue(dev.out_dir.endswith(os.path.join("vendor", "google", "grizzly")))
            self.assertNotIn("oneplus", dev.out_dir)

    def test_overlays_parameterised_for_grizzly(self):
        with tempfile.TemporaryDirectory() as tmp:
            dev = Device(_mock_grizzly_json(), tmp)
            self.assertEqual(overlays.overlay_prefix(dev), "VibeOSGrizzly")
            self.assertEqual(
                overlays.overlay_sources(dev),
                [
                    ("product", "/overlay/PixelFrameworkRes.apk"),
                    ("product", "/overlay/PixelWifiRes.apk"),
                ],
            )
            self.assertEqual(
                overlays.overlay_name_and_suffix(dev, "android"),
                ("VibeOSGrizzlyFrameworkRes", "FrameworkRes"),
            )
            self.assertEqual(
                overlays.overlay_name_and_suffix(dev, "com.google.android.custom"),
                ("VibeOSGrizzlyCustomRes", "CustomRes"),
            )

            res = {
                "android": {"bool/config_enableAutoPowerModes": {"": ("true", "product/overlay/PixelFrameworkRes.apk")}},
                "com.android.wifi.resources": {"bool/config_wifi5ghzSupport": {"": ("true", "product/overlay/PixelWifiRes.apk")}},
            }
            meta = {"android": None, "com.android.wifi.resources": "WifiCustomization"}
            accept = {
                "android:bool/config_enableAutoPowerModes",
                "com.android.wifi.resources:bool/config_wifi5ghzSupport",
            }
            mods = overlays.write(dev, res, meta, accept)
            self.assertEqual(mods, ["VibeOSGrizzlyFrameworkRes", "VibeOSGrizzlyWifiRes"])

            manifest = (pathlib.Path(tmp) / "overlay" / "VibeOSGrizzlyFrameworkRes" / "AndroidManifest.xml").read_text()
            self.assertIn('package="org.vibeos.overlay.grizzly.frameworkres"', manifest)
            self.assertNotIn("macan", manifest.lower())

            bp = (pathlib.Path(tmp) / "overlay" / "VibeOSGrizzlyWifiRes" / "Android.bp").read_text()
            self.assertIn('name: "VibeOSGrizzlyWifiRes"', bp)

    def test_sepolicy_vendor_paths_exclude_oplus_on_grizzly(self):
        with tempfile.TemporaryDirectory() as tmp:
            grizzly = Device(_mock_grizzly_json(), tmp)
            macan = load_device("macan")

            g_paths = sepolicy.vendor_paths_for_device(grizzly)
            m_paths = sepolicy.vendor_paths_for_device(macan)
            self.assertNotIn("/mnt/oplus", g_paths)
            self.assertIn("/mnt/vendor/", g_paths)
            self.assertIn("/mnt/oplus", m_paths)

            fc = "\n".join([
                "/dev/block/by-name/persist   u:object_r:vendor_block_device:s0",
                "/mnt/vendor/persist(/.*)?    u:object_r:vendor_file:s0",
                "/mnt/oplus/reserve(/.*)?     u:object_r:oem_reserve_file:s0",
            ])
            known = {"vendor_block_device", "vendor_file", "oem_reserve_file"}
            g_lines = sepolicy.file_contexts(fc, known, g_paths)
            m_lines = sepolicy.file_contexts(fc, known, m_paths)
            self.assertEqual(len(g_lines), 2)
            self.assertTrue(all("/mnt/oplus" not in l for l in g_lines))
            self.assertEqual(len(m_lines), 3)

    def test_release_and_vendors_clean_for_grizzly(self):
        with tempfile.TemporaryDirectory() as tmp:
            grizzly = Device(_mock_grizzly_json(), tmp)
            self.assertEqual(release.ours_dynamic(grizzly), [])
            self.assertIsNone(vendors.partition_builder(grizzly, "my_product"))
            self.assertIsNotNone(vendors.vendor_for_device(grizzly))
            self.assertIsNotNone(vendors.step_for_device(grizzly, "carrierconfig"))

            # Unknown OEM still yields no vendor plugin.
            unknown = Device({**_mock_grizzly_json(), "oem": "acme"}, tmp)
            self.assertIsNone(vendors.vendor_for_device(unknown))
            self.assertIsNone(vendors.step_for_device(unknown, "carrierconfig"))

            # Meanwhile macan discovers the moved oplus vendor plugin dynamically,
            # and dispatches carrierconfig to oplus rather than google.
            macan = load_device("macan")
            self.assertIsNotNone(vendors.partition_builder(macan, "my_product"))
            self.assertNotEqual(
                vendors.step_for_device(macan, "carrierconfig"),
                vendors.step_for_device(grizzly, "carrierconfig"),
            )
            self.assertIn("carrierconfig", vendors.all_steps())
            self.assertIn("displayconfig", vendors.all_steps())

    def test_pixelmatch_loads_grizzly_and_macan_profiles(self):
        pm = _load_pixelmatch_module()
        with tempfile.TemporaryDirectory() as tmp:
            dev_dir = pathlib.Path(tmp) / "grizzly"
            dev_dir.mkdir()
            (dev_dir / "device.json").write_text(json.dumps(_mock_grizzly_json()))

            gp = pm.load_device_profile("grizzly", devices_dir=pathlib.Path(tmp))
            self.assertEqual(gp["size"], (1280, 2856))
            self.assertEqual(gp["dpr"], 3.0)
            self.assertEqual(gp["status_bar"], (0, 0, 1280, 144))
            self.assertEqual(gp["nav_bar"], (0, 2784, 1280, 2856))

        mp = pm.load_device_profile("macan")
        self.assertEqual(mp["size"], (1272, 2800))
        self.assertEqual(mp["status_bar"], (0, 0, 1272, 141))
        self.assertEqual(mp["nav_bar"], (0, 2728, 1272, 2800))

    def test_source_bundle_readme_uses_device_json_for_grizzly(self):
        # Extract the exact device.json attribution snippet from source-bundle.sh and run it
        # against a mock grizzly device.json to verify zero OnePlus/CPH2771 leakage.
        script = SOURCE_BUNDLE_SH.read_text(encoding="utf-8")
        self.assertNotIn("OnePlus", script)
        self.assertNotIn("CPH2771", script)

        with tempfile.TemporaryDirectory() as tmp:
            src_root = pathlib.Path(tmp)
            dev_dir = src_root / "vendor" / "vibeos" / "devices" / "grizzly"
            dev_dir.mkdir(parents=True)
            (dev_dir / "device.json").write_text(json.dumps(_mock_grizzly_json()))

            start = script.index('  dev_json="/src/vendor/vibeos/devices/$dev/device.json"')
            end = script.index('} > "$w/$name/README.txt"')
            body = script[start:end].replace(
                'dev_json="/src/vendor/vibeos/devices/$dev/device.json"',
                'dev_json="$src/vendor/vibeos/devices/$dev/device.json"',
                1,
            )
            snippet = "set -euo pipefail\nsrc=" + repr(str(src_root)) + "\ndev=grizzly\n" + body
            r = subprocess.run(["bash", "-c", snippet], capture_output=True, text=True, check=True)
            self.assertIn("Google's", r.stdout)
            self.assertIn("CP4A.260605.001", r.stdout)
            self.assertIn("https://android.googlesource.com/kernel/manifest", r.stdout)
            self.assertNotIn("OnePlus", r.stdout)
            self.assertNotIn("CPH2771", r.stdout)


if __name__ == "__main__":
    unittest.main()
