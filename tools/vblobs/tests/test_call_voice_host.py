# SPDX-License-Identifier: Apache-2.0
"""Runs the call-voice app's Java host tests and checks manifest/wiring contracts."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
CALL_VOICE = os.path.join(TOP, "vendor/vibeos/devices/macan/call-voice")
AUDIO = os.path.join(TOP, "vendor/vibeos/devices/macan/audio")
RUN = os.path.join(CALL_VOICE, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class CallVoiceHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC), "tree JDK not present")
    def test_java_unit_tests(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_injects_sound_privacy_and_qs_tile(self):
        root = ET.parse(os.path.join(CALL_VOICE, "AndroidManifest.xml")).getroot()
        app = root.find("application")
        self.assertIsNotNone(app)

        # Settings > Sound & vibration + stock detail action + QS long-press
        act = app.find("activity")
        self.assertIsNotNone(act)
        actions = {
            a.get(ANDROID_NS + "name")
            for a in act.findall("intent-filter/action")
        }
        self.assertIn("com.android.settings.action.IA_SETTINGS", actions)
        self.assertIn("oplus.intent.action.voice_nc_page_detail", actions)
        self.assertIn("android.service.quicksettings.action.QS_TILE_PREFERENCES", actions)

        sound_cat = [
            m.get(ANDROID_NS + "value")
            for m in act.findall("meta-data")
            if m.get(ANDROID_NS + "name") == "com.android.settings.category"
        ]
        self.assertEqual(sound_cat, ["com.android.settings.category.ia.sound"])

        # Settings > Privacy alias
        alias = app.find("activity-alias")
        self.assertIsNotNone(alias)
        privacy_cat = [
            m.get(ANDROID_NS + "value")
            for m in alias.findall("meta-data")
            if m.get(ANDROID_NS + "name") == "com.android.settings.category"
        ]
        self.assertEqual(privacy_cat, ["com.android.settings.category.ia.privacy"])

        # Quick Settings tile
        svc = app.find("service")
        self.assertIsNotNone(svc)
        self.assertEqual(
            svc.get(ANDROID_NS + "permission"),
            "android.permission.BIND_QUICK_SETTINGS_TILE",
        )
        tile_actions = {
            a.get(ANDROID_NS + "name")
            for a in svc.findall("intent-filter/action")
        }
        self.assertIn("android.service.quicksettings.action.QS_TILE", tile_actions)

    def test_app_guards_system_user_and_audio_delegates_cleanly(self):
        with open(os.path.join(CALL_VOICE, "src/org/vibeos/macan/callvoice/CallVoiceApp.java")) as f:
            self.assertIn("UserHandle.USER_SYSTEM", f.read())

        with open(os.path.join(CALL_VOICE, "call-voice.mk")) as f:
            mk = f.read()
        self.assertIn("ro.vibeos.audio.call_voice_controller=true", mk)
        self.assertIn("VibeOSMacanCallVoice", mk)

        with open(os.path.join(AUDIO, "src/org/vibeos/macan/audio/AudioController.java")) as f:
            self.assertIn("ro.vibeos.audio.call_voice_controller", f.read())

    def test_controller_persists_headset_prefs_in_system_user_and_guards_notifications(self):
        with open(
            os.path.join(CALL_VOICE, "src/org/vibeos/macan/callvoice/CallVoiceController.java")
        ) as f:
            src = f.read()
        self.assertNotIn("userContext.getSharedPreferences", src)
        self.assertIn("mContext.getSharedPreferences(Keys.PREFS_NAME", src)
        self.assertIn("VoiceIsolationPolicy.firstHeadsetPrefKey", src)
        self.assertGreaterEqual(src.count("catch (RuntimeException e)"), 7)
