# SPDX-License-Identifier: Apache-2.0
"""Runs the fingerprint-power Java host tests with the tree's JDK."""
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/devices/macan/fingerprint-power/tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class FingerprintPowerJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_fingerprint_aidl_response_handler_enforces_interface_before_super(self):
        handler_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/biometrics/sensors/"
            "fingerprint/aidl/AidlResponseHandler.java",
        )
        with open(handler_path, "r", encoding="utf-8") as f:
            src = f.read()
        tx_block = src[src.index("public boolean onTransact("):]
        enforce_idx = tx_block.index("data.enforceInterface(ISessionCallback.DESCRIPTOR);")
        super_idx = tx_block.index("return super.onTransact(code, data, reply, flags);")
        self.assertLess(enforce_idx, super_idx)
