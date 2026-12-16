# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsPhotos (vendor/vibeos/apps/Photos)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
PHOTOS_DIR = os.path.join(TOP, "vendor/vibeos/apps/Photos")
FRAMEWORK_CONFIG = os.path.join(
    TOP, "vendor/vibeos/ui/overlays/framework-res/res/values/config.xml"
)
RUN = os.path.join(PHOTOS_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsPhotosHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_photos_formatting_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(PHOTOS_DIR):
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

    def test_android_bp_privileged_gallery_override(self):
        with open(os.path.join(PHOTOS_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsPhotosLib"', bp)
        self.assertIn('name: "RamsPhotos"', bp)
        self.assertIn('overrides: ["Gallery2"]', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privapp-permissions-org.vibeos.photos.xml", bp)

    def test_manifest_intents_permissions_and_preserves_photopicker(self):
        manifest_path = os.path.join(PHOTOS_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.photos")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        self.assertIn("android.permission.READ_MEDIA_IMAGES", perms)
        self.assertIn("android.permission.READ_MEDIA_VIDEO", perms)
        self.assertIn("android.permission.ACCESS_MEDIA_LOCATION", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.RamsOS")

        acts = app.findall("activity")
        self.assertEqual(len(acts), 1)
        act = acts[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".PhotosActivity")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}exported"), "true")

        has_launcher = False
        has_view = False
        has_review = False
        for flt in act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            mimes = {d.attrib.get(f"{ANDROID_NS}mimeType") for d in flt.findall("data")}
            if (
                "android.intent.action.MAIN" in actions
                and "android.intent.category.LAUNCHER" in cats
                and "android.intent.category.APP_GALLERY" in cats
            ):
                has_launcher = True
            if "android.intent.action.VIEW" in actions and "image/*" in mimes and "video/*" in mimes:
                has_view = True
            if "com.android.camera.action.REVIEW" in actions and "image/*" in mimes and "video/*" in mimes:
                has_review = True
            # Must not intercept Photopicker intents.
            self.assertNotIn("android.provider.action.PICK_IMAGES", actions)
            self.assertNotIn("android.intent.action.GET_CONTENT", actions)

        self.assertTrue(has_launcher, "PhotosActivity missing MAIN/LAUNCHER/APP_GALLERY filter")
        self.assertTrue(has_view, "PhotosActivity missing VIEW image/* & video/* filter")
        self.assertTrue(has_review, "PhotosActivity missing com.android.camera.action.REVIEW filter")

        queries = root.find("queries")
        self.assertIsNotNone(queries, "Photos manifest missing <queries> for RamsOS share targets")
        queried_pkgs = {
            p.attrib.get(f"{ANDROID_NS}name") for p in queries.findall("package")
        }
        self.assertIn("org.vibeos.messages", queried_pkgs)
        self.assertIn("org.vibeos.mail", queried_pkgs)
        self.assertIn("org.vibeos.files", queried_pkgs)

    def test_no_trash_expiry_refresh_loop(self):
        repo_path = os.path.join(
            PHOTOS_DIR, "src/org/vibeos/photos/PhotosRepository.kt"
        )
        with open(repo_path, encoding="utf-8") as f:
            text = f.read()
        self.assertNotIn("extendExpiryIfNeeded", text)

    def test_framework_overlay_assigns_system_gallery_role(self):
        root = ET.parse(FRAMEWORK_CONFIG).getroot()
        strings = {s.attrib.get("name"): (s.text or "").strip() for s in root.findall("string")}
        self.assertEqual(strings.get("config_systemGallery"), "org.vibeos.photos")

    def test_robotests_configured_for_rng_sdk36(self):
        props_path = os.path.join(PHOTOS_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(PHOTOS_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(PHOTOS_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(PHOTOS_DIR, "robotests/run.sh"), os.X_OK))
