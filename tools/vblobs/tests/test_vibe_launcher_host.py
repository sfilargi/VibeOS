# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibeLauncher (vendor/vibeos/apps/Launcher)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
LAUNCHER_DIR = os.path.join(TOP, "vendor/vibeos/apps/Launcher")
RUN = os.path.join(LAUNCHER_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class VibeLauncherHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_launcher_catalog_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_imports_or_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
        )
        for root, _, files in os.walk(LAUNCHER_DIR):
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

    def test_android_bp_privileged_system_ext_overrides_launcher3(self):
        with open(os.path.join(LAUNCHER_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "VibeLauncherLib"', bp)
        self.assertIn('name: "VibeLauncher"', bp)
        self.assertIn('"SystemUISharedLib"', bp)
        self.assertIn('defaults: ["VibeCompose-defaults"]', bp)
        self.assertIn("platform_apis: true", bp)
        self.assertIn('certificate: "platform"', bp)
        self.assertIn("privileged: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('"Launcher3QuickStep"', bp)
        self.assertIn('"Launcher3"', bp)
        self.assertIn('"privapp-permissions-org.vibeos.launcher.xml"', bp)
        self.assertIn('"default-permissions-org.vibeos.launcher.xml"', bp)

    def test_manifest_role_home_quickstep_service_and_recents_activity(self):
        manifest_path = os.path.join(LAUNCHER_DIR, "AndroidManifest.xml")
        root = ET.parse(manifest_path).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.launcher")

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}directBootAware"), "true")

        activities = {
            el.attrib.get(f"{ANDROID_NS}name"): el
            for el in app.findall("activity")
        }
        self.assertEqual(set(activities.keys()), {".MainActivity", ".recents.RecentsActivity"})

        main = activities[".MainActivity"]
        self.assertEqual(main.attrib.get(f"{ANDROID_NS}launchMode"), "singleTask")
        self.assertEqual(main.attrib.get(f"{ANDROID_NS}exported"), "true")
        self.assertEqual(main.attrib.get(f"{ANDROID_NS}screenOrientation"), "portrait")
        self.assertEqual(main.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeLauncher.Home")

        home_filter = None
        for flt in main.findall("intent-filter"):
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            self.assertNotIn(
                "android.intent.category.LAUNCHER",
                cats,
                "VibeLauncher must not list itself in All apps",
            )
            if "android.intent.category.HOME" in cats:
                home_filter = flt
        self.assertIsNotNone(home_filter, "MainActivity missing CATEGORY_HOME intent-filter")
        self.assertEqual(home_filter.attrib.get(f"{ANDROID_NS}priority"), "10")
        home_actions = {a.attrib.get(f"{ANDROID_NS}name") for a in home_filter.findall("action")}
        self.assertIn("android.intent.action.MAIN", home_actions)

        recents = activities[".recents.RecentsActivity"]
        self.assertEqual(recents.attrib.get(f"{ANDROID_NS}launchMode"), "singleTask")
        self.assertEqual(recents.attrib.get(f"{ANDROID_NS}excludeFromRecents"), "true")
        self.assertEqual(recents.attrib.get(f"{ANDROID_NS}taskAffinity"), "")
        self.assertEqual(recents.attrib.get(f"{ANDROID_NS}resumeWhilePausing"), "true")
        self.assertEqual(recents.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeLauncher.Home")

        # Verify Theme.VibeLauncher.Home sets transparent wallpaper window attributes.
        styles_root = ET.parse(os.path.join(LAUNCHER_DIR, "res/values/styles.xml")).getroot()
        home_style = styles_root.find("./style[@name='Theme.VibeLauncher.Home']")
        self.assertIsNotNone(home_style, "Missing Theme.VibeLauncher.Home in res/values/styles.xml")
        items = {el.attrib["name"]: (el.text or "").strip() for el in home_style.findall("item")}
        self.assertEqual(items.get("android:windowBackground"), "@android:color/transparent")
        self.assertEqual(items.get("android:windowShowWallpaper"), "true")
        self.assertEqual(items.get("android:windowIsTranslucent"), "false")
        self.assertEqual(items.get("android:colorBackgroundCacheHint"), "@null")

        services = {
            el.attrib.get(f"{ANDROID_NS}name"): el
            for el in app.findall("service")
        }
        self.assertIn(".quickstep.VibeTouchInteractionService", services)
        tis = services[".quickstep.VibeTouchInteractionService"]
        self.assertEqual(tis.attrib.get(f"{ANDROID_NS}directBootAware"), "true")
        self.assertEqual(tis.attrib.get(f"{ANDROID_NS}exported"), "true")
        self.assertEqual(
            tis.attrib.get(f"{ANDROID_NS}permission"),
            "android.permission.STATUS_BAR_SERVICE",
        )
        tis_actions = {
            a.attrib.get(f"{ANDROID_NS}name")
            for f in tis.findall("intent-filter")
            for a in f.findall("action")
        }
        self.assertIn("android.intent.action.QUICKSTEP_SERVICE", tis_actions)

        # EdgeBackGestureHandler reads back_gesture_blocking_activities from the recents package.
        arrays_root = ET.parse(os.path.join(LAUNCHER_DIR, "res/values/arrays.xml")).getroot()
        array_names = {el.attrib.get("name") for el in arrays_root.findall("string-array")}
        self.assertIn("back_gesture_blocking_activities", array_names)

    def test_privapp_and_default_permissions_match_manifest(self):
        manifest_root = ET.parse(os.path.join(LAUNCHER_DIR, "AndroidManifest.xml")).getroot()
        requested = {
            el.attrib.get(f"{ANDROID_NS}name")
            for el in manifest_root.findall("uses-permission")
        }

        privapp_root = ET.parse(
            os.path.join(LAUNCHER_DIR, "etc/privapp-permissions-org.vibeos.launcher.xml")
        ).getroot()
        privapp_block = privapp_root.find("./privapp-permissions[@package='org.vibeos.launcher']")
        self.assertIsNotNone(privapp_block)
        allowlisted = {el.attrib["name"] for el in privapp_block.findall("permission")}
        expected_priv = {
            "android.permission.ACCESS_HIDDEN_PROFILES_FULL",
            "android.permission.ALLOW_SLIPPERY_TOUCHES",
            "android.permission.BIND_APPWIDGET",
            "android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS",
            "android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS",
            "android.permission.READ_SEARCH_INDEXABLES",
            "android.permission.START_TASKS_FROM_RECENTS",
            "android.permission.STOP_APP_SWITCHES",
        }
        self.assertEqual(allowlisted, expected_priv)
        for unused_priv in (
            "android.permission.INTERACT_ACROSS_USERS",
            "android.permission.QUERY_USERS",
            "android.permission.STATUS_BAR",
        ):
            self.assertNotIn(unused_priv, requested)
            self.assertNotIn(unused_priv, allowlisted)
        for required_recents_sig in (
            "android.permission.INTERNAL_SYSTEM_WINDOW",
            "android.permission.MANAGE_ACTIVITY_TASKS",
            "android.permission.MONITOR_INPUT",
            "android.permission.REMOVE_TASKS",
            "android.permission.READ_FRAME_BUFFER",
            "android.permission.STATUS_BAR_SERVICE",
        ):
            self.assertIn(required_recents_sig, requested)
        self.assertIn("android.permission.EXPAND_STATUS_BAR", requested)
        self.assertIn("android.permission.ACCESS_HIDDEN_PROFILES", requested)
        self.assertTrue(allowlisted.issubset(requested))

        default_root = ET.parse(
            os.path.join(LAUNCHER_DIR, "etc/default-permissions-org.vibeos.launcher.xml")
        ).getroot()
        exc = default_root.find("./exception[@package='org.vibeos.launcher']")
        self.assertIsNotNone(exc)
        granted = {
            el.attrib["name"]: el.attrib.get("fixed")
            for el in exc.findall("permission")
        }
        self.assertEqual(granted.get("android.permission.READ_CALENDAR"), "false")
        self.assertIn("android.permission.READ_CALENDAR", requested)
        self.assertEqual(granted.get("android.permission.READ_CONTACTS"), "false")
        self.assertIn("android.permission.READ_CONTACTS", requested)
        self.assertEqual(granted.get("android.permission.READ_MEDIA_IMAGES"), "false")
        self.assertIn("android.permission.READ_MEDIA_IMAGES", requested)

    def test_robotests_configured_for_rng_sdk36(self):
        props_path = os.path.join(LAUNCHER_DIR, "robotests/config/robolectric.properties")
        with open(props_path, encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(LAUNCHER_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(LAUNCHER_DIR, "robotests/run.sh"), os.X_OK))
