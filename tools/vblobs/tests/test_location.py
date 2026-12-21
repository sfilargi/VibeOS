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
        with open(os.path.join(MACAN, "../../config/common.mk")) as f:
            common_mk = f.read()
        self.assertIn("VibeOSNetworkLocation", common_mk)
        self.assertIn("ro.vibeos.location.fused_gps_fallback=true", common_mk)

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
        self.assertEqual(theme.attrib["parent"], "@style/Theme.VibeOS")

    def test_network_location_sysconfig_and_bp(self):
        app = os.path.abspath(os.path.join(MACAN, "../../apps/NetworkLocation"))
        syscfg_path = os.path.join(app, "etc/sysconfig-org.vibeos.location.network.xml")
        root = ET.parse(syscfg_path).getroot()
        self.assertEqual(
            [e.attrib["package"] for e in root.findall("allow-in-power-save")],
            ["org.vibeos.location.network"],
        )
        # Must use full allow-in-power-save (mDeviceIdleAllowlist), not only except-idle.
        self.assertEqual(root.findall("allow-in-power-save-except-idle"), [])
        init_states = {
            e.attrib["package"]: e.attrib["stopped"]
            for e in root.findall("initial-package-state")
        }
        self.assertEqual(init_states, {"org.vibeos.location.network": "false"})

        with open(os.path.join(app, "Android.bp")) as f:
            bp = f.read()
        self.assertIn('"sysconfig-org.vibeos.location.network.xml"', bp)
        self.assertIn('src: "etc/sysconfig-org.vibeos.location.network.xml"', bp)
        self.assertIn('sub_dir: "sysconfig"', bp)

    def test_setting_injector_ams_background_start_decision_logic(self):
        """Exercise AOSP's real ActiveServices/AMS background-start decision logic
        for SettingInjectorService (fix19-location-injector)."""
        top = os.path.abspath(os.path.join(HERE, "../../../../.."))
        vendor_root = os.path.abspath(os.path.join(MACAN, "../.."))
        ns = {"android": "http://schemas.android.com/apk/res/android"}

        # 1. Cross-check the AOSP source tree so our decision model tracks the exact
        #    live code paths in SettingsInjector, ServiceWatcher, ActiveServices, and AMS.
        settings_inj = os.path.join(
            top,
            "frameworks/base/packages/SettingsLib/src/com/android/settingslib/"
            "location/SettingsInjector.java",
        )
        active_services = os.path.join(
            top, "frameworks/base/services/core/java/com/android/server/am/ActiveServices.java"
        )
        ams_java = os.path.join(
            top,
            "frameworks/base/services/core/java/com/android/server/am/ActivityManagerService.java",
        )
        service_watcher = os.path.join(
            top,
            "frameworks/base/core/java/com/android/server/servicewatcher/ServiceWatcher.java",
        )
        if os.path.exists(active_services):
            with open(settings_inj) as f:
                s = f.read()
            self.assertIn("mContext.startServiceAsUser(intent, setting.mUserHandle);", s)
            with open(service_watcher) as f:
                sw = f.read()
            self.assertIn("BIND_AUTO_CREATE | BIND_NOT_FOREGROUND | BIND_NOT_VISIBLE", sw)
            with open(active_services) as f:
                asvc = f.read()
            self.assertIn("getServiceUid(r)", asvc)
            self.assertIn("mAm.getAppStartModeLOSP(appUid, appPackageName, appTargetSdkVersion", asvc)
            self.assertIn('return new ComponentName("?", "app is in background uid " + uidRec);', asvc)
            with open(ams_java) as f:
                ams = f.read()
            self.assertIn("isOnDeviceIdleAllowlistLOSP(uid, /*allowExceptIdleToo=*/ false)", ams)
            self.assertIn("return ActivityManager.APP_START_MODE_DELAYED_RIGID;", ams)

        # 2. Faithful model of DeviceIdleController + AMS.getAppStartModeLOSP +
        #    AMS.appServicesRestrictedInBackgroundLOSP + ActiveServices.startServiceLocked.
        APP_START_MODE_NORMAL = 0
        APP_START_MODE_DELAYED = 1
        APP_START_MODE_DELAYED_RIGID = 2
        SDK_O = 26
        PROC_STATE_TRANSIENT_BACKGROUND = 8

        def service_watcher_idles_uid(bind_flags, elapsed_since_bind_ms, settle_ms=60_000):
            # ServiceWatcher DEFAULT_FLAGS has BIND_NOT_FOREGROUND -> procState clamped
            # to PROCESS_STATE_TRANSIENT_BACKGROUND (8), which isProcStateBackground()
            # considers background (>= 8), so AMS.idleUidsLocked() marks uidRec idle
            # after BACKGROUND_SETTLE_TIME (60 s).
            proc_state = PROC_STATE_TRANSIENT_BACKGROUND if "BIND_NOT_FOREGROUND" in bind_flags else 4
            is_bg = proc_state >= PROC_STATE_TRANSIENT_BACKGROUND
            return is_bg and elapsed_since_bind_ms >= settle_ms

        def eval_start_service(
            *,
            target_pkg,
            target_app_id,
            target_user_id,
            target_sdk,
            is_persistent,
            uid_rec_present,
            uid_rec_idle,
            caller_fg,
            forced_standby,
            allow_in_power_save_pkgs,
            allow_except_idle_pkgs=(),
            pkg_to_app_id=None,
        ):
            # DeviceIdleController builds mDeviceIdleAllowlist (by appId, all users) ONLY
            # from <allow-in-power-save>; <allow-in-power-save-except-idle> only enters
            # mDeviceIdleExceptIdleAllowlist.
            pkg_to_app_id = pkg_to_app_id or {target_pkg: target_app_id}
            device_idle_allowlist = {
                pkg_to_app_id[p] for p in allow_in_power_save_pkgs if p in pkg_to_app_id
            }
            # ActiveServices.startServiceLocked checks target appUid (getServiceUid(r)),
            # never callingUid (Settings UID 1000).
            if not uid_rec_present or forced_standby or uid_rec_idle:
                # AMS.appServicesRestrictedInBackgroundLOSP (alwaysRestrict=false)
                if is_persistent:
                    mode = APP_START_MODE_NORMAL
                elif target_app_id in device_idle_allowlist:
                    # isOnDeviceIdleAllowlistLOSP(appUid, allowExceptIdleToo=false):
                    # keyed by UserHandle.getAppId(uid), ignores allow_except_idle_pkgs.
                    mode = APP_START_MODE_NORMAL
                elif target_sdk >= SDK_O:
                    mode = APP_START_MODE_DELAYED_RIGID
                else:
                    mode = APP_START_MODE_DELAYED
                if mode == APP_START_MODE_DELAYED and caller_fg:
                    mode = APP_START_MODE_NORMAL
            else:
                mode = APP_START_MODE_NORMAL

            if mode != APP_START_MODE_NORMAL:
                return (mode, "BackgroundServiceStartNotAllowedException")
            return (mode, None)

        # Verify ServiceWatcher binding causes UID idle after 60 s.
        self.assertFalse(
            service_watcher_idles_uid({"BIND_AUTO_CREATE", "BIND_NOT_FOREGROUND"}, 59_999)
        )
        self.assertTrue(
            service_watcher_idles_uid({"BIND_AUTO_CREATE", "BIND_NOT_FOREGROUND"}, 60_000)
        )

        # Parse real VibeOSNetworkLocation manifest + sysconfig.
        app_dir = os.path.join(vendor_root, "apps/NetworkLocation")
        manifest = ET.parse(os.path.join(app_dir, "AndroidManifest.xml")).getroot()
        pkg = manifest.attrib["package"]
        application = manifest.find("application")
        is_persistent = application.attrib.get(f"{{{ns['android']}}}persistent") == "true"
        self.assertFalse(is_persistent)

        syscfg = ET.parse(
            os.path.join(app_dir, "etc/sysconfig-org.vibeos.location.network.xml")
        ).getroot()
        power_save_pkgs = {e.attrib["package"] for e in syscfg.findall("allow-in-power-save")}
        except_idle_pkgs = {
            e.attrib["package"] for e in syscfg.findall("allow-in-power-save-except-idle")
        }

        # Regression proof: WITHOUT allow-in-power-save, idle or unstarted O+ injector
        # crashes Settings regardless of whether Settings is foreground or background.
        for caller_fg in (True, False):
            mode, err = eval_start_service(
                target_pkg=pkg,
                target_app_id=10142,
                target_user_id=0,
                target_sdk=37,
                is_persistent=is_persistent,
                uid_rec_present=True,
                uid_rec_idle=True,
                caller_fg=caller_fg,
                forced_standby=False,
                allow_in_power_save_pkgs=set(),
            )
            self.assertEqual(mode, APP_START_MODE_DELAYED_RIGID)
            self.assertEqual(err, "BackgroundServiceStartNotAllowedException")

        # allow-in-power-save-except-idle alone is NOT sufficient (allowExceptIdleToo=false).
        mode, err = eval_start_service(
            target_pkg=pkg,
            target_app_id=10142,
            target_user_id=0,
            target_sdk=37,
            is_persistent=is_persistent,
            uid_rec_present=True,
            uid_rec_idle=True,
            caller_fg=True,
            forced_standby=False,
            allow_in_power_save_pkgs=set(),
            allow_except_idle_pkgs={pkg},
        )
        self.assertEqual(mode, APP_START_MODE_DELAYED_RIGID)
        self.assertEqual(err, "BackgroundServiceStartNotAllowedException")

        # With real sysconfig-org.vibeos.location.network.xml: succeeds in every state
        # (idle primary user, unstarted secondary/work user, forcedStandby, Settings fg or bg).
        for user_id, uid_present, uid_idle, caller_fg, forced_standby in (
            (0, True, True, True, False),
            (0, True, True, False, False),
            (10, False, False, True, False),
            (10, False, False, False, False),
            (0, True, True, False, True),
            (0, True, False, True, False),
        ):
            mode, err = eval_start_service(
                target_pkg=pkg,
                target_app_id=10142,
                target_user_id=user_id,
                target_sdk=37,
                is_persistent=is_persistent,
                uid_rec_present=uid_present,
                uid_rec_idle=uid_idle,
                caller_fg=caller_fg,
                forced_standby=forced_standby,
                allow_in_power_save_pkgs=power_save_pkgs,
                allow_except_idle_pkgs=except_idle_pkgs,
            )
            self.assertEqual(
                (mode, err),
                (APP_START_MODE_NORMAL, None),
                f"Failed for user={user_id} present={uid_present} idle={uid_idle} "
                f"caller_fg={caller_fg} forced_standby={forced_standby}",
            )

        # Non-weakening invariant: an unexempt O+ app is still blocked when idle.
        mode, err = eval_start_service(
            target_pkg="com.example.unexempt",
            target_app_id=10299,
            target_user_id=0,
            target_sdk=37,
            is_persistent=False,
            uid_rec_present=True,
            uid_rec_idle=True,
            caller_fg=True,
            forced_standby=False,
            allow_in_power_save_pkgs=power_save_pkgs,
            pkg_to_app_id={pkg: 10142, "com.example.unexempt": 10299},
        )
        self.assertEqual(mode, APP_START_MODE_DELAYED_RIGID)
        self.assertEqual(err, "BackgroundServiceStartNotAllowedException")

        # Tree-wide VibeOS invariant: every SettingInjectorService-declaring app in
        # vendor/vibeos must be either persistent or listed in <allow-in-power-save>.
        all_power_save = set()
        for dirpath, _, filenames in os.walk(vendor_root):
            for fn in filenames:
                if fn.endswith(".xml") and "sysconfig" in fn:
                    try:
                        r = ET.parse(os.path.join(dirpath, fn)).getroot()
                    except ET.ParseError:
                        continue
                    for e in r.findall("allow-in-power-save"):
                        if "package" in e.attrib:
                            all_power_save.add(e.attrib["package"])

        found_injectors = []
        for dirpath, _, filenames in os.walk(vendor_root):
            if "AndroidManifest.xml" not in filenames:
                continue
            mpath = os.path.join(dirpath, "AndroidManifest.xml")
            with open(mpath) as f:
                raw = f.read()
            if "android.location.SettingInjectorService" not in raw:
                continue
            mroot = ET.parse(mpath).getroot()
            mpkg = mroot.attrib["package"]
            mapp = mroot.find("application")
            mpers = mapp is not None and mapp.attrib.get(f"{{{ns['android']}}}persistent") == "true"
            found_injectors.append(mpkg)
            self.assertTrue(
                mpers or mpkg in all_power_save,
                f"{mpkg} declares SettingInjectorService but is neither persistent "
                f"nor in <allow-in-power-save> sysconfig",
            )
        self.assertIn("org.vibeos.location.network", found_injectors)
