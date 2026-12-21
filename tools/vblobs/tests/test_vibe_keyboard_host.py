# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibeKeyboard (vendor/vibeos/apps/Keyboard)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
KB_DIR = os.path.join(TOP, "vendor/vibeos/apps/Keyboard")
RUN = os.path.join(KB_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class VibeKeyboardHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_engine_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_direct_boot_and_ime_contract(self):
        manifest_path = os.path.join(KB_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.keyboard")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        # Must NOT blanket-switch default storage to DE; ClipboardHistory stays in CE.
        self.assertNotEqual(
            app.attrib.get(f"{ANDROID_NS}defaultToDeviceProtectedStorage"),
            "true",
        )
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")

        service = app.find("service")
        self.assertIsNotNone(service)
        self.assertEqual(service.attrib.get(f"{ANDROID_NS}name"), ".VibeImeService")
        self.assertEqual(service.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(service.attrib.get(f"{ANDROID_NS}exported"), "true")
        self.assertEqual(
            service.attrib.get(f"{ANDROID_NS}permission"),
            "android.permission.BIND_INPUT_METHOD",
        )

    def test_method_xml_subtypes(self):
        method_path = os.path.join(KB_DIR, "res/xml/method.xml")
        root = ET.parse(method_path).getroot()
        self.assertEqual(root.tag, "input-method")
        self.assertEqual(root.attrib.get(f"{ANDROID_NS}isDefault"), "true")

        subtypes = root.findall("subtype")
        self.assertEqual(len(subtypes), 2)
        locales = {s.attrib.get(f"{ANDROID_NS}imeSubtypeLocale"): s for s in subtypes}
        self.assertIn("en_US", locales)
        self.assertIn("el_GR", locales)
        self.assertEqual(locales["en_US"].attrib.get(f"{ANDROID_NS}isAsciiCapable"), "true")
        self.assertEqual(locales["en_US"].attrib.get(f"{ANDROID_NS}imeSubtypeMode"), "keyboard")
        self.assertEqual(locales["el_GR"].attrib.get(f"{ANDROID_NS}imeSubtypeMode"), "keyboard")

    def test_android_bp_and_zero_material(self):
        bp_path = os.path.join(KB_DIR, "Android.bp")
        with open(bp_path, encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "VibeKeyboard"', bp)
        self.assertIn('defaults: ["VibeCompose-defaults"]', bp)
        self.assertIn('overrides: ["LatinIME"]', bp)
        self.assertIn('"VibeDesignSystem"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn("SPDX-license-identifier-CC-BY-SA-4.0", bp)
        self.assertIn("vibeos_keyboard_dict_license", bp)
        self.assertIn('"assets/dict/NOTICE.txt"', bp)
        self.assertNotIn("enabled: false", bp)
        # VibeKeyboardLib must NOT bundle assets/dict (CC BY-SA 4.0) so static consumers
        # such as VibeLauncher do not ship duplicate unattributed dictionary files (D-3).
        lib_block = bp.split('name: "VibeKeyboardLib"', 1)[1].split("android_app {", 1)[0]
        self.assertIn("asset_dirs: []", lib_block)

        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root_dir, _, files in os.walk(KB_DIR):
            for name in files:
                if not name.endswith((".kt", ".bp", ".xml")):
                    continue
                path = os.path.join(root_dir, name)
                with open(path, encoding="utf-8") as f:
                    text = f.read()
                for token in forbidden:
                    self.assertNotIn(token, text, f"Forbidden {token!r} in {path}")

    def test_bundled_dictionaries_and_readme(self):
        dict_dir = os.path.join(KB_DIR, "assets/dict")
        for filename in ("en.txt", "el.txt", "NOTICE.txt"):
            path = os.path.join(dict_dir, filename)
            self.assertTrue(os.path.isfile(path), f"Missing {path}")
            self.assertGreater(os.path.getsize(path), 0)

        for lang_file in ("en.txt", "el.txt"):
            with open(os.path.join(dict_dir, lang_file), encoding="utf-8") as f:
                lines = sum(1 for _ in f)
            self.assertEqual(lines, 40000, f"Expected 40,000 entries in {lang_file}")

        with open(os.path.join(dict_dir, "NOTICE.txt"), encoding="utf-8") as f:
            notice = f.read()
        self.assertIn("CC BY-SA 4.0", notice)
        self.assertIn("Hermit Dave", notice)
        self.assertIn("OpenSubtitles", notice)
        self.assertTrue(
            os.path.isfile(os.path.join(KB_DIR, "tools/build_dictionaries.py")),
            "NOTICE.txt references tools/build_dictionaries.py",
        )

        self.assertTrue(os.path.isfile(os.path.join(KB_DIR, "README.md")))

    def test_v5_tray_numeric_and_robotests(self):
        numeric_path = os.path.join(KB_DIR, "src/org/vibeos/keyboard/NumericKeyboard.kt")
        self.assertTrue(os.path.isfile(numeric_path))
        with open(os.path.join(KB_DIR, "src/org/vibeos/keyboard/VibeImeKeyboard.kt"), encoding="utf-8") as f:
            kb_src = f.read()
        with open(numeric_path, encoding="utf-8") as f:
            num_src = f.read()
        self.assertIn("VibeTheme", kb_src)
        self.assertIn("VibeAlpha.KeyCap", kb_src)
        self.assertIn("NumericKeyboard(", kb_src)
        self.assertIn('"Erase recent"', kb_src)
        self.assertIn("SymbolsMore", kb_src)
        self.assertIn('"=\\\\<"', kb_src)
        self.assertIn("clearAndSetSemantics", kb_src)
        for legacy in ("Vibe.KeyboardTray", "Vibe.Paper", "Vibe.DarkTone", "Vibe.Orange"):
            self.assertNotIn(legacy, kb_src, f"Legacy VibeOS token {legacy} must not remain in VibeImeKeyboard.kt")
            self.assertNotIn(legacy, num_src, f"Legacy VibeOS token {legacy} must not remain in NumericKeyboard.kt")

        robo_bp = os.path.join(KB_DIR, "robotests/Android.bp")
        with open(robo_bp, encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "VibeKeyboardRoboTests"', bp)
        self.assertIn('"VibeScreenshotRuleLib"', bp)

        props_path = os.path.join(KB_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)

        run_sh = os.path.join(KB_DIR, "robotests/run.sh")
        self.assertTrue(os.path.isfile(run_sh))
        self.assertTrue(os.access(run_sh, os.X_OK))
