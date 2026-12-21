# SPDX-License-Identifier: Apache-2.0
"""Host tests for Pixel 11 Pro (grizzly) platform overlays, ports, connectivity,
display plugin, audio parser service, and hardware properties.
"""

import pathlib
import unittest
import xml.etree.ElementTree as ET

from vblobs import overlays, ports
from vblobs.config import load_device

VDIR = pathlib.Path(__file__).resolve().parents[3]
GRIZZLY = VDIR / "devices" / "grizzly"


class TestGrizzlyPlatform(unittest.TestCase):
    def test_device_json_overlays_config(self):
        dev = load_device("grizzly")
        self.assertEqual(overlays.overlay_prefix(dev), "VibeOSGrizzly")
        tmap = overlays.overlay_target_map(dev)
        self.assertEqual(tmap["com.google.android.wifi.resources"], "com.android.wifi.resources")
        self.assertEqual(tmap["com.google.android.networkstack.tethering"], "com.android.networkstack.tethering")
        self.assertEqual(tmap["com.google.android.connectivity.resources"], "com.android.connectivity.resources")
        self.assertEqual(tmap["com.google.android.networkstack"], "com.android.networkstack")
        self.assertEqual(tmap["com.google.android.nfc"], "com.android.nfc")
        self.assertGreaterEqual(len(overlays.overlay_sources(dev)), 10)

    def test_macan_has_no_target_map(self):
        macan = load_device("macan")
        self.assertEqual(overlays.overlay_target_map(macan), {})

    def test_generated_overlays_exist_and_target_aosp_packages(self):
        expected = {
            "VibeOSGrizzlyFrameworkRes": "android",
            "VibeOSGrizzlyConnectivityRes": "com.android.connectivity.resources",
            "VibeOSGrizzlyNetworkStackRes": "com.android.networkstack",
            "VibeOSGrizzlyTetheringRes": "com.android.networkstack.tethering",
            "VibeOSGrizzlyNfcRes": "com.android.nfc",
            "VibeOSGrizzlyTeleServiceRes": "com.android.phone",
            "VibeOSGrizzlySettingsProviderRes": "com.android.providers.settings",
            "VibeOSGrizzlySettingsRes": "com.android.settings",
            "VibeOSGrizzlySystemUIRes": "com.android.systemui",
            "VibeOSGrizzlyWifiRes": "com.android.wifi.resources",
        }
        for mod, target in expected.items():
            mdir = GRIZZLY / "overlay" / mod
            self.assertTrue((mdir / "Android.bp").is_file(), f"missing {mod}/Android.bp")
            manifest = (mdir / "AndroidManifest.xml").read_text(encoding="utf-8")
            self.assertIn(f'android:targetPackage="{target}"', manifest)
            self.assertIn('android:priority="900"', manifest)
            self.assertNotIn("com.google.android.", manifest)

        # TeleService RRO overrides stock vendor com.shannon.* keys to AOSP packages.
        ts_cfg = (GRIZZLY / "overlay" / "VibeOSGrizzlyTeleServiceRes" / "res" / "values" / "config.xml").read_text()
        self.assertIn('<string name="config_ims_mmtel_package" translatable="false">com.android.imsstack</string>', ts_cfg)
        self.assertIn('<string name="config_ims_rcs_package" translatable="false">com.android.imsstack</string>', ts_cfg)
        self.assertIn('<string name="config_gba_package" translatable="false">com.android.gbaservice</string>', ts_cfg)

        # Framework RRO carries unitless float dimen cleanly for aapt2.
        fw_cfg = (GRIZZLY / "overlay" / "VibeOSGrizzlyFrameworkRes" / "res" / "values" / "config.xml").read_text()
        self.assertIn(
            '<item name="config_keyboardHapticFeedbackFixedAmplitude" format="float" type="dimen">0.62</item>',
            fw_cfg,
        )
        self.assertIn('<bool name="config_evenDimmerEnabled">true</bool>', fw_cfg)
        self.assertIn('<bool name="config_refreshRateSynchronizationEnabled">true</bool>', fw_cfg)

    def test_vendor_fixup_overlays_neutralize_google_keys_but_keep_display_plugin(self):
        fw_dir = GRIZZLY / "vendor-fixup-overlay" / "VibeOSGrizzlyVendorFixupFrameworkRes"
        fw_man = (fw_dir / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn('android:targetPackage="android"', fw_man)
        self.assertIn('android:priority="950"', fw_man)

        fw_xml = (fw_dir / "res" / "values" / "config.xml").read_text(encoding="utf-8")
        root = ET.fromstring(fw_xml)
        names = {el.attrib["name"] for el in root}
        for must_neutralize in (
            "config_defaultPinnerServiceFiles",
            "config_defaultWearableSensingService",
            "config_biometric_protected_package_names",
            "config_pr_dexopt_sync_forced_packages",
            "config_lockscreenLockoutShortlink",
            "config_speechCompassAvailable",
            "config_oem_enabled_satellite_country_codes",
            "config_oem_enabled_satellite_sos_handover_app",
            "config_pointing_ui_class",
            "config_pointing_ui_package",
            "config_satellite_service_package",
        ):
            self.assertIn(must_neutralize, names)
        pinner_items = [
            item.text or ""
            for el in root
            if el.attrib.get("name") == "config_defaultPinnerServiceFiles"
            for item in el
        ]
        self.assertIn("/system_ext/priv-app/SystemUI/SystemUI.apk", pinner_items)
        self.assertFalse(any("SystemUIGoogle" in p for p in pinner_items))
        # Lead decision: do NOT neutralize the display plugin keys (malibu-plugin-provider.jar is ported).
        self.assertNotIn("config_highBrightnessModeControllerOverridden", names)
        self.assertNotIn("config_pluginsProviderJarPath", names)

        sysui_dir = GRIZZLY / "vendor-fixup-overlay" / "VibeOSGrizzlyVendorFixupSystemUIRes"
        sysui_man = (sysui_dir / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn('android:targetPackage="com.android.systemui"', sysui_man)
        self.assertIn('android:priority="950"', sysui_man)
        sysui_xml = (sysui_dir / "res" / "values" / "config.xml").read_text(encoding="utf-8")
        self.assertIn('<string name="config_cameraProtectionExcludedPackages" translatable="false"></string>', sysui_xml)

    def test_ports_txt_and_sepolicy(self):
        entries = ports.parse((GRIZZLY / "ports.txt").read_text(encoding="utf-8"))
        by_path = {(e["image"], e["path"]): e for e in entries}
        self.assertIn(("system_ext", "/framework/malibu-plugin-provider.jar"), by_path)
        self.assertEqual(by_path[("system_ext", "/framework/malibu-plugin-provider.jar")]["kind"], "jar")
        self.assertIn(("system_ext", "/bin/hw/vendor.google.whitechapel.audio.hal.parserservice"), by_path)
        self.assertEqual(by_path[("system_ext", "/bin/hw/vendor.google.whitechapel.audio.hal.parserservice")]["kind"], "bin")
        self.assertIn(("system_ext", "/etc/init/vendor.google.whitechapel.audio.hal.parserservice.rc"), by_path)
        self.assertEqual(by_path[("system_ext", "/etc/init/vendor.google.whitechapel.audio.hal.parserservice.rc")]["kind"], "etc")

        name, bp = ports.module(by_path[("system_ext", "/bin/hw/vendor.google.whitechapel.audio.hal.parserservice")])
        self.assertEqual(name, "vendor.google.whitechapel.audio.hal.parserservice")
        self.assertIn('relative_install_path: "hw"', bp)

        priv = GRIZZLY / "sepolicy" / "system_ext" / "private"
        te = (priv / "hal_audio_parameter_parser.te").read_text(encoding="utf-8")
        self.assertIn("init_daemon_domain(hal_audio_parameter_parser)", te)
        self.assertIn("add_service(hal_audio_parameter_parser, hal_audio_parameter_parser_service)", te)
        self.assertIn("hal_audio_parameter_parser_service", (priv / "service.te").read_text(encoding="utf-8"))
        self.assertIn(
            "android.media.audio.IHalAdapterVendorExtension/default",
            (priv / "service_contexts").read_text(encoding="utf-8"),
        )
        self.assertIn(
            "vendor\\.google\\.whitechapel\\.audio\\.hal\\.parserservice",
            (priv / "file_contexts").read_text(encoding="utf-8"),
        )

    def test_connectivity_and_platform_wiring(self):
        nfc_conf = (GRIZZLY / "connectivity" / "libnfc-nci.conf").read_text(encoding="utf-8")
        self.assertIn("NFA_MAX_EE_SUPPORTED=0x02", nfc_conf)
        self.assertIn("NFCC_CONFIG_CONTROL=0x01", nfc_conf)
        self.assertIn("OFFHOST_AID_ROUTE_PWR_STATE=0x3B", nfc_conf)

        bt_lines = [
            l.strip()
            for l in (GRIZZLY / "connectivity" / "bluetooth.prop").read_text(encoding="utf-8").splitlines()
            if l.strip() and not l.lstrip().startswith("#")
        ]
        self.assertIn("persist.vendor.bluetooth.bluetooth_hal.enabled=true", bt_lines)
        self.assertTrue(any("LinkBuds Fit" in l for l in bt_lines))
        self.assertFalse(any("vap.server" in l for l in bt_lines))

        conn_lines = [
            l.strip()
            for l in (GRIZZLY / "connectivity" / "connectivity.mk").read_text(encoding="utf-8").splitlines()
            if l.strip() and not l.lstrip().startswith("#")
        ]
        conn_active = "\n".join(conn_lines)
        self.assertIn("$(TARGET_COPY_OUT_PRODUCT)/etc/libnfc-nci.conf", conn_active)
        self.assertIn("bluetooth.profile.a2dp.source.enabled=true", conn_active)
        self.assertIn("ro.bluetooth.leaudio_offload.supported=true", conn_active)
        self.assertIn("persist.arm64.memtag.app.com.android.bluetooth=off", conn_active)
        self.assertNotIn("vap.server", conn_active)
        self.assertNotIn("finder.supported", conn_active)

        dev = load_device("grizzly")
        self.assertTrue(ports.ports_uses_namespace(dev))
        self.assertFalse(ports.ports_uses_namespace(load_device("macan")))

        plat_mk = (GRIZZLY / "platform" / "platform.mk").read_text(encoding="utf-8")
        self.assertIn("vendor/google/grizzly/ports/ports.mk", plat_mk)
        self.assertIn("ro.audio.ihaladaptervendorextension_enabled=true", plat_mk)
        self.assertIn("vendor.powerhal.adpf.rate=16666666", plat_mk)
        self.assertIn("persist.vendor.audio.sw_offload=true", plat_mk)
        self.assertIn("mmd.zram.enabled=true", plat_mk)
        self.assertIn("mmd.zram.writeback.partition_name=userdata_exp.zram", plat_mk)
        self.assertIn("VibeOSGrizzlyVendorFixupFrameworkRes", plat_mk)
        self.assertIn("VibeOSGrizzlyVendorFixupSystemUIRes", plat_mk)

        board_mk = (GRIZZLY / "BoardConfig.mk").read_text(encoding="utf-8")
        self.assertIn("TARGET_PRODUCT_PROP += vendor/vibeos/devices/grizzly/connectivity/bluetooth.prop", board_mk)

        device_mk = (GRIZZLY / "device.mk").read_text(encoding="utf-8")
        self.assertIn("vendor/vibeos/devices/grizzly/platform/platform.mk", device_mk)


if __name__ == "__main__":
    unittest.main()
