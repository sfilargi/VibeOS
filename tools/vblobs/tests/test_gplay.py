"""Host invariant tests for Sandboxed Google Play (GrapheneOS GmsCompat)."""

import pathlib
import sys
import unittest

VDIR = pathlib.Path(__file__).resolve().parents[3]
sys.path.insert(0, str(VDIR / "tools"))

from apks import __main__ as apks  # noqa: E402


class TestSandboxedGooglePlay(unittest.TestCase):
    def test_package_parser_cache_disabled_like_grapheneos(self):
        # GrapheneOS f55e5c3438 "disable package parser cache". PackageExt (GmsCompat
        # packageId) is not stored in package_cache entries: a cached boot left Play
        # services with packageId UNKNOWN, GmsCompat off and Play services crashing.
        patches = VDIR / "patches" / "frameworks" / "base"
        self.assertTrue((patches / "0185-disable-package-parser-cache.patch").is_file())
        top = VDIR.parents[1]
        utils = top / "frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java"
        if utils.is_file():
            src = utils.read_text()
            self.assertIn("DEFAULT_PACKAGE_PARSER_CACHE_ENABLED = false;", src)
            self.assertIn("FileUtils.deleteContentsAndDir(cacheBaseDir);", src)

    def test_apks_txt_pins_gmscore_and_playstore_without_gsf(self):
        rows = apks.parse((VDIR / "prebuilts" / "apks.txt").read_text())
        by_mod = {}
        for row in rows:
            by_mod.setdefault(row["module"], []).append(row)

        self.assertIn("GmsCore", by_mod)
        self.assertIn("PlayStore", by_mod)
        # GSF is restricted to android < 35; Android 17 (SDK 37) must not ship it.
        pkgs = {r["package"] for r in rows}
        self.assertNotIn("com.google.android.gsf", pkgs)

        gms = by_mod["GmsCore"]
        self.assertEqual(len(gms), 12)
        self.assertTrue(all(r["package"] == "com.google.android.gms" for r in gms))
        self.assertTrue(all(r["source"] == "grapheneos" for r in gms))
        self.assertTrue(any(r["file"].endswith("base.apk") for r in gms))

        play = by_mod["PlayStore"]
        self.assertEqual(len(play), 7)
        self.assertTrue(all(r["package"] == "com.android.vending" for r in play))
        self.assertTrue(all(r["source"] == "grapheneos" for r in play))
        self.assertTrue(any(r["file"].endswith("base.apk") for r in play))

    def test_gmscompat_vendored_sources_and_license(self):
        base = VDIR / "third_party" / "grapheneos" / "GmsCompat"
        self.assertTrue((base / "LICENSE").is_file())
        self.assertTrue((base / "Android.bp").is_file())
        self.assertTrue((base / "lib" / "Android.bp").is_file())
        self.assertTrue((base / "config" / "Android.bp").is_file())
        cfg = (base / "config" / "java_res" / "gmscompat_config").read_bytes()
        self.assertGreater(len(cfg), 1000)

        # Ensure GmsCompatLib uses default releasekey (no missing gmscompat_lib cert)
        lib_bp = (base / "lib" / "Android.bp").read_text()
        self.assertNotIn('certificate: "gmscompat_lib"', lib_bp)

        # GmsCompat declares GSF permissions so GSF is unnecessary on SDK 35+
        manifest = (base / "AndroidManifest.xml").read_text()
        self.assertIn("com.google.android.providers.gsf.permission.READ_GSERVICES", manifest)
        self.assertIn("com.google.android.c2dm.permission.RECEIVE", manifest)
        self.assertIn("com.google.android.c2dm.permission.SEND", manifest)

    def test_product_wiring_keeps_google_apps_unprivileged(self):
        common_mk = (VDIR / "config" / "common.mk").read_text()
        self.assertIn("vendor/vibeos/third_party/grapheneos/gmscompat.mk", common_mk)

        gms_mk = (VDIR / "third_party" / "grapheneos" / "gmscompat.mk").read_text()
        for pkg in (
            "GmsCompat",
            "GmsCompatLib",
            "GmsCompatConfig",
            "etc_default-permissions_app.grapheneos.gmscompat.xml",
            "etc_sysconfig_app.grapheneos.gmscompat.xml",
        ):
            self.assertIn(pkg, gms_mk)
        # Never install Google's APKs into system/priv-app via gmscompat.mk
        self.assertNotIn("GmsCore", gms_mk)
        self.assertNotIn("PlayStore", gms_mk)

        # Sandboxed Google Play preinstalls live in shared config/common.mk (not devices/macan)
        # so every VibeOS device (macan, grizzly, etc.) gets them identically.
        self.assertIn("VibeOSPreinstall", common_mk)
        self.assertIn("preinstall_GmsCore", common_mk)
        self.assertIn("preinstall_PlayStore", common_mk)

        macan_mk = (VDIR / "devices" / "macan" / "device.mk").read_text()
        self.assertNotIn("preinstall_GmsCore", macan_mk)
        self.assertNotIn("preinstall_PlayStore", macan_mk)

    def test_preinstaller_supports_split_apk_bundles(self):
        java = (
            VDIR / "apps" / "Preinstall" / "src" / "org" / "vibeos" / "preinstall" / "Preinstaller.java"
        ).read_text()
        self.assertIn("base.preinstall", java)
        self.assertIn("isDirectory()", java)
        self.assertIn("SessionParams.MODE_FULL_INSTALL", java)

    def test_aosp_gmscompat_patch_directories_present(self):
        expected_dirs = [
            "art",
            "bionic",
            "build/release",
            "frameworks/base",
            "frameworks/native",
            "frameworks/opt/telephony",
            "libcore",
            "packages/apps/Settings",
            "packages/modules/AppSearch",
            "packages/modules/Bluetooth",
            "packages/modules/ConfigInfrastructure",
            "packages/modules/Connectivity",
            "packages/modules/HealthFitness",
            "packages/modules/Nfc",
            "packages/modules/Permission",
            "packages/modules/StatsD",
            "packages/modules/Wifi",
            "packages/providers/DownloadProvider",
            "packages/providers/TelephonyProvider",
            "packages/services/Telecomm",
            "system/sepolicy",
            "system/tools/aidl",
            "tools/metalava",
        ]
        patches_root = VDIR / "patches"
        for rel in expected_dirs:
            d = patches_root / rel
            self.assertTrue(d.is_dir(), f"Missing patch dir: {d}")
            patches = list(d.glob("*.patch"))
            self.assertGreater(len(patches), 0, f"No patches in {d}")


if __name__ == "__main__":
    unittest.main()
