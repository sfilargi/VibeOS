# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsCalendar (vendor/vibeos/apps/Calendar)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
CAL_DIR = os.path.join(TOP, "vendor/vibeos/apps/Calendar")
SYSCONFIG = os.path.join(TOP, "vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml")
RUN = os.path.join(CAL_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsCalendarHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_calendar_math_and_rrule_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(CAL_DIR):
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

    def test_android_bp_overrides_calendar_and_uses_rams_defaults(self):
        with open(os.path.join(CAL_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "RamsCalendarLib"', bp)
        self.assertIn('name: "RamsCalendar"', bp)
        self.assertIn('overrides: ["Calendar"]', bp)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp)
        self.assertIn('sdk_version: "current"', bp)
        self.assertIn('min_sdk_version: "35"', bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn("default-permissions-org.vibeos.calendar.xml", bp)

    def test_manifest_intents_permissions_and_reminder_receiver(self):
        manifest_path = os.path.join(CAL_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.calendar")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        self.assertIn("android.permission.READ_CALENDAR", perms)
        self.assertIn("android.permission.WRITE_CALENDAR", perms)
        self.assertIn("android.permission.POST_NOTIFICATIONS", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}enableOnBackInvokedCallback"), "true")

        acts = app.findall("activity")
        self.assertEqual(len(acts), 1)
        act = acts[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".CalendarActivity")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}exported"), "true")
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}screenOrientation"), "portrait")
        self.assertIn("orientation", act.attrib.get(f"{ANDROID_NS}configChanges", ""))

        has_launcher = False
        has_insert_edit = False
        for flt in act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
                has_launcher = True
            if "android.intent.action.INSERT" in actions and "android.intent.action.EDIT" in actions:
                has_insert_edit = True
        self.assertTrue(has_launcher, "CalendarActivity missing MAIN/LAUNCHER filter")
        self.assertTrue(has_insert_edit, "CalendarActivity missing INSERT/EDIT filter")

        receivers = app.findall("receiver")
        self.assertEqual(len(receivers), 1)
        rec = receivers[0]
        self.assertEqual(rec.attrib.get(f"{ANDROID_NS}name"), ".CalendarReminderReceiver")
        self.assertEqual(rec.attrib.get(f"{ANDROID_NS}exported"), "true")
        has_reminder = False
        for flt in rec.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            schemes = {d.attrib.get(f"{ANDROID_NS}scheme") for d in flt.findall("data")}
            if "android.intent.action.EVENT_REMINDER" in actions and "content" in schemes:
                has_reminder = True
        self.assertTrue(has_reminder, "CalendarReminderReceiver missing EVENT_REMINDER filter")

    def test_sysconfig_marks_calendar_unstopped(self):
        root = ET.parse(SYSCONFIG).getroot()
        entries = {
            e.attrib.get("package"): e.attrib.get("stopped")
            for e in root.findall("initial-package-state")
        }
        self.assertEqual(entries.get("org.vibeos.calendar"), "false")

    def test_robotests_configured_for_rng_sdk36(self):
        props_path = os.path.join(CAL_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(CAL_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(CAL_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(CAL_DIR, "robotests/run.sh"), os.X_OK))
