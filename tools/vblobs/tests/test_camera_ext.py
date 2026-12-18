# SPDX-License-Identifier: Apache-2.0
"""Host tests for the macan Camera2 Extensions stack (W3.32-W3.35)."""
import os
import subprocess
import unittest
import xml.etree.ElementTree as ET

from vblobs.ports import installed, installed_path, module, parse

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
MACAN = os.path.abspath(os.path.join(HERE, "../../../devices/macan"))
CAMEXT = os.path.join(MACAN, "camera-ext")
SEPOL = os.path.join(MACAN, "sepolicy/local/private")
RUN_JAVA = os.path.join(CAMEXT, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")


class MacanCameraExtPort(unittest.TestCase):
    def test_ports_txt_entries(self):
        with open(os.path.join(MACAN, "ports.txt")) as f:
            parsed = parse(f.read())
        # Several libs come out of one stock APK, so APK entries are keyed by zip_entry.
        entries = {e["path"]: e for e in parsed if "zip_entry" not in e}
        apk_libs = {e["zip_entry"]: e for e in parsed if "zip_entry" in e}

        for lib in (
            "/lib64/libAPSClient-cmd-jni-extension.oplus.so",
            "/lib64/libOplusStringJNI-extension.oplus.so",
            "/lib64/libapssuspend-jni.oplus.so",
            "/lib64/libOpenCL_system.so",
        ):
            e = entries[lib]
            self.assertEqual(e["image"], "system_ext")
            self.assertEqual(installed(e), "system_ext")
            self.assertEqual(e["kind"], "lib")
            self.assertEqual(len(e["sha256"]), 64)

        # System-camera (non-extension) APS JNI libs for com.oplus.camera.
        for lib in (
            "/lib64/libOplusStringJNI.so",
            "/lib64/libAPSClient-cmd-jni.so",
            "/lib64/libAPSClient-jni.so",
            "/lib64/libAPSClient-alog-jni.so",
        ):
            e = entries[lib]
            self.assertEqual(e["image"], "my_product")
            self.assertEqual(installed(e), "system_ext")
            self.assertEqual(installed_path(e), lib)
            self.assertEqual(e["kind"], "lib")
            self.assertEqual(len(e["sha256"]), 64)

        # Dlopened by libAPSClient-jni.so for the APS hardware-buffer ops; stock system_ext.
        nwbe = entries["/lib64/libNativeWinBuffExchange.so"]
        self.assertEqual(nwbe["image"], "system_ext")
        self.assertEqual(installed(nwbe), "system_ext")
        self.assertEqual(nwbe["kind"], "lib")
        self.assertEqual(
            nwbe["sha256"],
            "30ec27d53ec498ac2e738f1c02decfb065667b9253d276a3d4abaa048c23c478",
        )

        # sha256 of the lib inside the stock APK (the APK's own hash differs).
        for stem, sha in (
            ("libJniMetaTransform", "8a58bf9211f4e33df966bb52427ec8753147f8acad380a8bb9401cc9d3564c85"),
            ("libFormatConverter", "879532f7b2826541bae1e5cd70e2f6fbad11ac791658970607f3959a61d911f9"),
        ):
            apk_lib = apk_libs[f"lib/arm64-v8a/{stem}.so"]
            self.assertEqual(apk_lib["sha256"], sha)
            self.assertEqual(apk_lib["image"], "my_product")
            self.assertEqual(apk_lib["path"], "/app/OplusCamera/OplusCamera.apk")
            self.assertEqual(installed(apk_lib), "system_ext")
            self.assertEqual(apk_lib["kind"], "lib")
            self.assertEqual(installed_path(apk_lib), f"/lib64/{stem}.so")
            name, bp = module(apk_lib)
            self.assertEqual(name, stem)
            self.assertIn("system_ext_specific: true", bp)

        ext_jar = entries["/framework/androidx.camera.extensions.impl.jar"]
        self.assertEqual(ext_jar["kind"], "jar")
        self.assertEqual(installed(ext_jar), "system_ext")
        self.assertEqual(installed_path(ext_jar), "/framework/androidx.camera.extensions.impl.jar")
        name, bp = module(ext_jar)
        self.assertEqual(name, "port_androidx.camera.extensions.impl")
        self.assertIn('stem: "androidx.camera.extensions.impl"', bp)

        sdk_jar = entries["/product_overlay/framework/com.oplus.camera.unit.sdk.jar"]
        self.assertEqual(sdk_jar["image"], "my_product")
        self.assertEqual(installed(sdk_jar), "system_ext")
        self.assertEqual(installed_path(sdk_jar), "/framework/com.oplus.camera.unit.sdk.jar")
        name, bp = module(sdk_jar)
        self.assertEqual(name, "com.oplus.camera.unit.sdk")
        self.assertIn("system_ext_specific: true", bp)

        svc_apk = entries["/app/ExtensionsService/ExtensionsService.apk"]
        self.assertEqual(svc_apk["image"], "system")
        self.assertEqual(installed(svc_apk), "system_ext")
        self.assertEqual(svc_apk["certificate"], "platform")
        name, bp = module(svc_apk)
        self.assertEqual(name, "port_ExtensionsService")
        self.assertIn('certificate: "platform"', bp)
        self.assertNotIn("privileged: true", bp)
        self.assertEqual(
            installed_path(svc_apk),
            "/app/port_ExtensionsService/port_ExtensionsService.apk",
        )

    def test_public_libraries_oplus_txt(self):
        with open(os.path.join(CAMEXT, "public.libraries-oplus.txt")) as f:
            libs = [line.strip() for line in f if line.strip()]
        self.assertEqual(
            libs,
            [
                "libAPSClient-cmd-jni-extension.oplus.so",
                "libOplusStringJNI-extension.oplus.so",
                "libapssuspend-jni.oplus.so",
            ],
        )
        # libnativeloader requires every entry in public.libraries-oplus.txt to end in .oplus.so.
        for lib in libs:
            self.assertTrue(lib.endswith(".oplus.so"), lib)

    def test_unit_sdk_library_xml(self):
        root = ET.parse(os.path.join(CAMEXT, "com.oplus.camera.unit.sdk.xml")).getroot()
        libs = {e.attrib["name"]: e.attrib for e in root.findall("library")}
        self.assertEqual(
            set(libs),
            {
                "vibeos-oplus-camera-compat",
                "com.oplus.camera.unit.sdk",
                "com.oppo.camera.unit.sdk",
            },
        )
        self.assertEqual(
            libs["vibeos-oplus-camera-compat"]["file"],
            "/system_ext/framework/vibeos-oplus-camera-compat.jar",
        )
        for alias in ("com.oplus.camera.unit.sdk", "com.oppo.camera.unit.sdk"):
            self.assertEqual(
                libs[alias]["file"],
                "/system_ext/framework/com.oplus.camera.unit.sdk.jar",
            )
            self.assertEqual(libs[alias]["dependency"], "vibeos-oplus-camera-compat")

    def test_extensions_override_xml(self):
        root = ET.parse(os.path.join(CAMEXT, "vibeos-camera-extensions.xml")).getroot()
        libs = root.findall("library")
        self.assertEqual(len(libs), 1)
        self.assertEqual(libs[0].attrib["name"], "androidx.camera.extensions.impl")
        self.assertEqual(
            libs[0].attrib["file"],
            "/system_ext/framework/androidx.camera.extensions.impl.jar",
        )
        self.assertEqual(libs[0].attrib["dependency"], "com.oplus.camera.unit.sdk")

    def test_sysconfig_xml(self):
        root = ET.parse(os.path.join(CAMEXT, "vibeos-camera-ext-sysconfig.xml")).getroot()
        hidden = {e.attrib["package"] for e in root.findall("hidden-api-whitelisted-app")}
        self.assertEqual(hidden, {"com.android.cameraextensions", "com.android.oemextensions"})
        installs = {e.attrib["package"]: e for e in root.findall("install-in-user-type")}
        self.assertIn("com.android.oemextensions", installs)
        users = {
            u.attrib["user-type"]
            for u in installs["com.android.oemextensions"].findall("install-in")
        }
        self.assertEqual(users, {"SYSTEM", "FULL"})

    def test_sepolicy_opluscamera_app(self):
        with open(os.path.join(SEPOL, "opluscamera_app.te")) as f:
            te = f.read()
        self.assertIn("app_domain(opluscamera_app)", te)
        self.assertIn("type opluscamera_app_data_file", te)
        self.assertIn("binder_call(opluscamera_app, system_suspend_server)", te)
        self.assertIn("hal_system_suspend_service:service_manager find", te)
        self.assertIn("get_prop(opluscamera_app, vendor_persist_camera_prop)", te)

        with open(os.path.join(SEPOL, "seapp_contexts")) as f:
            seapp = f.read()
        self.assertIn(
            "user=_app seinfo=platform name=com.android.cameraextensions "
            "domain=opluscamera_app type=opluscamera_app_data_file",
            seapp,
        )
        self.assertIn(
            "user=_app seinfo=platform name=com.android.oemextensions "
            "domain=opluscamera_app type=opluscamera_app_data_file",
            seapp,
        )

    def test_oplus_build_properties_set_in_mk_not_hardcoded_in_java(self):
        with open(os.path.join(CAMEXT, "camera-ext.mk")) as f:
            mk = f.read()
        self.assertIn("ro.build.version.oplus.api=40", mk)
        self.assertIn("ro.build.version.oplus.sub_api=25", mk)
        self.assertIn("ro.build.version.oplusrom=V17.0.0", mk)

        with open(os.path.join(CAMEXT, "compat/src/com/oplus/os/OplusBuild.java")) as f:
            java = f.read()
        self.assertIn('SystemProperties.get("ro.build.version.oplusrom", UNKNOWN_RELEASE)', java)
        self.assertIn('SystemProperties.getInt("ro.build.version.oplus.api", UNKNOWN)', java)
        self.assertIn('SystemProperties.getInt("ro.build.version.oplus.sub_api", 1)', java)

    @unittest.skipUnless(
        os.path.exists(JAVAC) and os.path.exists(RUN_JAVA),
        "needs the source tree's JDK",
    )
    def test_compat_shim_junit(self):
        r = subprocess.run(["bash", RUN_JAVA], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)
