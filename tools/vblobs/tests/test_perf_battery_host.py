# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan per-SKU ZRAM hardware config and removed OxygenOS perf policies."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
PERF_DIR = os.path.join(TOP, "vendor/vibeos/devices/macan/perf-battery")
RUN = os.path.join(PERF_DIR, "tests/run.sh")


class PerfBatteryHostTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(RUN), "perf-battery test runner not present")
    def test_zram_config_host_tests(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_framework_overlay_enables_auto_power_modes(self):
        cfg = os.path.join(TOP, "vendor/vibeos/ui/overlays/framework-res/res/values/config.xml")
        root = ET.parse(cfg).getroot()
        vals = {el.attrib["name"]: (el.text or "").strip()
                for el in root.findall("bool")}
        self.assertEqual(vals.get("config_enableAutoPowerModes"), "true")

    def test_perf_battery_mk_sets_mmd_zram_without_oxygen_policies(self):
        with open(os.path.join(PERF_DIR, "perf-battery.mk"), "r", encoding="utf-8") as f:
            mk = f.read()
        for expected in [
            "vibeos_zram_config",
            "mmd.zram.enabled=true",
            "mmd.zram.size=12884901888",
            "mmd.zram.comp_algorithm=zstdn",
            "mmd.zram.device_priority=32758",
            "mmd.zram.writeback.enabled=true",
            "mmd.zram.writeback.device_size=6442450944",
        ]:
            self.assertIn(expected, mk)
        for forbidden in [
            "VibeOSMacanRamExpand",
            "ro.vibeos.perf.alarm_align",
            "ro.vibeos.perf.wakelock_screenoff",
            "ro.vibeos.perf.battery_saver_stock",
        ]:
            self.assertNotIn(forbidden, mk)

    def test_framework_oplus_perf_policies_removed(self):
        for deleted in (
            "frameworks/base/apex/jobscheduler/service/java/com/android/server/alarm/OplusAlarmAlignmentPolicy.java",
            "frameworks/base/services/core/java/com/android/server/power/OplusScreenOffPowerPolicy.java",
            "frameworks/base/services/core/java/com/android/server/power/batterysaver/OplusBatterySaverPolicy.java",
            "frameworks/base/services/core/java/com/android/server/display/brightness/clamper/OplusLowPowerBrightnessConfig.java",
        ):
            self.assertFalse(os.path.exists(os.path.join(TOP, deleted)), deleted)

        for rel, token in (
            ("frameworks/base/apex/jobscheduler/service/java/com/android/server/alarm/AlarmManagerService.java", "OplusAlarmAlignment"),
            ("frameworks/base/services/core/java/com/android/server/power/PowerManagerService.java", "OplusScreenOff"),
            ("frameworks/base/services/core/java/com/android/server/power/batterysaver/BatterySaverPolicy.java", "OplusBatterySaver"),
            ("frameworks/base/services/core/java/com/android/server/display/brightness/clamper/BrightnessLowPowerModeModifier.java", "OplusLowPowerBrightnessConfig"),
        ):
            with open(os.path.join(TOP, rel), "r", encoding="utf-8") as f:
                self.assertNotIn(token, f.read(), rel)

    def test_zram_sepolicy_clean_and_ramexpand_removed(self):
        pc_path = os.path.join(
            TOP, "vendor/vibeos/devices/macan/sepolicy/local/private/property_contexts"
        )
        with open(pc_path, "r", encoding="utf-8") as f:
            pc = f.read()
        self.assertIn("sys.vibeos.zram.", pc)
        self.assertIn("vibeos_zram_boot_prop", pc)
        self.assertNotIn("persist.sys.oplus.nandswap", pc)

        self.assertFalse(os.path.exists(
            os.path.join(TOP, "vendor/vibeos/devices/macan/sepolicy/local/private/vibeos_ramexpand_app.te")
        ))
        self.assertFalse(os.path.exists(os.path.join(PERF_DIR, "app")))
