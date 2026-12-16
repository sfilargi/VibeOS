# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsLedgerLib, overlays, Launcher wiring, and OTA upgrades (P3.1)."""

from __future__ import annotations

import os
import pathlib
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = pathlib.Path(__file__).resolve().parent
VIBEOS_ROOT = HERE.parents[2]
TOP = VIBEOS_ROOT.parents[1]
LEDGER_DIR = VIBEOS_ROOT / "ui" / "ledger"
LAUNCHER_DIR = VIBEOS_ROOT / "apps" / "Launcher"
FRAMEWORK_RRO = VIBEOS_ROOT / "ui" / "overlays" / "framework-res"
SETTINGS_RRO = VIBEOS_ROOT / "ui" / "overlays" / "settingsprovider-res"
PATCH_DIR = VIBEOS_ROOT / "patches" / "frameworks" / "base"

RUN_JVM = LEDGER_DIR / "tests" / "run.sh"
JAVA = TOP / "prebuilts/jdk/jdk21/linux-x86/bin/java"
KOTLINC_JAR = TOP / "external/kotlinc/lib/kotlin-compiler.jar"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsLedgerHostTests(unittest.TestCase):
    @unittest.skipUnless(
        JAVA.exists() and KOTLINC_JAR.exists() and RUN_JVM.exists(),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_ledger_and_ota_upgrade_junit(self) -> None:
        r = subprocess.run(["bash", str(RUN_JVM)], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self) -> None:
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for path in LEDGER_DIR.rglob("*"):
            if not path.is_file() or path.suffix not in (".kt", ".java", ".bp", ".xml"):
                continue
            text = path.read_text(encoding="utf-8")
            for token in forbidden:
                self.assertNotIn(
                    token,
                    text,
                    f"Forbidden Material reference {token!r} found in {path}",
                )

    def test_ledger_android_bp_and_robotests_config(self) -> None:
        bp = (LEDGER_DIR / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "RamsLedgerLib"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"RamsDesignSystem"', bp)
        self.assertIn("platform_apis: true", bp)

        props = (LEDGER_DIR / "robotests" / "config" / "robolectric.properties").read_text(
            encoding="utf-8"
        )
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue((LEDGER_DIR / "README.md").is_file())
        self.assertTrue(os.access(LEDGER_DIR / "robotests" / "run.sh", os.X_OK))

    def test_launcher_manifest_declares_direct_boot_ledger_service_and_provider(self) -> None:
        root = ET.parse(LAUNCHER_DIR / "AndroidManifest.xml").getroot()
        perms = {el.attrib.get(ANDROID_NS + "name") for el in root.findall("uses-permission")}
        self.assertIn("android.permission.STATUS_BAR_SERVICE", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        assert app is not None

        services = {
            s.attrib.get(ANDROID_NS + "name"): s for s in app.findall("service")
        }
        svc = services.get("org.vibeos.rams.ledger.LedgerNotificationService")
        self.assertIsNotNone(svc, "RamsLauncher missing LedgerNotificationService")
        assert svc is not None
        self.assertEqual(svc.attrib.get(ANDROID_NS + "directBootAware"), "true")
        self.assertEqual(svc.attrib.get(ANDROID_NS + "exported"), "true")
        self.assertEqual(
            svc.attrib.get(ANDROID_NS + "permission"),
            "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        )

        providers = {
            p.attrib.get(ANDROID_NS + "name"): p for p in app.findall("provider")
        }
        prov = providers.get("org.vibeos.rams.ledger.LedgerCountProvider")
        self.assertIsNotNone(prov, "RamsLauncher missing LedgerCountProvider")
        assert prov is not None
        self.assertEqual(
            prov.attrib.get(ANDROID_NS + "authorities"),
            "org.vibeos.launcher.ledger.counts",
        )
        self.assertEqual(prov.attrib.get(ANDROID_NS + "directBootAware"), "true")
        self.assertEqual(prov.attrib.get(ANDROID_NS + "exported"), "true")
        self.assertEqual(
            prov.attrib.get(ANDROID_NS + "readPermission"),
            "android.permission.STATUS_BAR_SERVICE",
        )

    def test_overlays_disable_heads_up_and_pregrant_listener(self) -> None:
        defs_root = ET.parse(SETTINGS_RRO / "res" / "values" / "defaults.xml").getroot()
        heads_up = defs_root.find("./integer[@name='def_heads_up_enabled']")
        self.assertIsNotNone(heads_up)
        assert heads_up is not None
        self.assertEqual((heads_up.text or "").strip(), "0")

        cfg_root = ET.parse(FRAMEWORK_RRO / "res" / "values" / "config.xml").getroot()
        listeners = cfg_root.find("./string[@name='config_defaultListenerAccessPackages']")
        self.assertIsNotNone(listeners)
        assert listeners is not None
        pkgs = [p.strip() for p in (listeners.text or "").split(":") if p.strip()]
        self.assertIn("org.vibeos.launcher", pkgs)

    def test_ota_upgrade_patch_present_and_preserves_settings_version(self) -> None:
        matches = sorted(PATCH_DIR.glob("*-NotificationManager-SettingsProvider-*.patch"))
        self.assertTrue(matches, "Missing exported frameworks/base OTA upgrade patch for P3.1")
        patch_text = matches[-1].read_text(encoding="utf-8")
        self.assertIn("RamsHeadsUpUpgrade", patch_text)
        self.assertIn("RamsLedgerListenerUpgrade", patch_text)
        self.assertIn("ro.vibeos.ui.rams", patch_text)
        self.assertNotIn("SETTINGS_VERSION =", patch_text)


if __name__ == "__main__":
    unittest.main()
