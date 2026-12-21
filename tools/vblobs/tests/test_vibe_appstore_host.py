# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibeAppStore (vendor/vibeos/apps/AppStore) and DECISION-6 clean-image wiring."""
import os
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
VIBEOS = os.path.join(TOP, "vendor/vibeos")
APPSTORE_DIR = os.path.join(VIBEOS, "apps/AppStore")
RUN = os.path.join(APPSTORE_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class VibeAppStoreHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_signature_parser_and_update_hold_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(APPSTORE_DIR):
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

    def test_android_bp_privileged_system_ext_and_compose_defaults(self):
        with open(os.path.join(APPSTORE_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "VibeAppStoreLib"', bp)
        self.assertIn('name: "VibeAppStore"', bp)
        self.assertIn('defaults: ["VibeCompose-defaults"]', bp)
        self.assertIn("platform_apis: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('"privapp-permissions-org.vibeos.appstore.xml"', bp)

    def test_manifest_and_privapp_permissions(self):
        manifest_path = os.path.join(APPSTORE_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.appstore")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        for required in (
            "android.permission.INTERNET",
            "android.permission.INSTALL_PACKAGES",
            "android.permission.DELETE_PACKAGES",
            "android.permission.CHANGE_COMPONENT_ENABLED_STATE",
            "android.permission.FORCE_STOP_PACKAGES",
            "android.permission.PACKAGE_USAGE_STATS",
            "android.permission.GRANT_RUNTIME_PERMISSIONS",
            "android.permission.REVOKE_RUNTIME_PERMISSIONS",
            "android.permission.NETWORK_SETTINGS",
            "android.permission.MANAGE_NETWORK_POLICY",
            "android.permission.STATUS_BAR_SERVICE",
        ):
            self.assertIn(required, perms, f"Missing permission {required} in AndroidManifest.xml")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}forceDarkAllowed"), "false")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")

        receiver_actions = {
            a.attrib.get(f"{ANDROID_NS}name")
            for r in app.findall("receiver")
            for flt in r.findall("intent-filter")
            for a in flt.findall("action")
        }
        self.assertIn("android.intent.action.PACKAGE_FULLY_REMOVED", receiver_actions)

        # Verify privapp-permissions covers every privileged permission requested.
        privapp_path = os.path.join(
            APPSTORE_DIR,
            "etc/privapp-permissions-org.vibeos.appstore.xml",
        )
        priv_root = ET.parse(privapp_path).getroot()
        priv_node = priv_root.find("privapp-permissions")
        self.assertIsNotNone(priv_node)
        self.assertEqual(priv_node.attrib.get("package"), "org.vibeos.appstore")
        priv_perms = {p.attrib.get("name") for p in priv_node.findall("permission")}
        for required_priv in (
            "android.permission.INSTALL_PACKAGES",
            "android.permission.DELETE_PACKAGES",
            "android.permission.CHANGE_COMPONENT_ENABLED_STATE",
            "android.permission.FORCE_STOP_PACKAGES",
            "android.permission.PACKAGE_USAGE_STATS",
        ):
            self.assertIn(required_priv, priv_perms)

    def test_decision6_product_wiring_and_clean_image_fdroid_drop(self):
        with open(os.path.join(VIBEOS, "ui/vibe.mk"), encoding="utf-8") as f:
            vibe_mk = f.read()
        self.assertRegex(vibe_mk, r"(?m)^\s*VibeAppStore\s*\\?$")
        self.assertNotIn("VibeAppStoreRoboApp", vibe_mk)
        self.assertNotIn("VibeAppStoreRoboTests", vibe_mk)

        sysconfig_root = ET.parse(
            os.path.join(VIBEOS, "ui/config/sysconfig-vibeos-vibe.xml"),
        ).getroot()
        unstopped = {
            e.attrib.get("package"): e.attrib.get("stopped")
            for e in sysconfig_root.findall("initial-package-state")
        }
        self.assertEqual(unstopped.get("org.vibeos.appstore"), "false")

        # Clean macan images drop preinstall_FDroid (existing OTA installs keep user-installed F-Droid).
        with open(os.path.join(VIBEOS, "devices/macan/device.mk"), encoding="utf-8") as f:
            device_code = "\n".join(
                line for line in f.read().splitlines()
                if not line.lstrip().startswith("#")
            )
        self.assertNotRegex(device_code, r"\bpreinstall_FDroid\b")

        # Defense-in-depth in VibeOSPreinstall: skip org.fdroid.fdroid when VibeAppStore is installed.
        with open(
            os.path.join(VIBEOS, "apps/Preinstall/src/org/vibeos/preinstall/Preinstaller.java"),
            encoding="utf-8",
        ) as f:
            preinstall_src = f.read()
        self.assertIn("org.vibeos.appstore", preinstall_src)
        self.assertIn("org.fdroid.fdroid", preinstall_src)

    def test_robotests_configured_for_rng_sdk36_and_docs_present(self):
        props_path = os.path.join(APPSTORE_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(APPSTORE_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(APPSTORE_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(APPSTORE_DIR, "robotests/run.sh"), os.X_OK))
