# SPDX-License-Identifier: Apache-2.0
"""Host tests for OpenEUICC macan follow-up fixes (W-02 + U-01):
1. Macan RRO config_es10x_mss_default=255 + one-time legacy preference migration
2. Prefer TelephonyManagerApduInterface (IRadioSim) for eUICCs even when
   isRemovable==true, close ISD-R immediately after profile switch, propagate
   isEs10=true in PhoneInterfaceManager, and verify slot power-cycle workaround
   is removed
3. On-demand SM-DS OpenEuiccService.onGetDefaultDownloadableSubscriptionList
"""

import os
import re
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.normpath(os.path.join(VIBEOS, "..", ".."))
OPENEUICC = os.path.join(TREE, "packages", "apps", "OpenEUICC")
TELEPHONY = os.path.join(TREE, "packages", "services", "Telephony")
MACAN_ESIM = os.path.join(VIBEOS, "devices", "macan", "esim")
MACAN_RRO = os.path.join(MACAN_ESIM, "overlay")
KOTLINC = os.path.join(TREE, "external", "kotlinc", "bin", "kotlinc")
JAVA = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
JUNIT_JAR = os.path.join(TREE, "prebuilts", "metalava", "junit", "junit", "4.13.2", "junit-4.13.2.jar")
HAMCREST_JAR = os.path.join(
    TREE, "prebuilts", "metalava", "org", "hamcrest", "hamcrest-core", "1.3", "hamcrest-core-1.3.jar"
)
KOTLIN_STDLIB = os.path.join(TREE, "external", "kotlinc", "lib", "kotlin-stdlib.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class EsimFollowupHostTests(unittest.TestCase):
    def test_macan_openeuicc_rro_sets_mss_255_and_drops_power_cycle_flag(self):
        # 1. Macan static product RRO
        with open(os.path.join(MACAN_RRO, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn('name: "VibeOSMacanOpenEuiccRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        man = ET.parse(os.path.join(MACAN_RRO, "AndroidManifest.xml")).getroot()
        self.assertEqual(man.get("package"), "org.vibeos.overlay.macan.openeuiccres")
        overlay = man.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(overlay.get(f"{ANDROID_NS}targetPackage"), "im.angry.openeuicc")
        self.assertEqual(overlay.get(f"{ANDROID_NS}targetName"), "OpenEUICC")
        self.assertEqual(overlay.get(f"{ANDROID_NS}isStatic"), "true")
        self.assertGreater(int(overlay.get(f"{ANDROID_NS}priority", "0")), 980)

        cfg = ET.parse(os.path.join(MACAN_RRO, "res", "values", "config.xml")).getroot()
        ints = {el.get("name"): el.text for el in cfg.findall("integer")}
        bools = {el.get("name"): el.text for el in cfg.findall("bool")}
        self.assertEqual(ints.get("config_es10x_mss_default"), "255")
        self.assertNotIn("config_power_cycle_slot_on_switch_refresh", bools)

        # 2. Wired in macan esim.mk (not in product-wide VibeOS UI overlay)
        with open(os.path.join(MACAN_ESIM, "esim.mk"), encoding="utf-8") as f:
            mk = f.read()
        self.assertIn("VibeOSMacanOpenEuiccRes", mk)

        vibe_cfg = ET.parse(
            os.path.join(VIBEOS, "ui", "overlays", "openeuicc-res", "res", "values", "config.xml")
        ).getroot()
        self.assertIsNone(vibe_cfg.find("integer[@name='config_es10x_mss_default']"))
        self.assertIsNone(vibe_cfg.find("bool[@name='config_power_cycle_slot_on_switch_refresh']"))

        # 3. Upstream OpenEUICC defaults remain safe no-ops for other devices and
        #    slot power-cycle flag is removed.
        if os.path.isdir(OPENEUICC):
            oe_cfg = ET.parse(
                os.path.join(OPENEUICC, "app-common", "src", "main", "res", "values", "config.xml")
            ).getroot()
            oe_ints = {el.get("name"): el.text for el in oe_cfg.findall("integer")}
            oe_bools = {el.get("name"): el.text for el in oe_cfg.findall("bool")}
            self.assertEqual(oe_ints.get("config_es10x_mss_default"), "63")
            self.assertNotIn("config_power_cycle_slot_on_switch_refresh", oe_bools)

            ov = ET.parse(
                os.path.join(OPENEUICC, "app-common", "src", "main", "res", "values", "overlayable.xml")
            ).getroot()
            items = {(el.get("type"), el.get("name")) for el in ov.findall(".//item")}
            self.assertIn(("integer", "config_es10x_mss_default"), items)
            self.assertNotIn(("bool", "config_power_cycle_slot_on_switch_refresh"), items)

    @unittest.skipUnless(
        os.path.isdir(OPENEUICC)
        and os.path.exists(KOTLINC)
        and os.path.exists(JAVA)
        and os.path.exists(JUNIT_JAR),
        "needs OpenEUICC checkout, kotlinc, JDK, and JUnit",
    )
    def test_kotlin_mss_migration_and_channel_selection_unit_tests(self):
        with tempfile.TemporaryDirectory() as tmp:
            jar_path = os.path.join(tmp, "esim-followup-tests.jar")
            util_main = os.path.join(
                OPENEUICC, "app-common", "src", "main", "java", "im", "angry", "openeuicc", "util"
            )
            util_test = os.path.join(
                OPENEUICC, "app-common", "src", "test", "java", "im", "angry", "openeuicc", "util"
            )
            srcs = [
                os.path.join(util_main, "Es10xMssMigration.kt"),
                os.path.join(util_main, "EuiccChannelSelectionPolicy.kt"),
                os.path.join(util_test, "Es10xMssMigrationTest.kt"),
                os.path.join(util_test, "EuiccChannelSelectionPolicyTest.kt"),
            ]
            env = os.environ.copy()
            env["JAVA_HOME"] = os.path.dirname(os.path.dirname(JAVA))
            cp = f"{JUNIT_JAR}:{HAMCREST_JAR}"
            compile_cmd = [KOTLINC, "-cp", cp, "-d", jar_path] + srcs
            res = subprocess.run(compile_cmd, capture_output=True, text=True, env=env)
            self.assertEqual(res.returncode, 0, res.stdout + res.stderr)

            run_cmd = [
                JAVA,
                "-cp",
                f"{jar_path}:{KOTLIN_STDLIB}:{cp}",
                "org.junit.runner.JUnitCore",
                "im.angry.openeuicc.util.Es10xMssMigrationTest",
                "im.angry.openeuicc.util.EuiccChannelSelectionPolicyTest",
            ]
            run = subprocess.run(run_cmd, capture_output=True, text=True, env=env)
            self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
            self.assertIn("OK (", run.stdout)

    def test_iradiosim_channel_selection_is_es10_close_and_no_power_cycle_workaround(self):
        if not os.path.isdir(OPENEUICC):
            self.skipTest("packages/apps/OpenEUICC not fetched in this checkout")

        # 1. PrivilegedEuiccChannelFactory prefers TelephonyManager (IRadioSim) when isEuicc==true
        factory_path = os.path.join(
            OPENEUICC,
            "app",
            "src",
            "main",
            "java",
            "im",
            "angry",
            "openeuicc",
            "core",
            "PrivilegedEuiccChannelFactory.kt",
        )
        with open(factory_path, encoding="utf-8") as f:
            factory = f.read()
        self.assertIn("EuiccChannelSelectionPolicy.shouldTryOmapiFirst(", factory)
        self.assertIn("isEuicc = port.card.isEuicc", factory)

        # 2. Slot power-cycle workaround is completely removed from PrivilegedEuiccChannelManager
        #    and ProfileSwitchRefresh.kt is deleted.
        mgr_path = os.path.join(
            OPENEUICC,
            "app",
            "src",
            "main",
            "java",
            "im",
            "angry",
            "openeuicc",
            "core",
            "PrivilegedEuiccChannelManager.kt",
        )
        with open(mgr_path, encoding="utf-8") as f:
            mgr = f.read()
        self.assertNotIn("setSimPowerStateForSlot", mgr)
        self.assertNotIn("CARD_POWER_DOWN", mgr)
        self.assertNotIn("CARD_POWER_UP", mgr)
        self.assertNotIn("ensureModemReloadedAfterSwitch", mgr)
        self.assertFalse(
            os.path.exists(
                os.path.join(
                    OPENEUICC,
                    "app-common",
                    "src",
                    "main",
                    "java",
                    "im",
                    "angry",
                    "openeuicc",
                    "util",
                    "ProfileSwitchRefresh.kt",
                )
            )
        )

        # 3. EuiccChannelManagerService closes ISD-R immediately after profile switch
        #    and notifies SubscriptionManager after reconnect, with zero power-cycle fallback.
        svc_mgr_path = os.path.join(
            OPENEUICC,
            "app-common",
            "src",
            "main",
            "java",
            "im",
            "angry",
            "openeuicc",
            "service",
            "EuiccChannelManagerService.kt",
        )
        with open(svc_mgr_path, encoding="utf-8") as f:
            svc_mgr = f.read()
        self.assertNotIn("config_power_cycle_slot_on_switch_refresh", svc_mgr)
        self.assertNotIn("ensureModemReloadedAfterSwitch", svc_mgr)
        self.assertIn("euiccChannelManager.closeChannelsForPort(slotId, portId)", svc_mgr)
        self.assertIn("euiccChannelManager.notifyEuiccProfilesChanged(logicalSlotId)", svc_mgr)
        self.assertIn("throw SwitchingProfilesRefreshException()", svc_mgr)

        # 4. PhoneInterfaceManager propagates isEs10=true on ISD-R transmit and close.
        if os.path.isdir(TELEPHONY):
            pim_path = os.path.join(
                TELEPHONY, "src", "com", "android", "phone", "PhoneInterfaceManager.java"
            )
            with open(pim_path, encoding="utf-8") as f:
                pim = f.read()
            self.assertIn("mEs10LogicalChannels", pim)
            self.assertIn("AID_ISDR.equals(", pim)
            self.assertIn("uiccProfile.iccCloseLogicalChannel(\n                                    channelId, true /* isEs10 */", pim)
            self.assertIn("true /* isEs10Command */", pim)

        # 5. OpenEuiccService.onGetDefaultDownloadableSubscriptionList remains intact.
        euicc_svc_path = os.path.join(
            OPENEUICC,
            "app",
            "src",
            "main",
            "java",
            "im",
            "angry",
            "openeuicc",
            "service",
            "OpenEuiccService.kt",
        )
        with open(euicc_svc_path, encoding="utf-8") as f:
            euicc_svc = f.read()
        m = re.search(
            r"override fun onGetDefaultDownloadableSubscriptionList\(.*?\n    \}",
            euicc_svc,
            re.DOTALL,
        )
        self.assertIsNotNone(m)
        body = m.group(0)
        self.assertIn("RESULT_MUST_DEACTIVATE_SIM", body)
        self.assertIn("SmdsDiscoveryRunner.discover(", body)
        self.assertIn("SmdsDiscoveryPolicy.classifyDefaultListResult(", body)
        self.assertNotIn(".eID", body)
        for forbidden in ("WorkManager", "JobScheduler", "AlarmManager", "PeriodicWorkRequest"):
            self.assertNotIn(forbidden, euicc_svc)

    def test_patches_present_and_clean(self):
        oe_patches = os.path.join(VIBEOS, "patches", "packages", "apps", "OpenEUICC")
        patch_0005 = sorted(f for f in os.listdir(oe_patches) if f.startswith("0005-") and f.endswith(".patch"))
        self.assertEqual(len(patch_0005), 1, f"Expected one 0005-*.patch in {oe_patches}, got {patch_0005}")

        tel_patches = os.path.join(VIBEOS, "patches", "packages", "services", "Telephony")
        patch_0001 = sorted(f for f in os.listdir(tel_patches) if f.startswith("0001-") and f.endswith(".patch"))
        self.assertEqual(len(patch_0001), 1, f"Expected one 0001-*.patch in {tel_patches}, got {patch_0001}")


if __name__ == "__main__":
    unittest.main()
