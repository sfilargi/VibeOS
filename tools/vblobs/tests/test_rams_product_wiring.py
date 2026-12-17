"""Host verification for RamsOS product wiring (P1.6, P2.6)."""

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
KEYBOARD_BP = REPO / "apps" / "Keyboard" / "Android.bp"
KEYBOARD_METHOD_XML = REPO / "apps" / "Keyboard" / "res" / "xml" / "method.xml"
LAUNCHER_BP = REPO / "apps" / "Launcher" / "Android.bp"


class RamsProductWiringTests(unittest.TestCase):
    def test_rams_mk_sets_property_and_shipped_packages(self):
        text = RAMS_MK.read_text(encoding="utf-8")
        self.assertIn("ro.vibeos.ui.rams=true", text)
        for pkg in (
            "VibeOSRamsFrameworkRes",
            "VibeOSRamsSystemUIRes",
            "VibeOSRamsSettingsProviderRes",
            "RamsKeyboard",
            "RamsLauncher",
            "sysconfig-vibeos-rams.xml",
            "RamsNotes",
            "RamsCalculator",
            "RamsClock",
            "RamsCalendar",
            "RamsPhotos",
            "RamsFiles",
            "VibeOSRamsDocumentsUIRes",
            "VibeOSRamsOpenEuiccRes",
            "VibeOSRamsPermissionRes",
            "VibeOSRamsIntentResolverRes",
            "RamsMessages",
            "RamsSettings",
            "VibeOSRamsSettingsRes",
            "RamsPhone",
            "RamsSetup",
            "RamsPeople",
            "RamsAppStore",
            "RamsListen",
            "RamsMail",
            "RamsMaps",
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
            "RamsKeyboardRoboApp",
            "RamsKeyboardRoboTests",
            "RamsLauncherRoboApp",
            "RamsLauncherRoboTests",
            "RamsNotesRoboApp",
            "RamsNotesRoboTests",
            "RamsCalculatorRoboApp",
            "RamsCalculatorRoboTests",
            "RamsClockRoboApp",
            "RamsClockRoboTests",
            "RamsCalendarRoboApp",
            "RamsCalendarRoboTests",
            "RamsPhotosRoboApp",
            "RamsPhotosRoboTests",
            "RamsFilesRoboApp",
            "RamsFilesRoboTests",
            "VibeOSCameraRoboApp",
            "VibeOSCameraRoboTests",
            "RamsMessagesRoboApp",
            "RamsMessagesRoboTests",
            "RamsSettingsRoboApp",
            "RamsSettingsRoboTests",
            "RamsPhoneRoboApp",
            "RamsPhoneRoboTests",
            "RamsPeopleRoboApp",
            "RamsPeopleRoboTests",
            "RamsSetupRoboApp",
            "RamsSetupRoboTests",
            "RamsListenRoboApp",
            "RamsListenRoboTests",
            "RamsAppStoreRoboApp",
            "RamsAppStoreRoboTests",
            "RamsMailRoboApp",
            "RamsMailRoboTests",
            "RamsMapsRoboApp",
            "RamsMapsRoboTests",
        ):
            self.assertNotIn(
                forbidden,
                code,
                f"Host/test-only module {forbidden} must not be added to rams.mk",
            )

    def test_sysconfig_prebuilt_etc_and_phase2_unstopped_packages(self):
        bp = SYSCONFIG_BP.read_text(encoding="utf-8")
        self.assertIn("prebuilt_etc", bp)
        self.assertIn('name: "sysconfig-vibeos-rams.xml"', bp)
        self.assertIn('src: "sysconfig-vibeos-rams.xml"', bp)
        self.assertIn('filename: "sysconfig-vibeos-rams.xml"', bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('relative_install_path: "sysconfig"', bp)

        root = ET.parse(SYSCONFIG_XML).getroot()
        self.assertEqual(root.tag, "config")
        unstopped = {
            elem.attrib.get("package"): elem.attrib.get("stopped")
            for elem in root.findall("initial-package-state")
        }
        for pkg in (
            "org.vibeos.launcher",
            "org.vibeos.keyboard",
            "org.vibeos.clock",
            "org.vibeos.calendar",
            "org.vibeos.messages",
            "org.vibeos.settings",
            "org.vibeos.phone",
            "org.vibeos.people",
            "org.vibeos.appstore",
        ):
            self.assertEqual(
                unstopped.get(pkg),
                "false",
                f"Expected <initial-package-state package=\"{pkg}\" stopped=\"false\" /> in sysconfig-vibeos-rams.xml",
            )

    def test_phase2_modules_use_platform_cert_and_override_latinime_and_launcher3(self):
        for bp_path in (KEYBOARD_BP, LAUNCHER_BP):
            bp = bp_path.read_text(encoding="utf-8")
            self.assertIn(
                'certificate: "platform"',
                bp,
                f"Expected certificate: \"platform\" in {bp_path}",
            )

        kb_bp = KEYBOARD_BP.read_text(encoding="utf-8")
        self.assertRegex(kb_bp, r'overrides:\s*\[\s*"LatinIME"\s*\]')

        launcher_bp = LAUNCHER_BP.read_text(encoding="utf-8")
        self.assertIn('"Launcher3QuickStep"', launcher_bp)

        method_root = ET.parse(KEYBOARD_METHOD_XML).getroot()
        android_ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(method_root.attrib.get(f"{android_ns}isDefault"), "true")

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
