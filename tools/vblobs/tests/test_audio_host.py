# SPDX-License-Identifier: Apache-2.0
"""Runs the audio app's Java host tests (devices/macan/audio/tests) with the tree's JDK."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
AUDIO = os.path.join(TOP, "vendor/vibeos/devices/macan/audio")
RUN = os.path.join(AUDIO, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class AudioJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_declares_protected_broadcast(self):
        root = ET.parse(os.path.join(AUDIO, "AndroidManifest.xml")).getroot()
        protected = {
            el.get(ANDROID_NS + "name")
            for el in root.findall("protected-broadcast")
        }
        self.assertIn("android.media.ACTION_AUDIO_NCSTATE_UPDATE", protected)

    def test_app_guards_system_user_and_horae_checks_transact(self):
        with open(os.path.join(AUDIO, "src/org/vibeos/macan/audio/AudioApp.java")) as f:
            app_src = f.read()
        self.assertIn("UserHandle.USER_SYSTEM", app_src)
        with open(os.path.join(AUDIO, "src/org/vibeos/macan/audio/HoraeClient.java")) as f:
            horae_src = f.read()
        self.assertIn("if (!b.transact(TX_REGISTER", horae_src)
        self.assertNotIn("reply.readException()", horae_src)

    def test_controller_forwards_ringer_mode_via_aosp_broadcast(self):
        with open(os.path.join(AUDIO, "src/org/vibeos/macan/audio/AudioController.java")) as f:
            ctrl_src = f.read()
        self.assertIn("AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION", ctrl_src)
        self.assertIn("AudioParamsPolicy.ringerModeParam(mAudioManager.getRingerModeInternal())", ctrl_src)
