# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsPhone (vendor/vibeos/apps/Phone, P4.6)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
PHONE_DIR = os.path.join(TOP, "vendor/vibeos/apps/Phone")
RUN = os.path.join(PHONE_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsPhoneHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_phone_formatting_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(PHONE_DIR):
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

    def test_android_bp_privileged_dialer_override(self):
        with open(os.path.join(PHONE_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsPhoneLib"', bp)
        self.assertIn('name: "RamsPhone"', bp)
        self.assertIn('overrides: ["Dialer"]', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privapp-permissions-org.vibeos.phone.xml", bp)
        self.assertIn("default-permissions-org.vibeos.phone.xml", bp)

    def test_manifest_intents_permissions_direct_boot_and_privapp_parity(self):
        manifest_path = os.path.join(PHONE_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.phone")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        for required_perm in (
            "android.permission.CALL_PHONE",
            "android.permission.READ_CALL_LOG",
            "android.permission.WRITE_CALL_LOG",
            "android.permission.READ_CONTACTS",
            "android.permission.READ_PHONE_STATE",
        ):
            self.assertIn(required_perm, perms)
        self.assertNotIn("android.permission.INTERNET", perms)

        # Verify every allowlisted privileged permission is declared in AndroidManifest.xml.
        priv_root = ET.parse(
            os.path.join(PHONE_DIR, "etc/privapp-permissions-org.vibeos.phone.xml")
        ).getroot()
        priv_block = priv_root.find("privapp-permissions")
        self.assertIsNotNone(priv_block)
        self.assertEqual(priv_block.attrib.get("package"), "org.vibeos.phone")
        priv_perms = {p.attrib.get("name") for p in priv_block.findall("permission")}
        self.assertTrue(priv_perms.issubset(perms))

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.RamsOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")

        phone_act = next(
            (a for a in app.findall("activity") if a.attrib.get(f"{ANDROID_NS}name") == ".PhoneActivity"),
            None,
        )
        self.assertIsNotNone(phone_act)
        self.assertEqual(phone_act.attrib.get(f"{ANDROID_NS}exported"), "true")
        self.assertEqual(phone_act.attrib.get(f"{ANDROID_NS}directBootAware"), "true")

        has_plain_dial = False
        has_tel_dial = False
        has_tel_view = False
        has_calls_view = False
        has_implicit_call = False
        for flt in phone_act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            schemes = {d.attrib.get(f"{ANDROID_NS}scheme") for d in flt.findall("data")}
            mimes = {d.attrib.get(f"{ANDROID_NS}mimeType") for d in flt.findall("data")}
            if "android.intent.action.DIAL" in actions and not flt.findall("data"):
                has_plain_dial = True
            if "android.intent.action.DIAL" in actions and "tel" in schemes:
                has_tel_dial = True
            if "android.intent.action.VIEW" in actions and "tel" in schemes:
                has_tel_view = True
            if "android.intent.action.VIEW" in actions and "vnd.android.cursor.dir/calls" in mimes:
                has_calls_view = True
            if "android.intent.action.CALL" in actions:
                has_implicit_call = True

        self.assertTrue(has_plain_dial, "Missing ROLE_DIALER required plain ACTION_DIAL filter")
        self.assertTrue(has_tel_dial, "Missing ROLE_DIALER required ACTION_DIAL tel: filter")
        self.assertTrue(has_tel_view, "Missing ACTION_VIEW tel: filter")
        self.assertTrue(has_calls_view, "Missing ACTION_VIEW vnd.android.cursor.dir/calls filter")
        self.assertFalse(
            has_implicit_call,
            "Implicit ACTION_CALL must remain owned by Telecom UserCallActivity (no chooser conflict)",
        )

    def test_robotests_and_readme_present(self):
        props_path = os.path.join(PHONE_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(PHONE_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(PHONE_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(PHONE_DIR, "robotests/run.sh"), os.X_OK))
