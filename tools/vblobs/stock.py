# SPDX-License-Identifier: Apache-2.0
"""fetch: download the stock package; unpack: extract only the members we use.

The package is untrusted input: only exact expected image/metadata paths are
extracted, never executables or scripts.

Supported layouts (selected by device.json "stock"."source"):
- default (EDL/target-files zip): IMAGES/*.img, RADIO/*.img, META/*.
- "factory" (Google Pixel factory zip): outer zip containing
  <dir>/image-<dev>-<build>.zip (built by AOSP
  build/make/tools/releasetools/img_from_target_files.py:124-166 and flashed
  by system/core/fastboot/fastboot.cpp:1954-1975 via flash-all.sh) plus
  outer firmware (bootloader-*.img, radio-*.img, *.ec.bin) kept in RADIO/
  and never shipped. Outer zip SHA-256 is verified against stock.json before
  unpacking.
"""

import datetime
import hashlib
import html
import io
import json
import os
import re
import shutil
import stat
import struct
import tempfile
import urllib.parse
import urllib.request
import zipfile

from .config import Device

UA = "Mozilla/5.0 (vblobs)"
CHUNK = 1 << 20
MEMBER_RE = re.compile(r"^(IMAGES|RADIO)/[^/]+\.img$|^META/[^/]+$")

# Google factory zip outer members: single top-level directory (or flat), never scripts.
FACTORY_INNER_RE = re.compile(r"^(?:[^/]+/)?image-[^/]+\.zip$")
FACTORY_FW_RE = re.compile(r"^(?:[^/]+/)?(?:bootloader-[^/]+\.img|radio-[^/]+\.img|[^/]+\.ec\.bin)$")
FACTORY_INNER_IMG_RE = re.compile(r"^[^/]+\.img$")
FACTORY_INNER_META = {"android-info.txt", "fastboot-info.txt"}
FACTORY_NON_AB = {"super_empty", "system_other", "ramdisk_16k"}


def _sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while b := f.read(CHUNK):
            h.update(b)
    return h.hexdigest()


def _copy_and_hash(src_stream, dst_path: str) -> tuple[int, str]:
    os.makedirs(os.path.dirname(dst_path), exist_ok=True)
    h = hashlib.sha256()
    size = 0
    with open(dst_path, "wb") as w:
        while b := src_stream.read(CHUNK):
            w.write(b)
            h.update(b)
            size += len(b)
    return size, h.hexdigest()


class _SubFile(io.RawIOBase):
    """Read-only, O(1)-seekable slice of an open binary file.

    Used to read a ZIP_STORED inner image-*.zip directly out of a multi-GiB
    Google factory zip without copying it to a temporary file first.
    """

    def __init__(self, f, offset: int, size: int):
        self._f = f
        self._offset = offset
        self._size = size
        self._pos = 0

    def readable(self) -> bool:
        return True

    def seekable(self) -> bool:
        return True

    def tell(self) -> int:
        return self._pos

    def seek(self, off: int, whence: int = io.SEEK_SET) -> int:
        if whence == io.SEEK_SET:
            pos = off
        elif whence == io.SEEK_CUR:
            pos = self._pos + off
        elif whence == io.SEEK_END:
            pos = self._size + off
        else:
            raise ValueError(f"invalid whence {whence}")
        if pos < 0:
            raise ValueError("negative seek position")
        self._pos = min(pos, self._size)
        return self._pos

    def readinto(self, b) -> int:
        rem = self._size - self._pos
        if rem <= 0:
            return 0
        self._f.seek(self._offset + self._pos)
        data = self._f.read(min(len(b), rem))
        b[:len(data)] = data
        self._pos += len(data)
        return len(data)


def _stored_data_offset(raw, info: zipfile.ZipInfo) -> int:
    """Byte offset of a ZIP member's payload after its 30-byte local header."""
    raw.seek(info.header_offset)
    hdr = raw.read(30)
    if len(hdr) != 30 or hdr[:4] != b"PK\x03\x04":
        raise SystemExit(f"vblobs: corrupt local ZIP header for {info.filename}")
    fn_len, ex_len = struct.unpack_from("<HH", hdr, 26)
    return info.header_offset + 30 + fn_len + ex_len


def _package_path(dev: Device) -> str:
    if dev.stock.get("source") == "factory":
        return dev.path(dev.stock["file"])
    return dev.path("package.zip")


def _download_link(dev: Device) -> str:
    if dev.stock.get("url"):
        return dev.stock["url"]
    page = dev.stock["page"]
    req = urllib.request.Request(page, headers={"User-Agent": UA})
    body = urllib.request.urlopen(req, timeout=60).read().decode("utf-8", "replace")
    if dev.stock.get("source") == "factory":
        for href in re.findall(r'href="([^"]+)"', body):
            href = html.unescape(href)
            if dev.stock["file"] in urllib.parse.unquote(href):
                return urllib.parse.urljoin(page, href)
    else:
        for href in re.findall(r'href="([^"]*action=edl_download[^"]*)"', body):
            href = html.unescape(href)
            if dev.stock["file"] in urllib.parse.unquote(href):
                return urllib.parse.urljoin(page, href)
    raise SystemExit(f"vblobs: {dev.stock['file']} not listed on {page}")


def fetch(dev: Device) -> None:
    os.makedirs(dev.work, exist_ok=True)
    dest = _package_path(dev)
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

    if dev.stock.get("source") == "factory":
        m = re.search(r"-factory-([0-9a-f]{8})\.zip$", os.path.basename(dest))
        if m and not digest.startswith(m.group(1)):
            raise SystemExit(
                f"vblobs: {os.path.basename(dest)} sha256 {digest} does not match filename prefix {m.group(1)}")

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
            "source_page": dev.stock.get("page", ""),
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


def _clear_unpacked(dest: str) -> None:
    if os.path.isdir(dest):
        for dirpath, dirs, files in os.walk(dest):
            os.chmod(dirpath, 0o755)
            for n in files:
                os.chmod(os.path.join(dirpath, n), 0o644)
        shutil.rmtree(dest)


def _verify_stock_sha256(dev: Device, path: str) -> str:
    """Verify path against devices/<codename>/stock.json before unpacking."""
    if not os.path.isfile(dev.stock_json):
        raise SystemExit(f"vblobs: missing {dev.stock_json}; pin sha256 before unpacking")
    with open(dev.stock_json) as f:
        meta = json.load(f)
    want = meta.get("sha256")
    if not want:
        raise SystemExit(f"vblobs: {dev.stock_json} has no sha256")
    got = _sha256(path)
    if got != want:
        raise SystemExit(f"vblobs: SHA-256 mismatch for {path}: have {got}, stock.json pins {want}")
    return got


def _is_ab_partition_image(name: str) -> bool:
    if name in FACTORY_NON_AB:
        return False
    if name == "userdata" or name.startswith(("userdata_", "userdata.")):
        return False
    return True


def _unpack_inner_factory_zip(iz: zipfile.ZipFile, dest: str, partitions: dict) -> int:
    count = 0
    for info in iz.infolist():
        name = info.filename
        if info.is_dir():
            continue
        if "/" in name or name.startswith(".") or ".." in name:
            continue
        if FACTORY_INNER_IMG_RE.match(name):
            out = os.path.join(dest, "IMAGES", name)
            with iz.open(info) as r:
                size, digest = _copy_and_hash(r, out)
            partitions[name[:-4]] = {"size": size, "sha256": digest}
            count += 1
        elif name in FACTORY_INNER_META:
            out = os.path.join(dest, "META", name)
            with iz.open(info) as r:
                _copy_and_hash(r, out)
            count += 1
    return count


def _unpack_factory(dev: Device) -> None:
    src = _package_path(dev)
    if not os.path.isfile(src):
        raise SystemExit(f"vblobs: missing factory zip {src}")
    print(f"verifying SHA-256 of {os.path.basename(src)} ...", flush=True)
    factory_sha = _verify_stock_sha256(dev, src)

    dest = dev.path("unpacked")
    _clear_unpacked(dest)
    os.makedirs(os.path.join(dest, "IMAGES"), exist_ok=True)
    os.makedirs(os.path.join(dest, "RADIO"), exist_ok=True)
    os.makedirs(os.path.join(dest, "META"), exist_ok=True)

    partitions: dict[str, dict] = {}
    firmware: dict[str, dict] = {}
    inner_infos: list[zipfile.ZipInfo] = []
    count = 0

    with open(src, "rb") as raw, zipfile.ZipFile(raw) as z:
        for info in z.infolist():
            name = info.filename
            if info.is_dir():
                continue
            parts = name.split("/")
            if any(p in ("", ".", "..") for p in parts):
                continue
            if FACTORY_INNER_RE.match(name):
                inner_infos.append(info)
            elif FACTORY_FW_RE.match(name):
                base = os.path.basename(name)
                out = os.path.join(dest, "RADIO", base)
                with z.open(info) as r:
                    size, digest = _copy_and_hash(r, out)
                firmware[base] = {"size": size, "sha256": digest}
                count += 1

        if len(inner_infos) != 1:
            raise SystemExit(
                f"vblobs: expected 1 inner image-*.zip in {src}, found {len(inner_infos)}")
        inner = inner_infos[0]
        if inner.compress_type == zipfile.ZIP_STORED:
            data_off = _stored_data_offset(raw, inner)
            sf = io.BufferedReader(_SubFile(raw, data_off, inner.file_size))
            with zipfile.ZipFile(sf) as iz:
                count += _unpack_inner_factory_zip(iz, dest, partitions)
        else:
            with tempfile.NamedTemporaryFile(dir=dest, prefix=".inner-", suffix=".zip") as tmp:
                with z.open(inner) as r:
                    shutil.copyfileobj(r, tmp, CHUNK)
                tmp.flush()
                with zipfile.ZipFile(tmp.name) as iz:
                    count += _unpack_inner_factory_zip(iz, dest, partitions)

    ab_parts = sorted(p for p in partitions if _is_ab_partition_image(p))
    with open(os.path.join(dest, "META", "ab_partitions.txt"), "w") as f:
        f.write("\n".join(ab_parts) + ("\n" if ab_parts else ""))
    record = {
        "build": dev.build,
        "source": "factory",
        "factory_zip": os.path.basename(src),
        "factory_sha256": factory_sha,
        "partitions": partitions,
        "firmware": firmware,
    }
    with open(os.path.join(dest, "META", "dump.json"), "w") as f:
        json.dump(record, f, indent=1, sort_keys=True)
        f.write("\n")

    _make_readonly(dest)
    print(f"ok: {count} members ({len(partitions)} images, {len(firmware)} outer firmware) into {dest}")


def unpack(dev: Device) -> None:
    if dev.stock.get("source") == "factory":
        _unpack_factory(dev)
        return
    src = _package_path(dev)
    dest = dev.path("unpacked")
    _clear_unpacked(dest)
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
