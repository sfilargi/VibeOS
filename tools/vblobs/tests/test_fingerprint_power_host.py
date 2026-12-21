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

    def test_system_server_reads_oplus_fingerprint_props_like_stock(self):
        # Patch 0012 resolves the UDFPS type/geometry from persist.vendor.fingerprint.*
        # (oppo_fingerprint_prop). Stock CPH2771 system_ext_sepolicy.cil:27369 grants
        # system_server read; without it the sensor stayed POWER_BUTTON on release 37
        # (SystemUI udfpsBounds=null, 2026-12-21).
        te = os.path.join(TOP, "vendor/vibeos/devices/macan/sepolicy/local/private/oem_core.te")
        with open(te, "r", encoding="utf-8") as f:
            rules = [l.strip() for l in f if l.strip() and not l.lstrip().startswith("#")]
        self.assertIn("get_prop(system_server, oppo_fingerprint_prop)", rules)
        ctx = os.path.join(TOP, "vendor/vibeos/devices/macan/sepolicy/private/property_contexts")
        with open(ctx, "r", encoding="utf-8") as f:
            labels = {tuple(l.split()[:2]) for l in f if l.strip() and not l.startswith("#")}
        for prop in ("persist.vendor.fingerprint.sensor_type",
                     "persist.vendor.fingerprint.optical.sensorlocation",
                     "persist.vendor.fingerprint.optical.iconsize"):
            self.assertIn((prop, "u:object_r:oppo_fingerprint_prop:s0"), labels)
