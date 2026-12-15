# SPDX-License-Identifier: Apache-2.0
"""Host tests for macan qms-telemetry kill switch and TxPwrAdmin permissions."""

import os
import re
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
MACAN = os.path.join(VIBEOS, "devices", "macan")
INIT_RC = os.path.join(MACAN, "init.vibeos.macan.rc")
VENDOR_PLATFORM_APPS = os.path.join(MACAN, "vendor-platform-apps.xml")
README = os.path.join(MACAN, "telephony-basics", "README")

DCDISABLE_PROP = "persist.vendor.data.qms.qhcp.dcdisable"


def _parse_init_actions(rc_text: str) -> list[tuple[str, list[str]]]:
    """Return list of (trigger_line, command_lines) from an Android init .rc file."""
    actions: list[tuple[str, list[str]]] = []
    current_trigger: str | None = None
    current_cmds: list[str] = []
    for raw in rc_text.splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("on "):
            if current_trigger is not None:
                actions.append((current_trigger, current_cmds))
            current_trigger = line
            current_cmds = []
        elif line.startswith("service ") or line.startswith("import "):
            if current_trigger is not None:
                actions.append((current_trigger, current_cmds))
            current_trigger = None
            current_cmds = []
        elif current_trigger is not None:
            current_cmds.append(line)
    if current_trigger is not None:
        actions.append((current_trigger, current_cmds))
    return actions


class QmsTelemetryConfigTest(unittest.TestCase):
    def test_init_rc_sets_dcdisable_only_when_unset_or_zero_before_qms_starts(self):
        with open(INIT_RC) as f:
            actions = _parse_init_actions(f.read())

        dc_actions = [
            (trig, cmds)
            for trig, cmds in actions
            if any(DCDISABLE_PROP in c for c in cmds)
        ]
        self.assertEqual(
            len(dc_actions),
            2,
            f"Expected exactly two guarded triggers for {DCDISABLE_PROP}, got {dc_actions}",
        )

        triggers = {trig for trig, _ in dc_actions}
        self.assertEqual(
            triggers,
            {
                f'on load_persist_props_action && property:{DCDISABLE_PROP}=""',
                f"on load_persist_props_action && property:{DCDISABLE_PROP}=0",
            },
        )
        for trig, cmds in dc_actions:
            self.assertEqual(cmds, [f"setprop {DCDISABLE_PROP} 1"], f"Unexpected commands for {trig}")

    def test_init_rc_does_not_touch_internal_only_or_smarttx_props(self):
        with open(INIT_RC) as f:
            text = f.read()
        # Internal-build-only or SmartTx FTM props must not be set.
        for forbidden in (
            "persist.vendor.data.qms.qhcp.consents",
            "persist.vendor.data.qms.qhcp.presetlicsn",
            "persist.vendor.data.qms.test.ftm_enable",
        ):
            self.assertNotIn(forbidden, text)

    def test_txpwradmin_retains_observe_grant_revoke_permissions(self):
        # ConsentMonitor.startConsentMonitoring() calls addOnPermissionsChangeListener()
        # without try/catch; removing the grant risks an uncaught SecurityException crash
        # in the persistent .qms process hosting Smart Transmit.
        root = ET.parse(VENDOR_PLATFORM_APPS).getroot()
        txpwr = [
            el for el in root.findall("vendor-platform-app")
            if el.get("package") == "vendor.qti.data.txpwradmin"
        ]
        self.assertEqual(len(txpwr), 1)
        perms = {p.get("name") for p in txpwr[0].findall("permission")}
        self.assertIn("android.permission.OBSERVE_GRANT_REVOKE_PERMISSIONS", perms)

    def test_readme_documents_qms_telemetry_and_on_phone_checks(self):
        with open(README) as f:
            readme = f.read()
        self.assertIn(DCDISABLE_PROP, readme)
        self.assertIn("OBSERVE_GRANT_REVOKE_PERMISSIONS", readme)
        self.assertRegex(readme, rf"getprop\s+{re.escape(DCDISABLE_PROP)}")
        self.assertIn("qms-telemetry-spec-2026-12-14.md", readme)


if __name__ == "__main__":
    unittest.main()
