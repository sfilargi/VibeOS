"""Host verification for P4.1: RamsSettings app, Keyboard sync, and VibeOSRamsSettingsRes RRO."""

import pathlib
import subprocess
import unittest
import xml.etree.ElementTree as ET


REPO = pathlib.Path(__file__).resolve().parents[3]
TOP = REPO.parents[1]
SETTINGS_DIR = REPO / "apps" / "Settings"
KEYBOARD_DIR = REPO / "apps" / "Keyboard"
OVERLAY_DIR = REPO / "ui" / "overlays" / "settings-res"
NFC_SETTINGS_OVERLAY_DIR = REPO / "devices" / "macan" / "nfc-se" / "overlay" / "settings-res"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsSettingsHostTests(unittest.TestCase):
    def test_pure_jvm_settings_logic_unit_tests(self):
        res = subprocess.run(
            ["bash", str(SETTINGS_DIR / "tests" / "run.sh")],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(
            res.returncode,
            0,
            f"RamsSettings pure-JVM tests failed:\nSTDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}",
        )
        self.assertIn("OK (", res.stdout)

    def test_settings_bp_and_zero_material(self):
        bp = (SETTINGS_DIR / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "RamsSettingsLib"', bp)
        self.assertIn('name: "RamsSettings"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"RamsDesignSystem"', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('"privapp-permissions-org.vibeos.settings.xml"', bp)
        self.assertIn('"default-permissions-org.vibeos.settings.xml"', bp)
        self.assertNotIn("material", bp.lower())

        for kt in sorted((SETTINGS_DIR / "src").rglob("*.kt")):
            text = kt.read_text(encoding="utf-8")
            self.assertNotIn("androidx.compose.material", text, f"Material import in {kt}")
            self.assertNotIn("com.google.android.material", text, f"Material import in {kt}")

    def test_settings_manifest_actions_and_migration_receiver(self):
        root = ET.parse(SETTINGS_DIR / "AndroidManifest.xml").getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.settings")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")

        acts = {a.attrib.get(f"{ANDROID_NS}name"): a for a in app.findall("activity")}
        self.assertIn(".SettingsActivity", acts)
        actions = set()
        categories = set()
        for f in acts[".SettingsActivity"].findall("intent-filter"):
            for el in f.findall("action"):
                actions.add(el.attrib.get(f"{ANDROID_NS}name"))
            for el in f.findall("category"):
                categories.add(el.attrib.get(f"{ANDROID_NS}name"))
        self.assertIn("android.intent.action.MAIN", actions)
        self.assertIn("android.intent.category.LAUNCHER", categories)
        self.assertIn("org.vibeos.settings.ACTION_INTERNET", actions)
        self.assertIn("org.vibeos.settings.ACTION_BLUETOOTH", actions)
        self.assertIn("org.vibeos.settings.ACTION_BATTERY", actions)
        self.assertIn("org.vibeos.settings.ACTION_NOTIFICATIONS", actions)
        # Must NOT hijack external android.settings.* deep links (kept on com.android.settings).
        for act_name in actions:
            self.assertFalse(
                act_name.startswith("android.settings."),
                f"RamsSettings must not intercept {act_name}",
            )

        recs = {r.attrib.get(f"{ANDROID_NS}name"): r for r in app.findall("receiver")}
        self.assertIn(".SettingsLauncherMigrationReceiver", recs)
        rec = recs[".SettingsLauncherMigrationReceiver"]
        self.assertEqual(rec.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        rec_actions = {
            el.attrib.get(f"{ANDROID_NS}name")
            for f in rec.findall("intent-filter")
            for el in f.findall("action")
        }
        self.assertIn("android.intent.action.PRE_BOOT_COMPLETED", rec_actions)
        self.assertIn("android.intent.action.LOCKED_BOOT_COMPLETED", rec_actions)

    def test_privapp_permissions_all_declared_and_privileged(self):
        manifest_root = ET.parse(SETTINGS_DIR / "AndroidManifest.xml").getroot()
        manifest_perms = {
            el.attrib.get(f"{ANDROID_NS}name")
            for el in manifest_root.findall("uses-permission")
        }
        priv_root = ET.parse(
            SETTINGS_DIR / "etc" / "privapp-permissions-org.vibeos.settings.xml"
        ).getroot()
        block = priv_root.find("privapp-permissions")
        self.assertIsNotNone(block)
        self.assertEqual(block.attrib.get("package"), "org.vibeos.settings")
        priv_perms = {el.attrib.get("name") for el in block.findall("permission")}
        self.assertTrue(priv_perms.issubset(manifest_perms))

        fw_manifest = TOP / "frameworks" / "base" / "core" / "res" / "AndroidManifest.xml"
        if fw_manifest.is_file():
            fw_root = ET.parse(fw_manifest).getroot()
            levels = {
                el.attrib.get(f"{ANDROID_NS}name"): el.attrib.get(f"{ANDROID_NS}protectionLevel", "")
                for el in fw_root.findall("permission")
            }
            for perm in priv_perms:
                self.assertIn(
                    "privileged",
                    levels.get(perm, ""),
                    f"Non-privileged permission {perm} listed in privapp-permissions",
                )

    def test_keyboard_sync_contract_matches_rams_keyboard(self):
        settings_logic = (SETTINGS_DIR / "src" / "org" / "vibeos" / "settings" / "SettingsLogic.kt").read_text(
            encoding="utf-8"
        )
        kbd_lang = (KEYBOARD_DIR / "src" / "org" / "vibeos" / "keyboard" / "KeyboardLanguage.kt").read_text(
            encoding="utf-8"
        )
        for key in (
            "vibeos_keyboard_languages",
            "vibeos_keyboard_word_suggestions",
            "vibeos_keyboard_clipboard_history",
        ):
            self.assertIn(key, settings_logic)
            self.assertIn(key, kbd_lang)

    def test_settings_res_overlay_paper_day_night_parity_no_styles_and_no_collision(self):
        manifest = ET.parse(OVERLAY_DIR / "AndroidManifest.xml").getroot()
        self.assertEqual(manifest.attrib.get("package"), "org.vibeos.overlay.rams.settingsres")
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}targetPackage"), "com.android.settings")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}isStatic"), "true")
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}priority"), "980")

        # Never declare <style> overlays in RROs (no merge; full replacement bug from R15).
        for xml_path in (OVERLAY_DIR / "res").rglob("*.xml"):
            tree = ET.parse(xml_path).getroot()
            self.assertEqual(
                len(tree.findall("style")),
                0,
                f"Disallowed <style> overlay in {xml_path}",
            )

        day_colors = {
            e.attrib["name"]: e.text.strip().upper()
            for e in ET.parse(OVERLAY_DIR / "res" / "values" / "colors.xml").getroot().findall("color")
        }
        night_colors = {
            e.attrib["name"]: e.text.strip().upper()
            for e in ET.parse(OVERLAY_DIR / "res" / "values-night" / "colors.xml").getroot().findall("color")
        }
        self.assertGreater(len(day_colors), 50)
        self.assertEqual(day_colors, night_colors, "Day and night colors must be identical")
        self.assertEqual(day_colors["settingslib_materialColorBackground"], "#FF000000")
        self.assertEqual(day_colors["settingslib_materialColorSurface"], "#FF000000")
        self.assertEqual(day_colors["settingslib_materialColorOnSurface"], "#FFF4ECDB")

        # Zero resource-name collision with macan's nfc-se settings-res overlay
        if NFC_SETTINGS_OVERLAY_DIR.is_dir():
            nfc_names = set()
            for xml_path in (NFC_SETTINGS_OVERLAY_DIR / "res").rglob("*.xml"):
                for el in ET.parse(xml_path).getroot():
                    if "name" in el.attrib:
                        nfc_names.add(el.attrib["name"])
            self.assertEqual(set(day_colors.keys()) & nfc_names, set())

    def test_robotests_and_readmes_present(self):
        props = (SETTINGS_DIR / "robotests" / "config" / "robolectric.properties").read_text(encoding="utf-8")
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue((SETTINGS_DIR / "robotests" / "run.sh").is_file())
        self.assertTrue((SETTINGS_DIR / "README.md").is_file())
        self.assertTrue((OVERLAY_DIR / "README.md").is_file())

    def test_rams_mk_and_sysconfig_wiring(self):
        rams_mk = (REPO / "ui" / "rams.mk").read_text(encoding="utf-8")
        self.assertIn("RamsSettings", rams_mk)
        self.assertIn("VibeOSRamsSettingsRes", rams_mk)
        self.assertNotIn("RamsSettingsRoboApp", rams_mk)
        self.assertNotIn("RamsSettingsRoboTests", rams_mk)

        sysconfig = ET.parse(REPO / "ui" / "config" / "sysconfig-vibeos-rams.xml").getroot()
        unstopped = {
            e.attrib.get("package"): e.attrib.get("stopped")
            for e in sysconfig.findall("initial-package-state")
        }
        self.assertEqual(unstopped.get("org.vibeos.settings"), "false")

    def test_aosp_settings_reachability_targets_and_migration_scope(self):
        # Verify AOSP Settings manifest exports every target RamsSettings launches, and that
        # disabling the launcher alias (Settings) never disables SettingsHomepageActivity or FallbackHome.
        aosp_manifest = TOP / "packages" / "apps" / "Settings" / "AndroidManifest.xml"
        if aosp_manifest.is_file():
            root = ET.parse(aosp_manifest).getroot()
            app = root.find("application")
            self.assertIsNotNone(app)
            activities = {
                a.attrib.get(f"{ANDROID_NS}name"): a for a in app.findall("activity")
            }
            aliases = {
                a.attrib.get(f"{ANDROID_NS}name"): a for a in app.findall("activity-alias")
            }

            # Launcher alias is separate from SettingsHomepageActivity and FallbackHome
            self.assertIn("Settings", aliases)
            self.assertEqual(
                aliases["Settings"].attrib.get(f"{ANDROID_NS}targetActivity"),
                ".homepage.SettingsHomepageActivity",
            )

            # SettingsHomepageActivity exported & handles android.settings.SETTINGS
            homepage = activities.get(".homepage.SettingsHomepageActivity")
            self.assertIsNotNone(homepage)
            self.assertEqual(homepage.attrib.get(f"{ANDROID_NS}exported"), "true")
            homepage_actions = {
                el.attrib.get(f"{ANDROID_NS}name")
                for f in homepage.findall("intent-filter")
                for el in f.findall("action")
            }
            self.assertIn("android.settings.SETTINGS", homepage_actions)

            # FallbackHome exported & handles CATEGORY_HOME
            fallback = activities.get(".FallbackHome")
            self.assertIsNotNone(fallback)
            self.assertEqual(fallback.attrib.get(f"{ANDROID_NS}exported"), "true")

            # Credential provider / Passwords & passkeys activity exported
            accounts = activities.get(".Settings$AccountDashboardActivity")
            self.assertIsNotNone(accounts)
            self.assertEqual(accounts.attrib.get(f"{ANDROID_NS}exported"), "true")

            # Screen color temperature activity exported (patch 0005 wrapping patch 0004 fragment)
            cct_act = activities.get(".Settings$OplusScreenColorTemperatureActivity")
            self.assertIsNotNone(cct_act)
            self.assertEqual(cct_act.attrib.get(f"{ANDROID_NS}exported"), "true")
            cct_actions = {
                el.attrib.get(f"{ANDROID_NS}name")
                for f in cct_act.findall("intent-filter")
                for el in f.findall("action")
            }
            self.assertIn("org.vibeos.settings.OPLUS_SCREEN_COLOR_TEMPERATURE_SETTINGS", cct_actions)
            cct_meta = {
                m.attrib.get(f"{ANDROID_NS}name"): m.attrib.get(f"{ANDROID_NS}value")
                for m in cct_act.findall("meta-data")
            }
            self.assertEqual(
                cct_meta.get("com.android.settings.FRAGMENT_CLASS"),
                "com.android.settings.display.OplusScreenColorTemperatureFragment",
            )

        # Verify PlusKey companion activity is exported and handles ACTION_SETTINGS
        pluskey_manifest = REPO / "devices" / "macan" / "pluskey" / "AndroidManifest.xml"
        if pluskey_manifest.is_file():
            pk_root = ET.parse(pluskey_manifest).getroot()
            self.assertEqual(pk_root.attrib.get("package"), "org.vibeos.macan.pluskey")
            pk_acts = {
                a.attrib.get(f"{ANDROID_NS}name"): a
                for a in pk_root.find("application").findall("activity")
            }
            pk_act = pk_acts.get(".PlusKeySettingsActivity")
            self.assertIsNotNone(pk_act)
            self.assertEqual(pk_act.attrib.get(f"{ANDROID_NS}exported"), "true")
            pk_actions = {
                el.attrib.get(f"{ANDROID_NS}name")
                for f in pk_act.findall("intent-filter")
                for el in f.findall("action")
            }
            self.assertIn("org.vibeos.macan.pluskey.ACTION_SETTINGS", pk_actions)

        # Verify exported patch 0005 exists in vendor/vibeos/patches/packages/apps/Settings/
        patch_0005 = list(
            (REPO / "patches" / "packages" / "apps" / "Settings").glob("0005-*.patch")
        )
        self.assertEqual(len(patch_0005), 1, "Expected 0005 Settings patch exporting OplusScreenColorTemperatureActivity")

        # Verify RamsSettings wires Adaptive tone, Screen color temperature, Plus key,
        # Passwords and passkeys, and More settings without hijacking android.settings.*.
        screens = (SETTINGS_DIR / "src" / "org" / "vibeos" / "settings" / "SettingsScreens.kt").read_text(
            encoding="utf-8"
        )
        for label in (
            '"Adaptive tone"',
            '"Screen color temperature"',
            '"Plus key"',
            '"Passwords and passkeys"',
            '"More settings"',
        ):
            self.assertIn(label, screens)

        migration_src = (
            SETTINGS_DIR / "src" / "org" / "vibeos" / "settings" / "SettingsLauncherMigration.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("AOSP_SETTINGS_LAUNCHER_ALIAS", migration_src)
        self.assertNotIn("SettingsHomepageActivity\")", migration_src)
        self.assertNotIn("FallbackHome\")", migration_src)

    def test_release20_security_and_sepolicy_fixes(self):
        # A-3: ro.vibeos.ui. must be labeled exported_system_prop so platform_app (RamsSettings) can read it.
        prop_contexts = (REPO / "sepolicy" / "private" / "property_contexts").read_text(encoding="utf-8")
        self.assertRegex(
            prop_contexts,
            r"(?m)^ro\.vibeos\.ui\.\s+u:object_r:exported_system_prop:s0\b",
        )

        # A-12: MANAGE_USERS must not be requested or allowlisted by RamsSettings.
        manifest_text = (SETTINGS_DIR / "AndroidManifest.xml").read_text(encoding="utf-8")
        privapp_text = (
            SETTINGS_DIR / "etc" / "privapp-permissions-org.vibeos.settings.xml"
        ).read_text(encoding="utf-8")
        self.assertNotIn("android.permission.MANAGE_USERS", manifest_text)
        self.assertNotIn("android.permission.MANAGE_USERS", privapp_text)

        # A-2 & A-12: Erase phone enforces isAdminUser + DISALLOW_FACTORY_RESET + credential confirmation,
        # and Hardware controls are gated to admin users.
        activity_src = (
            SETTINGS_DIR / "src" / "org" / "vibeos" / "settings" / "SettingsActivity.kt"
        ).read_text(encoding="utf-8")
        repo_src = (
            SETTINGS_DIR / "src" / "org" / "vibeos" / "settings" / "SettingsRepository.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("createConfirmEraseCredentialIntent()", activity_src)
        self.assertIn("confirmEraseLauncher.launch(", activity_src)
        self.assertIn("UserManager.DISALLOW_FACTORY_RESET", repo_src)
        self.assertIn("isAdminUser()", repo_src)

        # A-12: OplusScreenColorTemperatureFragment finishes immediately when oplus_cct is disabled.
        cct_frag = (
            TOP
            / "packages"
            / "apps"
            / "Settings"
            / "src"
            / "com"
            / "android"
            / "settings"
            / "display"
            / "OplusScreenColorTemperatureFragment.java"
        )
        if cct_frag.is_file():
            frag_src = cct_frag.read_text(encoding="utf-8")
            self.assertIn("OplusAdaptiveTonePreferenceController.isFeatureAvailable()", frag_src)

    def test_open_source_licences_screen_mentions_browser_maps_and_copyleft_apps(self):
        screens_src = (
            SETTINGS_DIR / "src" / "org" / "vibeos" / "settings" / "SettingsScreens.kt"
        ).read_text(encoding="utf-8")
        for want in (
            "VibeOS Browser",
            "chrome://credits",
            "OpenStreetMap",
            "ODbL-1.0",
            "https://www.openstreetmap.org/copyright",
            "https://opendatacommons.org/licenses/odbl/1-0/",
            "StavFido2 and OpenEUICC",
        ):
            self.assertIn(want, screens_src)


if __name__ == "__main__":
    unittest.main()
