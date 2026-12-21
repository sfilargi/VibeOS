# SPDX-License-Identifier: Apache-2.0
"""Runs the audio HAL shim's Java host tests (devices/macan/audio/tests) with the tree's JDK."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
AUDIO = os.path.join(TOP, "vendor/vibeos/devices/macan/audio")
RUN = os.path.join(AUDIO, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class AudioJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_app_guards_system_user_and_no_horae_hook(self):
        with open(os.path.join(AUDIO, "src/org/vibeos/macan/audio/AudioApp.java")) as f:
            app_src = f.read()
        self.assertIn("UserHandle.USER_SYSTEM", app_src)
        self.assertFalse(os.path.exists(os.path.join(AUDIO, "src/org/vibeos/macan/audio/HoraeClient.java")))

    def test_controller_forwards_ringer_mode_via_aosp_broadcast(self):
        with open(os.path.join(AUDIO, "src/org/vibeos/macan/audio/AudioController.java")) as f:
            ctrl_src = f.read()
        self.assertIn("AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION", ctrl_src)
        self.assertIn("AudioParamsPolicy.ringerModeParam(mAudioManager.getRingerModeInternal())", ctrl_src)
