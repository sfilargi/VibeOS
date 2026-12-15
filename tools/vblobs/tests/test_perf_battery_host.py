# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan perf-battery framework policies and device config."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
PERF_DIR = os.path.join(TOP, "vendor/vibeos/devices/macan/perf-battery")
RUN = os.path.join(PERF_DIR, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class PerfBatteryHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit_and_zram_config(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_framework_overlay_enables_auto_power_modes(self):
        cfg = os.path.join(PERF_DIR, "framework-res/res/values/config.xml")
        root = ET.parse(cfg).getroot()
        vals = {el.attrib["name"]: (el.text or "").strip()
                for el in root.findall("bool")}
        self.assertEqual(vals.get("config_enableAutoPowerModes"), "true")

    def test_perf_battery_mk_sets_mmd_zram_ram_expand_and_gates(self):
        with open(os.path.join(PERF_DIR, "perf-battery.mk"), "r", encoding="utf-8") as f:
            mk = f.read()
        for expected in [
            "VibeOSMacanPerfBatteryFrameworkRes",
            "VibeOSMacanRamExpand",
            "vibeos_zram_config",
            "mmd.zram.enabled=true",
            "mmd.zram.size=12884901888",
            "mmd.zram.comp_algorithm=zstdn",
            "mmd.zram.device_priority=32758",
            "mmd.zram.writeback.enabled=true",
            "mmd.zram.writeback.device_size=6442450944",
            "ro.vibeos.perf.alarm_align=true",
            "ro.vibeos.perf.wakelock_screenoff=true",
            "ro.vibeos.perf.battery_saver_stock=true",
        ]:
            self.assertIn(expected, mk)
