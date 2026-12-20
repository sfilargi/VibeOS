# SPDX-License-Identifier: Apache-2.0
"""Host tests for devices/macan/sensors (MacanSensorsHalTest gtest suite)."""

import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
RUN = os.path.join(TOP, "vendor/vibeos/devices/macan/sensors/tests/run.sh")
BIN = os.path.join(TOP, "out/host/linux-x86/nativetest64/MacanSensorsHalTest/MacanSensorsHalTest")


class MacanSensorsHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(BIN), "needs built MacanSensorsHalTest")
    def test_macan_sensors_hal_gtest(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("[  PASSED  ]", r.stdout)


if __name__ == "__main__":
    unittest.main()
