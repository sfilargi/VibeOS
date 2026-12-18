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

    def test_framework_lock_safety_and_regression_invariants(self):
        ams_path = os.path.join(
            TOP,
            "frameworks/base/apex/jobscheduler/service/java/com/android/server/alarm/"
            "AlarmManagerService.java",
        )
        with open(ams_path, "r", encoding="utf-8") as f:
            ams = f.read()
        # B-1: never call DeviceIdleController.isAppOnWhitelist while holding AlarmManagerService.mLock.
        self.assertIn("mAppStateTracker.isUidPowerSaveExempt(", ams)
        # B-16: never call deprecated isSystemPackage() in isSystemAppForAlignment().
        self.assertNotIn("mPackageManagerInternal.isSystemPackage(", ams)
        # B-18: ACME uses non-wakeup ELAPSED_REALTIME alarm, not uptimeMillis sendEmptyMessageDelayed.
        self.assertIn("mOplusAcmeCheckTrigger", ams)
        self.assertNotIn("sendEmptyMessageDelayed(AlarmHandler.OPLUS_ACME_CHECK", ams)
        # W-05: alarm alignment parses stock XML dynamically and drops hardcoded allowlists.
        self.assertIn("OplusAlarmAlignmentPolicy.loadConfig(", ams)
        alarm_policy_path = os.path.join(
            TOP,
            "frameworks/base/apex/jobscheduler/service/java/com/android/server/alarm/"
            "OplusAlarmAlignmentPolicy.java",
        )
        with open(alarm_policy_path, "r", encoding="utf-8") as f:
            alarm_policy = f.read()
        self.assertNotIn("NORMAL_EXEMPT_PACKAGES", alarm_policy)
        self.assertNotIn("com.whatsapp", alarm_policy)
        self.assertIn("/system_ext/etc/oplus/sys_alarm_filterpackages_list.xml", alarm_policy)

        pms_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/power/"
            "PowerManagerService.java",
        )
        with open(pms_path, "r", encoding="utf-8") as f:
            pms = f.read()
        # B-20: releaseWakeLockInternal must pass release flags 0, never acquire wl.mFlags.
        self.assertNotIn("releaseWakeLockInternal(wl.mLock, wl.mFlags)", pms)
        self.assertIn("releaseWakeLockInternal(wl.mLock, 0)", pms)
        # B-21: WorkChain attribution + policed UID wakeup in updateUidProcStateInternal.
        self.assertIn("collectWorkSourceUids(", pms)
        self.assertIn("mOplusScreenOffPolicy.isUidPoliced(uid)", pms)
        # B-33: ACTION_USER_PRESENT must observe UserHandle.ALL.
        self.assertIn("registerReceiverAsUser(", pms)
        # W-18: no silent catch (RuntimeException ignored) on exemption queries; skip cycle on error.
        self.assertNotIn("catch (RuntimeException ignored)", pms)
        self.assertIn("exemptionCheckFailed", pms)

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
