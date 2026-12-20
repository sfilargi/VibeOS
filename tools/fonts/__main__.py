# SPDX-License-Identifier: Apache-2.0
"""fonts: pinned system font prebuilts (vendor/vibeos/prebuilts/fonts.txt).

    python3 -m fonts fetch   download the pinned archive into the cache if missing,
                             verify archive and every extracted font + licence sha256
                             against prebuilts/fonts.txt, and stage them with an
                             Android.bp in vendor/vibeos-fonts/ (outside git: no
                             binaries in git).
    python3 -m fonts verify  verify that vendor/vibeos-fonts/ matches prebuilts/fonts.txt.

Besides the downloaded archive, fonts.txt can pin one local font family that cannot be
downloaded (the owner's licensed Verdana, 2026-12-19): `local` names the family, the
directory under $HOME holding the files, and the Soong licence kind; each `lfont` pins one
file. fetch copies them from that directory after checking every sha256, and fails if a file
is missing or different.
"""

from __future__ import annotations

import hashlib
import os
import re
import shutil
import sys
import tempfile
import urllib.request
import zipfile

SRC = os.environ.get("VIBEOS_SRC", "/src")
LOCK = os.path.join(SRC, "vendor", "vibeos", "prebuilts", "fonts.txt")
CACHE = os.path.join(os.environ.get("HOME", "/home/builder"), "fonts")
STAGE = os.path.join(SRC, "vendor", "vibeos-fonts")

SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
VALID_WEIGHTS = frozenset({100, 200, 300, 400, 500, 600, 700, 800, 900})
VALID_STYLES = frozenset({"normal", "italic"})
FAMILY_RE = re.compile(r"^[a-z0-9][a-z0-9._-]*$")
# Soong licence kinds (build/soong/licenses/Android.bp), e.g. legacy_by_exception_only.
LICENSE_KIND_RE = re.compile(r"^(legacy_[a-z_]+|SPDX-license-identifier-[A-Za-z0-9.+-]+)$")


def parse(text: str) -> dict:
    """Parse prebuilts/fonts.txt into {'archive': ..., 'license': ..., 'fonts': [...]}."""
    archive = None
    lic = None
    fonts: list[dict] = []
    local = None
    local_fonts: list[dict] = []
    seen_dest: set[str] = set()
    seen_style: set[tuple[int, str]] = set()
    seen_local_style: set[tuple[int, str]] = set()

    for lineno, raw in enumerate(text.splitlines(), 1):
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        f = line.split()
        kind = f[0]
        if kind == "archive":
            if len(f) != 4 or not SHA256_RE.match(f[2]) or not f[3].startswith("https://"):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid archive entry {line!r}")
            if archive is not None:
                raise SystemExit(f"fonts: fonts.txt:{lineno}: duplicate archive entry")
            archive = {"file": f[1], "sha256": f[2], "url": f[3]}
        elif kind == "license":
            if len(f) != 5 or not SHA256_RE.match(f[4]):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid license entry {line!r}")
            if lic is not None:
                raise SystemExit(f"fonts: fonts.txt:{lineno}: duplicate license entry")
            lic = {"spdx": f[1], "member": f[2], "file": f[3], "sha256": f[4]}
        elif kind == "font":
            if len(f) != 6 or not f[1].isdigit() or not SHA256_RE.match(f[5]):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid font entry {line!r}")
            weight = int(f[1])
            style = f[2]
            if weight not in VALID_WEIGHTS or style not in VALID_STYLES:
                raise SystemExit(
                    f"fonts: fonts.txt:{lineno}: invalid weight/style {weight}/{style}"
                )
            dest = f[4]
            if "/" in dest or "\\" in dest or not dest.endswith(".ttf"):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid font filename {dest!r}")
            if dest in seen_dest:
                raise SystemExit(f"fonts: fonts.txt:{lineno}: duplicate font filename {dest!r}")
            if (weight, style) in seen_style:
                raise SystemExit(
                    f"fonts: fonts.txt:{lineno}: duplicate weight/style {weight}/{style}"
                )
            seen_dest.add(dest)
            seen_style.add((weight, style))
            fonts.append(
                {
                    "weight": weight,
                    "style": style,
                    "member": f[3],
                    "file": dest,
                    "sha256": f[5],
                }
            )
        elif kind == "local":
            if len(f) != 4 or not FAMILY_RE.match(f[1]) or not FAMILY_RE.match(f[2]) \
                    or not LICENSE_KIND_RE.match(f[3]):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid local entry {line!r}")
            if local is not None:
                raise SystemExit(f"fonts: fonts.txt:{lineno}: duplicate local entry")
            local = {"family": f[1], "dir": f[2], "license_kind": f[3]}
        elif kind == "lfont":
            if len(f) != 5 or not f[1].isdigit() or not SHA256_RE.match(f[4]):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid lfont entry {line!r}")
            weight = int(f[1])
            style = f[2]
            dest = f[3]
            if weight not in VALID_WEIGHTS or style not in VALID_STYLES:
                raise SystemExit(
                    f"fonts: fonts.txt:{lineno}: invalid weight/style {weight}/{style}"
                )
            if "/" in dest or "\\" in dest or not dest.endswith(".ttf"):
                raise SystemExit(f"fonts: fonts.txt:{lineno}: invalid font filename {dest!r}")
            if dest in seen_dest:
                raise SystemExit(f"fonts: fonts.txt:{lineno}: duplicate font filename {dest!r}")
            if (weight, style) in seen_local_style:
                raise SystemExit(
                    f"fonts: fonts.txt:{lineno}: duplicate local weight/style {weight}/{style}"
                )
            seen_dest.add(dest)
            seen_local_style.add((weight, style))
            local_fonts.append({"weight": weight, "style": style, "file": dest, "sha256": f[4]})
        else:
            raise SystemExit(f"fonts: fonts.txt:{lineno}: unknown directive {kind!r}")

    if archive is None or lic is None or not fonts:
        raise SystemExit("fonts: fonts.txt must declare archive, license, and at least one font")
    if (local is None) != (not local_fonts):
        raise SystemExit("fonts: fonts.txt: `local` and `lfont` entries go together")
    if local is not None:
        local["fonts"] = local_fonts
    return {"archive": archive, "license": lic, "fonts": fonts, "local": local}


def _sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _download(url: str, dest: str) -> None:
    tmp = dest + ".part"
    req = urllib.request.Request(url, headers={"User-Agent": "VibeOS-vos-fonts/1.0"})
    with urllib.request.urlopen(req, timeout=180) as r, open(tmp, "wb") as f:
        shutil.copyfileobj(r, f)
    os.replace(tmp, dest)


def render_android_bp(spec: dict) -> str:
    """Generate vendor/vibeos-fonts/Android.bp: Inter to /product/fonts/, the local family to /system/fonts/."""
    lic = spec["license"]
    lines = [
        "// Generated by `vos fonts fetch` from vendor/vibeos/prebuilts/fonts.txt. Do not edit.",
        "",
        "package {",
        '    default_applicable_licenses: ["vibeos_fonts_inter_license"],',
        "}",
        "",
        "license {",
        '    name: "vibeos_fonts_inter_license",',
        '    visibility: [":__subpackages__"],',
        "    license_kinds: [",
        f'        "SPDX-license-identifier-{lic["spdx"]}",',
        "    ],",
        "    license_text: [",
        f'        "{lic["file"]}",',
        "    ],",
        "}",
        "",
    ]
    for e in spec["fonts"]:
        lines.extend(
            [
                "prebuilt_font {",
                f'    name: "{e["file"]}",',
                f'    src: "{e["file"]}",',
                "    product_specific: true,",
                "}",
                "",
            ]
        )
    local = spec.get("local")
    if local is not None:
        lic_name = f'vibeos_fonts_{local["family"]}_license'
        lines.extend(
            [
                "license {",
                f'    name: "{lic_name}",',
                '    visibility: [":__subpackages__"],',
                "    license_kinds: [",
                f'        "{local["license_kind"]}",',
                "    ],",
                "}",
                "",
            ]
        )
        for e in local["fonts"]:
            lines.extend(
                [
                    "prebuilt_font {",
                    f'    name: "{e["file"]}",',
                    f'    src: "{e["file"]}",',
                    f'    licenses: ["{lic_name}"],',
                    # System fonts (/system/fonts): see vendor/vibeos/ui/fonts/Android.bp VibeOSVerdana.
                    "}",
                    "",
                ]
            )
    return "\n".join(lines)


def fetch(lock_path: str = LOCK, cache_dir: str = CACHE, stage_dir: str = STAGE) -> bool:
    with open(lock_path, encoding="utf-8") as f:
        spec = parse(f.read())

    archive = spec["archive"]
    lic = spec["license"]
    os.makedirs(cache_dir, exist_ok=True)
    archive_path = os.path.join(cache_dir, archive["file"])

    if not os.path.exists(archive_path) or _sha256_file(archive_path) != archive["sha256"]:
        print(f"fonts: downloading {archive['file']} from {archive['url']}")
        _download(archive["url"], archive_path)

    got_archive = _sha256_file(archive_path)
    if got_archive != archive["sha256"]:
        print(f"fonts: {archive['file']} is {got_archive}, fonts.txt says {archive['sha256']}")
        return False
    print(f"fonts: {archive['file']} sha256 as pinned")

    extracted: dict[str, bytes] = {}
    with zipfile.ZipFile(archive_path) as zf:
        try:
            lic_bytes = zf.read(lic["member"])
        except KeyError:
            print(f"fonts: missing {lic['member']} in {archive['file']}")
            return False
        got_lic = _sha256_bytes(lic_bytes)
        if got_lic != lic["sha256"]:
            print(f"fonts: {lic['member']} is {got_lic}, fonts.txt says {lic['sha256']}")
            return False
        extracted[lic["file"]] = lic_bytes

        for e in spec["fonts"]:
            try:
                data = zf.read(e["member"])
            except KeyError:
                print(f"fonts: missing {e['member']} in {archive['file']}")
                return False
            got = _sha256_bytes(data)
            if got != e["sha256"]:
                print(f"fonts: {e['member']} is {got}, fonts.txt says {e['sha256']}")
                return False
            extracted[e["file"]] = data

    local = spec.get("local")
    if local is not None:
        src_dir = os.path.join(os.environ.get("HOME", "/home/builder"), local["dir"])
        for e in local["fonts"]:
            path = os.path.join(src_dir, e["file"])
            if not os.path.isfile(path):
                print(f"fonts: missing {path} (local {local['family']} fonts)")
                return False
            with open(path, "rb") as fh:
                data = fh.read()
            got = _sha256_bytes(data)
            if got != e["sha256"]:
                print(f"fonts: {path} is {got}, fonts.txt says {e['sha256']}")
                return False
            extracted[e["file"]] = data
        print(f"fonts: {len(local['fonts'])} local {local['family']} fonts sha256 as pinned")

    # Atomically populate stage_dir via a sibling temporary directory.
    parent = os.path.dirname(os.path.abspath(stage_dir))
    os.makedirs(parent, exist_ok=True)
    tmp_dir = tempfile.mkdtemp(prefix=".vibeos-fonts.", dir=parent)
    try:
        for fname, data in extracted.items():
            with open(os.path.join(tmp_dir, fname), "wb") as out:
                out.write(data)
        with open(os.path.join(tmp_dir, "Android.bp"), "w", encoding="utf-8") as out:
            out.write(render_android_bp(spec))
        os.chmod(tmp_dir, 0o755)
        if os.path.isdir(stage_dir):
            shutil.rmtree(stage_dir)
        os.replace(tmp_dir, stage_dir)
    except Exception:
        shutil.rmtree(tmp_dir, ignore_errors=True)
        raise

    print(
        f"fonts: {len(spec['fonts'])} static fonts + {lic['file']} staged in "
        f"{os.path.relpath(stage_dir, SRC)}"
    )
    return True


def verify(lock_path: str = LOCK, stage_dir: str = STAGE) -> bool:
    with open(lock_path, encoding="utf-8") as f:
        spec = parse(f.read())

    ok = True
    checks = [(spec["license"]["file"], spec["license"]["sha256"])] + [
        (e["file"], e["sha256"]) for e in spec["fonts"]
    ]
    if spec.get("local") is not None:
        checks += [(e["file"], e["sha256"]) for e in spec["local"]["fonts"]]
    for fname, expected in checks:
        path = os.path.join(stage_dir, fname)
        if not os.path.isfile(path):
            print(f"fonts: missing staged file {path}")
            ok = False
            continue
        got = _sha256_file(path)
        if got != expected:
            print(f"fonts: {fname} is {got}, expected {expected}")
            ok = False
    bp_path = os.path.join(stage_dir, "Android.bp")
    if not os.path.isfile(bp_path):
        print(f"fonts: missing {bp_path}")
        ok = False
    else:
        with open(bp_path, encoding="utf-8") as f:
            bp_text = f.read()
        if bp_text != render_android_bp(spec):
            print(f"fonts: {bp_path} is out of date; re-run `vos fonts fetch`")
            ok = False
    if ok:
        print(f"fonts: all {len(spec['fonts'])} staged fonts and {spec['license']['file']} match pins")
    return ok


def main(argv: list[str] | None = None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    steps = {"fetch": fetch, "verify": verify}
    if len(argv) != 1 or argv[0] not in steps:
        print(__doc__)
        return 2
    return 0 if steps[argv[0]]() else 1


if __name__ == "__main__":
    sys.exit(main())
