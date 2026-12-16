# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsPhone (vendor/vibeos/apps/Phone, P4.6 + P4.7)."""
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
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.USE_FULL_SCREEN_INTENT",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_PHONE_CALL",
            "android.permission.WAKE_LOCK",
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

        # Verify P4.7 ROLE_DIALER required InCallService component.
        incall_svc = next(
            (s for s in app.findall("service") if s.attrib.get(f"{ANDROID_NS}name") == ".incall.RamsInCallService"),
            None,
        )
        self.assertIsNotNone(incall_svc, "Missing ROLE_DIALER required RamsInCallService")
        self.assertEqual(incall_svc.attrib.get(f"{ANDROID_NS}permission"), "android.permission.BIND_INCALL_SERVICE")
        self.assertEqual(incall_svc.attrib.get(f"{ANDROID_NS}exported"), "true")
        self.assertEqual(incall_svc.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(incall_svc.attrib.get(f"{ANDROID_NS}foregroundServiceType"), "phoneCall")
        svc_meta = {
            m.attrib.get(f"{ANDROID_NS}name"): m.attrib.get(f"{ANDROID_NS}value")
            for m in incall_svc.findall("meta-data")
        }
        self.assertEqual(svc_meta.get("android.telecom.IN_CALL_SERVICE_UI"), "true")
        self.assertNotEqual(svc_meta.get("android.telecom.IN_CALL_SERVICE_CAR_MODE_UI"), "true")
        svc_actions = {
            a.attrib.get(f"{ANDROID_NS}name")
            for flt in incall_svc.findall("intent-filter")
            for a in flt.findall("action")
        }
        self.assertIn("android.telecom.InCallService", svc_actions)

        # Verify P4.7 InCallActivity (showWhenLocked, turnScreenOn, directBootAware).
        incall_act = next(
            (a for a in app.findall("activity") if a.attrib.get(f"{ANDROID_NS}name") == ".incall.InCallActivity"),
            None,
        )
        self.assertIsNotNone(incall_act, "Missing InCallActivity")
        self.assertEqual(incall_act.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(incall_act.attrib.get(f"{ANDROID_NS}showWhenLocked"), "true")
        self.assertEqual(incall_act.attrib.get(f"{ANDROID_NS}turnScreenOn"), "true")
        self.assertEqual(incall_act.attrib.get(f"{ANDROID_NS}excludeFromRecents"), "true")
        self.assertEqual(incall_act.attrib.get(f"{ANDROID_NS}exported"), "false")
        self.assertEqual(incall_act.attrib.get(f"{ANDROID_NS}launchMode"), "singleInstance")

        # Verify internal CallStyle action receiver.
        action_rx = next(
            (r for r in app.findall("receiver") if r.attrib.get(f"{ANDROID_NS}name") == ".incall.CallActionReceiver"),
            None,
        )
        self.assertIsNotNone(action_rx, "Missing CallActionReceiver")
        self.assertEqual(action_rx.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(action_rx.attrib.get(f"{ANDROID_NS}exported"), "false")

    def test_role_dialer_overlay_sysconfig_and_rams_mk_wiring(self):
        cfg_root = ET.parse(
            os.path.join(TOP, "vendor/vibeos/ui/overlays/framework-res/res/values/config.xml")
        ).getroot()
        strings = {s.attrib.get("name"): (s.text or "").strip() for s in cfg_root.findall("string")}
        self.assertEqual(strings.get("config_defaultDialer"), "org.vibeos.phone")

        sys_root = ET.parse(
            os.path.join(TOP, "vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml")
        ).getroot()
        unstopped = {
            e.attrib.get("package"): e.attrib.get("stopped")
            for e in sys_root.findall("initial-package-state")
        }
        self.assertEqual(unstopped.get("org.vibeos.phone"), "false")

        with open(os.path.join(TOP, "vendor/vibeos/ui/rams.mk"), encoding="utf-8") as f:
            rams_mk = f.read()
        self.assertIn("RamsPhone", rams_mk)
        self.assertIn("VibeOSRamsTelecomRes", rams_mk)
        self.assertNotIn("RamsPhoneRoboApp", rams_mk)
        self.assertNotIn("RamsPhoneRoboTests", rams_mk)

    def test_telecom_rro_pins_system_incall_and_dialer_classes_to_manifest(self):
        rro_dir = os.path.join(TOP, "vendor/vibeos/ui/overlays/telecom-res")
        with open(os.path.join(rro_dir, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("runtime_resource_overlay", bp)
        self.assertIn('name: "VibeOSRamsTelecomRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        rro_manifest = ET.parse(os.path.join(rro_dir, "AndroidManifest.xml")).getroot()
        overlay = rro_manifest.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(
            overlay.attrib.get(f"{ANDROID_NS}targetPackage"),
            "com.android.server.telecom.resources",
        )
        self.assertEqual(
            overlay.attrib.get(f"{ANDROID_NS}targetName"),
            "TelecomLibCustomization",
        )
        self.assertEqual(overlay.attrib.get(f"{ANDROID_NS}isStatic"), "true")
        priority = int(overlay.attrib.get(f"{ANDROID_NS}priority", "0"))
        self.assertGreater(priority, 900)

        rro_cfg = ET.parse(os.path.join(rro_dir, "res/values/config.xml")).getroot()
        rro_strings = {
            s.attrib.get("name"): (s.text or "").strip()
            for s in rro_cfg.findall("string")
        }

        # Resolve RamsPhone manifest component class names and pin both Telecom RRO strings to them.
        phone_manifest = ET.parse(os.path.join(PHONE_DIR, "AndroidManifest.xml")).getroot()
        pkg = phone_manifest.attrib["package"]
        app = phone_manifest.find("application")
        self.assertIsNotNone(app)

        def resolve_class(name):
            if not name:
                return ""
            if name.startswith("."):
                return pkg + name
            if "." not in name:
                return f"{pkg}.{name}"
            return name

        incall_services = {}
        for svc in app.findall("service"):
            cls = resolve_class(svc.attrib.get(f"{ANDROID_NS}name"))
            meta = {
                m.attrib.get(f"{ANDROID_NS}name"): m.attrib.get(f"{ANDROID_NS}value")
                for m in svc.findall("meta-data")
            }
            if (
                svc.attrib.get(f"{ANDROID_NS}permission") == "android.permission.BIND_INCALL_SERVICE"
                and meta.get("android.telecom.IN_CALL_SERVICE_UI") == "true"
            ):
                incall_services[cls] = svc

        exported_activities = {
            resolve_class(act.attrib.get(f"{ANDROID_NS}name"))
            for act in app.findall("activity")
            if act.attrib.get(f"{ANDROID_NS}exported") == "true"
        }

        incall_class = rro_strings.get("incall_default_class")
        dialer_class = rro_strings.get("dialer_default_class")
        self.assertEqual(incall_class, "org.vibeos.phone.incall.RamsInCallService")
        self.assertEqual(dialer_class, "org.vibeos.phone.PhoneActivity")
        self.assertIn(
            incall_class,
            incall_services,
            "incall_default_class must match a BIND_INCALL_SERVICE UI service in RamsPhone's manifest",
        )
        self.assertIn(
            dialer_class,
            exported_activities,
            "dialer_default_class must match an exported activity in RamsPhone's manifest",
        )

        # Ensure zero key collision with macan's hardware Telecom RRO.
        macan_cfg_path = os.path.join(
            TOP,
            "vendor/vibeos/devices/macan/overlay/VibeOSMacanTelecomRes/res/values/config.xml",
        )
        if os.path.exists(macan_cfg_path):
            macan_cfg = ET.parse(macan_cfg_path).getroot()
            macan_keys = {el.attrib.get("name") for el in macan_cfg}
            rro_keys = {el.attrib.get("name") for el in rro_cfg}
            self.assertEqual(
                rro_keys & macan_keys,
                set(),
                f"Key collision with VibeOSMacanTelecomRes: {rro_keys & macan_keys}",
            )

        # Ensure both overlaid strings are declared overlayable in AOSP Telecomm.
        overlayable_path = os.path.join(TOP, "packages/services/Telecomm/res/values/overlayable.xml")
        if os.path.exists(overlayable_path):
            ov_root = ET.parse(overlayable_path).getroot()
            ov_group = next(
                (o for o in ov_root.findall("overlayable") if o.attrib.get("name") == "TelecomLibCustomization"),
                None,
            )
            self.assertIsNotNone(ov_group)
            allowed_strings = {
                item.attrib.get("name")
                for policy in ov_group.findall("policy")
                for item in policy.findall("item")
                if item.attrib.get("type") == "string"
            }
            self.assertIn("incall_default_class", allowed_strings)
            self.assertIn("dialer_default_class", allowed_strings)

    def test_robotests_and_readme_present(self):
        props_path = os.path.join(PHONE_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(PHONE_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(PHONE_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(PHONE_DIR, "robotests/run.sh"), os.X_OK))
