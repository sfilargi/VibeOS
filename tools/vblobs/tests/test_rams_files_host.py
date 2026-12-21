# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsFiles (vendor/vibeos/apps/Files) and VibeOSRamsDocumentsUIRes."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
FILES_DIR = os.path.join(TOP, "vendor/vibeos/apps/Files")
DOCS_RRO_DIR = os.path.join(TOP, "vendor/vibeos/ui/overlays/documentsui-res")
DOCS_AOSP_RES = os.path.join(TOP, "packages/apps/DocumentsUI/res")
RUN = os.path.join(FILES_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsFilesHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_files_repository_and_model_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for directory in (FILES_DIR, DOCS_RRO_DIR):
            for root, _, files in os.walk(directory):
                for name in files:
                    if not name.endswith((".kt", ".bp", ".xml")):
                        continue
                    path = os.path.join(root, name)
                    with open(path, encoding="utf-8") as f:
                        text = f.read()
                    for token in forbidden:
                        self.assertNotIn(
                            token,
                            text,
                            f"Forbidden Material reference {token!r} found in {path}",
                        )

    def test_files_android_bp_and_privapp_permissions(self):
        with open(os.path.join(FILES_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsFilesLib"', bp)
        self.assertIn('name: "RamsFiles"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privapp-permissions-org.vibeos.files.xml", bp)
        # Must NOT override DocumentsUI (SAF must remain intact).
        self.assertNotIn("DocumentsUI", bp.split("android_app")[1])

        priv = ET.parse(
            os.path.join(FILES_DIR, "etc/privapp-permissions-org.vibeos.files.xml")
        ).getroot()
        entry = priv.find("privapp-permissions")
        self.assertIsNotNone(entry)
        self.assertEqual(entry.attrib.get("package"), "org.vibeos.files")
        perms = {p.attrib.get("name") for p in entry.findall("permission")}
        self.assertIn("android.permission.MANAGE_EXTERNAL_STORAGE", perms)

    def test_files_manifest_intents_permissions_and_file_provider(self):
        root = ET.parse(os.path.join(FILES_DIR, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.files")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        self.assertIn("android.permission.MANAGE_EXTERNAL_STORAGE", perms)
        self.assertIn("android.permission.QUERY_ALL_PACKAGES", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}forceDarkAllowed"), "false")

        acts = app.findall("activity")
        self.assertEqual(len(acts), 1)
        act = acts[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".FilesActivity")

        has_launcher = False
        has_downloads = False
        has_pdf_view = False
        has_send = False
        has_send_multiple = False
        for flt in act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            mimes = {d.attrib.get(f"{ANDROID_NS}mimeType") for d in flt.findall("data")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
                has_launcher = True
            if "android.intent.action.VIEW_DOWNLOADS" in actions:
                has_downloads = True
            if "android.intent.action.VIEW" in actions and "application/pdf" in mimes:
                has_pdf_view = True
            if "android.intent.action.SEND" in actions and "*/*" in mimes:
                has_send = True
            if "android.intent.action.SEND_MULTIPLE" in actions and "*/*" in mimes:
                has_send_multiple = True
        self.assertTrue(has_launcher)
        self.assertTrue(has_downloads)
        self.assertTrue(has_pdf_view)
        self.assertTrue(has_send, "FilesActivity missing ACTION_SEND filter for Share -> In Files")
        self.assertTrue(has_send_multiple, "FilesActivity missing ACTION_SEND_MULTIPLE filter")

        providers = app.findall("provider")
        self.assertEqual(len(providers), 1)
        self.assertEqual(
            providers[0].attrib.get(f"{ANDROID_NS}authorities"),
            "org.vibeos.files.provider",
        )

    def test_documentsui_rro_hides_launcher_respects_overlayable_and_full_style_bag(self):
        manifest = ET.parse(os.path.join(DOCS_RRO_DIR, "AndroidManifest.xml")).getroot()
        self.assertEqual(manifest.attrib.get("package"), "org.vibeos.overlay.rams.documentsuires")
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}targetPackage"), "com.android.documentsui")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}targetName"), "DocumentsUICustomization")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}isStatic"), "true")

        # Verify config.xml booleans disabling launcher icon and ViewDownloadsActivity.
        cfg = ET.parse(os.path.join(DOCS_RRO_DIR, "res/values/config.xml")).getroot()
        bools = {b.attrib["name"]: b.text.strip() for b in cfg.findall("bool")}
        self.assertEqual(bools.get("is_launcher_enabled"), "false")
        self.assertEqual(bools.get("handle_view_downloads_intent"), "false")
        self.assertEqual(bools.get("force_material3"), "false")

        # Verify day and night color parity.
        day_colors = {
            c.attrib["name"]: c.text.strip().upper()
            for c in ET.parse(os.path.join(DOCS_RRO_DIR, "res/values/colors.xml")).getroot().findall("color")
        }
        night_colors = {
            c.attrib["name"]: c.text.strip().upper()
            for c in ET.parse(os.path.join(DOCS_RRO_DIR, "res/values-night/colors.xml")).getroot().findall("color")
        }
        self.assertEqual(day_colors, night_colors)
        self.assertEqual(day_colors.get("color_surface_header"), "#FF000000")
        self.assertEqual(day_colors.get("primary"), "#FFF4ECDB")

        # Verify every overlaid resource is declared in DocumentsUI's overlayable.xml.
        overlayable_path = os.path.join(DOCS_AOSP_RES, "values/overlayable.xml")
        if os.path.isfile(overlayable_path):
            ov_root = ET.parse(overlayable_path).getroot()
            allowed = set()
            for item in ov_root.findall(".//item"):
                allowed.add((item.attrib["type"], item.attrib["name"]))

            for rel in (
                "res/values/config.xml",
                "res/values/colors.xml",
                "res/values-night/colors.xml",
                "res/values/dimens.xml",
                "res/values/themes.xml",
                "res/values-night/themes.xml",
            ):
                res_root = ET.parse(os.path.join(DOCS_RRO_DIR, rel)).getroot()
                for child in res_root:
                    self.assertIn(
                        (child.tag, child.attrib["name"]),
                        allowed,
                        f"Resource {child.tag}/{child.attrib['name']} in {rel} is not in DocumentsUI overlayable.xml",
                    )

        # Verify DocumentsTheme carries EVERY item from AOSP DocumentsUI (Release 15 lesson:
        # an RRO <style> replaces the whole style, never partial).
        aosp_themes = os.path.join(DOCS_AOSP_RES, "values/themes.xml")
        if os.path.isfile(aosp_themes):
            aosp_doc_theme = None
            for st in ET.parse(aosp_themes).getroot().findall("style"):
                if st.attrib.get("name") == "DocumentsTheme":
                    aosp_doc_theme = st
                    break
            self.assertIsNotNone(aosp_doc_theme)
            expected_items = {it.attrib["name"] for it in aosp_doc_theme.findall("item")}

            rro_colors = {}
            for color_file in ("res/values/colors.xml", "res/values/vibe_theme_colors.xml"):
                cpath = os.path.join(DOCS_RRO_DIR, color_file)
                if os.path.isfile(cpath):
                    for el in ET.parse(cpath).getroot().findall("color"):
                        rro_colors["@color/" + el.attrib["name"]] = el.text.strip().upper()

            for rel in ("res/values/themes.xml", "res/values-night/themes.xml"):
                rro_theme = ET.parse(os.path.join(DOCS_RRO_DIR, rel)).getroot().find("style[@name='DocumentsTheme']")
                self.assertIsNotNone(rro_theme, f"Missing DocumentsTheme in {rel}")
                self.assertEqual(rro_theme.attrib.get("parent"), aosp_doc_theme.attrib.get("parent"))
                rro_items = {it.attrib["name"]: it.text.strip() for it in rro_theme.findall("item")}
                missing = expected_items - set(rro_items.keys())
                self.assertEqual(missing, set(), f"Partial DocumentsTheme in {rel} missing items: {missing}")
                self.assertEqual(rro_items.get("android:forceDarkAllowed"), "false")
                self.assertEqual(rro_items.get("android:windowLightStatusBar"), "false")
                self.assertEqual(rro_items.get("android:windowLightNavigationBar"), "false")
                # Theme color attributes must use @color/ resources (not literal hex) so
                # TypedValue.resourceId is non-zero, resolving to v5 OLED Black/Cream.
                bg_ref = rro_items.get("android:colorBackground", "")
                self.assertTrue(bg_ref.startswith("@color/"), bg_ref)
                self.assertEqual(rro_colors.get(bg_ref), "#FF000000")
                if rel == "res/values-night/themes.xml":
                    p_ref = rro_items.get("android:textColorPrimary", "")
                    s_ref = rro_items.get("android:textColorSecondary", "")
                    self.assertTrue(p_ref.startswith("@color/"), p_ref)
                    self.assertTrue(s_ref.startswith("@color/"), s_ref)
                    self.assertEqual(rro_colors.get(p_ref), "#FFF4ECDB")
                    self.assertEqual(rro_colors.get(s_ref), "#B3F4ECDB")

    def test_robotests_configured_for_rng_sdk36_and_docs_present(self):
        props_path = os.path.join(FILES_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(FILES_DIR, "README.md")))
        self.assertTrue(os.path.isfile(os.path.join(DOCS_RRO_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(FILES_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(FILES_DIR, "robotests/run.sh"), os.X_OK))

    def test_no_manual_bitmap_recycle_or_file_uri_exposure(self):
        with open(
            os.path.join(FILES_DIR, "src/org/vibeos/files/FilesViewerScreen.kt"),
            encoding="utf-8",
        ) as f:
            viewer = f.read()
        self.assertNotIn(".recycle()", viewer)
        with open(
            os.path.join(FILES_DIR, "src/org/vibeos/files/FilesActivity.kt"),
            encoding="utf-8",
        ) as f:
            activity = f.read()
        self.assertNotIn("Uri.fromFile(", activity)
