# SPDX-License-Identifier: Apache-2.0
"""Host tests for the VibePass sync server (vendor/vibeos/services/vibepass-sync): its Go tests, and the compose
file naming the version that `vos sync-server image` builds."""

from __future__ import annotations

import os
import re
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
SERVER = os.path.join(VIBEOS, "services", "vibepass-sync")
GO = os.path.abspath(os.path.join(VIBEOS, "..", "..", "prebuilts", "go", "linux-x86", "bin", "go"))


class SyncServerTest(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(GO), "needs the tree's prebuilts/go")
    def test_go_tests_pass(self):
        r = subprocess.run(["sh", os.path.join(SERVER, "build.sh"), "test"], capture_output=True, text=True,
                           timeout=900)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertRegex(r.stdout, r"(?m)^ok\s+github.com/sfilargi/VibeOS/services/vibepass-sync")

    def test_compose_runs_the_built_version(self):
        with open(os.path.join(SERVER, "VERSION")) as f:
            version = f.read().strip()
        self.assertRegex(version, r"^\d+\.\d+\.\d+$")
        with open(os.path.join(SERVER, "compose.yaml")) as f:
            compose = f.read()
        self.assertIn(f"image: vibepass-sync:{version}\n", compose)
        self.assertIn(f"vibepass-sync-{version}.tar.gz", compose)
        origins = re.findall(r"android:apk-key-hash:[A-Za-z0-9_-]{43}\b", compose)
        self.assertEqual(len(origins), 2, "one VibePass origin per phone (macan, grizzly)")


if __name__ == "__main__":
    unittest.main()
