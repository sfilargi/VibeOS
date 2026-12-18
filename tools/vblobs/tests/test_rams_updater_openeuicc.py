"""Host verification for P4.2: VibeOSUpdater Compose reskin and VibeOSRamsOpenEuiccRes RRO."""

import pathlib
import unittest
import xml.etree.ElementTree as ET


REPO = pathlib.Path(__file__).resolve().parents[3]
UPDATER_DIR = REPO / "apps" / "Updater"
OPENEUICC_RRO_DIR = REPO / "ui" / "overlays" / "openeuicc-res"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

ALLOWED_V5_COLORS = {
    "#FF000000",  # Black
    "#FFF4ECDB",  # Cream
    "#B3F4ECDB",  # Muted Cream (70%)
    "#59F4ECDB",  # Line Cream (35%)
    "#FF22211F",  # Tint (14% Cream on Black)
    "#FF312F2C",  # Artwork (20% Cream on Black)
    "#FFF26B1F",  # Orange accent
}


def _parse_colors(path: pathlib.Path) -> dict[str, str]:
    root = ET.parse(path).getroot()
    return {
        elem.attrib["name"]: (elem.text or "").strip().upper()
        for elem in root.findall("color")
    }


class RamsUpdaterTests(unittest.TestCase):
    def test_updater_bp_uses_rams_compose_and_platform_cert(self):
        bp = (UPDATER_DIR / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "VibeOSUpdaterLib"', bp)
        self.assertIn('name: "VibeOSUpdater"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"RamsDesignSystem"', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertNotIn("material", bp.lower())

    def test_updater_manifest_uses_vibe_theme_and_keeps_system_update_intent(self):
        root = ET.parse(UPDATER_DIR / "AndroidManifest.xml").getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.updater")
        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")

        acts = {a.attrib.get(f"{ANDROID_NS}name"): a for a in app.findall("activity")}
        self.assertIn(".MainActivity", acts)
        actions = [
            act.attrib.get(f"{ANDROID_NS}name")
            for act in acts[".MainActivity"].findall("./intent-filter/action")
        ]
        self.assertIn("android.settings.SYSTEM_UPDATE_SETTINGS", actions)

    def test_updater_sources_zero_material_zero_spinner_and_backend_intact(self):
        for kept in ("BootReceiver.java", "CheckJobService.java", "Engine.java", "Releases.java"):
            self.assertTrue((UPDATER_DIR / "src" / "org" / "vibeos" / "updater" / kept).is_file())
        self.assertFalse((UPDATER_DIR / "src" / "org" / "vibeos" / "updater" / "MainActivity.java").exists())
        self.assertFalse((UPDATER_DIR / "res" / "layout" / "activity_main.xml").exists())

        activity_kt = (UPDATER_DIR / "src" / "org" / "vibeos" / "updater" / "UpdaterActivity.kt").read_text(
            encoding="utf-8"
        )
        self.assertIn('ScreenHeader(\n                title = "System update",', activity_kt)
        self.assertIn("VibeTheme {", activity_kt)
        self.assertNotIn("org.vibeos.rams.design", activity_kt)
        self.assertIn("class MainActivity : UpdaterActivity()", activity_kt)
        self.assertIn("enableEdgeToEdge()", activity_kt)
        self.assertNotIn("setDecorFitsSystemWindows", activity_kt)
        self.assertIn("override fun onSaveInstanceState", activity_kt)
        self.assertIn("if (isFinishing || isDestroyed) return@runOnUiThread", activity_kt)
        self.assertIn("Engine.get().apply(payload)", activity_kt)
        self.assertIn("UpdaterReducer.onStartError", activity_kt)
        self.assertNotIn("ProgressBar", activity_kt)
        self.assertNotIn("CircularProgressIndicator", activity_kt)
        self.assertNotIn("LinearProgressIndicator", activity_kt)
        self.assertNotIn("material", activity_kt.lower())

    def test_updater_robotests_and_readme_present(self):
        robo_dir = UPDATER_DIR / "robotests"
        props = (robo_dir / "config" / "robolectric.properties").read_text(encoding="utf-8")
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue((robo_dir / "run.sh").is_file())
        self.assertTrue((UPDATER_DIR / "README.md").is_file())


class RamsOpenEuiccOverlayTests(unittest.TestCase):
    def test_openeuicc_rro_bp_and_manifest(self):
        bp = (OPENEUICC_RRO_DIR / "Android.bp").read_text(encoding="utf-8")
        self.assertIn("runtime_resource_overlay", bp)
        self.assertIn('name: "VibeOSRamsOpenEuiccRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertNotIn("sdk_version", bp)

        root = ET.parse(OPENEUICC_RRO_DIR / "AndroidManifest.xml").getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.overlay.rams.openeuiccres")
        overlay = root.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}targetPackage"), "im.angry.openeuicc")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}targetName"), "OpenEUICC")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}isStatic"), "true")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}priority"), "980")
        self.assertIsNone(root.find("uses-sdk"))

        # Verify every overlaid color and bool is declared in OpenEUICC's <overlayable name="OpenEUICC">.
        overlayable_path = REPO.parents[1] / "packages" / "apps" / "OpenEUICC" / "app-common" / "src" / "main" / "res" / "values" / "overlayable.xml"
        if overlayable_path.is_file():
            ov_root = ET.parse(overlayable_path).getroot()
            ov = ov_root.find("overlayable[@name='OpenEUICC']")
            self.assertIsNotNone(ov)
            declared = {(el.attrib.get("type"), el.attrib.get("name")) for el in ov.findall(".//item")}
            self.assertIn(("bool", "config_force_light_mode"), declared)
            day_colors = _parse_colors(OPENEUICC_RRO_DIR / "res" / "values" / "colors.xml")
            for color_name in day_colors:
                self.assertIn(("color", color_name), declared)

    def test_openeuicc_rro_no_style_overrides_and_day_night_paper_parity(self):
        for xml_file in OPENEUICC_RRO_DIR.rglob("*.xml"):
            if xml_file.name == "AndroidManifest.xml":
                continue
            root = ET.parse(xml_file).getroot()
            self.assertEqual(
                root.findall("style"),
                [],
                f"RRO {xml_file} must not overlay <style> entries (partial-style replacement trap)",
            )

        day_colors = _parse_colors(OPENEUICC_RRO_DIR / "res" / "values" / "colors.xml")
        night_colors = _parse_colors(OPENEUICC_RRO_DIR / "res" / "values-night" / "colors.xml")
        self.assertEqual(day_colors, night_colors)
        self.assertEqual(len(day_colors), 160)

        for name, value in day_colors.items():
            self.assertIn(value, ALLOWED_V5_COLORS, f"Unexpected color {name}={value}")

        for prefix in (
            "m3_sys_color_light_",
            "m3_sys_color_dark_",
            "m3_sys_color_dynamic_light_",
            "m3_sys_color_dynamic_dark_",
        ):
            self.assertEqual(day_colors.get(f"{prefix}background"), "#FF000000")
            self.assertEqual(day_colors.get(f"{prefix}surface"), "#FF000000")
            self.assertEqual(day_colors.get(f"{prefix}on_surface"), "#FFF4ECDB")
            self.assertEqual(day_colors.get(f"{prefix}primary"), "#FFF4ECDB")
            self.assertEqual(day_colors.get(f"{prefix}error"), "#FFF26B1F")
            self.assertEqual(day_colors.get(f"{prefix}on_error_container"), "#FFF26B1F")

        for prefix in ("m3_sys_color_", "m3_sys_color_dynamic_"):
            for role in ("primary", "secondary", "tertiary"):
                self.assertEqual(day_colors.get(f"{prefix}{role}_fixed"), "#FF22211F")
                self.assertEqual(day_colors.get(f"{prefix}{role}_fixed_dim"), "#FF312F2C")
                self.assertEqual(day_colors.get(f"{prefix}on_{role}_fixed"), "#FFF4ECDB")
                self.assertEqual(day_colors.get(f"{prefix}on_{role}_fixed_variant"), "#B3F4ECDB")

        cfg = ET.parse(OPENEUICC_RRO_DIR / "res" / "values" / "config.xml").getroot()
        bools = {b.attrib["name"]: (b.text or "").strip() for b in cfg.findall("bool")}
        self.assertEqual(bools.get("config_force_light_mode"), "false")

        self.assertTrue((OPENEUICC_RRO_DIR / "README.md").is_file())


if __name__ == "__main__":
    unittest.main()
