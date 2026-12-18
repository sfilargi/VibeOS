"""Host verification for P4.4: RamsSetup first-boot provisioning wizard."""

import pathlib
import unittest
import xml.etree.ElementTree as ET


REPO = pathlib.Path(__file__).resolve().parents[3]
SETUP_DIR = REPO / "apps" / "Setup"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsSetupTests(unittest.TestCase):
    def test_setup_bp_uses_rams_compose_overrides_provision_and_platform_cert(self):
        bp = (SETUP_DIR / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "RamsSetupLib"', bp)
        self.assertIn('name: "RamsSetup"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"RamsDesignSystem"', bp)
        self.assertIn('overrides: ["Provision"]', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('"privapp-permissions-org.vibeos.setup.xml"', bp)
        self.assertNotIn("material", bp.lower())

    def test_setup_manifest_direct_boot_priority_and_categories(self):
        root = ET.parse(SETUP_DIR / "AndroidManifest.xml").getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.setup")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")

        activities = app.findall("activity")
        self.assertEqual(len(activities), 1)
        act = activities[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".SetupActivity")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}excludeFromRecents"), "true")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}exported"), "true")

        filters = act.findall("intent-filter")
        self.assertEqual(len(filters), 1)
        self.assertEqual(filters[0].attrib.get(f"{ANDROID_NS}priority"), "20")

        actions = {el.attrib.get(f"{ANDROID_NS}name") for el in filters[0].findall("action")}
        categories = {el.attrib.get(f"{ANDROID_NS}name") for el in filters[0].findall("category")}
        self.assertIn("android.intent.action.MAIN", actions)
        self.assertIn("android.intent.category.HOME", categories)
        self.assertIn("android.intent.category.DEFAULT", categories)
        self.assertIn("android.intent.category.SETUP_WIZARD", categories)
        self.assertNotIn("android.intent.category.LAUNCHER", categories)

    def test_setup_privapp_permissions_match_manifest(self):
        priv_root = ET.parse(
            SETUP_DIR / "etc" / "privapp-permissions-org.vibeos.setup.xml"
        ).getroot()
        block = priv_root.find("privapp-permissions")
        self.assertIsNotNone(block)
        self.assertEqual(block.attrib.get("package"), "org.vibeos.setup")
        granted = {el.attrib.get("name") for el in block.findall("permission")}
        for required in (
            "android.permission.WRITE_SECURE_SETTINGS",
            "android.permission.CHANGE_CONFIGURATION",
            "android.permission.SET_TIME_ZONE",
        ):
            self.assertIn(required, granted)
        for unused in (
            "android.permission.MASTER_CLEAR",
            "android.permission.DISPATCH_PROVISIONING_MESSAGE",
        ):
            self.assertNotIn(unused, granted)
        manifest_text = (SETUP_DIR / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertNotIn("android.permission.MASTER_CLEAR", manifest_text)
        self.assertNotIn("android.permission.DISPATCH_PROVISIONING_MESSAGE", manifest_text)

    def test_setup_ota_cleanup_receiver_and_no_force_show_bypass(self):
        root = ET.parse(SETUP_DIR / "AndroidManifest.xml").getroot()
        app = root.find("application")
        self.assertIsNotNone(app)
        recs = {r.attrib.get(f"{ANDROID_NS}name"): r for r in app.findall("receiver")}
        self.assertIn(".SetupOtaCleanupReceiver", recs)
        rec = recs[".SetupOtaCleanupReceiver"]
        self.assertEqual(rec.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(rec.attrib.get(f"{ANDROID_NS}exported"), "false")
        rec_actions = {
            el.attrib.get(f"{ANDROID_NS}name")
            for f in rec.findall("intent-filter")
            for el in f.findall("action")
        }
        self.assertIn("android.intent.action.PRE_BOOT_COMPLETED", rec_actions)
        self.assertIn("android.intent.action.LOCKED_BOOT_COMPLETED", rec_actions)
        self.assertIn("android.intent.action.BOOT_COMPLETED", rec_actions)

        sysconfig = ET.parse(REPO / "ui" / "config" / "sysconfig-vibeos-rams.xml").getroot()
        unstopped = {
            e.attrib.get("package"): e.attrib.get("stopped")
            for e in sysconfig.findall("initial-package-state")
        }
        self.assertEqual(unstopped.get("org.vibeos.setup"), "false")

        for kt in sorted((SETUP_DIR / "src" / "org" / "vibeos" / "setup").glob("*.kt")):
            text = kt.read_text(encoding="utf-8")
            self.assertNotIn("FORCE_SHOW", text, f"Unguarded FORCE_SHOW bypass in {kt.name}")

    def test_setup_sources_follow_rams_rules_and_ota_guard(self):
        src_dir = SETUP_DIR / "src" / "org" / "vibeos" / "setup"
        combined = ""
        for kt in sorted(src_dir.glob("*.kt")):
            text = kt.read_text(encoding="utf-8")
            combined += text + "\n"
            self.assertNotIn("material", text.lower(), f"Material reference in {kt.name}")
            self.assertNotIn("org.vibeos.rams.design", text, f"Legacy RamsOS import in {kt.name}")
            self.assertNotIn("CircularProgressIndicator", text)
            self.assertNotIn("LinearProgressIndicator", text)
            self.assertNotIn("ProgressBar", text)

        self.assertIn("com.vibeos.ui.", combined)
        self.assertIn("DEVICE_PROVISIONED", combined)
        self.assertIn("USER_SETUP_COMPLETE", combined)
        self.assertIn("COMPONENT_ENABLED_STATE_DISABLED", combined)
        self.assertIn("DONT_KILL_APP", combined)
        self.assertIn("isAlreadyProvisioned", combined)
        self.assertIn("org.vibeos.keyboard/.RamsImeService", combined)
        self.assertIn("im.angry.openeuicc", combined)

    def test_setup_robotests_and_readme_present(self):
        robo_dir = SETUP_DIR / "robotests"
        props = (robo_dir / "config" / "robolectric.properties").read_text(encoding="utf-8")
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue((robo_dir / "run.sh").is_file())
        self.assertTrue((SETUP_DIR / "README.md").is_file())


if __name__ == "__main__":
    unittest.main()
