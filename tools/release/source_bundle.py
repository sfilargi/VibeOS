# SPDX-License-Identifier: Apache-2.0
"""Corresponding-source bundle helpers for VibeOS releases (C-3).

Responsibilities:
  1. Rewrite repo's pinned manifest.xml so every patched project records its
     fetchable upstream base revision (before vendor/vibeos/patches/<path>/)
     and merge missing remotes/projects from vendor/vibeos/vibeos.xml
     (OpenEUICC, zxing-android-embedded).
  2. Derive every shipped AOSP GPL/LGPL source tree from the release's built
     NOTICE files (both partition */etc/NOTICE.xml.gz and shipped APEX/CAPEX
     assets/NOTICE.html.gz) plus Soong's build-time meta_lic dependency graph
     (catching statically linked copyleft libraries and OpenJDK trees in
     com.android.art), failing if any shipped copyleft module's source tree is
     missing or unmapped.
  3. Verify and locate corresponding source archives for shipped copyleft
     prebuilts (FDroid GPL-3.0-or-later) and VibeOSBrowser (modified Chromium
     fork + LGPL/MPL third_party sources).
"""

from __future__ import annotations

import gzip
import hashlib
import html as html_lib
import io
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

# Actual GPL/LGPL/CC-BY-SA license text headings or SPDX identifiers in NOTICE files.
COPYLEFT_TEXT_RE = re.compile(
    r"GNU\s+(?:(?:LESSER|LIBRARY)\s+)?GENERAL\s+PUBLIC\s+LICENSE|"
    r"GNU\s+(?:(?:LESSER|LIBRARY)\s+)?PUBLIC\s+LICENSE|"
    r"SPDX-License-Identifier:\s*[^\n<]*(?:GPL|LGPL|CC-BY-SA)|"
    r"\b(?:L?GPL-[23]\.\d\+?)\b|"
    r"\bCC[- ]BY-SA(?:-\d\.\d)?\b|"
    r"Creative\s+Commons\s+Attribution-ShareAlike",
    re.IGNORECASE,
)

# Soong meta_lic license_kinds matching GPL/LGPL (including OpenJDK's
# GPL-2.0-with-classpath-exception per the 2026-12-15 owner decision) and
# ShareAlike (CC-BY-SA, e.g. RamsKeyboard dictionaries).
COPYLEFT_KIND_RE = re.compile(r"GPL|LGPL|CC-BY-SA", re.IGNORECASE)

# Patterns for parsing Soong htmlnotice APEX assets/NOTICE.html.gz files.
HTML_LIC_BLOCK_RE = re.compile(
    r'<a\s+id="([0-9a-f]+)"\s*/?>\s*<pre[^>]*class="license-text"[^>]*>(.*?)</pre>',
    re.IGNORECASE | re.DOTALL,
)
HTML_TOC_ITEM_RE = re.compile(
    r'<li\s+id="id\d+">\s*<strong>([^<]+)</strong>\s*<ul>(.*?)</ul>',
    re.IGNORECASE | re.DOTALL,
)
HTML_TOC_LINK_RE = re.compile(r'<a\s+href="#([0-9a-f]+)">([^<]*)</a>', re.IGNORECASE)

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

# Verified non-copyleft AOSP projects whose Soong Android.bp carries an
# auto-generated large-scale-change blanket license sweeping in unrelated host
# build scripts, test files, UAPI headers, or SDK stubs while the shipped device
# code is permissive (Apache-2.0 / BSD / MIT):
#   - external/OpenCSD: libopencsd_decoder is BSD-3-Clause; GPL-3.0 is doc/test tooling.
#   - external/angle: BSD-3-Clause; GPL is host tools/flex-bison skeletons.
#   - external/bcc: libbpf_bcc is Apache-2.0; GPL is kernel example tools.
#   - external/fsverity-utils: libfsverity is MIT; GPL-2.0 is kernel UAPI header.
#   - external/libchrome: BSD-3-Clause.
#   - external/libcups: Apache-2.0 (CUPS 2.3.6).
#   - external/libxml2: MIT; GPL is unused autotools scripts.
#   - external/openthread: BSD-3-Clause.
#   - external/protobuf: BSD-3-Clause (transitive stub metadata only).
#   - external/slf4j: MIT; GPL is unused log4j compatibility test files.
#   - prebuilts/module_sdk/art: compile-time API stub snapshots (real source is art + libcore).
#   - prebuilts/r8: BSD-3-Clause host compiler (keepanno-annotations).
#   - prebuilts/tools: host SDK prebuilt combined NOTICE table.
NON_COPYLEFT_META_LIC_PROJECTS = frozenset(
    {
        "external/OpenCSD",
        "external/angle",
        "external/bcc",
        "external/fsverity-utils",
        "external/libchrome",
        "external/libcups",
        "external/libxml2",
        "external/openthread",
        "external/protobuf",
        "external/slf4j",
        "prebuilts/module_sdk/art",
        "prebuilts/r8",
        "prebuilts/tools",
    }
)

# Staged prebuilt directories/APKs whose corresponding source is verified and
# bundled separately by check_prebuilts() (e.g. `browser/` for VibeOSBrowser,
# `bitwarden/` for VibeOSBitwarden) rather than copied as an AOSP `trees/` dir.
PREBUILT_SOURCE_BUNDLED_PROJECTS = frozenset({"vendor/vibeos-browser", "vendor/vibeos-bitwarden"})
PREBUILT_SOURCE_BUNDLED_FILES = frozenset(
    {
        "/product/app/VibeOSBrowser/VibeOSBrowser.apk",
        "/product/app/VibeOSBitwarden/VibeOSBitwarden.apk",
    }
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


def parse_bitwarden_lock(text: str) -> dict[str, str] | None:
    """Parse vendor/vibeos/prebuilts/bitwarden.txt."""
    rows = []
    for raw in text.splitlines():
        line = raw.split("#", 1)[0].strip()
        if line:
            rows.append(line.split())
    if not rows:
        return None
    if len(rows) > 1 or len(rows[0]) != 7:
        raise ValueError("malformed prebuilts/bitwarden.txt")
    r = rows[0]
    return {
        "versionName": r[0],
        "versionCode": r[1],
        "tag": r[2],
        "commit": r[3],
        "sdkCommit": r[4],
        "sha256": r[5],
        "signer": r[6],
    }


def bitwarden_source_filename(version_name: str, apk_sha256: str) -> str:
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


def _is_non_copyleft_text(text: str) -> bool:
    """Return True for verified non-copyleft notices that merely mention GPL/LGPL."""
    head = text.lstrip()[:600]
    if head.startswith("Mozilla Public License Version 2.0"):
        return True
    if "Mozilla Public License Version 2.0" in head and '"Secondary License"' in text:
        return True
    if head.startswith("UNICODE LICENSE V3"):
        return True
    if head.startswith("The version of Rhino used in GWT is licensed under a dual license"):
        return True
    if head.startswith("GNU Free Documentation License"):
        return True
    if "the R8 project authors" in head:
        return True
    if head.startswith("Notices for files contained in the tools directory:"):
        return True
    if "Path = base/third_party/cityhash/README.chromium" in head:
        return True
    if (
        head.startswith("Copyright (c) 2017, The Android Open Source Project")
        and "Mozilla Public License" in text
    ):
        return True
    return False


def _find_git_project(src_root: pathlib.Path, rel_dir: str) -> str:
    p = (src_root / rel_dir).resolve()
    root_resolved = src_root.resolve()
    while p != root_resolved and p != p.parent:
        if (p / ".git").exists():
            proj = str(p.relative_to(root_resolved))
            # Keep VibeOS's own module subdirectories (e.g. vendor/vibeos/apps/Keyboard)
            # scoped to the module rather than duplicating the entire vendor/vibeos repo.
            if proj == "vendor/vibeos":
                norm = rel_dir.strip("/")
                if norm.startswith("vendor/vibeos/") and (src_root / norm).is_dir():
                    return norm
            return proj
        p = p.parent
    return rel_dir


def _meta_lic_vibeos_subdir(
    src_root: pathlib.Path, meta_lic_rel: str
) -> str | None:
    """Derive vendor/vibeos/<module_dir> from a Soong intermediates meta_lic path."""
    prefix = "out/soong/.intermediates/"
    if not meta_lic_rel.startswith(prefix):
        return None
    rest = meta_lic_rel[len(prefix):]
    if not rest.startswith("vendor/vibeos/"):
        return None
    parts = pathlib.PurePosixPath(rest).parts
    if len(parts) >= 5 and parts[-1] == "meta_lic":
        candidate = str(pathlib.PurePosixPath(*parts[:-3]))
        if candidate.startswith("vendor/vibeos/") and (src_root / candidate).is_dir():
            return candidate
    return None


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
                r"out/target/product/[^/]+(/(?:system|system_ext|product|vendor|odm|apex)/.+)",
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
    copyleft_cids = {
        cid
        for cid, text in contents.items()
        if COPYLEFT_TEXT_RE.search(text) and not _is_non_copyleft_text(text)
    }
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


def extract_apex_notice_html(apex_bytes: bytes) -> bytes | None:
    """Extract assets/NOTICE.html(.gz) from an .apex or .capex archive."""
    with zipfile.ZipFile(io.BytesIO(apex_bytes)) as az:
        names = set(az.namelist())
        if "original_apex" in names:
            with zipfile.ZipFile(io.BytesIO(az.read("original_apex"))) as iz:
                inames = set(iz.namelist())
                if "assets/NOTICE.html.gz" in inames:
                    return gzip.decompress(iz.read("assets/NOTICE.html.gz"))
                if "assets/NOTICE.html" in inames:
                    return iz.read("assets/NOTICE.html")
                return None
        if "assets/NOTICE.html.gz" in names:
            return gzip.decompress(az.read("assets/NOTICE.html.gz"))
        if "assets/NOTICE.html" in names:
            return az.read("assets/NOTICE.html")
        return None


def parse_notice_html(
    raw_html_bytes: bytes,
) -> tuple[list[tuple[str, str]], list[tuple[str, str]]]:
    """Parse an APEX assets/NOTICE.html payload.

    Returns:
      linked_hits: [(lib_name, installed_path), ...] for copyleft blocks linked from the TOC.
      unlinked_blocks: [(content_id, license_text), ...] for copyleft license blocks not
        linked from any TOC entry (as emitted by Soong's htmlnotice for APEXes).
    """
    text = raw_html_bytes.decode("utf-8", errors="replace")
    lic_blocks: dict[str, str] = {}
    for cid, raw_body in HTML_LIC_BLOCK_RE.findall(text):
        lic_blocks[cid.lower()] = html_lib.unescape(raw_body)

    copyleft_cids = {
        cid
        for cid, body in lic_blocks.items()
        if COPYLEFT_TEXT_RE.search(body) and not _is_non_copyleft_text(body)
    }
    if not copyleft_cids:
        return [], []

    linked_hits: list[tuple[str, str]] = []
    linked_cids: set[str] = set()
    for fpath_raw, ul_html in HTML_TOC_ITEM_RE.findall(text):
        fpath = html_lib.unescape(fpath_raw).strip()
        for cid_raw, lib_raw in HTML_TOC_LINK_RE.findall(ul_html):
            cid = cid_raw.lower()
            if cid not in copyleft_cids:
                continue
            linked_cids.add(cid)
            lib = html_lib.unescape(lib_raw).strip()
            if _is_non_copyleft_lib(lib):
                continue
            if fpath:
                linked_hits.append((lib, fpath))

    unlinked_blocks = [
        (cid, lic_blocks[cid])
        for cid in sorted(copyleft_cids - linked_cids)
    ]
    return linked_hits, unlinked_blocks


def _is_apex_archive(path_str: str) -> bool:
    return "/apex/" in path_str and (path_str.endswith(".apex") or path_str.endswith(".capex"))


def read_notice_files(
    target_files_zip: pathlib.Path | None,
    out_product_dir: pathlib.Path | None,
) -> dict[str, bytes]:
    """Load all partition NOTICE.xml.gz and APEX/CAPEX assets/NOTICE.html.gz payloads."""
    notices: dict[str, bytes] = {}
    if target_files_zip and target_files_zip.is_file():
        with zipfile.ZipFile(target_files_zip) as z:
            for name in sorted(z.namelist()):
                if name.endswith("/etc/NOTICE.xml.gz"):
                    notices[name] = gzip.decompress(z.read(name))
                elif _is_apex_archive(name):
                    html_bytes = extract_apex_notice_html(z.read(name))
                    if html_bytes is not None:
                        notices[f"{name}!assets/NOTICE.html.gz"] = html_bytes
    elif out_product_dir and out_product_dir.is_dir():
        for part in ("system", "system_ext", "product"):
            p = out_product_dir / part / "etc" / "NOTICE.xml.gz"
            if p.is_file():
                notices[f"{part.upper()}/etc/NOTICE.xml.gz"] = gzip.decompress(p.read_bytes())
            apex_dir = out_product_dir / part / "apex"
            if apex_dir.is_dir():
                for ap in sorted(apex_dir.iterdir()):
                    if ap.is_file() and ap.suffix in (".apex", ".capex"):
                        html_bytes = extract_apex_notice_html(ap.read_bytes())
                        if html_bytes is not None:
                            notices[f"{part.upper()}/apex/{ap.name}!assets/NOTICE.html.gz"] = html_bytes
    if not notices:
        raise RuntimeError(
            "source-bundle: no NOTICE files found in target_files.zip or out/target/product"
        )
    return notices


def _parse_meta_lic(path: pathlib.Path) -> dict[str, object]:
    txt = path.read_text(encoding="utf-8", errors="replace")
    mod_m = re.search(r'^module_name:\s*"([^"]*)"', txt, re.M)
    deps: list[tuple[str, tuple[str, ...]]] = []
    for m in re.finditer(r'deps:\s*\{([^}]*)\}', txt, re.S):
        body = m.group(1)
        f = re.search(r'file:\s*"([^"]+)"', body)
        anns = tuple(re.findall(r'annotations:\s*"([^"]+)"', body))
        if f:
            deps.append((f.group(1), anns))
    return {
        "module_name": mod_m.group(1) if mod_m else "",
        "module_types": re.findall(r'^module_types:\s*"([^"]+)"', txt, re.M),
        "projects": re.findall(r'^projects:\s*"([^"]+)"', txt, re.M),
        "license_kinds": re.findall(r'^license_kinds:\s*"([^"]+)"', txt, re.M),
        "license_texts": re.findall(r'^license_texts:\s*"([^"]+)"', txt, re.M),
        "deps": deps,
    }


def _file_md5s(src_root: pathlib.Path, rel_path: str, cache: dict[str, tuple[str, ...]]) -> tuple[str, ...]:
    if rel_path in cache:
        return cache[rel_path]
    p = src_root / rel_path
    if not p.is_file():
        cache[rel_path] = ()
        return ()
    raw = p.read_bytes()
    h1 = hashlib.md5(raw).hexdigest()
    h2 = hashlib.md5(raw.strip()).hexdigest()
    res = (h1,) if h1 == h2 else (h1, h2)
    cache[rel_path] = res
    return res


def _find_apex_soong_meta_lics(
    out_product_dir: pathlib.Path,
    src_root: pathlib.Path,
    apex_stems: set[str],
) -> dict[str, str]:
    """Locate Soong meta_lic files for shipped APEXes using module-info.json."""
    module_info_path = out_product_dir / "module-info.json"
    if not apex_stems or not module_info_path.is_file():
        return {}
    data = json.loads(module_info_path.read_text(encoding="utf-8"))
    soong_inter = src_root / "out" / "soong" / ".intermediates"
    if not soong_inter.is_dir():
        return {}
    root_resolved = src_root.resolve()
    found: dict[str, str] = {}
    for stem in sorted(apex_stems):
        info = data.get(stem) or {}
        candidates: list[tuple[int, str]] = []
        for mod_path in info.get("path") or []:
            mod_dir = soong_inter / mod_path / stem
            if not mod_dir.is_dir():
                continue
            for ml in sorted(mod_dir.glob("*/meta_lic")):
                if ml.is_file():
                    rel = str(ml.resolve().relative_to(root_resolved))
                    candidates.append((ml.stat().st_size, rel))
        if candidates:
            # Pick the largest (most complete) variant when multiple variants exist.
            candidates.sort()
            found[stem] = candidates[-1][1]
    return found


def scan_meta_lic_graph(
    out_product_dir: pathlib.Path | None,
    src_root: pathlib.Path,
    shipped_apex_stems: set[str] | None = None,
) -> tuple[dict[str, set[str]], dict[str, set[str]], dict[str, dict[str, set[str]]]]:
    """Walk Soong meta_lic graphs for shipped system/system_ext/product images and APEXes.

    Returns:
      meta_copyleft_trees: {git_project: {module_name, ...}} for shipped modules
        (including statically linked libraries and APEX internals) declaring
        GPL/LGPL license_kinds (including OpenJDK GPL-2.0-with-classpath-exception).
      global_md5_map: {license_text_md5: {git_project, ...}} across all shipped modules.
      apex_md5_maps: {apex_name: {license_text_md5: {git_project, ...}}} per APEX subgraph.
    """
    if not out_product_dir or not out_product_dir.is_dir():
        return {}, {}, {}

    try:
        rel_out_prod = out_product_dir.resolve().relative_to(src_root.resolve())
    except ValueError:
        return {}, {}, {}

    lic_base = out_product_dir / "gen" / "META" / "lic_intermediates" / rel_out_prod
    roots: list[str] = []
    for part in ("system", "system_ext", "product"):
        p = lic_base / f"{part}.img.meta_lic"
        if p.is_file():
            roots.append(str(p.resolve().relative_to(src_root.resolve())))

    apex_soong_mls = _find_apex_soong_meta_lics(
        out_product_dir, src_root, shipped_apex_stems or set()
    )
    for rel_ml in apex_soong_mls.values():
        if rel_ml not in roots:
            roots.append(rel_ml)

    if not roots:
        return {}, {}, {}

    module_paths: dict[str, list[str]] = {}
    module_info_path = out_product_dir / "module-info.json"
    if module_info_path.is_file():
        mod_data = json.loads(module_info_path.read_text(encoding="utf-8"))
        for mname, info in mod_data.items():
            paths = info.get("path") or []
            if paths:
                module_paths[mname] = paths

    parsed_cache: dict[str, dict[str, object] | None] = {}
    proj_cache: dict[str, str] = {}
    md5_cache: dict[str, tuple[str, ...]] = {}

    def get_node(rel: str) -> dict[str, object] | None:
        if rel not in parsed_cache:
            p = src_root / rel
            parsed_cache[rel] = _parse_meta_lic(p) if p.is_file() else None
        return parsed_cache[rel]

    def resolve_proj(rel_proj: str) -> str:
        if rel_proj not in proj_cache:
            proj_cache[rel_proj] = _find_git_project(src_root, rel_proj)
        return proj_cache[rel_proj]

    meta_copyleft_trees: dict[str, set[str]] = {}
    global_md5_map: dict[str, set[str]] = {}
    apex_roots: dict[str, tuple[int, str]] = {
        stem: (1_000_000, rel) for stem, rel in apex_soong_mls.items()
    }

    visited: set[str] = set()
    stack = list(roots)
    while stack:
        rel = stack.pop()
        if rel in visited:
            continue
        visited.add(rel)
        node = get_node(rel)
        if node is None:
            continue

        raw_projs: list[str] = node["projects"]  # type: ignore[assignment]
        resolved_projs = [resolve_proj(pr) for pr in raw_projs]
        filtered_projs = [
            pr
            for pr in resolved_projs
            if pr not in NON_COPYLEFT_META_LIC_PROJECTS and pr not in PREBUILT_SOURCE_BUNDLED_PROJECTS
        ]

        lic_texts: list[str] = node["license_texts"]  # type: ignore[assignment]
        for lt in lic_texts:
            for h in _file_md5s(src_root, lt, md5_cache):
                if filtered_projs:
                    global_md5_map.setdefault(h, set()).update(filtered_projs)

        kinds: list[str] = node["license_kinds"]  # type: ignore[assignment]
        mod_name: str = node["module_name"]  # type: ignore[assignment]
        if any(COPYLEFT_KIND_RE.search(k) for k in kinds):
            for pr in filtered_projs:
                target = pr
                if pr == "vendor/vibeos":
                    sub = next(
                        (
                            p.strip("/")
                            for p in module_paths.get(mod_name, ())
                            if p.strip("/").startswith("vendor/vibeos/")
                            and (src_root / p.strip("/")).is_dir()
                        ),
                        None,
                    ) or _meta_lic_vibeos_subdir(src_root, rel)
                    if sub:
                        target = sub
                meta_copyleft_trees.setdefault(target, set()).add(mod_name or target)

        mtypes: list[str] = node["module_types"]  # type: ignore[assignment]
        deps: list[tuple[str, tuple[str, ...]]] = node["deps"]  # type: ignore[assignment]
        if mod_name and deps and any(
            mt in ("apex", "override_apex", "prebuilt_apex", "apex_set") for mt in mtypes
        ):
            prev = apex_roots.get(mod_name)
            if prev is None or len(deps) > prev[0]:
                apex_roots[mod_name] = (len(deps), rel)

        for dep_file, anns in deps:
            if "toolchain" in anns:
                continue
            if dep_file not in visited:
                stack.append(dep_file)

    apex_md5_maps: dict[str, dict[str, set[str]]] = {}
    for apex_name, (_, apex_rel) in apex_roots.items():
        amap: dict[str, set[str]] = {}
        avisited: set[str] = set()
        astack = [apex_rel]
        while astack:
            rel = astack.pop()
            if rel in avisited:
                continue
            avisited.add(rel)
            node = get_node(rel)
            if node is None:
                continue
            raw_projs = node["projects"]  # type: ignore[assignment]
            filtered_projs = [
                resolve_proj(pr)
                for pr in raw_projs
                if resolve_proj(pr) not in NON_COPYLEFT_META_LIC_PROJECTS
                and resolve_proj(pr) not in PREBUILT_SOURCE_BUNDLED_PROJECTS
            ]
            for lt in node["license_texts"]:  # type: ignore[iterable]
                for h in _file_md5s(src_root, lt, md5_cache):
                    if filtered_projs:
                        amap.setdefault(h, set()).update(filtered_projs)
            for dep_file, anns in node["deps"]:  # type: ignore[iterable]
                if "toolchain" in anns:
                    continue
                if dep_file not in avisited:
                    astack.append(dep_file)
        apex_md5_maps[apex_name] = amap

    return meta_copyleft_trees, global_md5_map, apex_md5_maps


def _apex_stem_from_notice_name(notice_name: str) -> str | None:
    if "!" not in notice_name:
        return None
    archive = notice_name.split("!", 1)[0]
    return pathlib.Path(archive).stem


def derive_copyleft_trees(
    notices: dict[str, bytes],
    inst_to_paths: dict[str, set[str]],
    src_root: pathlib.Path,
    extra_sources: dict[str, str],
    *,
    meta_lic_trees: dict[str, set[str]] | None = None,
    license_md5_map: dict[str, set[str]] | None = None,
    apex_md5_maps: dict[str, dict[str, set[str]]] | None = None,
) -> dict[str, str]:
    """Derive {tree_path: description} from NOTICE files, meta_lic, and gpl-sources.txt.

    Handles both partition NOTICE.xml.gz and shipped APEX/CAPEX assets/NOTICE.html.gz,
    plus Soong meta_lic static-library/APEX dependencies. Raises RuntimeError if any
    shipped copyleft NOTICE entry/block or derived source tree is missing or unmapped.
    """
    trees: dict[str, set[str]] = {}
    unmapped: list[tuple[str, str, str]] = []

    def _record_linked_hit(notice_name: str, lib: str, fpath: str) -> None:
        if fpath in PREBUILT_SOURCE_BUNDLED_FILES:
            return
        src_dirs = inst_to_paths.get(fpath)
        if not src_dirs and not fpath.startswith("/"):
            src_dirs = inst_to_paths.get(f"/apex/{fpath}")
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
            return
        for proj in resolved_projects:
            if proj in PREBUILT_SOURCE_BUNDLED_PROJECTS:
                continue
            if not (src_root / proj).is_dir():
                unmapped.append((notice_name, lib, f"{fpath} -> missing {proj}"))
            else:
                trees.setdefault(proj, set()).add(lib or fpath)

    for notice_name, raw_bytes in sorted(notices.items()):
        if notice_name.endswith((".html.gz", ".html")):
            linked_hits, unlinked_blocks = parse_notice_html(raw_bytes)
            for lib, fpath in linked_hits:
                _record_linked_hit(notice_name, lib, fpath)
            stem = _apex_stem_from_notice_name(notice_name)
            amap = (apex_md5_maps or {}).get(stem or "", {})
            gmap = license_md5_map or {}
            for cid, body in unlinked_blocks:
                projs = set(amap.get(cid) or gmap.get(cid) or ())
                # Prefer real source projects over prebuilts/ SDK shadow copies.
                non_prebuilt = {p for p in projs if not p.startswith("prebuilts/")}
                if non_prebuilt:
                    projs = non_prebuilt
                if not projs:
                    snippet = " ".join(body.strip().splitlines()[:2])[:80]
                    unmapped.append((notice_name, f"md5:{cid[:12]}", snippet))
                    continue
                for proj in projs:
                    if not (src_root / proj).is_dir():
                        unmapped.append((notice_name, f"md5:{cid[:12]}", f"missing {proj}"))
                    else:
                        trees.setdefault(proj, set()).add(stem or notice_name)
        else:
            for lib, fpath in parse_notice_xml(raw_bytes):
                _record_linked_hit(notice_name, lib, fpath)

    for proj, mods in sorted((meta_lic_trees or {}).items()):
        if proj in PREBUILT_SOURCE_BUNDLED_PROJECTS:
            continue
        if not (src_root / proj).is_dir():
            unmapped.append(("meta_lic", ",".join(sorted(mods)[:3]), f"missing {proj}"))
        else:
            trees.setdefault(proj, set()).update(mods)

    if unmapped:
        sample = "; ".join(f"{n}: lib={l!r} file={f}" for n, l, f in unmapped[:10])
        raise RuntimeError(
            f"source-bundle: {len(unmapped)} shipped GPL/LGPL NOTICE entry(s) lack source in {src_root}: {sample}"
        )

    result: dict[str, str] = {}
    for tree, libs in sorted(trees.items()):
        shown = sorted(libs)
        if len(shown) > 6:
            summary = f"{', '.join(shown[:6])}, +{len(shown) - 6} more"
        else:
            summary = ", ".join(shown)
        note = extra_sources.get(tree) or f"GPL/LGPL from NOTICE/meta_lic ({summary})"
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
    apex_stems = {
        stem
        for name in notices
        if (stem := _apex_stem_from_notice_name(name)) is not None
    }
    meta_trees, global_md5, apex_md5 = scan_meta_lic_graph(
        out_prod, src_root, shipped_apex_stems=apex_stems
    )
    extra = parse_gpl_sources(gpl_txt.read_text(encoding="utf-8"))
    trees = derive_copyleft_trees(
        notices,
        inst_map,
        src_root,
        extra,
        meta_lic_trees=meta_trees,
        license_md5_map=global_md5,
        apex_md5_maps=apex_md5,
    )
    for tree, note in sorted(trees.items()):
        print(f"{tree}\t{note}")
    return 0


def _cmd_check_prebuilts(args: list[str]) -> int:
    """Verify F-Droid, VibeOSBrowser, and VibeOSBitwarden corresponding source archives exist and match pins.

    Prints TSV lines: <kind>\t<name>\t<archive_path>\t<sha256>\t<description>
    """
    if len(args) not in (6, 8):
        print(
            "usage: source_bundle.py check-prebuilts <target_files_zip|-> <apks_txt> "
            "<prebuilt_sources_txt> <browser_txt> <apks_cache_dir> <browser_cache_dir> "
            "[<bitwarden_txt> <bitwarden_cache_dir>]",
            file=sys.stderr,
        )
        return 2
    tf = None if args[0] == "-" else pathlib.Path(args[0])
    apks_txt, prebuilt_src_txt, browser_txt, apks_cache, browser_cache = [
        pathlib.Path(a) for a in args[1:6]
    ]
    bitwarden_txt = pathlib.Path(args[6]) if len(args) == 8 else None
    bitwarden_cache = pathlib.Path(args[7]) if len(args) == 8 else None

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

    # 3. Check VibeOSBitwarden (Passwords, GPL-3.0-only).
    if bitwarden_txt is not None and bitwarden_cache is not None:
        bw = (
            parse_bitwarden_lock(bitwarden_txt.read_text(encoding="utf-8"))
            if bitwarden_txt.is_file()
            else None
        )
        bw_shipped = (
            target_files_contains(tf, "PRODUCT/app/VibeOSBitwarden/VibeOSBitwarden.apk")
            if tf is not None
            else (bw is not None and bw["sha256"] != "PENDING_BUILD")
        )
        if bw_shipped:
            if not bw or bw["sha256"] == "PENDING_BUILD":
                raise RuntimeError(
                    "source-bundle: VibeOSBitwarden.apk shipped but prebuilts/bitwarden.txt is unpinned"
                )
            fname = bitwarden_source_filename(bw["versionName"], bw["sha256"])
            src_path = bitwarden_cache / fname
            if not src_path.is_file():
                raise RuntimeError(
                    f"source-bundle: missing VibeOSBitwarden corresponding source archive {src_path} "
                    f"(run `vos bitwarden build` before signing)"
                )
            got = sha256_file(src_path)
            desc = (
                f"VibeOSBitwarden (Passwords) {bw['versionName']} (versionCode {bw['versionCode']}, "
                f"GPL-3.0-only, upstream {bw['tag']}, APK sha256 {bw['sha256'][:12]}...)"
            )
            print(f"bitwarden\tVibeOSBitwarden\t{src_path}\t{got}\t{desc}")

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
