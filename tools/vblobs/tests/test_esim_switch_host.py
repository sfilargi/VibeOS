# SPDX-License-Identifier: Apache-2.0
"""Runs the eSIM switch app's Java host tests and manifest/lifecycle/SELinux checks."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
MACAN = os.path.join(TOP, "vendor/vibeos/devices/macan")
ESIM_SWITCH = os.path.join(MACAN, "esim-switch")
RUN = os.path.join(ESIM_SWITCH, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class EsimSwitchJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_lifecycle_and_single_user(self):
        root = ET.parse(os.path.join(ESIM_SWITCH, "AndroidManifest.xml")).getroot()
        perms = {e.get(f"{ANDROID_NS}name") for e in root.findall("uses-permission")}
        self.assertIn("android.permission.WAKE_LOCK", perms)
        self.assertIn("android.permission.FOREGROUND_SERVICE", perms)
        self.assertIn("android.permission.INTERACT_ACROSS_USERS", perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        receivers = {r.get(f"{ANDROID_NS}name"): r for r in app.findall("receiver")}
        self.assertEqual(receivers[".BootReceiver"].get(f"{ANDROID_NS}singleUser"), "true")

        services = {s.get(f"{ANDROID_NS}name"): s for s in app.findall("service")}
        self.assertIn(".EsimSwitchService", services)
        self.assertEqual(
            services[".EsimSwitchService"].get(f"{ANDROID_NS}foregroundServiceType"),
            "shortService",
        )
        self.assertEqual(
            services[".EsimSwitchService"].get(f"{ANDROID_NS}exported"),
            "false",
        )

    def test_nonblocking_binder_and_receiver_hardening(self):
        with open(os.path.join(ESIM_SWITCH, "src/org/vibeos/macan/esimswitch/HalBinder.java")) as f:
            hal_binder = f.read()
        self.assertIn("ServiceManager.checkService(", hal_binder)
        self.assertNotIn("waitForDeclaredService", hal_binder)

        with open(os.path.join(ESIM_SWITCH, "src/org/vibeos/macan/esimswitch/BootReceiver.java")) as f:
            boot_rx = f.read()
        self.assertIn("UserHandle.USER_SYSTEM", boot_rx)
        self.assertIn("goAsync()", boot_rx)

        with open(os.path.join(ESIM_SWITCH, "src/org/vibeos/macan/esimswitch/EsimSwitchActivity.java")) as f:
            activity = f.read()
        self.assertIn("Context.RECEIVER_NOT_EXPORTED", activity)
        self.assertNotIn("Context.RECEIVER_EXPORTED", activity)

        with open(os.path.join(ESIM_SWITCH, "src/org/vibeos/macan/esimswitch/EsimSwitchController.java")) as f:
            ctrl = f.read()
        self.assertNotIn("running with wake lock only", ctrl)
        self.assertNotIn("runForegroundSwitch(targetGpio, null)", ctrl)
        self.assertIn("FAILED_FOREGROUND_SERVICE", ctrl)

    def test_selinux_narrows_hal_esim_client_off_system_app(self):
        sepolicy_dir = os.path.join(MACAN, "sepolicy/local/private")
        with open(os.path.join(sepolicy_dir, "oem_core.te")) as f:
            oem_core = f.read()
        self.assertNotIn("typeattribute system_app hal_esim_client", oem_core)

        with open(os.path.join(sepolicy_dir, "vibeos_esim_switch_app.te")) as f:
            app_te = f.read()
        self.assertIn("typeattribute vibeos_esim_switch_app hal_esim_client;", app_te)
        self.assertIn("hal_client_domain(vibeos_esim_switch_app, hal_telephony)", app_te)

        with open(os.path.join(ESIM_SWITCH, "src/org/vibeos/macan/esimswitch/OplusEsimHal.java")) as f:
            hal = f.read()
        self.assertIn("TX_SET_MODEM_ESIM_STATUS", hal)
        self.assertIn("notifyViaOplusRadio", hal)

        with open(os.path.join(sepolicy_dir, "seapp_contexts")) as f:
            seapp = f.read()
        self.assertIn("name=org.vibeos.macan.esimswitch domain=vibeos_esim_switch_app", seapp)
