# SPDX-License-Identifier: Apache-2.0
"""Host unit tests for release corresponding-source bundling (C-3)."""

from __future__ import annotations

import gzip
import hashlib
import io
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
RELEASE_TOOLS = VIBEOS_ROOT / "tools" / "release"
sys.path.insert(0, str(RELEASE_TOOLS))

import source_bundle as sb  # noqa: E402


def _git(repo: pathlib.Path, *args: str) -> str:
    return subprocess.check_output(
        ["git", "-C", str(repo), *args],
        text=True,
        env={
            **os.environ,
            "GIT_AUTHOR_NAME": "Test",
            "GIT_AUTHOR_EMAIL": "test@example.com",
            "GIT_COMMITTER_NAME": "Test",
            "GIT_COMMITTER_EMAIL": "test@example.com",
        },
    ).strip()


class SourceBundleTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.root = pathlib.Path(self.tmp.name)

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def _init_repo_with_patch(self, rel_path: str, remote_ref: str | None) -> tuple[str, str]:
        repo = self.root / rel_path
        repo.mkdir(parents=True)
        _git(repo, "init", "-q")
        (repo / "a.txt").write_text("upstream\n", encoding="utf-8")
        _git(repo, "add", "a.txt")
        _git(repo, "commit", "-q", "-m", "upstream commit")
        upstream = _git(repo, "rev-parse", "HEAD")
        if remote_ref:
            _git(repo, "update-ref", remote_ref, upstream)
        (repo / "a.txt").write_text("patched\n", encoding="utf-8")
        _git(repo, "add", "a.txt")
        _git(repo, "commit", "-q", "-m", "vibeos patch")
        patched = _git(repo, "rev-parse", "HEAD")
        return upstream, patched

    def test_fix_manifest_rewrites_patched_revisions_and_merges_vibeos_projects(self) -> None:
        fw_up, fw_patched = self._init_repo_with_patch("frameworks/base", "refs/remotes/m/main")
        oe_up, oe_patched = self._init_repo_with_patch("packages/apps/OpenEUICC", None)
        zx_up, zx_patched = self._init_repo_with_patch("external/zxing-android-embedded", None)

        patches = self.root / "patches"
        for p in ("frameworks/base", "packages/apps/OpenEUICC", "external/zxing-android-embedded"):
            (patches / p).mkdir(parents=True)
            (patches / p / "0001-test.patch").write_text("patch\n", encoding="utf-8")

        raw_manifest = f"""<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remote name="aosp" fetch="https://android.googlesource.com/" />
  <project path="frameworks/base" name="platform/frameworks/base" revision="{fw_patched}" />
  <project path="vendor/vibeos" name="VibeOS" revision="1111111111111111111111111111111111111111" />
</manifest>
""".encode()

        vibeos_xml = f"""<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remote name="angry" fetch="https://gitea.angry.im" />
  <remote name="github-upstream" fetch="https://github.com" />
  <project path="packages/apps/OpenEUICC" name="PeterCxy/OpenEUICC" remote="angry" revision="{oe_up}" sync-s="true" />
  <project path="external/zxing-android-embedded" name="journeyapps/zxing-android-embedded" remote="github-upstream" revision="{zx_up}" />
</manifest>
""".encode()

        fixed_bytes = sb.fix_manifest(raw_manifest, vibeos_xml, self.root, patches)
        root = ET.fromstring(fixed_bytes)

        remotes = {el.attrib["name"]: el.attrib["fetch"] for el in root.findall("remote")}
        self.assertIn("angry", remotes)
        self.assertIn("github-upstream", remotes)

        projs = {el.attrib["path"]: el.attrib["revision"] for el in root.findall("project")}
        self.assertEqual(projs["frameworks/base"], fw_up)
        self.assertNotEqual(projs["frameworks/base"], fw_patched)
        self.assertEqual(projs["packages/apps/OpenEUICC"], oe_up)
        self.assertNotEqual(projs["packages/apps/OpenEUICC"], oe_patched)
        self.assertEqual(projs["external/zxing-android-embedded"], zx_up)
        self.assertNotEqual(projs["external/zxing-android-embedded"], zx_patched)

    def test_derive_copyleft_trees_from_notice_and_fail_on_missing(self) -> None:
        # Create fake AOSP git projects under self.root.
        for proj in ("external/e2fsprogs", "external/libexif", "packages/apps/OpenEUICC"):
            (self.root / proj / ".git").mkdir(parents=True)

        notice_xml = b"""<?xml version="1.0" encoding="utf-8"?>
<licenses>
  <file-name contentId="gpl1" lib="e2fsprogs">/system/bin/e2fsck</file-name>
  <file-name contentId="lgpl1" lib="libexif">/system/lib64/libexif.so</file-name>
  <file-name contentId="fp1" lib="kotlinc">/system_ext/app/Foo/Foo.apk</file-name>
  <file-name contentId="fp2" lib="ANGLE_v_1.0">/system/lib64/libEGL_angle.so</file-name>
  <file-name contentId="apache1" lib="Android">/system/bin/sh</file-name>
  <file-content contentId="gpl1">GNU GENERAL PUBLIC LICENSE Version 2, June 1991</file-content>
  <file-content contentId="lgpl1">GNU LESSER GENERAL PUBLIC LICENSE Version 2.1</file-content>
  <file-content contentId="fp1">GNU GENERAL PUBLIC LICENSE Version 2 (Rhino/GWT notice)</file-content>
  <file-content contentId="fp2">GNU GENERAL PUBLIC LICENSE Version 3 (flex-bison skeleton)</file-content>
  <file-content contentId="apache1">Apache License, Version 2.0</file-content>
</licenses>
"""
        inst_map = {
            "/system/bin/e2fsck": {"external/e2fsprogs/e2fsck"},
            "/system/lib64/libexif.so": {"external/libexif"},
        }
        trees = sb.derive_copyleft_trees(
            {"SYSTEM/etc/NOTICE.xml.gz": notice_xml},
            inst_map,
            self.root,
            {"packages/apps/OpenEUICC": "GPL-3.0-only"},
        )
        self.assertEqual(
            sorted(trees),
            ["external/e2fsprogs", "external/libexif", "packages/apps/OpenEUICC"],
        )

        # Adding an unmapped GPL entry in NOTICE must fail loudly.
        bad_notice = b"""<?xml version="1.0" encoding="utf-8"?>
<licenses>
  <file-name contentId="gpl_missing" lib="mystery_gpl_tool">/system/bin/mystery</file-name>
  <file-content contentId="gpl_missing">GNU GENERAL PUBLIC LICENSE Version 3</file-content>
</licenses>
"""
        with self.assertRaises(RuntimeError):
            sb.derive_copyleft_trees({"SYSTEM/etc/NOTICE.xml.gz": bad_notice}, inst_map, self.root, {})

    def _make_apex_bytes(self, notice_html: bytes, *, compressed_apex: bool) -> bytes:
        inner_buf = io.BytesIO()
        with zipfile.ZipFile(inner_buf, "w") as iz:
            iz.writestr("assets/NOTICE.html.gz", gzip.compress(notice_html))
        if not compressed_apex:
            return inner_buf.getvalue()
        outer_buf = io.BytesIO()
        with zipfile.ZipFile(outer_buf, "w") as oz:
            oz.writestr("original_apex", inner_buf.getvalue())
        return outer_buf.getvalue()

    def test_apex_and_capex_notice_extraction_and_meta_lic_static_deps(self) -> None:
        # Set up fake git projects: APEX binary, static libs, OpenJDK trees, plus a false-positive project.
        for proj in (
            "external/ethtool",
            "external/elfutils",
            "external/libfuse",
            "external/oj-libjdwp",
            "external/bpftool",
            "external/angle",
            "art",
            "libcore",
        ):
            (self.root / proj / ".git").mkdir(parents=True)

        ethtool_lic = (
            b"ethtool is available under the terms of the GNU Public License version 2.\n"
            b"libmnl is available under the terms of the GNU LESSER GENERAL PUBLIC LICENSE 2.1.\n"
        )
        (self.root / "external/ethtool/LICENSE").write_bytes(ethtool_lic)
        ethtool_md5 = hashlib.md5(ethtool_lic).hexdigest()

        elfutils_lic = b"GNU LESSER GENERAL PUBLIC LICENSE Version 3, 29 June 2007\n"
        (self.root / "external/elfutils/COPYING-LGPLV3").write_bytes(elfutils_lic)
        elfutils_md5 = hashlib.md5(elfutils_lic).hexdigest()

        openjdk_lic = (
            b"Oracle designates certain files in this repository as subject to the \"Classpath\" exception.\n"
            b"The GNU General Public License (GPL) Version 2, June 1991\n"
        )
        (self.root / "libcore/LICENSE").write_bytes(openjdk_lic)
        openjdk_md5 = hashlib.md5(openjdk_lic).hexdigest()

        # APEX NOTICE.html.gz inside .capex (unlinked Soong htmlnotice format + MPL2/Unicode boilerplate).
        tethering_html = f"""<!DOCTYPE html>
<html><body>
  <ul class="toc">
    <li id="id0"><strong>com.android.tethering/bin/ethtool</strong>
      <ul><li><a href="#3b83ef96387f14655fc854ddc3c6bd57">Android</a></ul>
  </ul>
  <a id="3b83ef96387f14655fc854ddc3c6bd57"/><pre class="license-text">Apache License, Version 2.0</pre>
  <a id="11111111111111111111111111111111"/><pre class="license-text">Mozilla Public License Version 2.0
"Secondary License" means either the GNU General Public License, Version 2.0</pre>
  <a id="22222222222222222222222222222222"/><pre class="license-text">UNICODE LICENSE V3
compatible with GNU General Public License</pre>
  <a id="{ethtool_md5}"/><pre class="license-text">{ethtool_lic.decode()}</pre>
  <a id="{elfutils_md5}"/><pre class="license-text">{elfutils_lic.decode()}</pre>
</body></html>
""".encode()

        # Plain .apex with TOC-linked copyleft entry + unlinked OpenJDK block.
        art_html = f"""<!DOCTYPE html>
<html><body>
  <ul class="toc">
    <li id="id0"><strong>com.android.art/lib64/libjdwp.so</strong>
      <ul><li><a href="#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">oj-libjdwp</a></ul>
  </ul>
  <a id="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"/><pre class="license-text">The GNU General Public License (GPL) Version 2</pre>
  <a id="{openjdk_md5}"/><pre class="license-text">{openjdk_lic.decode()}</pre>
</body></html>
""".encode()

        part_notice = b"""<?xml version="1.0" encoding="utf-8"?>
<licenses>
  <file-name contentId="gpl1" lib="bpftool">/system/bin/bpftool</file-name>
  <file-content contentId="gpl1">GNU GENERAL PUBLIC LICENSE Version 2, June 1991</file-content>
</licenses>
"""

        tf_zip = self.root / "target_files.zip"
        with zipfile.ZipFile(tf_zip, "w") as z:
            z.writestr("SYSTEM/etc/NOTICE.xml.gz", gzip.compress(part_notice))
            z.writestr(
                "SYSTEM/apex/com.android.tethering.capex",
                self._make_apex_bytes(tethering_html, compressed_apex=True),
            )
            z.writestr(
                "SYSTEM/apex/com.android.art.apex",
                self._make_apex_bytes(art_html, compressed_apex=False),
            )

        notices = sb.read_notice_files(tf_zip, None)
        self.assertIn("SYSTEM/etc/NOTICE.xml.gz", notices)
        self.assertIn("SYSTEM/apex/com.android.tethering.capex!assets/NOTICE.html.gz", notices)
        self.assertIn("SYSTEM/apex/com.android.art.apex!assets/NOTICE.html.gz", notices)

        # Build a miniature Soong meta_lic graph with static libs (libelf, libfuse),
        # OpenJDK (art, libcore), a toolchain dep (must be skipped), and external/angle (must be skipped).
        out_prod = self.root / "out" / "target" / "product" / "macan"
        lic_dir = out_prod / "gen" / "META" / "lic_intermediates" / "out" / "target" / "product" / "macan"
        lic_dir.mkdir(parents=True)
        inter = self.root / "out" / "soong" / ".intermediates"

        def write_ml(rel: str, body: str) -> None:
            p = self.root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")

        write_ml(
            "out/soong/.intermediates/external/elfutils/libelf/static/meta_lic",
            'module_name: "libelf"\n'
            'projects: "external/elfutils"\n'
            'license_kinds: "SPDX-license-identifier-LGPL-3.0-or-later"\n'
            'license_texts: "external/elfutils/COPYING-LGPLV3"\n',
        )
        write_ml(
            "out/soong/.intermediates/external/libfuse/libfuse/static/meta_lic",
            'module_name: "libfuse"\n'
            'projects: "external/libfuse"\n'
            'license_kinds: "SPDX-license-identifier-LGPL-2.1"\n',
        )
        write_ml(
            "out/soong/.intermediates/external/ethtool/ethtool/apex/meta_lic",
            'module_name: "ethtool"\n'
            'projects: "external/ethtool"\n'
            'license_kinds: "SPDX-license-identifier-GPL-2.0"\n'
            'license_texts: "external/ethtool/LICENSE"\n',
        )
        write_ml(
            "out/soong/.intermediates/art/openjdkjvmti/meta_lic",
            'module_name: "libopenjdkjvmti"\n'
            'projects: "art"\n'
            'license_kinds: "SPDX-license-identifier-GPL-2.0-with-classpath-exception"\n',
        )
        write_ml(
            "out/soong/.intermediates/libcore/ojluni/meta_lic",
            'module_name: "core-oj"\n'
            'projects: "libcore"\n'
            'license_kinds: "SPDX-license-identifier-GPL-2.0-with-classpath-exception"\n'
            'license_texts: "libcore/LICENSE"\n',
        )
        write_ml(
            "out/soong/.intermediates/external/angle/libEGL/meta_lic",
            'module_name: "libEGL_angle"\n'
            'projects: "external/angle"\n'
            'license_kinds: "SPDX-license-identifier-GPL-3.0"\n',
        )
        write_ml(
            "out/soong/.intermediates/external/hosttool/meta_lic",
            'module_name: "host_gpl_tool"\n'
            'projects: "external/missing_host_tool"\n'
            'license_kinds: "SPDX-license-identifier-GPL-3.0"\n',
        )
        write_ml(
            "out/soong/.intermediates/packages/tethering/com.android.tethering/apex/meta_lic",
            'module_name: "com.android.tethering"\n'
            'module_types: "apex"\n'
            'projects: "packages/modules/Connectivity"\n'
            'deps: { file: "out/soong/.intermediates/external/ethtool/ethtool/apex/meta_lic" }\n'
            'deps: { file: "out/soong/.intermediates/external/elfutils/libelf/static/meta_lic" }\n'
            'deps: { file: "out/soong/.intermediates/external/hosttool/meta_lic" annotations: "toolchain" }\n',
        )
        write_ml(
            "out/soong/.intermediates/external/bpftool/bpftool/meta_lic",
            'module_name: "bpftool"\n'
            'projects: "external/bpftool"\n'
            'license_kinds: "SPDX-license-identifier-GPL-2.0-only"\n'
            'deps: { file: "out/soong/.intermediates/external/elfutils/libelf/static/meta_lic" }\n',
        )
        (lic_dir / "system.img.meta_lic").write_text(
            'deps: { file: "out/soong/.intermediates/external/bpftool/bpftool/meta_lic" }\n'
            'deps: { file: "out/soong/.intermediates/external/libfuse/libfuse/static/meta_lic" }\n'
            'deps: { file: "out/soong/.intermediates/art/openjdkjvmti/meta_lic" }\n'
            'deps: { file: "out/soong/.intermediates/libcore/ojluni/meta_lic" }\n'
            'deps: { file: "out/soong/.intermediates/external/angle/libEGL/meta_lic" }\n',
            encoding="utf-8",
        )
        (out_prod / "module-info.json").write_text(
            json.dumps(
                {
                    "com.android.tethering": {"path": ["packages/tethering"]},
                    "bpftool": {
                        "path": ["external/bpftool"],
                        "installed": ["out/target/product/macan/system/bin/bpftool"],
                    },
                }
            ),
            encoding="utf-8",
        )

        apex_stems = {"com.android.tethering", "com.android.art"}
        meta_trees, global_md5, apex_md5 = sb.scan_meta_lic_graph(
            out_prod, self.root, shipped_apex_stems=apex_stems
        )
        inst_map = sb.load_installed_to_source_map(out_prod / "module-info.json")
        trees = sb.derive_copyleft_trees(
            notices,
            inst_map,
            self.root,
            {},
            meta_lic_trees=meta_trees,
            license_md5_map=global_md5,
            apex_md5_maps=apex_md5,
        )
        self.assertEqual(
            sorted(trees),
            [
                "art",
                "external/bpftool",
                "external/elfutils",
                "external/ethtool",
                "external/libfuse",
                "external/oj-libjdwp",
                "libcore",
            ],
        )

        # Unmapped copyleft block inside an APEX NOTICE.html.gz must fail loudly.
        unknown_apex_html = b"""<!DOCTYPE html>
<html><body>
  <a id="deadbeefdeadbeefdeadbeefdeadbeef"/><pre class="license-text">GNU GENERAL PUBLIC LICENSE Version 3</pre>
</body></html>
"""
        with self.assertRaises(RuntimeError):
            sb.derive_copyleft_trees(
                {"SYSTEM/apex/com.example.mystery.capex!assets/NOTICE.html.gz": unknown_apex_html},
                {},
                self.root,
                {},
                license_md5_map=global_md5,
                apex_md5_maps=apex_md5,
            )

        # Missing source directory for a meta_lic copyleft tree must fail loudly.
        with self.assertRaises(RuntimeError):
            sb.derive_copyleft_trees(
                {},
                {},
                self.root,
                {},
                meta_lic_trees={"external/deleted_gpl_lib": {"libdeleted"}},
            )

    def test_check_prebuilts_validates_fdroid_and_browser_sources(self) -> None:
        tf_zip = self.root / "target_files.zip"
        with zipfile.ZipFile(tf_zip, "w") as z:
            z.writestr("PRODUCT/etc/preinstall/FDroid.preinstall", b"apk")
            z.writestr("PRODUCT/app/VibeOSBrowser/VibeOSBrowser.apk", b"apk")

        apks_cache = self.root / "apks_cache"
        browser_cache = self.root / "browser_cache"
        apks_cache.mkdir()
        browser_cache.mkdir()

        fdroid_src = apks_cache / "org.fdroid.fdroid_2000053_src.tar.gz"
        fdroid_src.write_bytes(b"fake-fdroid-src")
        fdroid_sha = hashlib.sha256(b"fake-fdroid-src").hexdigest()

        apks_txt = self.root / "apks.txt"
        apks_txt.write_text(
            f"FDroid org.fdroid.fdroid 2000053 org.fdroid.fdroid_2000053.apk {'a'*64} {'b'*64}\n",
            encoding="utf-8",
        )
        prebuilt_src_txt = self.root / "prebuilt-sources.txt"
        prebuilt_src_txt.write_text(
            f"FDroid org.fdroid.fdroid 2000053 org.fdroid.fdroid_2000053_src.tar.gz {fdroid_sha} https://f-droid.org/repo/org.fdroid.fdroid_2000053_src.tar.gz GPL-3.0-or-later\n",
            encoding="utf-8",
        )
        browser_sha = "c" * 64
        browser_txt = self.root / "browser.txt"
        browser_txt.write_text(
            f"160.0.8195.35 819503504 /scratch/idium/apks/05/ChromePublic.apk {browser_sha} {'d'*64}\n",
            encoding="utf-8",
        )

        # Missing browser source archive must fail.
        rc = sb.main([
            "check-prebuilts",
            str(tf_zip),
            str(apks_txt),
            str(prebuilt_src_txt),
            str(browser_txt),
            str(apks_cache),
            str(browser_cache),
        ])
        self.assertEqual(rc, 1)

        # Providing browser source archive makes check pass.
        (browser_cache / sb.browser_source_filename("160.0.8195.35", browser_sha)).write_bytes(b"browser-src")
        rc = sb.main([
            "check-prebuilts",
            str(tf_zip),
            str(apks_txt),
            str(prebuilt_src_txt),
            str(browser_txt),
            str(apks_cache),
            str(browser_cache),
        ])
        self.assertEqual(rc, 0)

    def test_real_prebuilt_sources_matches_apks_txt(self) -> None:
        apks_txt = (VIBEOS_ROOT / "prebuilts" / "apks.txt").read_text(encoding="utf-8")
        prebuilt = sb.parse_prebuilt_sources(
            (RELEASE_TOOLS / "prebuilt-sources.txt").read_text(encoding="utf-8")
        )
        self.assertIn("FDroid", prebuilt)
        for raw in apks_txt.splitlines():
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            f = line.split()
            if f[0] == "FDroid":
                self.assertEqual(prebuilt["FDroid"]["package"], f[1])
                self.assertEqual(prebuilt["FDroid"]["versionCode"], int(f[2]))

    def test_cc_by_sa_rams_keyboard_scoped_to_module_dir(self) -> None:
        (self.root / "vendor/vibeos/.git").mkdir(parents=True)
        (self.root / "vendor/vibeos/apps/Keyboard/assets/dict").mkdir(parents=True)
        notice_txt = (
            b"RamsKeyboard Offline Dictionaries (assets/dict/en.txt, assets/dict/el.txt)\n"
            b"License: Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)\n"
        )
        (self.root / "vendor/vibeos/apps/Keyboard/assets/dict/NOTICE.txt").write_bytes(notice_txt)

        notice_xml = b"""<?xml version="1.0" encoding="utf-8"?>
<licenses>
  <file-name contentId="ccbysa1" lib="vibeos_rams_keyboard_dict_license">/product/app/RamsKeyboard/RamsKeyboard.apk</file-name>
  <file-content contentId="ccbysa1">Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)</file-content>
</licenses>
"""
        out_prod = self.root / "out/target/product/macan"
        lic_dir = out_prod / "gen/META/lic_intermediates/out/target/product/macan"
        lic_dir.mkdir(parents=True)
        # Mirror a real product.img.meta_lic -> obj/METAAPPS/.../RamsKeyboard.meta_lic edge.
        kb_ml = out_prod / "obj/METAAPPS/RamsKeyboard_intermediates/RamsKeyboard.meta_lic"
        kb_ml.parent.mkdir(parents=True)
        kb_ml.write_text(
            'module_name: "RamsKeyboard"\n'
            'projects: "vendor/vibeos"\n'
            'license_kinds: "SPDX-license-identifier-Apache-2.0"\n'
            'license_kinds: "SPDX-license-identifier-CC-BY-SA-4.0"\n'
            'license_texts: "vendor/vibeos/apps/Keyboard/assets/dict/NOTICE.txt"\n',
            encoding="utf-8",
        )
        (lic_dir / "product.img.meta_lic").write_text(
            'deps: { file: "out/target/product/macan/obj/METAAPPS/RamsKeyboard_intermediates/RamsKeyboard.meta_lic" }\n',
            encoding="utf-8",
        )
        (out_prod / "module-info.json").write_text(
            json.dumps(
                {
                    "RamsKeyboard": {
                        "path": ["vendor/vibeos/apps/Keyboard"],
                        "installed": ["out/target/product/macan/product/app/RamsKeyboard/RamsKeyboard.apk"],
                    }
                }
            ),
            encoding="utf-8",
        )

        meta_trees, global_md5, apex_md5 = sb.scan_meta_lic_graph(out_prod, self.root)
        self.assertIn("vendor/vibeos/apps/Keyboard", meta_trees)
        self.assertNotIn("vendor/vibeos", meta_trees)

        inst_map = sb.load_installed_to_source_map(out_prod / "module-info.json")
        trees = sb.derive_copyleft_trees(
            {"PRODUCT/etc/NOTICE.xml.gz": notice_xml},
            inst_map,
            self.root,
            {},
            meta_lic_trees=meta_trees,
            license_md5_map=global_md5,
            apex_md5_maps=apex_md5,
        )
        self.assertEqual(sorted(trees), ["vendor/vibeos/apps/Keyboard"])

    def test_vibeos_browser_exempt_from_trees_when_in_notice_and_meta_lic(self) -> None:
        notice_xml = (
            b'<?xml version="1.0" encoding="utf-8"?><licenses>'
            b'<file-name contentId="b1" lib="VibeOSBrowser">/product/app/VibeOSBrowser/VibeOSBrowser.apk</file-name>'
            b'<file-content id="b1"><![CDATA[VibeOS Browser includes FFmpeg (LGPL-2.1) and Chromium (BSD-3-Clause). '
            b'Full credits at chrome://credits.]]></file-content>'
            b"</licenses>"
        )
        trees = sb.derive_copyleft_trees(
            {"PRODUCT/etc/NOTICE.xml.gz": notice_xml},
            {"/product/app/VibeOSBrowser/VibeOSBrowser.apk": {"vendor/vibeos-browser"}},
            self.root,
            {},
            meta_lic_trees={"vendor/vibeos-browser": {"VibeOSBrowser"}},
        )
        self.assertEqual(trees, {})

    def test_release_metadata_scripts_and_gpl_sources(self) -> None:
        gpl_sources = sb.parse_gpl_sources(
            (RELEASE_TOOLS / "gpl-sources.txt").read_text(encoding="utf-8")
        )
        self.assertIn("vendor/vibeos/apps/Keyboard", gpl_sources)
        self.assertIn("CC-BY-SA-4.0", gpl_sources["vendor/vibeos/apps/Keyboard"])

        bundle_sh = (RELEASE_TOOLS / "source-bundle.sh").read_text(encoding="utf-8")
        self.assertIn("OpenEUICC, StavFido2, and zxing-android-embedded", bundle_sh)

        fetch_sh = (RELEASE_TOOLS / "fetch-browser-source.sh").read_text(encoding="utf-8")
        self.assertIn("VibeOSBrowser repo commit:", fetch_sh)
        self.assertNotIn("Unmodified upstream Blink", fetch_sh)
        self.assertIn("plus any diffs in browser/patches/", fetch_sh)


if __name__ == "__main__":
    unittest.main()
