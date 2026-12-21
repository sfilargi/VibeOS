# SPDX-License-Identifier: Apache-2.0
"""Host tests for OpenEUICC ES10a + SM-DS carrier eSIM discovery."""

import os
import re
import shutil
import subprocess
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
TREE = os.path.normpath(os.path.join(VIBEOS, "..", ".."))
OPENEUICC = os.path.join(TREE, "packages", "apps", "OpenEUICC")
LPAC_JNI_DIR = os.path.join(OPENEUICC, "libs", "lpac-jni")
KOTLINC = os.path.join(TREE, "external", "kotlinc", "bin", "kotlinc")
JAVA = os.path.join(TREE, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
JUNIT_JAR = os.path.join(TREE, "prebuilts", "metalava", "junit", "junit", "4.13.2", "junit-4.13.2.jar")
HAMCREST_JAR = os.path.join(
    TREE, "prebuilts", "metalava", "org", "hamcrest", "hamcrest-core", "1.3", "hamcrest-core-1.3.jar"
)
KOTLIN_STDLIB = os.path.join(TREE, "external", "kotlinc", "lib", "kotlin-stdlib.jar")

HEX_COLOR_RE = re.compile(r"#[0-9a-fA-F]{6,8}\b")


class EsimDiscoveryHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.isdir(OPENEUICC) and shutil.which("gcc") is not None,
        "needs OpenEUICC checkout and gcc",
    )
    def test_c_es11_response_parser(self):
        with tempfile.TemporaryDirectory() as tmp:
            bin_path = os.path.join(tmp, "lpac_discovery_parser_test")
            jni_root = os.path.join(LPAC_JNI_DIR, "src", "main", "jni")
            cmd = [
                "gcc",
                "-Wall",
                "-Wextra",
                "-Werror",
                f"-I{os.path.join(jni_root, 'lpac-jni')}",
                f"-I{os.path.join(jni_root, 'cjson')}",
                f"-I{os.path.join(jni_root, 'lpac')}",
                os.path.join(jni_root, "lpac-jni", "lpac-discovery-parser.c"),
                os.path.join(jni_root, "lpac", "euicc", "es9p_errors.c"),
                os.path.join(jni_root, "cjson", "cjson", "cJSON.c"),
                os.path.join(LPAC_JNI_DIR, "src", "test", "jni", "lpac_discovery_parser_test.c"),
                "-o",
                bin_path,
            ]
            build = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual(build.returncode, 0, build.stdout + build.stderr)

            run = subprocess.run([bin_path], capture_output=True, text=True)
            self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
            self.assertIn("OK (", run.stdout)

    @unittest.skipUnless(
        os.path.isdir(OPENEUICC)
        and os.path.exists(KOTLINC)
        and os.path.exists(JAVA)
        and os.path.exists(JUNIT_JAR),
        "needs OpenEUICC checkout, kotlinc, JDK, and JUnit",
    )
    def test_kotlin_smds_discovery_policy_and_runner(self):
        with tempfile.TemporaryDirectory() as tmp:
            jar_path = os.path.join(tmp, "smds-discovery-tests.jar")
            lpac_kt_dir = os.path.join(LPAC_JNI_DIR, "src", "main", "java", "net", "typeblog", "lpac_jni")
            srcs = [
                os.path.join(lpac_kt_dir, "EuiccConfiguredAddresses.kt"),
                os.path.join(lpac_kt_dir, "EuiccInfo2.kt"),
                os.path.join(lpac_kt_dir, "HttpInterface.kt"),
                os.path.join(lpac_kt_dir, "LocalProfileAssistant.kt"),
                os.path.join(lpac_kt_dir, "LocalProfileInfo.kt"),
                os.path.join(lpac_kt_dir, "LocalProfileNotification.kt"),
                os.path.join(lpac_kt_dir, "ProfileClass.kt"),
                os.path.join(lpac_kt_dir, "ProfileDownloadCallback.kt"),
                os.path.join(lpac_kt_dir, "ProfileDownloadInput.kt"),
                os.path.join(lpac_kt_dir, "ProfileDownloadState.kt"),
                os.path.join(lpac_kt_dir, "RemoteProfileInfo.kt"),
                os.path.join(lpac_kt_dir, "SmdsDiscoveryCallback.kt"),
                os.path.join(lpac_kt_dir, "SmdsDiscoveryState.kt"),
                os.path.join(lpac_kt_dir, "SmdsEventRecord.kt"),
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
                    "LPAString.kt",
                ),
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
                    "SmdsDiscovery.kt",
                ),
                os.path.join(
                    OPENEUICC,
                    "app-common",
                    "src",
                    "test",
                    "java",
                    "im",
                    "angry",
                    "openeuicc",
                    "util",
                    "SmdsDiscoveryTest.kt",
                ),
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
                "im.angry.openeuicc.util.SmdsDiscoveryTest",
            ]
            run = subprocess.run(run_cmd, capture_output=True, text=True, env=env)
            self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
            self.assertIn("OK (", run.stdout)

    def test_discovery_privacy_no_background_polling_and_no_eid_logging(self):
        if not os.path.isdir(OPENEUICC):
            self.skipTest("packages/apps/OpenEUICC not fetched in this checkout")

        # 1. OpenEuiccService.onGetDefaultDownloadableSubscriptionList runs SM-DS
        #    discovery strictly on demand when Android invokes it (no background
        #    polling) and never reads or logs the EID.
        svc_path = os.path.join(
            OPENEUICC, "app", "src", "main", "java", "im", "angry", "openeuicc", "service", "OpenEuiccService.kt"
        )
        with open(svc_path, encoding="utf-8") as f:
            svc = f.read()
        m = re.search(
            r"override fun onGetDefaultDownloadableSubscriptionList\(.*?\n    \}",
            svc,
            re.DOTALL,
        )
        self.assertIsNotNone(m)
        self.assertIn("SmdsDiscoveryRunner.discover(", m.group(0))
        self.assertIn("DownloadableSubscription.forActivationCode(", m.group(0))
        self.assertNotIn(".eID", m.group(0))
        self.assertNotIn("es10c_get_eid", m.group(0))

        # 2. Discovery code must never reference or log the EID.
        for rel in (
            "app-common/src/main/java/im/angry/openeuicc/util/SmdsDiscovery.kt",
            "app-common/src/main/java/im/angry/openeuicc/ui/wizard/DownloadWizardDiscoveryFragment.kt",
            "libs/lpac-jni/src/main/jni/lpac-jni/lpac-discovery.c",
            "libs/lpac-jni/src/main/jni/lpac-jni/lpac-discovery-parser.c",
        ):
            with open(os.path.join(OPENEUICC, rel), encoding="utf-8") as f:
                src = f.read()
            self.assertNotIn(".eID", src, f"{rel} must not read or log eID")
            self.assertNotIn("es10c_get_eid", src, f"{rel} must not read or log EID")

    def test_discovery_layouts_use_theme_tokens_without_hardcoded_colors(self):
        if not os.path.isdir(OPENEUICC):
            self.skipTest("packages/apps/OpenEUICC not fetched in this checkout")

        for rel in (
            "app-common/src/main/res/layout/fragment_download_discovery.xml",
            "app-common/src/main/res/layout/download_discovery_item.xml",
            "app-common/src/main/res/layout/footer_no_profile.xml",
        ):
            with open(os.path.join(OPENEUICC, rel), encoding="utf-8") as f:
                xml = f.read()
            self.assertIsNone(
                HEX_COLOR_RE.search(xml),
                f"{rel} must not hardcode hex colors (breaks VibeOS Paper RRO)",
            )

    def test_openeuicc_licenses_and_patch_0004_present(self):
        if not os.path.isdir(OPENEUICC):
            self.skipTest("packages/apps/OpenEUICC not fetched in this checkout")

        with open(os.path.join(OPENEUICC, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        self.assertIn("SPDX-license-identifier-GPL-3.0-only", bp)
        self.assertIn("SPDX-license-identifier-LGPL-2.1-only", bp)

        with open(os.path.join(LPAC_JNI_DIR, "src", "main", "jni", "Android.bp"), encoding="utf-8") as f:
            jni_bp = f.read()
        self.assertIn("SPDX-license-identifier-LGPL-2.1-only", jni_bp)
        self.assertIn("SPDX-license-identifier-MIT", jni_bp)

        patches_dir = os.path.join(VIBEOS, "patches", "packages", "apps", "OpenEUICC")
        patch_files = sorted(f for f in os.listdir(patches_dir) if f.startswith("0004-") and f.endswith(".patch"))
        self.assertEqual(len(patch_files), 1, f"Expected one 0004-*.patch in {patches_dir}, got {patch_files}")


if __name__ == "__main__":
    unittest.main()
