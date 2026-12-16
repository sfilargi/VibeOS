# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsClock (vendor/vibeos/apps/Clock)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
CLOCK_DIR = os.path.join(TOP, "vendor/vibeos/apps/Clock")
SYSCONFIG_XML = os.path.join(TOP, "vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml")
RUN = os.path.join(CLOCK_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsClockHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_alarm_schedule_and_buffers_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(CLOCK_DIR):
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

    def test_android_bp_overrides_deskclock_and_uses_compose_defaults(self):
        with open(os.path.join(CLOCK_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsClockLib"', bp)
        self.assertIn('name: "RamsClock"', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('"DeskClock"', bp)
        self.assertIn('"AlarmClock"', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('"privapp-permissions-org.vibeos.clock.xml"', bp)

    def test_privapp_permissions_match_manifest_and_framework_levels(self):
        manifest_root = ET.parse(os.path.join(CLOCK_DIR, "AndroidManifest.xml")).getroot()
        manifest_perms = {
            el.attrib.get(f"{ANDROID_NS}name")
            for el in manifest_root.findall("uses-permission")
        }
        self.assertIn("android.permission.START_ACTIVITIES_FROM_BACKGROUND", manifest_perms)
        self.assertIn("android.permission.SCHEDULE_EXACT_ALARM", manifest_perms)

        priv_path = os.path.join(CLOCK_DIR, "etc/privapp-permissions-org.vibeos.clock.xml")
        self.assertTrue(os.path.isfile(priv_path), "Missing privapp-permissions-org.vibeos.clock.xml")
        priv_root = ET.parse(priv_path).getroot()
        block = priv_root.find("privapp-permissions")
        self.assertIsNotNone(block)
        self.assertEqual(block.attrib.get("package"), "org.vibeos.clock")
        priv_perms = {el.attrib.get("name") for el in block.findall("permission")}
        self.assertIn("android.permission.START_ACTIVITIES_FROM_BACKGROUND", priv_perms)
        self.assertIn("android.permission.SCHEDULE_EXACT_ALARM", priv_perms)
        self.assertTrue(priv_perms.issubset(manifest_perms))

        fw_manifest = os.path.join(TOP, "frameworks/base/core/res/AndroidManifest.xml")
        if os.path.isfile(fw_manifest):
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
            for perm in manifest_perms:
                if "privileged" in levels.get(perm, ""):
                    self.assertIn(
                        perm,
                        priv_perms,
                        f"Privileged manifest permission {perm} missing from privapp-permissions",
                    )

    def test_bundled_direct_boot_alarm_sounds_are_distinct_ogg_files(self):
        raw_dir = os.path.join(CLOCK_DIR, "res/raw")
        payloads = {}
        for filename in ("alarm_bell.ogg", "alarm_chime.ogg", "alarm_tone.ogg"):
            path = os.path.join(raw_dir, filename)
            self.assertTrue(os.path.isfile(path), f"Missing bundled alarm tone {path}")
            with open(path, "rb") as f:
                data = f.read()
            self.assertGreater(len(data), 1024, f"Alarm tone {filename} unexpectedly tiny")
            self.assertTrue(data.startswith(b"OggS"), f"Alarm tone {filename} is not an Ogg file")
            payloads[filename] = data
        self.assertEqual(len(set(payloads.values())), 3, "Bell, Chime, and Tone must be distinct")

    def test_manifest_direct_boot_ringing_and_alarmclock_intents(self):
        manifest_path = os.path.join(CLOCK_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.clock")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.RamsOS")

        ringing = None
        for act in app.findall("activity"):
            if act.attrib.get(f"{ANDROID_NS}name") == ".ClockRingingActivity":
                ringing = act
        self.assertIsNotNone(ringing, "Missing .ClockRingingActivity")
        self.assertEqual(ringing.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(ringing.attrib.get(f"{ANDROID_NS}showWhenLocked"), "true")
        self.assertEqual(ringing.attrib.get(f"{ANDROID_NS}turnScreenOn"), "true")

        # Verify AlarmBootReceiver handles Direct Boot and clock/timezone changes.
        boot_actions = set()
        for rcv in app.findall("receiver"):
            if rcv.attrib.get(f"{ANDROID_NS}name") == ".AlarmBootReceiver":
                self.assertEqual(rcv.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
                for flt in rcv.findall("intent-filter"):
                    for act in flt.findall("action"):
                        boot_actions.add(act.attrib.get(f"{ANDROID_NS}name"))
        for expected in (
            "android.intent.action.LOCKED_BOOT_COMPLETED",
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.TIME_SET",
            "android.intent.action.TIMEZONE_CHANGED",
        ):
            self.assertIn(expected, boot_actions)

        # Verify all standard AlarmClock API actions are handled.
        api_actions = set()
        for tag in ("activity", "activity-alias"):
            for elem in app.findall(tag):
                for flt in elem.findall("intent-filter"):
                    for act in flt.findall("action"):
                        api_actions.add(act.attrib.get(f"{ANDROID_NS}name"))
        for expected in (
            "android.intent.action.SET_ALARM",
            "android.intent.action.SET_TIMER",
            "android.intent.action.SHOW_ALARMS",
            "android.intent.action.SHOW_TIMERS",
            "android.intent.action.DISMISS_ALARM",
            "android.intent.action.SNOOZE_ALARM",
        ):
            self.assertIn(expected, api_actions, f"Missing AlarmClock action {expected}")

    def test_sysconfig_marks_clock_unstopped(self):
        root = ET.parse(SYSCONFIG_XML).getroot()
        unstopped = {
            elem.attrib.get("package"): elem.attrib.get("stopped")
            for elem in root.findall("initial-package-state")
        }
        self.assertEqual(unstopped.get("org.vibeos.clock"), "false")

    def test_robotests_configured_for_rng_sdk36(self):
        props_path = os.path.join(CLOCK_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(CLOCK_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(CLOCK_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(CLOCK_DIR, "robotests/run.sh"), os.X_OK))
