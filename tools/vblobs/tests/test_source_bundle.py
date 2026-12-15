# SPDX-License-Identifier: Apache-2.0
"""Host unit tests for release corresponding-source bundling (C-3)."""

from __future__ import annotations

import gzip
import hashlib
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


if __name__ == "__main__":
    unittest.main()
