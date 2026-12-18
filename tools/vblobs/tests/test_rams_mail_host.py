# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsMail (vendor/vibeos/apps/Mail)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
MAIL_DIR = os.path.join(TOP, "vendor/vibeos/apps/Mail")
RUN = os.path.join(MAIL_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsMailHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_mime_sanitizer_imap_smtp_and_formatting_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(MAIL_DIR):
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

    def test_android_bp_structure_and_compose_defaults(self):
        with open(os.path.join(MAIL_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsMailLib"', bp)
        self.assertIn('name: "RamsMail"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn("default-permissions-org.vibeos.mail.xml", bp)
        self.assertIn('sub_dir: "default-permissions"', bp)

    def test_default_permissions_grants_post_notifications(self):
        xml_path = os.path.join(MAIL_DIR, "etc/default-permissions-org.vibeos.mail.xml")
        self.assertTrue(os.path.isfile(xml_path))
        root = ET.parse(xml_path).getroot()
        excs = root.findall("exception")
        self.assertEqual(len(excs), 1)
        self.assertEqual(excs[0].attrib.get("package"), "org.vibeos.mail")
        perms = {
            p.attrib.get("name"): p.attrib.get("fixed")
            for p in excs[0].findall("permission")
        }
        self.assertEqual(perms.get("android.permission.POST_NOTIFICATIONS"), "false")

    def test_no_plaintext_password_fallback_or_file_uri_exposure(self):
        with open(
            os.path.join(MAIL_DIR, "src/org/vibeos/mail/AccountStore.kt"),
            encoding="utf-8",
        ) as f:
            store_src = f.read()
        self.assertIn("interface PasswordCipher", store_src)
        self.assertNotIn("putString(KEY_PASSWORD_FALLBACK", store_src)
        self.assertNotIn("putString(LEGACY_KEY_PASSWORD_FALLBACK", store_src)

        with open(
            os.path.join(MAIL_DIR, "src/org/vibeos/mail/MailRepository.kt"),
            encoding="utf-8",
        ) as f:
            repo_src = f.read()
        self.assertNotIn("Uri.fromFile", repo_src)
        self.assertIn("FileProvider.getUriForFile", repo_src)
        self.assertIn("FLAG_GRANT_READ_URI_PERMISSION", repo_src)

    def test_manifest_tls_only_intents_and_zero_background_polling(self):
        manifest_path = os.path.join(MAIL_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.mail")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        self.assertIn("android.permission.INTERNET", perms)
        self.assertNotIn("android.permission.RECEIVE_BOOT_COMPLETED", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}forceDarkAllowed"), "false")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}usesCleartextTraffic"), "false")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}allowBackup"), "false")
        self.assertEqual(app.findall("receiver"), [])
        self.assertEqual(app.findall("service"), [])

        providers = app.findall("provider")
        self.assertEqual(len(providers), 1)
        prov = providers[0]
        self.assertEqual(
            prov.attrib.get(f"{ANDROID_NS}name"),
            "androidx.core.content.FileProvider",
        )
        self.assertEqual(
            prov.attrib.get(f"{ANDROID_NS}authorities"),
            "org.vibeos.mail.provider",
        )
        self.assertEqual(prov.attrib.get(f"{ANDROID_NS}exported"), "false")
        self.assertEqual(prov.attrib.get(f"{ANDROID_NS}grantUriPermissions"), "true")
        self.assertTrue(os.path.isfile(os.path.join(MAIL_DIR, "res/xml/file_paths.xml")))

        activities = app.findall("activity")
        self.assertEqual(len(activities), 1)
        act = activities[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".MailActivity")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}exported"), "true")

        has_launcher = False
        has_account_settings = False
        has_mailto = False
        has_send = False
        has_send_multiple = False
        for flt in act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            schemes = {d.attrib.get(f"{ANDROID_NS}scheme") for d in flt.findall("data")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
                has_launcher = True
            if "org.vibeos.mail.ACTION_ACCOUNT_SETTINGS" in actions:
                has_account_settings = True
            if "android.intent.action.SENDTO" in actions and "mailto" in schemes:
                has_mailto = True
            if "android.intent.action.SEND" in actions:
                has_send = True
            if "android.intent.action.SEND_MULTIPLE" in actions:
                has_send_multiple = True

        self.assertTrue(has_launcher, "MailActivity missing MAIN/LAUNCHER filter")
        self.assertTrue(has_account_settings, "MailActivity missing ACTION_ACCOUNT_SETTINGS filter")
        self.assertTrue(has_mailto, "MailActivity missing mailto: SENDTO filter")
        self.assertTrue(has_send, "MailActivity missing ACTION_SEND filter")
        self.assertTrue(has_send_multiple, "MailActivity missing ACTION_SEND_MULTIPLE filter")

    def test_robotests_configured_for_rng_sdk36_and_docs_present(self):
        props_path = os.path.join(MAIL_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(MAIL_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(MAIL_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(MAIL_DIR, "robotests/run.sh"), os.X_OK))
