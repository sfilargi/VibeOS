"""Host verification for Phase 1 RamsOS product wiring (P1.6)."""

import pathlib
import re
import unittest
import xml.etree.ElementTree as ET


REPO = pathlib.Path(__file__).resolve().parents[3]
UI_DIR = REPO / "ui"
RAMS_MK = UI_DIR / "rams.mk"
CONFIG_DIR = UI_DIR / "config"
SYSCONFIG_BP = CONFIG_DIR / "Android.bp"
SYSCONFIG_XML = CONFIG_DIR / "sysconfig-vibeos-rams.xml"
UI_README = UI_DIR / "README.md"
MACAN_DEVICE_MK = REPO / "devices" / "macan" / "device.mk"


class RamsProductWiringTests(unittest.TestCase):
    def test_rams_mk_sets_property_and_phase1_packages(self):
        text = RAMS_MK.read_text(encoding="utf-8")
        self.assertIn("ro.vibeos.ui.rams=true", text)
        for pkg in (
            "VibeOSRamsFrameworkRes",
            "VibeOSRamsSystemUIRes",
            "VibeOSRamsSettingsProviderRes",
            "sysconfig-vibeos-rams.xml",
        ):
            self.assertRegex(
                text,
                rf"(?m)^\s*{re.escape(pkg)}\s*\\?$",
                f"Expected {pkg} in PRODUCT_PACKAGES of rams.mk",
            )

    def test_rams_mk_excludes_host_and_test_only_modules(self):
        # Strip comment lines before checking PRODUCT_PACKAGES tokens.
        code_lines = [
            line for line in RAMS_MK.read_text(encoding="utf-8").splitlines()
            if not line.lstrip().startswith("#")
        ]
        code = "\n".join(code_lines)
        for forbidden in (
            "RamsDesignSystemRoboTests",
            "RamsStorybookCatalog",
            "RamsScreenshotRuleLib",
            "RamsScreenshotStubApp",
            "RamsDesignControlsRoboTests",
        ):
            self.assertNotIn(
                forbidden,
                code,
                f"Host/test-only module {forbidden} must not be added to rams.mk",
            )

    def test_sysconfig_prebuilt_etc_and_valid_xml(self):
        bp = SYSCONFIG_BP.read_text(encoding="utf-8")
        self.assertIn("prebuilt_etc", bp)
        self.assertIn('name: "sysconfig-vibeos-rams.xml"', bp)
        self.assertIn('src: "sysconfig-vibeos-rams.xml"', bp)
        self.assertIn('filename: "sysconfig-vibeos-rams.xml"', bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('relative_install_path: "sysconfig"', bp)

        root = ET.parse(SYSCONFIG_XML).getroot()
        self.assertEqual(root.tag, "config")

    def test_macan_device_mk_inherits_rams_mk(self):
        text = MACAN_DEVICE_MK.read_text(encoding="utf-8")
        self.assertIn(
            "$(call inherit-product, vendor/vibeos/ui/rams.mk)",
            text,
        )

    def test_ui_readme_exists(self):
        self.assertTrue(UI_README.is_file())
        self.assertGreater(UI_README.stat().st_size, 200)


if __name__ == "__main__":
    unittest.main()
