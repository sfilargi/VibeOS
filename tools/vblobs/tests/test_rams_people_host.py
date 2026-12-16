# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsPeople (vendor/vibeos/apps/People)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
PEOPLE_DIR = os.path.join(TOP, "vendor/vibeos/apps/People")
FRAMEWORK_CONFIG = os.path.join(
    TOP, "vendor/vibeos/ui/overlays/framework-res/res/values/config.xml"
)
RUN = os.path.join(PEOPLE_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsPeopleHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_people_formatting_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(PEOPLE_DIR):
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

    def test_android_bp_privileged_contacts_override(self):
        with open(os.path.join(PEOPLE_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsPeopleLib"', bp)
        self.assertIn('name: "RamsPeople"', bp)
        self.assertIn('overrides: ["Contacts"]', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privapp-permissions-org.vibeos.people.xml", bp)
        self.assertIn("default-permissions-org.vibeos.people.xml", bp)
        self.assertIn('"com.android.vcard"', bp)

    def test_manifest_intents_permissions_and_theme(self):
        manifest_path = os.path.join(PEOPLE_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.people")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        for required_perm in (
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_SMS",
            "android.permission.CALL_PHONE",
            "android.permission.SET_DEFAULT_ACCOUNT_FOR_CONTACTS",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
        ):
            self.assertIn(required_perm, perms)
        self.assertNotIn("android.permission.INTERNET", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.RamsOS")

        acts = {a.attrib.get(f"{ANDROID_NS}name"): a for a in app.findall("activity")}
        self.assertEqual(set(acts.keys()), {".PeopleActivity", ".VCardImportActivity"})

        act = acts[".PeopleActivity"]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}exported"), "true")

        seen_actions = set()
        for flt in act.findall("intent-filter"):
            for a in flt.findall("action"):
                seen_actions.add(a.attrib.get(f"{ANDROID_NS}name"))

        for required_action in (
            "android.intent.action.MAIN",
            "android.intent.action.VIEW",
            "android.intent.action.INSERT",
            "android.intent.action.EDIT",
            "android.intent.action.PICK",
        ):
            self.assertIn(required_action, seen_actions)

        vcard_act = acts[".VCardImportActivity"]
        self.assertEqual(vcard_act.attrib.get(f"{ANDROID_NS}exported"), "true")
        vcard_actions = set()
        vcard_mimes = set()
        for flt in vcard_act.findall("intent-filter"):
            for a in flt.findall("action"):
                vcard_actions.add(a.attrib.get(f"{ANDROID_NS}name"))
            for d in flt.findall("data"):
                mime = d.attrib.get(f"{ANDROID_NS}mimeType")
                if mime:
                    vcard_mimes.add(mime)
        self.assertEqual(vcard_actions, {"android.intent.action.VIEW", "android.intent.action.SEND"})
        self.assertEqual(vcard_mimes, {"text/x-vcard", "text/vcard", "text/directory"})

        services = {s.attrib.get(f"{ANDROID_NS}name"): s for s in app.findall("service")}
        self.assertIn(".VCardTransferService", services)
        self.assertEqual(services[".VCardTransferService"].attrib.get(f"{ANDROID_NS}exported"), "false")
        self.assertEqual(
            services[".VCardTransferService"].attrib.get(f"{ANDROID_NS}foregroundServiceType"),
            "dataSync",
        )

        providers = {p.attrib.get(f"{ANDROID_NS}name"): p for p in app.findall("provider")}
        self.assertIn("androidx.core.content.FileProvider", providers)
        self.assertEqual(
            providers["androidx.core.content.FileProvider"].attrib.get(f"{ANDROID_NS}authorities"),
            "org.vibeos.people.fileprovider",
        )

    def test_framework_overlay_assigns_system_contacts_role(self):
        root = ET.parse(FRAMEWORK_CONFIG).getroot()
        strings = {s.attrib.get("name"): (s.text or "").strip() for s in root.findall("string")}
        self.assertEqual(strings.get("config_systemContacts"), "org.vibeos.people")

    def test_robotests_and_readme_present(self):
        props_path = os.path.join(PEOPLE_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(PEOPLE_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(PEOPLE_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(PEOPLE_DIR, "robotests/run.sh"), os.X_OK))
