# SPDX-License-Identifier: Apache-2.0
"""Corresponding-source bundle helpers for VibeOS releases (C-3).

Responsibilities:
  1. Rewrite repo's pinned manifest.xml so every patched project records its
     fetchable upstream base revision (before vendor/vibeos/patches/<path>/)
     and merge missing remotes/projects from vendor/vibeos/vibeos.xml
     (OpenEUICC, zxing-android-embedded).
  2. Derive every shipped AOSP GPL/LGPL source tree from the release's built
     NOTICE.xml.gz files (in target_files.zip or out/target/product/<dev>/),
     resolving installed paths via module-info.json and failing if any shipped
     copyleft module's source tree is missing or unmapped.
  3. Verify and locate corresponding source archives for shipped copyleft
     prebuilts (FDroid GPL-3.0-or-later) and VibeOSBrowser (modified Chromium
     fork + LGPL/MPL third_party sources).
"""

from __future__ import annotations

import gzip
import hashlib
import json
import os
import pathlib
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

CTRL_BYTES_RE = re.compile(rb"[\x00-\x08\x0b\x0c\x0e-\x1f]")
HEX40_RE = re.compile(r"^[0-9a-f]{40}$")

# Actual GPL/LGPL license text headings or SPDX identifiers in NOTICE.xml.gz.
COPYLEFT_TEXT_RE = re.compile(
    r"GNU\s+(?:(?:LESSER|LIBRARY)\s+)?GENERAL\s+PUBLIC\s+LICENSE|"
    r"GNU\s+(?:LESSER|LIBRARY)\s+PUBLIC\s+LICENSE|"
    r"SPDX-License-Identifier:\s*[^\n]*(?:GPL|LGPL)",
    re.IGNORECASE,
)

# Verified non-copyleft NOTICE.xml.gz `lib=` prefixes whose notice text mentions
# GPL only in unrelated boilerplate, host build-tool tables, or compatibility notes:
#   - kotlinc: Apache-2.0 Kotlin runtime; upstream NOTICE includes a GWT/Rhino blurb.
#   - prebuilts/tools: AOSP host SDK prebuilts combined NOTICE table.
#   - ICU_v_: Unicode License v3 preamble notes GPLv3 compatibility.
#   - AndroidNeuralNetworks: Apache-2.0.
#   - ANGLE_v_: BSD-3-Clause; generated external_angle_license sweeps in host
#     tools/flex-bison/{m4sugar,skeletons}/LICENSE parser-generator skeletons.
NON_COPYLEFT_LIB_PREFIXES = (
    "kotlinc",
    "prebuilts/tools",
    "ICU_v_",
    "AndroidNeuralNetworks",
    "ANGLE_v_",
)

# Fallback mapping from NOTICE `lib=` base name (or prefix) to AOSP tree path
# when module-info.json is unavailable or omits a generated/hyphenation asset.
LIB_PREFIX_TO_TREE = (
    ("LibreOffice Swedish Hyphenation Dictionary", "external/hyphenation-patterns"),
    ("Tex-hyphen", "external/hyphenation-patterns"),
    ("laboratory50", "external/hyphenation-patterns"),
)


def sha256_file(path: str | os.PathLike[str]) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_gpl_sources(text: str) -> dict[str, str]:
    """Parse tools/release/gpl-sources.txt into {tree_path: licence_note}."""
    out: dict[str, str] = {}
    for raw in text.splitlines():
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split(None, 1)
        out[parts[0]] = parts[1].strip() if len(parts) > 1 else ""
    return out


def parse_prebuilt_sources(text: str) -> dict[str, dict[str, object]]:
    """Parse tools/release/prebuilt-sources.txt keyed by module name."""
    out: dict[str, dict[str, object]] = {}
    for lineno, raw in enumerate(text.splitlines(), 1):
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        f = line.split(None, 6)
        if len(f) != 7 or not f[2].isdigit() or not re.match(r"^[0-9a-f]{64}$", f[4]):
            raise ValueError(f"prebuilt-sources.txt:{lineno}: malformed line: {line!r}")
        out[f[0]] = {
            "module": f[0],
            "package": f[1],
            "versionCode": int(f[2]),
            "src_file": f[3],
            "src_sha256": f[4],
            "src_url": f[5],
            "license": f[6],
        }
    return out


def parse_browser_lock(text: str) -> dict[str, str] | None:
    """Parse vendor/vibeos/prebuilts/browser.txt."""
    rows = []
    for raw in text.splitlines():
        line = raw.split("#", 1)[0].strip()
        if line:
            rows.append(line.split())
    if not rows:
        return None
    if len(rows) > 1 or len(rows[0]) != 5:
        raise ValueError("malformed prebuilts/browser.txt")
    r = rows[0]
    return {
        "versionName": r[0],
        "versionCode": r[1],
        "dev1_path": r[2],
        "sha256": r[3],
        "signer": r[4],
    }


def browser_source_filename(version_name: str, apk_sha256: str) -> str:
    return f"source-{version_name}-{apk_sha256[:12]}.tar.gz"


def list_patched_projects(patches_dir: pathlib.Path) -> set[str]:
    """Return every project relative path that has *.patch files under patches_dir."""
    patched: set[str] = set()
    if not patches_dir.is_dir():
        return patched
    for p in patches_dir.rglob("*.patch"):
        patched.add(str(p.parent.relative_to(patches_dir)))
    return patched


def _git_output(repo: pathlib.Path, *args: str) -> str | None:
    r = subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        text=True,
    )
    if r.returncode != 0:
        return None
    return r.stdout.strip()


def _is_ancestor(repo: pathlib.Path, rev: str, head: str = "HEAD") -> bool:
    r = subprocess.run(
        ["git", "-C", str(repo), "merge-base", "--is-ancestor", rev, head],
        capture_output=True,
    )
    return r.returncode == 0


def resolve_upstream_revision(
    src_root: pathlib.Path,
    project_path: str,
    vibeos_pinned_rev: str | None = None,
) -> str:
    """Resolve the fetchable upstream base commit of project_path before VibeOS patches."""
    repo = src_root / project_path
    if not repo.is_dir():
        raise RuntimeError(f"manifest: missing git checkout {project_path}")

    # 1. Explicit 40-hex upstream revision pinned in vendor/vibeos/vibeos.xml.
    if vibeos_pinned_rev and HEX40_RE.match(vibeos_pinned_rev):
        if _is_ancestor(repo, vibeos_pinned_rev, "HEAD"):
            return vibeos_pinned_rev

    # 2. Standard repo/AOSP tracking refs pointing at upstream before patches.
    for ref in (
        "refs/remotes/m/main",
        "refs/remotes/aosp/android17-qpr2-release",
        "refs/remotes/origin/master",
        "refs/remotes/origin/main",
    ):
        sha = _git_output(repo, "rev-parse", "--verify", "--quiet", ref)
        if sha and HEX40_RE.match(sha) and _is_ancestor(repo, sha, "HEAD"):
            return sha

    raise RuntimeError(
        f"manifest: cannot determine fetchable upstream revision for patched project {project_path}"
    )


def fix_manifest(
    manifest_xml_bytes: bytes,
    vibeos_xml_bytes: bytes,
    src_root: pathlib.Path,
    patches_dir: pathlib.Path,
) -> bytes:
    """Merge missing remotes/projects from vibeos.xml and rewrite patched revisions to upstream."""
    m_root = ET.fromstring(manifest_xml_bytes)
    v_root = ET.fromstring(vibeos_xml_bytes)

    existing_remotes = {el.attrib.get("name") for el in m_root.findall("remote")}
    first_project_idx = next(
        (i for i, el in enumerate(m_root) if el.tag == "project"),
        len(m_root),
    )
    inserted_remotes = 0
    for rem in v_root.findall("remote"):
        rname = rem.attrib.get("name")
        if rname and rname not in existing_remotes:
            m_root.insert(first_project_idx + inserted_remotes, rem)
            existing_remotes.add(rname)
            inserted_remotes += 1

    vibeos_pinned: dict[str, str] = {}
    existing_projects = {
        el.attrib.get("path") or el.attrib.get("name"): el
        for el in m_root.findall("project")
    }
    for proj in v_root.findall("project"):
        ppath = proj.attrib.get("path") or proj.attrib.get("name")
        if not ppath:
            continue
        if proj.attrib.get("revision"):
            vibeos_pinned[ppath] = proj.attrib["revision"]
        if ppath not in existing_projects:
            m_root.append(proj)
            existing_projects[ppath] = proj

    patched_projects = list_patched_projects(patches_dir)

    for ppath, el in sorted(existing_projects.items()):
        if not ppath or ppath == "vendor/vibeos":
            continue
        if ppath in patched_projects:
            upstream_rev = resolve_upstream_revision(
                src_root, ppath, vibeos_pinned.get(ppath)
            )
            el.attrib["revision"] = upstream_rev

    ET.indent(m_root, space="  ")
    return b'<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(m_root, encoding="utf-8") + b"\n"


def _is_non_copyleft_lib(lib_name: str) -> bool:
    return any(lib_name.startswith(pfx) for pfx in NON_COPYLEFT_LIB_PREFIXES)


def _find_git_project(src_root: pathlib.Path, rel_dir: str) -> str:
    p = (src_root / rel_dir).resolve()
    root_resolved = src_root.resolve()
    while p != root_resolved and p != p.parent:
        if (p / ".git").exists():
            return str(p.relative_to(root_resolved))
        p = p.parent
    return rel_dir


def load_installed_to_source_map(module_info_path: pathlib.Path) -> dict[str, set[str]]:
    """Return {/system/...: {source_dir, ...}} from out/target/product/<dev>/module-info.json."""
    if not module_info_path.is_file():
        return {}
    data = json.loads(module_info_path.read_text(encoding="utf-8"))
    inst_map: dict[str, set[str]] = {}
    for info in data.values():
        paths = info.get("path") or []
        if not paths:
            continue
        for inst in info.get("installed") or []:
            m = re.match(
                r"out/target/product/[^/]+(/(?:system|system_ext|product|vendor|odm)/.+)",
                inst,
            )
            if m:
                inst_map.setdefault(m.group(1), set()).update(paths)
    return inst_map


def _fallback_tree_for_lib(src_root: pathlib.Path, lib_name: str) -> str | None:
    if not lib_name:
        return None
    for prefix, tree in LIB_PREFIX_TO_TREE:
        if lib_name.startswith(prefix) and (src_root / tree).is_dir():
            return tree
    base = re.sub(r"_v.*$", "", lib_name)
    for candidate in (lib_name, base, f"external/{base}", f"system/{base}"):
        if (src_root / candidate).is_dir():
            return _find_git_project(src_root, candidate)
    return None


def parse_notice_xml(raw_xml_bytes: bytes) -> list[tuple[str, str]]:
    """Return [(lib_name, installed_path), ...] for copyleft entries in a NOTICE.xml."""
    cleaned = CTRL_BYTES_RE.sub(b"", raw_xml_bytes)
    root = ET.fromstring(cleaned)
    contents: dict[str, str] = {}
    for fc in root.findall("file-content"):
        cid = fc.attrib.get("contentId") or fc.attrib.get("content-id")
        if cid:
            contents[cid] = fc.text or ""
    copyleft_cids = {cid for cid, text in contents.items() if COPYLEFT_TEXT_RE.search(text)}
    hits: list[tuple[str, str]] = []
    for fn in root.findall("file-name"):
        cid = fn.attrib.get("contentId") or fn.attrib.get("content-id")
        if cid not in copyleft_cids:
            continue
        lib = (fn.attrib.get("lib") or "").strip()
        if _is_non_copyleft_lib(lib):
            continue
        fpath = (fn.text or "").strip()
        if fpath:
            hits.append((lib, fpath))
    return hits


def read_notice_files(
    target_files_zip: pathlib.Path | None,
    out_product_dir: pathlib.Path | None,
) -> dict[str, bytes]:
    """Load all */etc/NOTICE.xml.gz payloads from target_files_zip (or out_product_dir)."""
    notices: dict[str, bytes] = {}
    if target_files_zip and target_files_zip.is_file():
        with zipfile.ZipFile(target_files_zip) as z:
            for name in sorted(z.namelist()):
                if name.endswith("/etc/NOTICE.xml.gz"):
                    notices[name] = gzip.decompress(z.read(name))
    elif out_product_dir and out_product_dir.is_dir():
        for part in ("system", "system_ext", "product"):
            p = out_product_dir / part / "etc" / "NOTICE.xml.gz"
            if p.is_file():
                notices[f"{part.upper()}/etc/NOTICE.xml.gz"] = gzip.decompress(p.read_bytes())
    if not notices:
        raise RuntimeError(
            "source-bundle: no NOTICE.xml.gz files found in target_files.zip or out/target/product"
        )
    return notices


def derive_copyleft_trees(
    notices: dict[str, bytes],
    inst_to_paths: dict[str, set[str]],
    src_root: pathlib.Path,
    extra_sources: dict[str, str],
) -> dict[str, str]:
    """Derive {tree_path: description} from NOTICE.xml.gz + gpl-sources.txt.

    Raises RuntimeError if any shipped copyleft file in NOTICE.xml.gz cannot be
    mapped to an existing source directory under src_root.
    """
    trees: dict[str, set[str]] = {}
    unmapped: list[tuple[str, str, str]] = []

    for notice_name, raw_xml in sorted(notices.items()):
        for lib, fpath in parse_notice_xml(raw_xml):
            src_dirs = inst_to_paths.get(fpath)
            resolved_projects: set[str] = set()
            if src_dirs:
                for d in src_dirs:
                    if (src_root / d).is_dir():
                        resolved_projects.add(_find_git_project(src_root, d))
            if not resolved_projects:
                fb = _fallback_tree_for_lib(src_root, lib)
                if fb:
                    resolved_projects.add(fb)
            if not resolved_projects:
                unmapped.append((notice_name, lib, fpath))
                continue
            for proj in resolved_projects:
                if not (src_root / proj).is_dir():
                    unmapped.append((notice_name, lib, f"{fpath} -> missing {proj}"))
                else:
                    trees.setdefault(proj, set()).add(lib or fpath)

    if unmapped:
        sample = "; ".join(f"{n}: lib={l!r} file={f}" for n, l, f in unmapped[:10])
        raise RuntimeError(
            f"source-bundle: {len(unmapped)} shipped GPL/LGPL NOTICE entry(s) lack source in {src_root}: {sample}"
        )

    result: dict[str, str] = {}
    for tree, libs in sorted(trees.items()):
        note = extra_sources.get(tree) or f"GPL/LGPL from NOTICE ({', '.join(sorted(libs))})"
        result[tree] = note

    for tree, note in sorted(extra_sources.items()):
        if not (src_root / tree).is_dir():
            raise RuntimeError(f"source-bundle: missing listed source tree {tree}")
        if tree not in result:
            result[tree] = note

    return result


def target_files_contains(target_files_zip: pathlib.Path | None, member: str) -> bool:
    if not target_files_zip or not target_files_zip.is_file():
        return False
    with zipfile.ZipFile(target_files_zip) as z:
        return member in z.namelist()


def _cmd_fix_manifest(args: list[str]) -> int:
    if len(args) != 5:
        print("usage: source_bundle.py fix-manifest <in_manifest> <vibeos_xml> <src_root> <patches_dir> <out_manifest>", file=sys.stderr)
        return 2
    in_m, vibeos_xml, src_root, patches_dir, out_m = [pathlib.Path(a) for a in args]
    fixed = fix_manifest(in_m.read_bytes(), vibeos_xml.read_bytes(), src_root, patches_dir)
    out_m.write_bytes(fixed)
    return 0


def _cmd_derive_trees(args: list[str]) -> int:
    if len(args) != 4:
        print("usage: source_bundle.py derive-trees <target_files_zip|-> <out_product_dir> <src_root> <gpl_sources_txt>", file=sys.stderr)
        return 2
    tf = None if args[0] == "-" else pathlib.Path(args[0])
    out_prod = pathlib.Path(args[1])
    src_root = pathlib.Path(args[2])
    gpl_txt = pathlib.Path(args[3])

    notices = read_notice_files(tf, out_prod)
    inst_map = load_installed_to_source_map(out_prod / "module-info.json")
    extra = parse_gpl_sources(gpl_txt.read_text(encoding="utf-8"))
    trees = derive_copyleft_trees(notices, inst_map, src_root, extra)
    for tree, note in sorted(trees.items()):
        print(f"{tree}\t{note}")
    return 0


def _cmd_check_prebuilts(args: list[str]) -> int:
    """Verify F-Droid and VibeOSBrowser corresponding source archives exist and match pins.

    Prints TSV lines: <kind>\t<name>\t<archive_path>\t<sha256>\t<description>
    """
    if len(args) != 6:
        print(
            "usage: source_bundle.py check-prebuilts <target_files_zip|-> <apks_txt> "
            "<prebuilt_sources_txt> <browser_txt> <apks_cache_dir> <browser_cache_dir>",
            file=sys.stderr,
        )
        return 2
    tf = None if args[0] == "-" else pathlib.Path(args[0])
    apks_txt, prebuilt_src_txt, browser_txt, apks_cache, browser_cache = [
        pathlib.Path(a) for a in args[1:]
    ]

    prebuilt_sources = parse_prebuilt_sources(prebuilt_src_txt.read_text(encoding="utf-8"))

    # 1. Check copyleft preinstalled APKs (e.g. FDroid).
    for raw in apks_txt.read_text(encoding="utf-8").splitlines():
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        f = line.split()
        mod, pkg, vc = f[0], f[1], int(f[2])
        shipped = (tf is None) or target_files_contains(tf, f"PRODUCT/etc/preinstall/{mod}.preinstall")
        if not shipped:
            continue
        if mod in prebuilt_sources:
            spec = prebuilt_sources[mod]
            if spec["package"] != pkg or spec["versionCode"] != vc:
                raise RuntimeError(
                    f"source-bundle: prebuilt-sources.txt {mod} ({spec['package']} {spec['versionCode']}) "
                    f"does not match prebuilts/apks.txt ({pkg} {vc})"
                )
            src_path = apks_cache / str(spec["src_file"])
            if not src_path.is_file():
                raise RuntimeError(
                    f"source-bundle: missing {mod} upstream source archive {src_path} "
                    f"(run `vos apks fetch` to download {spec['src_url']})"
                )
            got = sha256_file(src_path)
            if got != spec["src_sha256"]:
                raise RuntimeError(
                    f"source-bundle: {src_path} sha256 {got} != pinned {spec['src_sha256']}"
                )
            desc = f"{mod} ({pkg} versionCode {vc}, {spec['license']}); upstream {spec['src_url']}"
            print(f"apk\t{mod}\t{src_path}\t{got}\t{desc}")

    # 2. Check VibeOSBrowser.
    browser = parse_browser_lock(browser_txt.read_text(encoding="utf-8")) if browser_txt.is_file() else None
    browser_shipped = (
        target_files_contains(tf, "PRODUCT/app/VibeOSBrowser/VibeOSBrowser.apk")
        if tf is not None
        else (browser is not None)
    )
    if browser_shipped:
        if not browser:
            raise RuntimeError("source-bundle: VibeOSBrowser.apk shipped but prebuilts/browser.txt is empty")
        fname = browser_source_filename(browser["versionName"], browser["sha256"])
        src_path = browser_cache / fname
        if not src_path.is_file():
            raise RuntimeError(
                f"source-bundle: missing VibeOSBrowser corresponding source archive {src_path} "
                f"(run `vos browser fetch-source` on the host before signing)"
            )
        got = sha256_file(src_path)
        desc = (
            f"VibeOSBrowser {browser['versionName']} (versionCode {browser['versionCode']}, "
            f"APK input sha256 {browser['sha256'][:12]}...)"
        )
        print(f"browser\tVibeOSBrowser\t{src_path}\t{got}\t{desc}")

    return 0


def main(argv: list[str] | None = None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    cmds = {
        "fix-manifest": _cmd_fix_manifest,
        "derive-trees": _cmd_derive_trees,
        "check-prebuilts": _cmd_check_prebuilts,
    }
    if not argv or argv[0] not in cmds:
        print(f"usage: source_bundle.py {{{'|'.join(cmds)}}} ...", file=sys.stderr)
        return 2
    try:
        return cmds[argv[0]](argv[1:])
    except RuntimeError as e:
        print(str(e), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
