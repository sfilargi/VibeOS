# SPDX-License-Identifier: Apache-2.0
"""Host validation tests for RamsMessages (P4.8): pure-JVM logic, ROLE_SMS manifest,
Ledger contract parity, zero Material deps, and framework/sysconfig/rams.mk wiring."""

from __future__ import annotations

import pathlib
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
APP_DIR = VIBEOS_ROOT / "apps" / "Messages"
MANIFEST = APP_DIR / "AndroidManifest.xml"
BP = APP_DIR / "Android.bp"
ROBO_BP = APP_DIR / "robotests" / "Android.bp"
README = APP_DIR / "README.md"
JVM_TEST_RUNNER = APP_DIR / "tests" / "run.sh"
ROBO_RUNNER = APP_DIR / "robotests" / "run.sh"
NOTIFIER_KT = APP_DIR / "src" / "org" / "vibeos" / "messages" / "MessagesNotifier.kt"
LEDGER_CONTRACT_KT = VIBEOS_ROOT / "ui" / "ledger" / "src" / "org" / "vibeos" / "rams" / "ledger" / "LedgerContract.kt"
FRAMEWORK_CONFIG = VIBEOS_ROOT / "ui" / "overlays" / "framework-res" / "res" / "values" / "config.xml"
SYSCONFIG_XML = VIBEOS_ROOT / "ui" / "config" / "sysconfig-vibeos-rams.xml"
RAMS_MK = VIBEOS_ROOT / "ui" / "rams.mk"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class RamsMessagesHostTest(unittest.TestCase):
    def test_pure_jvm_logic_unit_tests_pass(self) -> None:
        self.assertTrue(JVM_TEST_RUNNER.is_file(), "Missing Messages/tests/run.sh")
        res = subprocess.run(
            ["bash", str(JVM_TEST_RUNNER)],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(
            res.returncode,
            0,
            f"MessagesLogicTest failed:\nSTDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}",
        )
        self.assertIn("OK (", res.stdout)

    def test_role_sms_four_required_manifest_components(self) -> None:
        root = ET.parse(MANIFEST).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.messages")
        app = root.find("application")
        self.assertIsNotNone(app)
        assert app is not None
        self.assertEqual(app.attrib.get(ANDROID_NS + "forceDarkAllowed"), "false")

        # 1. Receiver: BROADCAST_SMS / android.provider.Telephony.SMS_DELIVER
        sms_deliver_ok = False
        # 2. Receiver: BROADCAST_WAP_PUSH / WAP_PUSH_DELIVER + application/vnd.wap.mms-message
        wap_push_ok = False
        for recv in app.findall("receiver"):
            perm = recv.attrib.get(ANDROID_NS + "permission")
            exported = recv.attrib.get(ANDROID_NS + "exported")
            for filt in recv.findall("intent-filter"):
                actions = {a.attrib.get(ANDROID_NS + "name") for a in filt.findall("action")}
                mimes = {d.attrib.get(ANDROID_NS + "mimeType") for d in filt.findall("data")}
                if (
                    perm == "android.permission.BROADCAST_SMS"
                    and exported == "true"
                    and "android.provider.Telephony.SMS_DELIVER" in actions
                ):
                    sms_deliver_ok = True
                if (
                    perm == "android.permission.BROADCAST_WAP_PUSH"
                    and exported == "true"
                    and "android.provider.Telephony.WAP_PUSH_DELIVER" in actions
                    and "application/vnd.wap.mms-message" in mimes
                ):
                    wap_push_ok = True
        self.assertTrue(sms_deliver_ok, "Missing ROLE_SMS required SMS_DELIVER receiver")
        self.assertTrue(wap_push_ok, "Missing ROLE_SMS required WAP_PUSH_DELIVER receiver")

        # 3. Service: SEND_RESPOND_VIA_MESSAGE / android.intent.action.RESPOND_VIA_MESSAGE + smsto
        respond_ok = False
        for svc in app.findall("service"):
            perm = svc.attrib.get(ANDROID_NS + "permission")
            exported = svc.attrib.get(ANDROID_NS + "exported")
            for filt in svc.findall("intent-filter"):
                actions = {a.attrib.get(ANDROID_NS + "name") for a in filt.findall("action")}
                schemes = {d.attrib.get(ANDROID_NS + "scheme") for d in filt.findall("data")}
                if (
                    perm == "android.permission.SEND_RESPOND_VIA_MESSAGE"
                    and exported == "true"
                    and "android.intent.action.RESPOND_VIA_MESSAGE" in actions
                    and "smsto" in schemes
                ):
                    respond_ok = True
        self.assertTrue(respond_ok, "Missing ROLE_SMS required RESPOND_VIA_MESSAGE service")

        # 4. Activity: ACTION_SENDTO with sms, smsto, mms, mmsto
        sendto_ok = False
        send_share_ok = False
        for act in app.findall("activity"):
            if act.attrib.get(ANDROID_NS + "exported") != "true":
                continue
            for filt in act.findall("intent-filter"):
                actions = {a.attrib.get(ANDROID_NS + "name") for a in filt.findall("action")}
                schemes = {d.attrib.get(ANDROID_NS + "scheme") for d in filt.findall("data")}
                if (
                    "android.intent.action.SENDTO" in actions
                    and {"sms", "smsto", "mms", "mmsto"}.issubset(schemes)
                ):
                    sendto_ok = True
                if "android.intent.action.SEND" in actions:
                    send_share_ok = True
        self.assertTrue(sendto_ok, "Missing ROLE_SMS required SENDTO smsto/sms/mms/mmsto activity")
        self.assertTrue(send_share_ok, "Missing ACTION_SEND share handler for Photos/Files")

        # 5. Persisted JobService for offline SMS/MMS flush & MMS download retry (B-10 / B-4)
        job_svc_ok = False
        for svc in app.findall("service"):
            if (
                svc.attrib.get(ANDROID_NS + "name") == ".service.PendingQueueJobService"
                and svc.attrib.get(ANDROID_NS + "permission") == "android.permission.BIND_JOB_SERVICE"
                and svc.attrib.get(ANDROID_NS + "exported") == "false"
            ):
                job_svc_ok = True
        self.assertTrue(job_svc_ok, "Missing unexported BIND_JOB_SERVICE PendingQueueJobService")

        # 6. Static AIRPLANE_MODE receiver filter is dead on API 26+ and must not be registered
        for recv in app.findall("receiver"):
            for filt in recv.findall("intent-filter"):
                actions = {a.attrib.get(ANDROID_NS + "name") for a in filt.findall("action")}
                self.assertNotIn(
                    "android.intent.action.AIRPLANE_MODE",
                    actions,
                    "Static AIRPLANE_MODE receiver is blocked on API 26+; use JobScheduler",
                )

    def test_build_files_and_no_material_dependencies(self) -> None:
        bp_text = BP.read_text(encoding="utf-8")
        self.assertIn('name: "RamsMessages"', bp_text)
        self.assertIn('defaults: ["RamsCompose-defaults"]', bp_text)
        self.assertIn('"RamsDesignSystem"', bp_text)
        self.assertRegex(bp_text, r'overrides:\s*\[\s*"messaging"\s*\]')
        self.assertIn("product_specific: true", bp_text)
        self.assertIn('certificate: "platform"', bp_text)
        self.assertIn('sdk_version: "current"', bp_text)

        robo_bp = ROBO_BP.read_text(encoding="utf-8")
        self.assertIn('name: "RamsMessagesRoboTests"', robo_bp)
        self.assertTrue(ROBO_RUNNER.is_file())
        self.assertTrue(README.is_file())

        forbidden = ("compose.material", "google.android.material", "Theme.Material")
        for path in sorted(APP_DIR.rglob("*")):
            if path.is_file() and path.suffix in {".kt", ".bp", ".xml"}:
                content = path.read_text(encoding="utf-8")
                for token in forbidden:
                    self.assertNotIn(token, content, f"Forbidden Material token {token} in {path}")

    def test_ledger_contract_extras_match_rams_ledger_lib(self) -> None:
        notifier = NOTIFIER_KT.read_text(encoding="utf-8")
        ledger = LEDGER_CONTRACT_KT.read_text(encoding="utf-8")
        for value in (
            "org.vibeos.rams.extra.AUTOMATED",
            "org.vibeos.rams.extra.SENDER_KEY",
            "org.vibeos.rams.extra.KEPT_APP",
            "org.vibeos.rams.extra.KEPT_SUBTITLE",
        ):
            self.assertIn(f'"{value}"', ledger)
            self.assertIn(f'"{value}"', notifier)

    def test_role_sms_overlay_sysconfig_and_rams_mk_wiring(self) -> None:
        fw_root = ET.parse(FRAMEWORK_CONFIG).getroot()
        strings = {e.attrib.get("name"): (e.text or "").strip() for e in fw_root.findall("string")}
        self.assertEqual(strings.get("config_defaultSms"), "org.vibeos.messages")

        sys_root = ET.parse(SYSCONFIG_XML).getroot()
        unstopped = {
            e.attrib.get("package"): e.attrib.get("stopped")
            for e in sys_root.findall("initial-package-state")
        }
        self.assertEqual(unstopped.get("org.vibeos.messages"), "false")

        rams_text = RAMS_MK.read_text(encoding="utf-8")
        self.assertRegex(rams_text, r"(?m)^\s*RamsMessages\s*\\?$")
        code_lines = [l for l in rams_text.splitlines() if not l.lstrip().startswith("#")]
        code = "\n".join(code_lines)
        self.assertNotIn("RamsMessagesRoboApp", code)
        self.assertNotIn("RamsMessagesRoboTests", code)


if __name__ == "__main__":
    unittest.main()
