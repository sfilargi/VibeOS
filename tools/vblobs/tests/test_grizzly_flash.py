# SPDX-License-Identifier: Apache-2.0
"""Host tests for devices/grizzly/fastboot-lib.sh and devices/grizzly/flash-stock.sh.

Runs flash-stock.sh against a fake `vos` script in a temporary directory (never
touches a real phone or the 15.5 GB factory archive) and verifies:
- exact fastboot command sequence in dry-run and non-dry-run modes,
- outer factory zip SHA-256 verification before any fastboot call,
- mandatory VIBEOS_SERIAL, product=grizzly, unlocked=yes, fastboot >= 33.0.1,
- anti-rollback refusal for older target bootloader or baseband,
- no --disable-verity/--disable-verification, no bootloader lock, no *.ec.bin flash.
"""

import hashlib
import json
import os
import pathlib
import stat
import subprocess
import tempfile
import textwrap
import unittest
import zipfile

VDIR = pathlib.Path(__file__).resolve().parents[3]
FLASH_STOCK_SH = VDIR / "devices" / "grizzly" / "flash-stock.sh"
FLASH_VIBEOS_SH = VDIR / "devices" / "grizzly" / "flash-vibeos.sh"
FASTBOOT_LIB_SH = VDIR / "devices" / "grizzly" / "fastboot-lib.sh"

SERIAL = "68180DLKX000VX"
FACTORY_SUBDIR = "grizzly-cp4a.261205.008.b2"
FACTORY_ZIP = "grizzly-cp4a.261205.008.b2-factory-9702efe9.zip"
BOOTLOADER_IMG = "bootloader-grizzly-spacecraft-17.4-16778810.img"
RADIO_IMG = "radio-grizzly-a900a-qpr_261007-261007-m-16537144.img"
IMAGE_ZIP = "image-grizzly-cp4a.261205.008.b2.zip"


def _make_fake_vos(
    path: pathlib.Path,
    log_path: pathlib.Path,
    *,
    serial: str = SERIAL,
    fastboot_version: str = "fastboot version 37.0.1-2026121400",
    vars_map: dict[str, str] | None = None,
    forbid_mutations: bool = True,
) -> None:
    """Write a fake `vos` executable that handles `shell` and `fastboot`."""
    getvars = {
        "is-userspace": "no",
        "product": "grizzly",
        "unlocked": "yes",
        "version-bootloader": "spacecraft-17.4-16262255",
        "version-baseband": "a900a-MP_260716-260716-M-15880348",
    }
    if vars_map:
        getvars.update(vars_map)

    case_arms = "\n".join(
        f'          {k}) printf "%s: %s\\nFinished. Total time: 0.001s\\n" "$var" {v!r} >&2 ;;'
        for k, v in getvars.items()
    )
    mut_behavior = (
        'echo "ERROR: mutating fastboot command called in dry-run: $*" >&2; exit 99'
        if forbid_mutations
        else 'exit 0'
    )

    script = textwrap.dedent(f"""\
        #!/usr/bin/env bash
        set -euo pipefail
        printf '%s\\n' "$*" >> {str(log_path)!r}
        cmd="${{1:-}}"; shift || true
        case "$cmd" in
          shell)
            exec "$@"
            ;;
          fastboot)
            case "${{1:-}}" in
              --version)
                printf '%s\\nInstalled as /src/out/host/linux-x86/bin/fastboot\\n' {fastboot_version!r}
                exit 0
                ;;
              devices)
                printf '%s\\tfastboot\\nOTHERDEV999\\tfastboot\\n' {serial!r}
                exit 0
                ;;
              -s)
                got_serial="${{2:-}}"
                if [ "$got_serial" != {serial!r} ]; then
                  echo "unexpected serial: $got_serial" >&2
                  exit 98
                fi
                shift 2
                sub="${{1:-}}"
                if [ "$sub" = "getvar" ]; then
                  var="${{2:-}}"
                  case "$var" in
        {case_arms}
                    *)
                      printf 'getvar:%s FAILED (remote: unknown variable)\\n' "$var" >&2
                      exit 1
                      ;;
                  esac
                  exit 0
                fi
                {mut_behavior}
                ;;
              *)
                echo "fastboot called without -s serial: $*" >&2
                exit 97
                ;;
            esac
            ;;
          *)
            echo "unexpected vos subcommand: $cmd $*" >&2
            exit 96
            ;;
        esac
    """)
    path.write_text(script, encoding="utf-8")
    path.chmod(path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def _make_synthetic_factory_zip(stock_dir: pathlib.Path) -> tuple[pathlib.Path, str]:
    """Create a tiny synthetic factory zip mirroring Google's layout."""
    zip_path = stock_dir / FACTORY_ZIP
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_STORED) as z:
        z.writestr(f"{FACTORY_SUBDIR}/{BOOTLOADER_IMG}", b"fake-bootloader-image")
        z.writestr(f"{FACTORY_SUBDIR}/{RADIO_IMG}", b"fake-radio-image")
        z.writestr(f"{FACTORY_SUBDIR}/{IMAGE_ZIP}", b"fake-inner-image-zip")
        z.writestr(f"{FACTORY_SUBDIR}/gb00.ec.bin", b"fake-gsc-gb00")
        z.writestr(f"{FACTORY_SUBDIR}/pi01.ec.bin", b"fake-gsc-pi01")
        z.writestr(f"{FACTORY_SUBDIR}/flash-all.sh", b"#!/bin/sh\nexit 1\n")
        z.writestr(f"{FACTORY_SUBDIR}/flash-base.sh", b"#!/bin/sh\nexit 1\n")
    digest = hashlib.sha256(zip_path.read_bytes()).hexdigest()
    return zip_path, digest


class TestGrizzlyFlash(unittest.TestCase):
    def _run_flash(
        self,
        tmp: pathlib.Path,
        *,
        dry_run: str = "1",
        serial: str | None = SERIAL,
        vars_map: dict[str, str] | None = None,
        fastboot_version: str = "fastboot version 37.0.1-2026121400",
        stock_json_sha: str | None = "MATCH",
        write_stock_json: bool = True,
        forbid_mutations: bool = True,
    ) -> tuple[subprocess.CompletedProcess[str], list[str], pathlib.Path]:
        stock_dir = tmp / "stock" / "grizzly-CP4A.261205.008.B2"
        stock_dir.mkdir(parents=True)
        _, actual_sha = _make_synthetic_factory_zip(stock_dir)

        stock_json = tmp / "stock.json"
        if write_stock_json:
            pinned = actual_sha if stock_json_sha == "MATCH" else stock_json_sha
            stock_json.write_text(
                json.dumps({"file": FACTORY_ZIP, "build": "CP4A.261205.008.B2", "sha256": pinned}),
                encoding="utf-8",
            )

        log_path = tmp / "vos.log"
        fake_vos = tmp / "vos"
        _make_fake_vos(
            fake_vos,
            log_path,
            serial=SERIAL,
            fastboot_version=fastboot_version,
            vars_map=vars_map,
            forbid_mutations=forbid_mutations,
        )

        env = os.environ.copy()
        env.update({
            "V": str(fake_vos),
            "STOCK": str(stock_dir),
            "FACTORY_DIR": str(stock_dir / "factory"),
            "STOCK_JSON": str(stock_json),
            "FLASH_DRY_RUN": dry_run,
            "FASTBOOT_WAIT_TRIES": "2",
            "FASTBOOT_WAIT_SLEEP": "0",
            "REBOOT_SLEEP": "0",
        })
        if serial is None:
            env.pop("VIBEOS_SERIAL", None)
        else:
            env["VIBEOS_SERIAL"] = serial

        res = subprocess.run(
            ["bash", str(FLASH_STOCK_SH)],
            env=env,
            capture_output=True,
            text=True,
        )
        calls = log_path.read_text(encoding="utf-8").splitlines() if log_path.exists() else []
        return res, calls, stock_dir

    def test_dry_run_command_sequence_and_safety(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls, stock_dir = self._run_flash(tmp, dry_run="1", forbid_mutations=True)
            self.assertEqual(res.returncode, 0, msg=f"stdout:\n{res.stdout}\nstderr:\n{res.stderr}")

            # Both phone and target bootloader/baseband versions are printed.
            self.assertIn("version-bootloader: phone=spacecraft-17.4-16262255 target=spacecraft-17.4-16778810", res.stdout)
            self.assertIn("version-baseband:   phone=a900a-MP_260716-260716-M-15880348 target=a900a-QPR_261007-261007-M-16537144", res.stdout)
            self.assertIn("anti-rollback ok: bootloader 16262255 -> 16778810, baseband 15880348 -> 16537144", res.stdout)

            # Extract printed [dry-run] fastboot lines and check exact sequence.
            fb_lines = [
                line for line in res.stdout.splitlines()
                if line.startswith("[dry-run] ") and " fastboot " in line
            ]
            factory_dir = str(stock_dir / "factory")
            fake_vos = str(tmp / "vos")
            expected_fb = [
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash bootloader {factory_dir}/{BOOTLOADER_IMG}",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} reboot-bootloader",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash radio {factory_dir}/{RADIO_IMG}",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} reboot-bootloader",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} -w update {factory_dir}/{IMAGE_ZIP}",
            ]
            self.assertEqual(fb_lines, expected_fb)

            # Verify no forbidden flags, no bootloader lock, no *.ec.bin flashing.
            for forbidden in ("--disable-verity", "--disable-verification", "flashing lock", "gb00.ec.bin", "pi01.ec.bin"):
                self.assertNotIn(forbidden, res.stdout)

            # Outer zip sha256sum must happen BEFORE any fastboot invocation.
            sha_idx = next(i for i, c in enumerate(calls) if c.startswith("shell sha256sum "))
            first_fb_idx = next(i for i, c in enumerate(calls) if c.startswith("fastboot "))
            self.assertLess(sha_idx, first_fb_idx)

            # Dry-run must NOT have extracted files on disk.
            self.assertFalse((stock_dir / "factory").exists())

    def test_non_dry_run_stages_only_three_files_and_flashes_in_order(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls, stock_dir = self._run_flash(tmp, dry_run="0", forbid_mutations=False)
            self.assertEqual(res.returncode, 0, msg=f"stdout:\n{res.stdout}\nstderr:\n{res.stderr}")

            factory_dir = stock_dir / "factory"
            staged = sorted(p.name for p in factory_dir.iterdir())
            self.assertEqual(staged, sorted([BOOTLOADER_IMG, RADIO_IMG, IMAGE_ZIP]))

            mutating_fb = [
                c for c in calls
                if c.startswith(f"fastboot -s {SERIAL} ")
                and not c.startswith(f"fastboot -s {SERIAL} getvar ")
            ]
            expected = [
                f"fastboot -s {SERIAL} flash bootloader {factory_dir}/{BOOTLOADER_IMG}",
                f"fastboot -s {SERIAL} reboot-bootloader",
                f"fastboot -s {SERIAL} flash radio {factory_dir}/{RADIO_IMG}",
                f"fastboot -s {SERIAL} reboot-bootloader",
                f"fastboot -s {SERIAL} -w update {factory_dir}/{IMAGE_ZIP}",
            ]
            self.assertEqual(mutating_fb, expected)

    def test_anti_rollback_refuses_older_bootloader(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls, _ = self._run_flash(
                tmp,
                dry_run="1",
                vars_map={
                    "version-bootloader": "spacecraft-17.4-16778811",
                    "version-baseband": "a900a-QPR_261007-261007-M-16537144",
                },
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("version-bootloader: phone=spacecraft-17.4-16778811 target=spacecraft-17.4-16778810", res.stdout)
            self.assertIn("version-baseband:   phone=a900a-QPR_261007-261007-M-16537144 target=a900a-QPR_261007-261007-M-16537144", res.stdout)
            self.assertIn("anti-rollback refusal: target bootloader", res.stderr)
            self.assertNotIn("[dry-run]", res.stdout)
            self.assertFalse(any("unzip" in c for c in calls))

    def test_anti_rollback_refuses_older_baseband(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls, _ = self._run_flash(
                tmp,
                dry_run="1",
                vars_map={
                    "version-bootloader": "spacecraft-17.4-16778810",
                    "version-baseband": "a900a-QPR_261201-261201-M-16537145",
                },
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("version-bootloader: phone=spacecraft-17.4-16778810", res.stdout)
            self.assertIn("version-baseband:   phone=a900a-QPR_261201-261201-M-16537145", res.stdout)
            self.assertIn("anti-rollback refusal: target baseband", res.stderr)
            self.assertNotIn("[dry-run]", res.stdout)
            self.assertFalse(any("unzip" in c for c in calls))

    def test_anti_rollback_allows_equal_versions(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, _, _ = self._run_flash(
                tmp,
                dry_run="1",
                vars_map={
                    "version-bootloader": "spacecraft-17.4-16778810",
                    "version-baseband": "a900a-QPR_261007-261007-M-16537144",
                },
            )
            self.assertEqual(res.returncode, 0, msg=res.stderr)
            self.assertIn("anti-rollback ok: bootloader 16778810 -> 16778810, baseband 16537144 -> 16537144", res.stdout)

    def test_anti_rollback_refuses_unparseable_version(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, _, _ = self._run_flash(
                tmp,
                dry_run="1",
                vars_map={"version-bootloader": "spacecraft-unknown"},
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("cannot parse numeric build id", res.stderr)
            self.assertNotIn("[dry-run]", res.stdout)

    def test_requires_vibeos_serial(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            for serial in (None, ""):
                res, calls, _ = self._run_flash(tmp / f"s_{serial}", serial=serial)
                self.assertNotEqual(res.returncode, 0)
                self.assertIn("VIBEOS_SERIAL", res.stderr)
                self.assertEqual(calls, [])

    def test_sha256_mismatch_aborts_before_touching_phone(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls, _ = self._run_flash(tmp, stock_json_sha="0" * 64)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("SHA-256 mismatch", res.stderr)
            self.assertFalse(any(c.startswith("fastboot ") for c in calls))

    def test_fallback_sha256_when_stock_json_absent(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls, _ = self._run_flash(tmp, write_stock_json=False)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("9702efe909f31bc974478dd718427db06048cd318d2828033b6cfe34ebc2efd5", res.stderr)
            self.assertFalse(any(c.startswith("fastboot ") for c in calls))

    def test_refuses_wrong_product_and_locked_bootloader(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res_prod, _, _ = self._run_flash(tmp / "p", vars_map={"product": "macan"})
            self.assertNotEqual(res_prod.returncode, 0)
            self.assertIn("expected 'grizzly'", res_prod.stderr)
            self.assertNotIn("[dry-run]", res_prod.stdout)

            res_lock, _, _ = self._run_flash(tmp / "l", vars_map={"unlocked": "no"})
            self.assertNotEqual(res_lock.returncode, 0)
            self.assertIn("not unlocked", res_lock.stderr)
            self.assertNotIn("[dry-run]", res_lock.stdout)

    def test_fastboot_version_floor(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res_old, _, _ = self._run_flash(
                tmp / "old",
                fastboot_version="fastboot version 33.0.0-1234567",
            )
            self.assertNotEqual(res_old.returncode, 0)
            self.assertIn("fastboot too old", res_old.stderr)

            res_min, _, _ = self._run_flash(
                tmp / "min",
                fastboot_version="fastboot version 33.0.1-8253317",
            )
            self.assertEqual(res_min.returncode, 0, msg=res_min.stderr)

    def test_scripts_syntax_and_executable(self):
        for p in (FASTBOOT_LIB_SH, FLASH_STOCK_SH, FLASH_VIBEOS_SH):
            self.assertTrue(os.access(p, os.X_OK), f"{p} must be executable")
            r = subprocess.run(["bash", "-n", str(p)], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, msg=r.stderr)


def _make_fake_vos_vibeos(
    path: pathlib.Path,
    log_path: pathlib.Path,
    state_path: pathlib.Path,
    *,
    serial: str = SERIAL,
    fastboot_version: str = "fastboot version 37.0.1-2026121400",
    vars_map: dict[str, str] | None = None,
    logical_parts: list[str] | None = None,
    forbid_mutations: bool = True,
) -> None:
    """Write a fake `vos` handling `fastboot` (including `getvar all` and
    fastbootd transition) and `blobs list grizzly <kind>`."""
    getvars = {
        "product": "grizzly",
        "unlocked": "yes",
        "current-slot": "a",
        "version-bootloader": "spacecraft-17.4-16778810",
        "version-baseband": "a900a-QPR_261007-261007-M-16537144",
    }
    if vars_map:
        getvars.update(vars_map)

    if logical_parts is None:
        logical_parts = [
            "system_a", "system_dlkm_a", "system_ext_a", "product_a", "vendor_a", "vendor_dlkm_a",
            "system_a-cow", "vendor_a-cow",
        ]

    case_arms = "\n".join(
        f'          {k}) printf "%s: %s\\nFinished. Total time: 0.001s\\n" "$var" {v!r} >&2 ;;'
        for k, v in getvars.items()
    )
    all_lines = "\n".join(f'printf "(bootloader) is-logical:%s:yes\\n" {p!r} >&2' for p in logical_parts)
    mut_behavior = (
        'echo "ERROR: mutating fastboot command called in dry-run: $*" >&2; exit 99'
        if forbid_mutations
        else textwrap.dedent(f"""\
            if [ "$sub" = "reboot" ] && [ "${{2:-}}" = "fastboot" ]; then
              printf 'yes\\n' > {str(state_path)!r}
            fi
            exit 0""")
    )

    script = textwrap.dedent(f"""\
        #!/usr/bin/env bash
        set -euo pipefail
        printf '%s\\n' "$*" >> {str(log_path)!r}
        cmd="${{1:-}}"; shift || true
        case "$cmd" in
          blobs)
            # Delegate `blobs list grizzly <kind>` to real release.lists via python3.
            python3 -I -c "import sys; sys.path.insert(0, {str(VDIR / 'tools')!r}); from vblobs.__main__ import main; sys.exit(main(sys.argv[1:]))" "$@"
            ;;
          fastboot)
            case "${{1:-}}" in
              --version)
                printf '%s\\nInstalled as /src/out/host/linux-x86/bin/fastboot\\n' {fastboot_version!r}
                exit 0
                ;;
              devices)
                printf '%s\\tfastboot\\nOTHERDEV999\\tfastboot\\n' {serial!r}
                exit 0
                ;;
              -s)
                got_serial="${{2:-}}"
                if [ "$got_serial" != {serial!r} ]; then
                  echo "unexpected serial: $got_serial" >&2
                  exit 98
                fi
                shift 2
                sub="${{1:-}}"
                if [ "$sub" = "getvar" ]; then
                  var="${{2:-}}"
                  if [ "$var" = "is-userspace" ]; then
                    val=$(cat {str(state_path)!r} 2>/dev/null || echo no)
                    printf 'is-userspace: %s\\nFinished. Total time: 0.001s\\n' "$val" >&2
                    exit 0
                  fi
                  if [ "$var" = "all" ]; then
                    {all_lines}
                    exit 0
                  fi
                  case "$var" in
        {case_arms}
                    *)
                      printf 'getvar:%s FAILED (remote: unknown variable)\\n' "$var" >&2
                      exit 1
                      ;;
                  esac
                  exit 0
                fi
                {mut_behavior}
                ;;
              *)
                echo "fastboot called without -s serial: $*" >&2
                exit 97
                ;;
            esac
            ;;
          *)
            echo "unexpected vos subcommand: $cmd $*" >&2
            exit 96
            ;;
        esac
    """)
    path.write_text(script, encoding="utf-8")
    path.chmod(path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


class TestGrizzlyFlashVibeOS(unittest.TestCase):
    def _run_flash(
        self,
        tmp: pathlib.Path,
        *,
        build: str = "2026122100",
        dry_run: str = "1",
        serial: str | None = SERIAL,
        slot: str | None = None,
        vars_map: dict[str, str] | None = None,
        logical_parts: list[str] | None = None,
        create_release: bool = True,
        forbid_mutations: bool = True,
    ) -> tuple[subprocess.CompletedProcess[str], list[str]]:
        tmp.mkdir(parents=True, exist_ok=True)
        rel_root = tmp / "releases"
        if create_release:
            img_dir = rel_root / "grizzly" / build / "images"
            img_dir.mkdir(parents=True)
            (img_dir / "vbmeta.img").write_bytes(b"AVB0fake")

        log_path = tmp / "vos.log"
        state_path = tmp / "userspace.state"
        fake_vos = tmp / "vos"
        _make_fake_vos_vibeos(
            fake_vos,
            log_path,
            state_path,
            serial=SERIAL,
            vars_map=vars_map,
            logical_parts=logical_parts,
            forbid_mutations=forbid_mutations,
        )

        env = os.environ.copy()
        env.update({
            "V": str(fake_vos),
            "RELEASES_HOST": str(rel_root),
            "RELEASES_CONTAINER": "/releases",
            "FLASH_DRY_RUN": dry_run,
            "FASTBOOT_WAIT_TRIES": "2",
            "FASTBOOT_WAIT_SLEEP": "0",
        })
        if serial is None:
            env.pop("VIBEOS_SERIAL", None)
        else:
            env["VIBEOS_SERIAL"] = serial
        if slot is None:
            env.pop("SLOT", None)
        else:
            env["SLOT"] = slot

        res = subprocess.run(
            ["bash", str(FLASH_VIBEOS_SH), build],
            env=env,
            capture_output=True,
            text=True,
        )
        calls = log_path.read_text(encoding="utf-8").splitlines() if log_path.exists() else []
        return res, calls

    def test_dry_run_sequence_drop_cow_wipe_set_active_and_safety(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, _ = self._run_flash(tmp, dry_run="1", forbid_mutations=True)
            self.assertEqual(res.returncode, 0, msg=f"stdout:\n{res.stdout}\nstderr:\n{res.stderr}")

            fb_lines = [
                line for line in res.stdout.splitlines()
                if line.startswith("[dry-run] ") and " fastboot " in line
            ]
            fake_vos = str(tmp / "vos")
            img = "/releases/grizzly/2026122100/images"
            expected = [
                # Boot chain + vbmeta from the bootloader, as Google fastboot-info.txt;
                # Pixel fastbootd has no vendor_boot (failed live on 2026-12-21).
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash boot_a {img}/boot.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash init_boot_a {img}/init_boot.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vendor_boot_a {img}/vendor_boot.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vendor_kernel_boot_a {img}/vendor_kernel_boot.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash dtbo_a {img}/dtbo.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash pvmfw_a {img}/pvmfw.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vbmeta_vendor_a {img}/vbmeta_vendor.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vbmeta_system_a {img}/vbmeta_system.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vbmeta_a {img}/vbmeta.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} reboot fastboot",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} snapshot-update cancel",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} delete-logical-partition system_a-cow",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} delete-logical-partition vendor_a-cow",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash system_a {img}/system.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash system_ext_a {img}/system_ext.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash product_a {img}/product.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vendor_a {img}/vendor.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash vendor_dlkm_a {img}/vendor_dlkm.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} flash system_dlkm_a {img}/system_dlkm.img",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} -w",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} set_active a",
                f"[dry-run] {fake_vos} fastboot -s {SERIAL} reboot",
            ]
            self.assertEqual(fb_lines, expected)

            # Never disable verity/verification, never lock, never flash firmware.
            for forbidden in (
                "--disable-verity", "--disable-verification", "flashing lock",
                "flash bootloader", "flash radio", "flash abl", "flash modem", "odm",
            ):
                self.assertNotIn(forbidden, res.stdout)

    def test_non_dry_run_creates_missing_logical_partitions_on_slot_b(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res, calls = self._run_flash(
                tmp,
                dry_run="0",
                slot="b",
                logical_parts=["system_a", "vendor_a"],
                forbid_mutations=False,
            )
            self.assertEqual(res.returncode, 0, msg=f"stdout:\n{res.stdout}\nstderr:\n{res.stderr}")
            self.assertIn(f"fastboot -s {SERIAL} create-logical-partition system_b 0", calls)
            self.assertIn(f"fastboot -s {SERIAL} create-logical-partition vendor_dlkm_b 0", calls)
            self.assertIn(f"fastboot -s {SERIAL} flash system_b /releases/grizzly/2026122100/images/system.img", calls)
            self.assertIn(f"fastboot -s {SERIAL} set_active b", calls)
            self.assertIn(f"fastboot -s {SERIAL} -w", calls)
            self.assertIn(f"fastboot -s {SERIAL} reboot", calls)

    def test_requires_serial_and_release_and_checks_anti_rollback_and_min_firmware(self):
        with tempfile.TemporaryDirectory() as d:
            tmp = pathlib.Path(d)
            res_noser, calls = self._run_flash(tmp / "noser", serial=None)
            self.assertNotEqual(res_noser.returncode, 0)
            self.assertIn("VIBEOS_SERIAL", res_noser.stderr)
            self.assertEqual(calls, [])

            res_norel, _ = self._run_flash(tmp / "norel", create_release=False)
            self.assertNotEqual(res_norel.returncode, 0)
            self.assertIn("no signed release", res_norel.stderr)

            # Phone running newer bootloader than December release -> anti-rollback refusal.
            res_arb, _ = self._run_flash(
                tmp / "arb",
                vars_map={"version-bootloader": "spacecraft-17.4-16778811"},
            )
            self.assertNotEqual(res_arb.returncode, 0)
            self.assertIn("anti-rollback refusal", res_arb.stderr)
            self.assertNotIn("[dry-run]", res_arb.stdout)

            # Phone still on October firmware -> must run flash-stock.sh first.
            res_old, _ = self._run_flash(
                tmp / "old",
                vars_map={
                    "version-bootloader": "spacecraft-17.4-16262255",
                    "version-baseband": "a900a-MP_260716-260716-M-15880348",
                },
            )
            self.assertNotEqual(res_old.returncode, 0)
            self.assertIn("firmware too old", res_old.stderr)
            self.assertNotIn("[dry-run]", res_old.stdout)

            # Wrong product or locked bootloader refused.
            res_prod, _ = self._run_flash(tmp / "prod", vars_map={"product": "macan"})
            self.assertNotEqual(res_prod.returncode, 0)
            self.assertIn("expected 'grizzly'", res_prod.stderr)

            res_lock, _ = self._run_flash(tmp / "lock", vars_map={"unlocked": "no"})
            self.assertNotEqual(res_lock.returncode, 0)
            self.assertIn("not unlocked", res_lock.stderr)


if __name__ == "__main__":
    unittest.main()
