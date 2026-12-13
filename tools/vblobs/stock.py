# SPDX-License-Identifier: Apache-2.0
"""fetch: download the stock package; unpack: extract only the members we use.

The package is untrusted input: only IMAGES/*.img, RADIO/*.img and META/*
are extracted, by exact top-level path, never executables or scripts.
"""

import datetime
import hashlib
import html
import json
import os
import re
import shutil
import stat
import urllib.parse
import urllib.request
import zipfile

from .config import Device

UA = "Mozilla/5.0 (vblobs)"
CHUNK = 1 << 20
MEMBER_RE = re.compile(r"^(IMAGES|RADIO)/[^/]+\.img$|^META/[^/]+$")


def _sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while b := f.read(CHUNK):
            h.update(b)
    return h.hexdigest()


def _download_link(dev: Device) -> str:
    page = dev.stock["page"]
    req = urllib.request.Request(page, headers={"User-Agent": UA})
    body = urllib.request.urlopen(req, timeout=60).read().decode("utf-8", "replace")
    for href in re.findall(r'href="([^"]*action=edl_download[^"]*)"', body):
        href = html.unescape(href)
        if dev.stock["file"] in urllib.parse.unquote(href):
            return urllib.parse.urljoin(page, href)
    raise SystemExit(f"vblobs: {dev.stock['file']} not listed on {page}")


def fetch(dev: Device) -> None:
    os.makedirs(dev.work, exist_ok=True)
    dest = dev.path("package.zip")
    if not os.path.exists(dest):
        part = dest + ".part"
        url = _download_link(dev)
        have = os.path.getsize(part) if os.path.exists(part) else 0
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Range": f"bytes={have}-"})
        with urllib.request.urlopen(req, timeout=120) as r:
            if have and r.status != 206:
                have = 0  # server ignored Range: start over
            total = have + int(r.headers.get("Content-Length", 0))
            with open(part, "ab" if have else "wb") as f:
                done, last = have, 0
                while b := r.read(CHUNK):
                    f.write(b)
                    done += len(b)
                    if done - last >= 512 * CHUNK:
                        print(f"  {done / 2**30:.2f} / {total / 2**30:.2f} GiB", flush=True)
                        last = done
        os.replace(part, dest)

    print("checking ZIP CRCs ...", flush=True)
    with zipfile.ZipFile(dest) as z:
        bad = z.testzip()
    if bad:
        raise SystemExit(f"vblobs: corrupt member {bad} in {dest}")
    digest = _sha256(dest)
    size = os.path.getsize(dest)

    meta = {}
    if os.path.exists(dev.stock_json):
        with open(dev.stock_json) as f:
            meta = json.load(f)
    if meta.get("sha256") and meta["sha256"] != digest:
        raise SystemExit(f"vblobs: SHA-256 mismatch: have {digest}, stock.json pins {meta['sha256']}")
    if not meta.get("sha256"):
        meta = {
            "file": dev.stock["file"],
            "build": dev.build,
            "source_page": dev.stock["page"],
            "size": size,
            "sha256": digest,
            "fetched": datetime.date.today().isoformat(),
        }
        with open(dev.stock_json, "w") as f:
            json.dump(meta, f, indent=2)
            f.write("\n")
    print(f"ok: {dest} {size} bytes sha256={digest}")


def _make_readonly(root: str) -> None:
    for dirpath, dirs, files in os.walk(root):
        for n in files:
            p = os.path.join(dirpath, n)
            os.chmod(p, stat.S_IMODE(os.lstat(p).st_mode) & ~0o222)


def unpack(dev: Device) -> None:
    src = dev.path("package.zip")
    dest = dev.path("unpacked")
    if os.path.isdir(dest):
        for dirpath, dirs, files in os.walk(dest):
            os.chmod(dirpath, 0o755)
            for n in files:
                os.chmod(os.path.join(dirpath, n), 0o644)
        shutil.rmtree(dest)
    count = 0
    with zipfile.ZipFile(src) as z:
        for info in z.infolist():
            name = info.filename
            if info.is_dir() or not MEMBER_RE.match(name):
                continue
            out = os.path.join(dest, name)
            os.makedirs(os.path.dirname(out), exist_ok=True)
            with z.open(info) as r, open(out, "wb") as w:
                shutil.copyfileobj(r, w, CHUNK)
            count += 1
    _make_readonly(dest)
    print(f"ok: {count} members into {dest}")
