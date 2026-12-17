# SPDX-License-Identifier: Apache-2.0
"""Host tests and contract checks for macan 5G/NR (W1.13) and Dual-SIM (W1.14)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
VIBEOS = os.path.join(TOP, "vendor/vibeos")
NR_DUALSIM = os.path.join(VIBEOS, "devices/macan/nr-dualsim")
DEVICE_MK = os.path.join(VIBEOS, "devices/macan/device.mk")
SEPOLICY = os.path.join(VIBEOS, "devices/macan/sepolicy/local/private")
PATCH = os.path.join(
    VIBEOS,
    "patches/frameworks/opt/telephony/"
    "0001-DisplayInfoController-optional-Oplus-NR-icon-overrid.patch",
)
RUN = os.path.join(NR_DUALSIM, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class NrDualSimTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVAC) and os.path.exists(RUN),
        "needs the source tree's JDK",
    )
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_manifest_identity_and_permissions(self):
        root = ET.parse(os.path.join(NR_DUALSIM, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.get("package"), "org.vibeos.macan.nrdualsim")
        self.assertEqual(root.get(ANDROID_NS + "sharedUserId"), "android.uid.system")
        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.get(ANDROID_NS + "persistent"), "true")
        self.assertEqual(app.get(ANDROID_NS + "directBootAware"), "true")

    def test_app_guards_system_user_and_never_touches_isubsys_radio(self):
        with open(os.path.join(NR_DUALSIM, "src/org/vibeos/macan/nrdualsim/NrDualSimApp.java")) as f:
            self.assertIn("UserHandle.USER_SYSTEM", f.read())

        for root_dir, _, files in os.walk(os.path.join(NR_DUALSIM, "src")):
            for name in files:
                if name.endswith(".java"):
                    with open(os.path.join(root_dir, name)) as f:
                        src = f.read()
                    self.assertNotIn(
                        "ISubsysRadio",
                        src,
                        f"{name} must not touch ISubsysRadio (callback owned by VibeOSRfExposure)",
                    )

    def test_sepolicy_and_device_mk_wiring(self):
        with open(os.path.join(SEPOLICY, "vibeos_nr_dualsim_app.te")) as f:
            te = f.read()
        self.assertIn("type vibeos_nr_dualsim_app", te)
        self.assertIn("hal_client_domain(vibeos_nr_dualsim_app, hal_telephony)", te)
        self.assertIn("get_prop(vibeos_nr_dualsim_app, oplus_nw_exported_system_prop)", te)

        with open(os.path.join(SEPOLICY, "seapp_contexts")) as f:
            self.assertIn(
                "name=org.vibeos.macan.nrdualsim domain=vibeos_nr_dualsim_app",
                f.read(),
            )

        with open(os.path.join(NR_DUALSIM, "nr-dualsim.mk")) as f:
            mk = f.read()
        self.assertIn("PRODUCT_PACKAGES += VibeOSMacanNrDualSim", mk)
        self.assertIn("ro.vibeos.telephony.oplus_nr_icon=true", mk)

        with open(DEVICE_MK) as f:
            self.assertIn("devices/macan/nr-dualsim/nr-dualsim.mk", f.read())

    def test_display_info_controller_patch_is_gated_off_by_default(self):
        with open(PATCH) as f:
            patch = f.read()
        self.assertIn('PROP_OPLUS_NR_ICON = "ro.vibeos.telephony.oplus_nr_icon"', patch)
        self.assertIn("SystemProperties.getBoolean(PROP_OPLUS_NR_ICON, false)", patch)
        self.assertIn("VALID_DISPLAY_INFO_SET.contains", patch)
        # W-23: transient MODIFY_PHONE_STATE-gated IPC with Binder death link; no Settings.Global tunnel.
        diff_body = patch.split("\ndiff --git ", 1)[1]
        self.assertNotIn("Settings.Global", diff_body)
        self.assertNotIn("vibeos_nr_icon_override_slot", diff_body)
        self.assertIn("Manifest.permission.MODIFY_PHONE_STATE", diff_body)
        self.assertIn("linkToDeath", diff_body)
        self.assertIn('"org.vibeos.telephony.action.NR_ICON_OVERRIDE"', diff_body)
        self.assertIn('"org.vibeos.telephony.action.REQUEST_NR_ICON_OVERRIDE"', diff_body)

    def test_dsda_forwarding_ipc_contract_matches_rfexposure(self):
        root = ET.parse(os.path.join(NR_DUALSIM, "AndroidManifest.xml")).getroot()
        uses = {p.get(ANDROID_NS + "name") for p in root.findall("uses-permission")}
        self.assertIn("org.vibeos.rfexposure.permission.MSIM_SUB_MODE", uses)

        app = root.find("application")
        recvs = [
            r for r in app.findall("receiver")
            if r.get(ANDROID_NS + "name") == ".MsimSubModeReceiver"
        ]
        self.assertEqual(len(recvs), 1)
        self.assertEqual(
            recvs[0].get(ANDROID_NS + "permission"),
            "org.vibeos.rfexposure.permission.MSIM_SUB_MODE",
        )
        actions = [
            a.get(ANDROID_NS + "name")
            for f in recvs[0].findall("intent-filter")
            for a in f.findall("action")
        ]
        self.assertIn("org.vibeos.rfexposure.action.MSIM_SUB_MODE_CHANGED", actions)

        # Ensure IPC string constants stay in lockstep between VibeOSRfExposure and NrDualSim
        with open(os.path.join(
            VIBEOS,
            "devices/macan/rfexposure/core/org/vibeos/rfexposure/MsimSubModeForwarder.java",
        )) as f:
            rf_src = f.read()
        with open(os.path.join(
            NR_DUALSIM,
            "core/org/vibeos/macan/nrdualsim/NrDualSimContract.java",
        )) as f:
            nr_src = f.read()
        for token in (
            '"org.vibeos.rfexposure.permission.MSIM_SUB_MODE"',
            '"org.vibeos.rfexposure.action.MSIM_SUB_MODE_CHANGED"',
            '"org.vibeos.rfexposure.action.REQUEST_MSIM_SUB_MODE"',
            '"slot"',
            '"msim_sub_mode"',
            '"dsda_tx_mode"',
            '"indication_type"',
            '"source"',
            '"timestamp_ms"',
            '"refresh"',
        ):
            self.assertIn(token, rf_src)
            self.assertIn(token, nr_src)

    def test_release16_hardening_invariants(self):
        # W-23: transient IPC drops the Settings.Global tunnel and makes reboot-cleanup patch 0002 unnecessary.
        patch2 = os.path.join(
            VIBEOS,
            "patches/frameworks/opt/telephony/"
            "0002-DisplayInfoController-do-not-load-stale-persisted-Op.patch",
        )
        self.assertFalse(
            os.path.exists(patch2),
            "Patch 0002 should be removed once transient IPC replaces Settings.Global",
        )

        # Ensure IPC string constants stay in lockstep between DisplayInfoController and NrDualSimContract.
        with open(PATCH) as f:
            patch1 = f.read()
        with open(os.path.join(
            NR_DUALSIM,
            "core/org/vibeos/macan/nrdualsim/NrDualSimContract.java",
        )) as f:
            nr_contract = f.read()
        for token in (
            '"org.vibeos.telephony.action.NR_ICON_OVERRIDE"',
            '"org.vibeos.telephony.action.REQUEST_NR_ICON_OVERRIDE"',
            '"slot"',
            '"nr_icon_override"',
            '"client_token"',
        ):
            self.assertIn(token, patch1)
            self.assertIn(token, nr_contract)
        self.assertNotIn("vibeos_nr_icon_override_slot", nr_contract)

        src_dir = os.path.join(NR_DUALSIM, "src/org/vibeos/macan/nrdualsim")
        with open(os.path.join(src_dir, "NrDualSimController.java")) as f:
            ctrl = f.read()
        # Sentinel init so startup always emits initial transient override state.
        self.assertIn("Integer.MIN_VALUE, Integer.MIN_VALUE", ctrl)
        self.assertNotIn("vibeos_nr_icon_override_slot", ctrl)
        self.assertIn("ACTION_NR_ICON_OVERRIDE", ctrl)
        self.assertIn("ACTION_REQUEST_NR_ICON_OVERRIDE", ctrl)
        self.assertIn("mNrIconClientToken", ctrl)
        # A-5: async worker snapshot/dump APIs
        self.assertIn("void requestSnapshot(", ctrl)
        self.assertIn("void requestDumpStatus(", ctrl)
        # A-6: skip vendor property read once forwarded MsimSubMode arrived
        self.assertIn("mMsimTracker.hasForwarded()", ctrl)

        # A-5: Settings activity checks system user, avoids worker-thread requireActivity()
        with open(os.path.join(src_dir, "NrDualSimSettingsActivity.java")) as f:
            act = f.read()
        self.assertIn("um.isSystemUser()", act)
        self.assertNotIn("requireActivity().runOnUiThread", act)
        self.assertIn("requestSnapshot", act)

        with open(os.path.join(src_dir, "DumpReceiver.java")) as f:
            dump = f.read()
        self.assertIn("goAsync()", dump)
        self.assertIn("requestDumpStatus", dump)

        # A-7: all 3 HAL classes delegate non-app binder transactions to super.onTransact
        for hal in ("OplusRadioHal.java", "QtiRadioHal.java", "QtiRadioConfigHal.java"):
            with open(os.path.join(src_dir, hal)) as f:
                hsrc = f.read()
            self.assertEqual(
                hsrc.count("super.onTransact(code, data, reply, flags)"),
                2,
                f"{hal} must delegate system transactions in both ResponseStub and IndicationStub",
            )
