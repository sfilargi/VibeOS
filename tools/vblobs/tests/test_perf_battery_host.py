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
    @unittest.skipUnless(os.path.exists(RUN), "perf-battery test runner not present")
    def test_junit_and_zram_config(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("test result: ok.", r.stdout)
        self.assertIn("0 failed", r.stdout)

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

    def test_framework_oplus_perf_policies_removed(self):
        # Alarm alignment (0023/0038/0067/0074), screen-off wakelock policing
        # (0024/0039/0047/0069), and battery-saver / low-power brightness policies
        # (0030/0061) removed in favour of unmodified AOSP.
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

    def test_ramexpand_sepolicy_and_manifest_invariants(self):
        pc_path = os.path.join(
            TOP, "vendor/vibeos/devices/macan/sepolicy/local/private/property_contexts"
        )
        with open(pc_path, "r", encoding="utf-8") as f:
            pc = f.read()
        # B-23: sys.vibeos.zram.* must be split into vibeos_zram_boot_prop.
        self.assertIn("sys.vibeos.zram.", pc)
        self.assertIn("vibeos_zram_boot_prop", pc)

        te_path = os.path.join(
            TOP, "vendor/vibeos/devices/macan/sepolicy/local/private/vibeos_ramexpand_app.te"
        )
        with open(te_path, "r", encoding="utf-8") as f:
            te = f.read()
        self.assertNotIn("vibeos_zram_boot_prop", te)

        manifest_path = os.path.join(PERF_DIR, "app/AndroidManifest.xml")
        with open(manifest_path, "r", encoding="utf-8") as f:
            manifest = f.read()
        # B-35: primary_profile_only hides dead RAM tile on secondary users.
        self.assertIn("primary_profile_only", manifest)

        # Rust rewrite invariants: RamExpandCore.java removed, JNI lib wired via jni_libs.
        self.assertFalse(os.path.exists(
            os.path.join(PERF_DIR, "app/core/org/vibeos/macan/ramexpand/RamExpandCore.java")))
        with open(os.path.join(PERF_DIR, "app/Android.bp"), "r", encoding="utf-8") as f:
            app_bp = f.read()
        self.assertIn("libvibeos_ramexpand_jni", app_bp)
        self.assertIn("libvibeos_ramexpand_core", app_bp)
        self.assertIn("libvibeos_ramexpand_core_test", app_bp)
