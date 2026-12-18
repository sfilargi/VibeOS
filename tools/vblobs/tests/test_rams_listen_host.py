# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsListen (vendor/vibeos/apps/Listen)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
LISTEN_DIR = os.path.join(TOP, "vendor/vibeos/apps/Listen")
RUN = os.path.join(LISTEN_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsListenHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_rss_parser_and_formatting_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(LISTEN_DIR):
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

    def test_android_bp_overrides_music_and_compose_defaults(self):
        with open(os.path.join(LISTEN_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsListenLib"', bp)
        self.assertIn('name: "RamsListen"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('overrides: ["Music"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("product_specific: true", bp)

    def test_manifest_zero_background_jobs_and_valid_playback_service(self):
        manifest_path = os.path.join(LISTEN_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.listen")

        # Zero background polling: no boot/alarm/sync permissions or job/work receivers.
        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        for forbidden_perm in (
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.USE_EXACT_ALARM",
            "android.permission.WRITE_SYNC_SETTINGS",
        ):
            self.assertNotIn(forbidden_perm, perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}forceDarkAllowed"), "false")

        # Zero broadcast receivers (no BOOT_COMPLETED or periodic alarm polling).
        self.assertEqual(app.findall("receiver"), [])

        # Single non-exported foreground mediaPlayback service (no JobService / WorkManager).
        services = app.findall("service")
        self.assertEqual(len(services), 1)
        svc = services[0]
        self.assertEqual(svc.attrib.get(f"{ANDROID_NS}name"), ".ListenPlaybackService")
        self.assertEqual(svc.attrib.get(f"{ANDROID_NS}exported"), "false")
        self.assertEqual(svc.attrib.get(f"{ANDROID_NS}foregroundServiceType"), "mediaPlayback")
        self.assertNotEqual(
            svc.attrib.get(f"{ANDROID_NS}permission"),
            "android.permission.BIND_JOB_SERVICE",
        )

        # Launcher activity + audio/* VIEW handler.
        activities = app.findall("activity")
        self.assertEqual(len(activities), 1)
        act = activities[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".ListenActivity")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}exported"), "true")

        has_launcher = False
        has_audio_view = False
        for flt in act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            mimes = {d.attrib.get(f"{ANDROID_NS}mimeType") for d in flt.findall("data")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
                has_launcher = True
            if "android.intent.action.VIEW" in actions and "audio/*" in mimes:
                has_audio_view = True
        self.assertTrue(has_launcher, "ListenActivity missing MAIN/LAUNCHER intent-filter")
        self.assertTrue(has_audio_view, "ListenActivity missing VIEW audio/* intent-filter")

    def test_robotests_configured_for_rng_sdk36(self):
        props_path = os.path.join(LISTEN_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(LISTEN_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(LISTEN_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(LISTEN_DIR, "robotests/run.sh"), os.X_OK))

    def test_safe_album_erase_lazy_lists_and_scoped_storage_delete(self):
        with open(
            os.path.join(LISTEN_DIR, "src/org/vibeos/listen/ListenRepository.kt"),
            encoding="utf-8",
        ) as f:
            repo_kt = f.read()
        self.assertNotIn("deleteRecursively", repo_kt)

        with open(
            os.path.join(LISTEN_DIR, "src/org/vibeos/listen/ListenActivity.kt"),
            encoding="utf-8",
        ) as f:
            act_kt = f.read()
        self.assertIn("MediaStore.createDeleteRequest", act_kt)

        with open(
            os.path.join(LISTEN_DIR, "src/org/vibeos/listen/ListenScreens.kt"),
            encoding="utf-8",
        ) as f:
            screens_kt = f.read()
        self.assertIn("LazyColumn(", screens_kt)
