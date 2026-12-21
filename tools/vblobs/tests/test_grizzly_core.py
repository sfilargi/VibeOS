# SPDX-License-Identifier: Apache-2.0
"""Host tests for Track v38-grizzly-core: device tree, product, sepolicy, VINTF,
gs_watchdogd, release.py grizzly paths, MLDSA65 keygen/sign, and policycheck."""

import json
import os
import pathlib
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from unittest import mock

from vblobs import policycheck, release
from vblobs.config import Device, load_device, tool

VDIR = pathlib.Path(__file__).resolve().parents[3]
GRIZZLY_DIR = VDIR / "devices" / "grizzly"
PRODUCTS_DIR = VDIR / "products"
RELEASE_TOOLS = VDIR / "tools" / "release"
VOS = VDIR / "vos"


class TestGrizzlyDeviceTreeCore(unittest.TestCase):
    def test_device_json_schema_and_vbmeta_algorithm(self):
        g = load_device("grizzly")
        m = load_device("macan")
        self.assertEqual(g.oem, "google")
        self.assertFalse(g.raw["ship_firmware"])
        self.assertEqual(release.vbmeta_algorithm(g), "MLDSA65")
        self.assertEqual(release.vbmeta_algorithm(m), "SHA256_RSA4096")
        self.assertEqual(g.raw["release"]["vintf"], {})
        self.assertEqual(g.raw["release"]["stock_dynamic"], ["vendor", "vendor_dlkm", "system_dlkm"])
        self.assertEqual(
            g.raw["release"]["stock_static"],
            ["boot", "init_boot", "vendor_boot", "vendor_kernel_boot", "dtbo", "pvmfw", "vbmeta_vendor"],
        )
        self.assertEqual(g.raw["release"]["super_size"], 10737418240)
        self.assertEqual(g.raw["release"]["super_group"], "google_dynamic_partitions")
        self.assertEqual(g.raw["release"]["super_group_size"], 10733223936)
        self.assertEqual(g.raw["release"]["vbmeta"]["chain"]["vbmeta_system"], 1)

    def test_boardconfig_android_mk_device_mk_and_products_consistent(self):
        bc = (GRIZZLY_DIR / "BoardConfig.mk").read_text(encoding="utf-8")
        self.assertIn("TARGET_BOARD_PLATFORM := malibu", bc)
        self.assertIn("TARGET_BOOTLOADER_BOARD_NAME := grizzly", bc)
        self.assertIn("BOARD_SUPER_PARTITION_SIZE := 10737418240", bc)
        self.assertIn("BOARD_GOOGLE_DYNAMIC_PARTITIONS_SIZE := 10733223936", bc)
        self.assertIn("BOARD_AVB_ALGORITHM := MLDSA65", bc)
        self.assertIn("BOARD_AVB_VBMETA_SYSTEM_ALGORITHM := MLDSA65", bc)
        self.assertIn("BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX_LOCATION := 1", bc)
        self.assertIn("BOARD_BOOT_HEADER_VERSION := 4", bc)
        self.assertIn("BOARD_INIT_BOOT_HEADER_VERSION := 4", bc)
        self.assertIn("BOARD_VENDOR_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs", bc)
        self.assertNotIn("BOARD_USES_ODMIMAGE", bc)
        self.assertIn("SYSTEM_EXT_PUBLIC_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/system_ext/public", bc)
        self.assertIn("SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/system_ext/private", bc)

        amk = (GRIZZLY_DIR / "Android.mk").read_text(encoding="utf-8")
        self.assertIn("ifeq ($(TARGET_DEVICE),grizzly)", amk)
        for img in ("boot", "init_boot", "vendor_boot", "vendor_kernel_boot", "dtbo", "pvmfw", "vbmeta_vendor"):
            self.assertIn(img, amk)

        dmk = (GRIZZLY_DIR / "device.mk").read_text(encoding="utf-8")
        for req in (
            "PRODUCT_USE_DYNAMIC_PARTITIONS := true",
            "PRODUCT_VIRTUAL_AB_COMPRESSION_METHOD := lz4",
            "PRODUCT_SHIPPING_API_LEVEL := 37",
            "PRODUCT_MAX_PAGE_SIZE_SUPPORTED := 16384",
            "PRODUCT_NO_BIONIC_PAGE_SIZE_MACRO := true",
            "PRODUCT_ENABLE_UFFD_GC := true",
            "PRODUCT_CHARACTERISTICS := nosdcard",
            "vibeos_grizzly_product_compatibility_matrix",
            "gs_watchdogd",
            "VibeOSUpdater",
            "VibeOSBrowser",
            "ro.vibeos.device=grizzly",
            "vendor/vibeos/ui/vibe.mk",
        ):
            self.assertIn(req, dmk)
        # 4 KB kernel dual-mode 16 KB: TARGET_BOOTS_16K must stay unset.
        code = "\n".join(l for l in dmk.splitlines() if not l.lstrip().startswith("#"))
        self.assertNotIn("TARGET_BOOTS_16K", code)
        # Stock system_ext HIDL framework modules satisfy build-time vintffm
        # frozen 7/8 check when BUILDING_VENDOR_IMAGE != true (disabled at runtime).
        for mod in ("hwservicemanager", "android.hidl.allocator@1.0-service", "android.hidl.memory@1.0-impl"):
            self.assertIn(mod, code)

        pmk = (PRODUCTS_DIR / "vibeos_grizzly.mk").read_text(encoding="utf-8")
        self.assertIn("PRODUCT_NAME := vibeos_grizzly", pmk)
        self.assertIn("PRODUCT_DEVICE := grizzly", pmk)
        self.assertIn("PRODUCT_MANUFACTURER := Google", pmk)
        self.assertIn("vendor/vibeos/devices/grizzly/device.mk", pmk)
        self.assertIn("vendor/vibeos/config/common.mk", pmk)

        ap = (PRODUCTS_DIR / "AndroidProducts.mk").read_text(encoding="utf-8")
        self.assertIn("vibeos_grizzly:$(LOCAL_DIR)/vibeos_grizzly.mk", ap)
        self.assertIn("vibeos_grizzly-cp4a-userdebug", ap)

    def test_isolated_compilation_property_only_with_compos(self):
        # AOSP sets ro.config.isolated_compilation_enabled only with the CompOS APEX
        # (packages/modules/Virtualization/build/apex/product_packages.mk). Alone, it makes
        # system_server crash-loop (IsolatedCompilationService not found): first grizzly
        # boot, 2026-12-21.
        for dev in ("grizzly", "macan"):
            mk = (VDIR / "devices" / dev / "device.mk").read_text(encoding="utf-8")
            if "isolated_compilation_enabled=true" in mk:
                self.assertIn("packages/modules/Virtualization/build/apex/product_packages.mk", mk)

    def test_vendor_looked_up_services_are_declared_and_labelled(self):
        # Stock vendor policy lets hal_camera_default / edgetpu daemons find these services
        # (vendor_sepolicy.cil:4853,4856,8068,8353,8520). Unlabelled, every lookup hits
        # default_android_service (~380 avc denials per boot on 2026122101). Names and
        # partitions as in gs-common edgetpu/sepolicy and camera/sepolicy/product.
        expected = {
            "system_ext": {"com.google.edgetpu.IEdgeTpuAppService/default": "edgetpu_app_service"},
            "product": {
                "com.google.pixel.camera.services.binder.IServiceBinder/default": "camera_binder_service",
                "com.google.pixel.camera.services.cameraidremapper.ICameraIdRemapper/default":
                    "camera_cameraidremapper_service",
                "com.google.pixel.camera.services.lyricconfigprovider.ILyricConfigProvider/default":
                    "camera_lyricconfigprovider_service",
            },
        }
        mk = (GRIZZLY_DIR / "device.mk").read_text(encoding="utf-8")
        for part, labels in expected.items():
            pub = "\n".join(p.read_text(encoding="utf-8")
                            for p in sorted((GRIZZLY_DIR / "sepolicy" / part / "public").glob("*.te")))
            ctx = (GRIZZLY_DIR / "sepolicy" / part / "private" / "service_contexts").read_text(encoding="utf-8")
            lines = {tuple(l.split()[:2]) for l in ctx.splitlines() if l.strip() and not l.startswith("#")}
            for name, t in labels.items():
                self.assertRegex(pub, rf"(?m)^type {t}, .*service_manager_type")
                self.assertIn((name, f"u:object_r:{t}:s0"), lines)
        self.assertIn("PRODUCT_PUBLIC_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/product/public", mk)
        self.assertIn("PRODUCT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/product/private", mk)

    def test_sepolicy_declares_all_19_mandatory_public_types_and_gs_watchdogd(self):
        pub_dir = GRIZZLY_DIR / "sepolicy" / "system_ext" / "public"
        priv_dir = GRIZZLY_DIR / "sepolicy" / "system_ext" / "private"
        pub_text = "\n".join(p.read_text(encoding="utf-8") for p in sorted(pub_dir.glob("*.te")))
        for t in (
            "mtk_wwan_device",
            "edgetpu_device",
            "fips_block_device",
            "ufs_internal_block_device",
            "edgetpu_tachyon_server",
            "edgetpu_tachyon_service",
            "edgetpu_nnapi_service",
            "hal_face_ext_service",
            "hal_ambience_hub_service",
            "ims_prop",
            "system_ril_ext_prop",
            "rootdisk_prop",
            "userdisk_prop",
            "fingerprint_sp_prop",
            "device_config_faceauth_native_prop",
            "google_biometrics_face_prop",
            "telephony_ntn_demo_mode_prop",
            "telephony_ril_ntn_sim_deact_prop",
            "setupwizard_feature_prop",
        ):
            self.assertIn(t, pub_text, f"Missing mandatory public SELinux type {t}")

        fc = (priv_dir / "file_contexts").read_text(encoding="utf-8")
        self.assertIn("/system_ext/bin/gs_watchdogd", fc)
        self.assertIn("/dev/watchdog[0-9]", fc)
        self.assertIn("watchdog_device", fc)

        pc = (priv_dir / "property_contexts").read_text(encoding="utf-8")
        for prop in ("ro.boot.sota", "persist.sys.hdcp_checking", "ims.reg_retry_time",
                     "persist.rilext.", "dev.mnt.rootdisk.root", "setupwizard.feature.provisioning_profile_mode"):
            self.assertIn(prop, pc)

        wdt_te = (priv_dir / "gs_watchdogd.te").read_text(encoding="utf-8")
        self.assertIn("type gs_watchdogd, domain, coredomain;", wdt_te)
        self.assertIn("init_daemon_domain(gs_watchdogd)", wdt_te)

        # gs_watchdogd AOSP source + rc + bp present.
        wdt_dir = GRIZZLY_DIR / "gs_watchdogd"
        self.assertTrue((wdt_dir / "gs_watchdogd.cpp").is_file())
        self.assertIn('name: "gs_watchdogd"', (wdt_dir / "Android.bp").read_text(encoding="utf-8"))
        self.assertIn("service gs_watchdogd /system_ext/bin/gs_watchdogd",
                      (wdt_dir / "init.gs_watchdogd.rc").read_text(encoding="utf-8"))

    def test_vintf_compatibility_matrix_is_valid_pure_aidl_xml(self):
        bp = (GRIZZLY_DIR / "vintf" / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "vibeos_grizzly_product_compatibility_matrix"', bp)
        self.assertIn("product_specific: true", bp)

        root = ET.parse(GRIZZLY_DIR / "vintf" / "compatibility_matrix.xml").getroot()
        self.assertEqual(root.tag, "compatibility-matrix")
        self.assertEqual(root.attrib.get("type"), "framework")
        hals = root.findall("hal")
        self.assertGreaterEqual(len(hals), 43)
        names = set()
        for h in hals:
            self.assertEqual(h.attrib.get("format"), "aidl", f"Expected pure AIDL HAL, got {h.attrib}")
            names.add(h.findtext("name"))
        # Key vendor + vendor-APEX HALs covered; no camera binder stub needed.
        for expected in (
            "android.hardware.radio.modem",
            "aocx",
            "com.google.hardware.pixel.display",
            "com.google.pixel.shared_modem_platform",
            "hardware.google.ril_ext",
            "vendor.google.google_battery",
            "vendor.google.whitechapel.audio.extension",
            "vendor.google.wifi_ext",
            "vendor.google.camera_ext",
            "com.google.android.intelligentcamera",
            "com.google.android.lyric.intelligentcamerahal",
            "vendor.mediatek.hardware.lbs",
            "vendor.mediatek.hardware.mtkradioex.modem",
            "vendor.qti.hardware.fingerprint",
        ):
            self.assertIn(expected, names)
        self.assertNotIn("com.google.pixel.camera.services.binder", names)


class TestGrizzlyReleaseTooling(unittest.TestCase):
    def test_expected_sha256_init_boot_guard_grizzly_vs_macan(self):
        macan = load_device("macan")
        self.assertEqual(
            release.expected_sha256(macan, "init_boot", {"partitions": {"init_boot": {"sha256": "0" * 64}}}),
            macan.raw["stock"]["init_boot_sha256"],
        )

        with tempfile.TemporaryDirectory() as tmp:
            raw = json.loads((GRIZZLY_DIR / "device.json").read_text(encoding="utf-8"))
            dev = Device(raw, tmp)
            self.assertNotIn("init_boot_sha256", dev.raw["stock"])
            meta = {"partitions": {"init_boot": {"sha256": "a" * 64}}}
            self.assertEqual(release.expected_sha256(dev, "init_boot", meta), "a" * 64)

    def test_populate_vintf_metadata_handles_empty_vintf_dict_and_optional_odm(self):
        with tempfile.TemporaryDirectory() as tmp:
            raw = json.loads((GRIZZLY_DIR / "device.json").read_text(encoding="utf-8"))
            dev = Device(raw, tmp)
            tf = pathlib.Path(tmp) / "tf"
            (tf / "IMAGES").mkdir(parents=True)
            (tf / "IMAGES" / "vendor.img").write_bytes(b"fake-vendor")
            (tf / "IMAGES" / "boot.img").write_bytes(b"fake-boot")
            # Intentionally no odm.img (grizzly has no odm partition).

            extracted: list[tuple[str, str]] = []

            def fake_extract(img: str, inner: str, dest: str) -> None:
                extracted.append((os.path.basename(img), inner))
                p = pathlib.Path(dest)
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text("stub\n", encoding="utf-8")

            with mock.patch.object(release, "_extract_erofs_path", side_effect=fake_extract), \
                 mock.patch.object(release.subprocess, "run") as mock_run:
                release.populate_vintf_metadata(dev, str(tf))

            self.assertEqual(
                extracted,
                [("vendor.img", "/build.prop"), ("vendor.img", "/etc/vintf"), ("vendor.img", "/odm")],
            )
            self.assertFalse((tf / "ODM").exists())
            self.assertEqual(mock_run.call_count, 2)  # unpack_bootimg + extract_kernel.py

    def test_keygen_generates_mldsa65_for_grizzly_and_rsa4096_for_macan(self):
        keygen = RELEASE_TOOLS / "keygen.sh"
        # Grizzly -> MLDSA65 AVB key accepted by avbtool extract_public_key.
        res_g = subprocess.run(
            ["bash", str(keygen), "grizzly"],
            capture_output=True,
            text=True,
            check=True,
        )
        payload_g = json.loads(res_g.stdout)
        self.assertEqual(payload_g["options"], {"cas": 0})
        avb_pem_g = payload_g["data"]["avb.pem"]
        self.assertIn("BEGIN PRIVATE KEY", avb_pem_g)
        with tempfile.TemporaryDirectory() as tmp:
            key_p = pathlib.Path(tmp) / "avb.pem"
            pub_p = pathlib.Path(tmp) / "avb.pub"
            key_p.write_text(avb_pem_g, encoding="utf-8")
            subprocess.run(
                [tool("avbtool"), "extract_public_key", "--key", str(key_p), "--output", str(pub_p)],
                check=True,
            )
            self.assertGreater(pub_p.stat().st_size, 1900)

        # Macan -> RSA-4096 AVB key (unchanged).
        res_m = subprocess.run(
            ["bash", str(keygen), "macan"],
            capture_output=True,
            text=True,
            check=True,
        )
        payload_m = json.loads(res_m.stdout)
        avb_pem_m = payload_m["data"]["avb.pem"]
        self.assertIn("PRIVATE KEY", avb_pem_m)
        with tempfile.TemporaryDirectory() as tmp:
            key_p = pathlib.Path(tmp) / "avb.pem"
            key_p.write_text(avb_pem_m, encoding="utf-8")
            out = subprocess.run(
                ["openssl", "pkey", "-in", str(key_p), "-text", "-noout"],
                capture_output=True,
                text=True,
                check=True,
            ).stdout
            self.assertIn("4096 bit", out)

        # Unsupported algorithm fails fast.
        env = os.environ.copy()
        env["AVB_ALGORITHM"] = "BOGUS_ALG"
        res_bad = subprocess.run(["bash", str(keygen)], env=env, capture_output=True, text=True)
        self.assertNotEqual(res_bad.returncode, 0)
        self.assertIn("unsupported", res_bad.stderr)

    def test_sign_sh_and_vos_wire_device_vbmeta_algorithm(self):
        sign_sh = (RELEASE_TOOLS / "sign.sh").read_text(encoding="utf-8")
        self.assertIn('get("algorithm","SHA256_RSA4096")', sign_sh)
        self.assertIn('--avb_vbmeta_algorithm "$avb_alg"', sign_sh)
        self.assertIn('--avb_vbmeta_system_algorithm "$avb_alg"', sign_sh)

        vos_sh = VOS.read_text(encoding="utf-8")
        self.assertIn('run bash "$RELEASE_TOOLS/keygen.sh" "$2"', vos_sh)

    def test_policycheck_nonempty_mapping_gate(self):
        with tempfile.TemporaryDirectory() as tmp:
            p_map = pathlib.Path(tmp) / "mapping.cil"
            p_map.write_text("(typeattributeset ok_dev_202604 (ok_dev))\n", encoding="utf-8")
            plat_pub = (
                "(typeattribute ok_dev_202604)\n"
                "(typeattribute missing_dev_202604)\n"
                "(typeattribute missing_daemon_202604)\n"
            )
            vendor_cil = "(typetransition init_202604 daemon_exec process missing_daemon)\n"
            ctxs = {
                "vendor_file_contexts": "/dev/ok u:object_r:ok_dev:s0\n/dev/bad u:object_r:missing_dev:s0\n",
            }
            missing = policycheck._check_nonempty_mappings([str(p_map)], plat_pub, vendor_cil, "202604", ctxs)
            self.assertEqual(missing, ["missing_daemon", "missing_dev"])

            p_map.write_text(
                "(typeattributeset ok_dev_202604 (ok_dev))\n"
                "(typeattributeset missing_dev_202604 (missing_dev))\n"
                "(typeattributeset missing_daemon_202604 (missing_daemon))\n",
                encoding="utf-8",
            )
            missing2 = policycheck._check_nonempty_mappings([str(p_map)], plat_pub, vendor_cil, "202604", ctxs)
            self.assertEqual(missing2, [])


if __name__ == "__main__":
    unittest.main()
