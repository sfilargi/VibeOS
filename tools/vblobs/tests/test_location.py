# SPDX-License-Identifier: Apache-2.0
"""Host tests for the macan location stack (W6.5 GNSS base + W6.6 QTI IZat)."""
import os
import unittest
import xml.etree.ElementTree as ET

from vblobs.ports import module, parse

HERE = os.path.dirname(os.path.abspath(__file__))
MACAN = os.path.abspath(os.path.join(HERE, "../../../devices/macan"))
LOC = os.path.join(MACAN, "location")
SEPOL = os.path.join(MACAN, "sepolicy/local/private")


class MacanLocationPort(unittest.TestCase):
    def test_ports_txt_entries(self):
        with open(os.path.join(MACAN, "ports.txt")) as f:
            entries = {e["path"]: e for e in parse(f.read())}

        apk = entries["/priv-app/com.qualcomm.location/com.qualcomm.location.apk"]
        self.assertEqual(apk["image"], "system_ext")
        self.assertEqual(apk["kind"], "app")
        self.assertEqual(apk["certificate"], "platform")
        self.assertEqual(len(apk["sha256"]), 64)
        name, bp = module(apk)
        self.assertEqual(name, "com.qualcomm.location")
        self.assertIn("privileged: true", bp)
        self.assertIn("system_ext_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        sdk = entries["/framework/com.qti.location.sdk.jar"]
        self.assertEqual(sdk["image"], "system_ext")
        self.assertEqual(sdk["kind"], "jar")
        self.assertEqual(len(sdk["sha256"]), 64)
        name, bp = module(sdk)
        self.assertEqual(name, "com.qti.location.sdk")
        self.assertIn("dex_import", bp)
        self.assertIn("system_ext_specific: true", bp)

    def test_sdk_library_xml(self):
        root = ET.parse(os.path.join(LOC, "com.qti.location.sdk.xml")).getroot()
        libs = root.findall("library")
        self.assertEqual(len(libs), 1)
        self.assertEqual(libs[0].attrib["name"], "com.qti.location.sdk")
        self.assertEqual(libs[0].attrib["file"], "/system_ext/framework/com.qti.location.sdk.jar")

    def test_izat_permission_groups_xml(self):
        root = ET.parse(os.path.join(LOC, "com.qualcomm.location.xml")).getroot()
        self.assertEqual(root.findall("library"), [])
        perms = root.findall("permission")
        self.assertEqual(len(perms), 1)
        self.assertEqual(perms[0].attrib["name"], "com.qualcomm.permission.IZAT")
        gids = {g.attrib["gid"] for g in perms[0].findall("group")}
        self.assertEqual(gids, {"gps", "system", "diag", "sdcard_rw", "media_rw", "wifi"})

    def test_privapp_permissions_xml(self):
        root = ET.parse(os.path.join(LOC, "privapp-permissions-vibeos-location.xml")).getroot()
        blocks = root.findall("privapp-permissions")
        self.assertEqual(len(blocks), 1)
        self.assertEqual(blocks[0].attrib["package"], "com.qualcomm.location")
        perms = {p.attrib["name"] for p in blocks[0].findall("permission")}
        expected = {
            "android.permission.MANAGE_USERS",
            "android.permission.PACKAGE_USAGE_STATS",
            "android.permission.UPDATE_APP_OPS_STATS",
            "android.permission.WATCH_APPOPS",
            "android.permission.WRITE_APN_SETTINGS",
            "android.permission.READ_PRIVILEGED_PHONE_STATE",
            "android.permission.READ_OEM_UNLOCK_STATE",
            "android.permission.OBSERVE_GRANT_REVOKE_PERMISSIONS",
            "android.permission.CONNECTIVITY_USE_RESTRICTED_NETWORKS",
            "android.permission.WRITE_SECURE_SETTINGS",
        }
        self.assertEqual(perms, expected)

    def test_sysconfig_xml(self):
        root = ET.parse(os.path.join(LOC, "vibeos-location-sysconfig.xml")).getroot()
        self.assertEqual(
            [e.attrib["package"] for e in root.findall("allow-in-power-save")],
            ["com.qualcomm.location"],
        )
        self.assertEqual(
            [e.attrib["package"] for e in root.findall("hidden-api-whitelisted-app")],
            ["com.qualcomm.location"],
        )
        overrides = root.findall("component-override")
        self.assertEqual(len(overrides), 1)
        self.assertEqual(overrides[0].attrib["package"], "com.qualcomm.location")
        comps = {c.attrib["class"]: c.attrib["enabled"] for c in overrides[0].findall("component")}
        self.assertEqual(
            comps,
            {
                ".oplus.OplusLbsConnection": "false",
                ".izatprovider.FusedLocationService": "false",
                ".izatprovider.NetworkLocationService": "false",
            },
        )

    def test_location_overlay_and_network_provider_binding(self):
        manifest = ET.parse(os.path.join(LOC, "framework-res/AndroidManifest.xml")).getroot()
        self.assertEqual(manifest.attrib["package"], "org.vibeos.overlay.macan.location.android")
        res = ET.parse(os.path.join(LOC, "framework-res/res/values/config.xml")).getroot()
        arr = res.find("string-array[@name='config_ntpServers']")
        self.assertIsNotNone(arr)
        self.assertEqual([i.text for i in arr.findall("item")],
                         ["ntp://pool.ntp.org"])
        en = res.find("bool[@name='config_enableNetworkLocationOverlay']")
        self.assertIsNotNone(en)
        self.assertEqual(en.text, "false")
        pkg = res.find("string[@name='config_networkLocationProviderPackageName']")
        self.assertIsNotNone(pkg)
        self.assertEqual(pkg.text, "org.vibeos.location.network")
        pkgs = res.find("string-array[@name='config_locationProviderPackageNames']")
        self.assertIsNotNone(pkgs)
        self.assertEqual(
            [i.text for i in pkgs.findall("item")],
            ["com.android.location.fused", "org.vibeos.location.network"],
        )

    def test_location_mk_and_network_location_app(self):
        with open(os.path.join(LOC, "location.mk")) as f:
            mk = f.read()
        self.assertIn("VibeOSNetworkLocation", mk)
        self.assertIn("ro.vibeos.location.fused_gps_fallback=true", mk)

        app = os.path.abspath(os.path.join(MACAN, "../../apps/NetworkLocation"))
        priv = ET.parse(os.path.join(
            app, "etc/privapp-permissions-org.vibeos.location.network.xml")).getroot()
        priv_perms = {p.attrib["name"] for p in priv.findall("privapp-permissions/permission")}
        self.assertEqual(
            priv_perms,
            {
                "android.permission.INSTALL_LOCATION_PROVIDER",
                "android.permission.WRITE_SECURE_SETTINGS",
            },
        )
        dflt = ET.parse(os.path.join(
            app, "etc/default-permissions-org.vibeos.location.network.xml")).getroot()
        dflt_perms = {p.attrib["name"] for p in dflt.findall("exception/permission")}
        self.assertEqual(
            dflt_perms,
            {
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_BACKGROUND_LOCATION",
            },
        )
        # Ensure lookup-only: no geosubmit endpoint anywhere in NetworkLocation sources.
        for dirpath, _, filenames in os.walk(app):
            for fn in filenames:
                if fn.endswith(".java"):
                    with open(os.path.join(dirpath, fn)) as fh:
                        self.assertNotIn("geosubmit", fh.read().lower())

    def test_sepolicy_files(self):
        with open(os.path.join(SEPOL, "seapp_contexts")) as f:
            seapp = f.read()
        self.assertIn(
            "user=_app seinfo=platform name=com.qualcomm.location isPrivApp=true "
            "domain=vendor_location_app type=app_data_file levelFrom=all",
            seapp,
        )
        with open(os.path.join(SEPOL, "service_contexts")) as f:
            svc = f.read()
        self.assertIn("com.qualcomm.location.izat.IzatService", svc)
        self.assertIn("vendor_izat_service", svc)
        with open(os.path.join(SEPOL, "property_contexts")) as f:
            pc = f.read()
        self.assertIn("persist.vendor.sys.location.", pc)
        self.assertIn("vendor_sys_location_prop", pc)
        with open(os.path.join(SEPOL, "vendor_location_app.te")) as f:
            te = f.read()
        self.assertIn("hal_client_domain(vendor_location_app, hal_gnss)", te)
        self.assertIn("get_prop(vendor_location_app, vendor_sys_location_prop)", te)

    def test_fused_location_fallback_patch_fixes_user_and_watchdog(self):
        patch = os.path.abspath(os.path.join(
            MACAN,
            "../../patches/frameworks/base/"
            "0040-FusedLocation-check-current-user-provider-state-and-.patch",
        ))
        with open(patch) as f:
            src = f.read()
        self.assertIn("isProviderEnabledForUser", src)
        self.assertIn("ActivityManager.getCurrentUser()", src)
        self.assertIn("scheduleFallbackStartLocked(nextDelay", src)

    def test_network_location_manifest_and_theme(self):
        ns = {"android": "http://schemas.android.com/apk/res/android"}
        app = os.path.abspath(os.path.join(MACAN, "../../apps/NetworkLocation"))
        manifest = ET.parse(os.path.join(app, "AndroidManifest.xml")).getroot()
        self.assertEqual(manifest.attrib["package"], "org.vibeos.location.network")
        application = manifest.find("application")
        self.assertIsNotNone(application)
        self.assertEqual(
            application.attrib[f"{{{ns['android']}}}directBootAware"], "true"
        )
        self.assertEqual(
            application.attrib[f"{{{ns['android']}}}defaultToDeviceProtectedStorage"],
            "true",
        )
        services = {
            s.attrib[f"{{{ns['android']}}}name"]: s
            for s in application.findall("service")
        }
        nlp = services[".NetworkLocationService"]
        self.assertEqual(nlp.attrib[f"{{{ns['android']}}}exported"], "false")
        self.assertEqual(nlp.attrib[f"{{{ns['android']}}}directBootAware"], "true")
        self.assertEqual(
            nlp.attrib[f"{{{ns['android']}}}permission"],
            "android.permission.WRITE_SECURE_SETTINGS",
        )
        inj = services[".BeaconDbSettingInjectorService"]
        self.assertEqual(inj.attrib[f"{{{ns['android']}}}exported"], "true")
        self.assertEqual(inj.attrib[f"{{{ns['android']}}}directBootAware"], "true")

        styles = ET.parse(os.path.join(app, "res/values/styles.xml")).getroot()
        theme = styles.find("style[@name='Theme.VibeOSNetworkLocation']")
        self.assertIsNotNone(theme)
        self.assertEqual(theme.attrib["parent"], "@style/Theme.SubSettingsBase")
