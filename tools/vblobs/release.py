# SPDX-License-Identifier: Apache-2.0
"""release: put the verified stock images into a VibeOS device release.

A vibeos_<device> release ships the stock vendor side byte for byte: the
images named in device.json "release" (stock_dynamic + stock_static) come from
the AVB-verified dump and are never rebuilt or re-footered. Only vbmeta and
vbmeta_system are ours, signed with the VibeOS AVB key, and laid out like the
stock chain (device.json "release"."vbmeta"): chained partitions keep their
OEM signatures and are chained with the OEM public keys taken from the stock
vbmeta.

Steps:
  stage          copy the stock images into vendor/<oem>/<device>/images/
                 (local only, read-only) after checking each against the dump
  assemble TF    in an unzipped, signed target-files dir: replace IMAGES/ for
                 the stock images, then rebuild vbmeta_system and vbmeta
  check-release  TF|ZIP: every stock image is byte-identical to the dump
"""

import hashlib
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile

from .config import Device, SRC, tool
from . import vendors
from .stock import _make_readonly

CHUNK = 1 << 20

# --- stock image set ---------------------------------------------------------


def release_cfg(dev: Device) -> dict:
    try:
        return dev.raw["release"]
    except KeyError:
        raise SystemExit(f"vblobs: device.json for {dev.codename} has no \"release\" block") from None


def ours_dynamic(dev: Device) -> list[str]:
    """Logical partitions we build outside the AOSP build (via vendor partition builders)."""
    return list(release_cfg(dev).get("ours_dynamic", []))


def stock_images(dev: Device) -> list[str]:
    r = release_cfg(dev)
    return list(r["stock_dynamic"]) + list(r["stock_static"])


def dump_meta(dev: Device) -> dict:
    with open(dev.path("unpacked", "META", "dump.json")) as f:
        return json.load(f)


def vbmeta_algorithm(dev: Device) -> str:
    """AVB signing algorithm for vbmeta/vbmeta_system from device.json
    (release.vbmeta.algorithm), defaulting to SHA256_RSA4096 (macan)."""
    return release_cfg(dev).get("vbmeta", {}).get("algorithm", "SHA256_RSA4096")


def expected_sha256(dev: Device, name: str, meta: dict | None = None) -> str:
    """The sha256 a shipped stock image must have.

    On rooted device dumps where init_boot on the phone was Magisk-patched
    (macan, see dump.py), device.json pins stock.init_boot_sha256; factory
    dumps (grizzly) carry the verified init_boot hash directly in dump.json."""
    if name == "init_boot" and "init_boot_sha256" in dev.raw["stock"]:
        return dev.raw["stock"]["init_boot_sha256"]
    meta = meta or dump_meta(dev)
    try:
        return meta["partitions"][name]["sha256"]
    except KeyError:
        raise SystemExit(f"vblobs: {name} is not in the stock dump") from None


def sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while b := f.read(CHUNK):
            h.update(b)
    return h.hexdigest()


def ab_partitions(dev: Device) -> list[str]:
    with open(dev.path("unpacked", "META", "ab_partitions.txt")) as f:
        return [l.strip() for l in f if l.strip()]


def firmware_partitions(dev: Device) -> list[str]:
    """A/B partitions a release does not touch: the stock firmware.

    Everything in the stock ab_partitions.txt that the release neither ships
    (ours or stock) nor drops."""
    r = release_cfg(dev)
    ours = {"system", "system_ext", "product", "vbmeta", "vbmeta_system"} | set(ours_dynamic(dev))
    skip = ours | set(stock_images(dev)) | set(r.get("dropped", []))
    return [p for p in ab_partitions(dev) if p not in skip]


def images_dir(dev: Device) -> str:
    return os.path.join(dev.out_dir, "images")


# --- stage -------------------------------------------------------------------


def stage(dev: Device) -> bool:
    meta = dump_meta(dev)
    src_dir = dev.path("unpacked", "IMAGES")
    dest = images_dir(dev)
    if os.path.isdir(dest):
        for dirpath, _, files in os.walk(dest):
            os.chmod(dirpath, 0o755)
            for n in files:
                os.chmod(os.path.join(dirpath, n), 0o644)
        shutil.rmtree(dest)
    os.makedirs(dest)
    manifest = {"build": dev.build, "images": {}}
    # The stock vbmeta is staged too: assemble reads the OEM chain keys from
    # it. It is a reference, never shipped.
    for name in stock_images(dev) + ["vbmeta"]:
        want = expected_sha256(dev, name, meta)
        src = os.path.join(src_dir, f"{name}.img")
        got = sha256_file(src)
        if got != want:
            print(f"vblobs: {src}: sha256 {got} != dump {want}")
            return False
        out = os.path.join(dest, f"{name}.img")
        shutil.copyfile(src, out)
        if sha256_file(out) != want:
            print(f"vblobs: copy of {name} does not match")
            return False
        manifest["images"][name] = {"sha256": want, "size": os.path.getsize(out)}
        print(f"  {name:14} {want[:16]}  {os.path.getsize(out):>12}")
    for name in ours_dynamic(dev):
        builder = vendors.partition_builder(dev, name)
        if builder is None:
            print(f"vblobs: no builder for {name}")
            return False
        stock = os.path.join(src_dir, f"{name}.img")
        if sha256_file(stock) != expected_sha256(dev, name, meta):
            print(f"vblobs: {stock}: not the dumped image")
            return False
        out = os.path.join(dest, f"{name}.img")
        if not builder.build_image(dev, stock, out):
            return False
        manifest.setdefault("ours", {})[name] = {"sha256": sha256_file(out), "size": os.path.getsize(out)}
    manifest["firmware_not_shipped"] = firmware_partitions(dev)
    with open(os.path.join(dest, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=1, sort_keys=True)
        f.write("\n")
    _make_readonly(dest)
    print(f"staged {len(manifest['images'])} stock images in {dest}; "
          f"{len(manifest['firmware_not_shipped'])} firmware partitions stay on the phone")
    return True


# --- vbmeta parsing (stdlib, for the OEM chain keys) -------------------------

VBMETA_MAGIC = b"AVB0"
FOOTER_MAGIC = b"AVBf"
TAG_HASHTREE = 1
TAG_CHAIN_PARTITION = 4


def _vbmeta_descriptors(vbmeta: bytes) -> list[tuple[int, bytes]]:
    """Return [(tag, body), ...] for every descriptor in a vbmeta struct."""
    if vbmeta[:4] != VBMETA_MAGIC:
        raise ValueError("not a vbmeta image")
    auth_size, aux_size = struct.unpack(">QQ", vbmeta[12:28])
    desc_off, desc_size = struct.unpack(">QQ", vbmeta[96:112])
    aux = 256 + auth_size
    data = vbmeta[aux + desc_off: aux + desc_off + desc_size]
    out = []
    pos = 0
    while pos + 16 <= len(data):
        tag, n = struct.unpack(">QQ", data[pos:pos + 16])
        body = data[pos + 16: pos + 16 + n]
        out.append((tag, body))
        pos += 16 + n
    return out


def chain_keys(vbmeta: bytes) -> dict[str, tuple[int, bytes]]:
    """{partition: (rollback_index_location, public_key_blob)} for every chain
    partition descriptor in a vbmeta image."""
    out = {}
    for tag, body in _vbmeta_descriptors(vbmeta):
        if tag == TAG_CHAIN_PARTITION:
            loc, name_len, key_len = struct.unpack(">III", body[:12])
            name = body[76:76 + name_len].decode()
            key = body[76 + name_len: 76 + name_len + key_len]
            out[name] = (loc, key)
    return out


def hashtree_digests(vbmeta: bytes) -> dict[str, bytes]:
    """{partition: root_digest} for every hashtree descriptor in a vbmeta struct."""
    out = {}
    for tag, body in _vbmeta_descriptors(vbmeta):
        if tag == TAG_HASHTREE and len(body) >= 164:
            name_len, salt_len, digest_len = struct.unpack(">III", body[88:100])
            name = body[164:164 + name_len].decode()
            digest_off = 164 + name_len + salt_len
            out[name] = body[digest_off:digest_off + digest_len]
    return out


def footer_vbmeta(img_data: bytes) -> bytes:
    """Extract the embedded vbmeta struct from a footered AVB image."""
    if len(img_data) < 64 or img_data[-64:-60] != FOOTER_MAGIC:
        raise ValueError("image has no AVB footer")
    vb_off, vb_size = struct.unpack(">QQ", img_data[-44:-28])
    return img_data[vb_off:vb_off + vb_size]


# --- assemble ----------------------------------------------------------------


def _avbtool(*args: str) -> None:
    subprocess.run([tool("avbtool"), *args], check=True)


def _has_footer(img: str) -> bool:
    with open(img, "rb") as f:
        f.seek(-64, os.SEEK_END)
        return f.read(4) == b"AVBf"


def stock_hash_descriptor(dev: Device, partition: str) -> dict:
    """The hash descriptor the stock vbmeta chain holds for a footer-less image
    (pvmfw): read from the dump's vbmeta images, each checked against the dump."""
    for vb in ("vbmeta_system", "vbmeta"):
        path = dev.path("unpacked", "IMAGES", f"{vb}.img")
        if not os.path.exists(path) or sha256_file(path) != expected_sha256(dev, vb):
            continue
        out = subprocess.run([tool("avbtool"), "info_image", "--image", path],
                             check=True, capture_output=True, text=True).stdout
        for block in out.split("Hash descriptor:")[1:]:
            block = block.split("descriptor:")[0]
            f = dict(re.findall(r"^\s+([A-Za-z ]+):\s+(\S+)", block, re.M))
            if f.get("Partition Name") == partition:
                return {"size": int(f["Image Size"]), "algorithm": f["Hash Algorithm"],
                        "salt": f["Salt"], "digest": f["Digest"]}
    raise SystemExit(f"vblobs: no stock hash descriptor for {partition}")


def _descriptor_source(dev: Device, images: str, partition: str, tmp: str) -> str:
    """An image to --include_descriptors_from_image for partition. Images with
    an AVB footer carry their own descriptor; for a footer-less stock image,
    recreate the stock descriptor (same salt and length) on a copy of its
    bytes and check that the digest is stock's."""
    img = os.path.join(images, f"{partition}.img")
    if _has_footer(img):
        return img
    d = stock_hash_descriptor(dev, partition)
    with open(img, "rb") as f:
        data = f.read()
    if hashlib.new(d["algorithm"], bytes.fromhex(d["salt"]) + data[:d["size"]]).hexdigest() != d["digest"]:
        raise SystemExit(f"vblobs: {partition}.img does not match the stock {partition} descriptor")
    out = os.path.join(tmp, f"{partition}.desc.img")
    with open(out, "wb") as f:
        f.write(data[:d["size"]])
    _avbtool("add_hash_footer", "--image", out, "--partition_name", partition,
             "--partition_size", str(len(data)), "--hash_algorithm", d["algorithm"], "--salt", d["salt"])
    return out


def _pubkey_blob(avb_key: str) -> bytes:
    with tempfile.NamedTemporaryFile(dir="/dev/shm") as t:
        _avbtool("extract_public_key", "--key", avb_key, "--output", t.name)
        return open(t.name, "rb").read()


def assemble(dev: Device, tf: str, avb_key: str, algorithm: str | None = None) -> bool:
    """Make an unzipped, signed target-files dir ship the stock images and
    our vbmeta/vbmeta_system. avb_key is a private key path (in /dev/shm)."""
    r = release_cfg(dev)
    if algorithm is None:
        algorithm = vbmeta_algorithm(dev)
    staged = images_dir(dev)
    with open(os.path.join(staged, "manifest.json")) as f:
        manifest = json.load(f)
    if manifest["build"] != dev.build:
        print(f"vblobs: staged images are from {manifest['build']}, device.json says {dev.build}")
        return False
    images = os.path.join(tf, "IMAGES")
    for name in stock_images(dev):
        src = os.path.join(staged, f"{name}.img")
        if sha256_file(src) != manifest["images"][name]["sha256"]:
            print(f"vblobs: staged {name} changed since stage")
            return False
        out = os.path.join(images, f"{name}.img")
        if os.path.exists(out):
            os.unlink(out)
        shutil.copyfile(src, out)
    # Ours, built by stage from stock files: unsigned there, signed here.
    for name in ours_dynamic(dev):
        src = os.path.join(staged, f"{name}.img")
        if sha256_file(src) != manifest.get("ours", {}).get(name, {}).get("sha256"):
            print(f"vblobs: staged {name} missing or changed since stage")
            return False
        out = os.path.join(images, f"{name}.img")
        if os.path.exists(out):
            os.unlink(out)
        shutil.copyfile(src, out)
        os.chmod(out, 0o644)
        builder = vendors.partition_builder(dev, name)
        if builder is None:
            raise SystemExit(f"vblobs: no signer for custom dynamic partition {name}")
        builder.sign_image(out, avb_key, algorithm)
        _avbtool("verify_image", "--image", out)
    add_partitions_to_meta(tf, ours_dynamic(dev), r["super_group"])

    # Every VibeOS-built dynamic partition (e.g. my_product) must be included in
    # our vbmeta or vbmeta_system descriptor set so our AVB chain verifies it.
    included = set(r["vbmeta"]["include"]) | set(r["vbmeta_system"]["include"])
    uncovered = [p for p in ours_dynamic(dev) if p not in included]
    if uncovered:
        print(f"vblobs: device.json does not cover {', '.join(uncovered)} in vbmeta or vbmeta_system")
        return False

    ours = _pubkey_blob(avb_key)
    oem = chain_keys(open(os.path.join(staged, "vbmeta.img"), "rb").read())
    with tempfile.TemporaryDirectory(dir="/dev/shm") as keys:
        def keyfile(name: str, blob: bytes) -> str:
            p = os.path.join(keys, f"{name}.avbpubkey")
            with open(p, "wb") as f:
                f.write(blob)
            return p

        # Padded to 4096 bytes as AOSP does (avb_vbmeta*_args): delta_generator
        # refuses images that are not whole blocks, so incrementals need it.
        args = ["make_vbmeta_image", "--key", avb_key, "--algorithm", algorithm,
                "--rollback_index", "0", "--padding_size", "4096",
                "--output", os.path.join(images, "vbmeta_system.img")]
        for p in r["vbmeta_system"]["include"]:
            args += ["--include_descriptors_from_image", _descriptor_source(dev, images, p, keys)]
        _avbtool(*args)

        args = ["make_vbmeta_image", "--key", avb_key, "--algorithm", algorithm,
                "--rollback_index", "0", "--padding_size", "4096",
                "--output", os.path.join(images, "vbmeta.img")]
        for p, loc in r["vbmeta"]["chain"].items():
            if p == "vbmeta_system":
                blob = ours
            else:
                stock_loc, blob = oem[p]
                if stock_loc != loc:
                    print(f"vblobs: stock chains {p} at location {stock_loc}, device.json says {loc}")
                    return False
            args += ["--chain_partition", f"{p}:{loc}:{keyfile(p, blob)}"]
        for p in r["vbmeta"]["include"]:
            args += ["--include_descriptors_from_image", _descriptor_source(dev, images, p, keys)]
        _avbtool(*args)

    # The whole chain must verify from our vbmeta down: chained OEM images
    # against the OEM keys, our images and the stock hashtrees by descriptor.
    _avbtool("verify_image", "--image", os.path.join(images, "vbmeta.img"),
             "--follow_chain_partitions")
    populate_vintf_metadata(dev, tf)
    return check_release(dev, tf)


def _set_misc_info_prop(misc_path: str, key: str, value: str) -> None:
    """Set or replace key=value in target-files META/misc_info.txt."""
    lines = []
    if os.path.exists(misc_path):
        with open(misc_path) as f:
            lines = f.read().splitlines()
    out, replaced = [], False
    for line in lines:
        k, sep, _ = line.partition("=")
        if sep and k == key:
            out.append(f"{key}={value}")
            replaced = True
        else:
            out.append(line)
    if not replaced:
        out.append(f"{key}={value}")
    with open(misc_path, "w") as f:
        f.write("\n".join(out) + "\n")


def _extract_erofs_path(img: str, inner: str, dest: str) -> None:
    if os.path.isdir(dest):
        shutil.rmtree(dest)
    elif os.path.lexists(dest):
        os.unlink(dest)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    r = subprocess.run([tool("fsck.erofs"), f"--extract={dest}", f"--path={inner}",
                        "--no-preserve", img], capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(f"vblobs: cannot extract {inner} from {img}: {r.stderr.strip()}")


def populate_vintf_metadata(dev: Device, tf: str) -> None:
    """Extract stock vendor/odm VINTF manifests, build.props, and boot kernel
    version/configs into target-files so check_target_files_vintf and
    ota_from_target_files run the full real VINTF + kernel compatibility gate."""
    vintf_cfg = release_cfg(dev).get("vintf")
    if vintf_cfg is None:
        return
    images = os.path.join(tf, "IMAGES")
    meta = os.path.join(tf, "META")
    os.makedirs(meta, exist_ok=True)

    # Stock vendor/odm manifests and build.props from the already-verified images.
    vendor_img = os.path.join(images, "vendor.img")
    _extract_erofs_path(vendor_img, "/build.prop", os.path.join(tf, "VENDOR", "build.prop"))
    _extract_erofs_path(vendor_img, "/etc/vintf", os.path.join(tf, "VENDOR", "etc", "vintf"))

    odm_img = os.path.join(images, "odm.img")
    if os.path.exists(odm_img):
        _extract_erofs_path(odm_img, "/etc/build.prop", os.path.join(tf, "ODM", "etc", "build.prop"))
        _extract_erofs_path(odm_img, "/etc/vintf", os.path.join(tf, "ODM", "etc", "vintf"))
    else:
        # Devices without a separate odm partition (e.g. Pixel / grizzly) carry
        # /odm inside vendor.img (/vendor/odm); check_target_files_vintf.py:51
        # resolves /odm from VENDOR/odm.
        _extract_erofs_path(vendor_img, "/odm", os.path.join(tf, "VENDOR", "odm"))

    # Optional device quirk: some OEMs replace an ODM VINTF manifest with a
    # runtime procfs symlink resolved by the kernel at boot. When configured in
    # device.json (release.vintf.odm_network_manifest), dereference it to the
    # matching static XML in ODM/etc/vintf/ for offline host checkvintf.
    odm_net = vintf_cfg.get("odm_network_manifest")
    if odm_net:
        nm_rel = vintf_cfg.get("odm_network_manifest_link", os.path.join("manifest", "network_manifest.xml"))
        nm_link = os.path.join(tf, "ODM", "etc", "vintf", nm_rel)
        nm_src = os.path.join(tf, "ODM", "etc", "vintf", odm_net)
        if os.path.islink(nm_link):
            if not os.path.isfile(nm_src):
                raise SystemExit(f"vblobs: missing {nm_src} for odm_network_manifest")
            os.unlink(nm_link)
            shutil.copy2(nm_src, nm_link)

    # Stock kernel version and configs from the already-verified boot.img.
    boot_img = os.path.join(images, "boot.img")
    extract_kernel = os.path.join(SRC, "build", "make", "tools", "extract_kernel.py")
    if not os.path.isfile(extract_kernel):
        raise SystemExit(f"vblobs: missing {extract_kernel}")
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([tool("unpack_bootimg"), "--boot_img", boot_img, "--out", tmp],
                       check=True, stdout=subprocess.DEVNULL)
        subprocess.run([sys.executable, extract_kernel,
                        "--tools", f"lz4:{tool('lz4')}",
                        "--input", os.path.join(tmp, "kernel"),
                        "--output-release", os.path.join(meta, "kernel_version.txt"),
                        "--output-configs", os.path.join(meta, "kernel_configs.txt")],
                       check=True)

    vendor_sku = vintf_cfg.get("vendor_sku")
    if vendor_sku:
        _set_misc_info_prop(os.path.join(meta, "misc_info.txt"),
                            "vintf_vendor_manifest_skus", vendor_sku)


def add_partitions_to_meta(tf: str, names: list[str], group: str) -> None:
    """List partitions built outside the AOSP build in the target-files META the
    OTA tools read: A/B partitions, dynamic partitions and the super group."""
    if not names:
        return
    meta = os.path.join(tf, "META")
    # Compute every file's new text first, write only when all of them are good.
    writes = {}
    p = os.path.join(meta, "ab_partitions.txt")
    have = [l.strip() for l in open(p) if l.strip()]
    writes[p] = "\n".join(have + [n for n in names if n not in have]) + "\n"
    for fn in ("misc_info.txt", "dynamic_partitions_info.txt"):
        p = os.path.join(meta, fn)
        if not os.path.exists(p):
            continue
        out, seen = [], set()
        for line in open(p).read().splitlines():
            k, sep, v = line.partition("=")
            if sep and k in ("dynamic_partition_list", f"super_{group}_partition_list"):
                parts = v.split()
                parts += [n for n in names if n not in parts]
                v = " ".join(sorted(parts) if k == "dynamic_partition_list" else parts)
                seen.add(k)
                line = f"{k}={v}"
            out.append(line)
        missing = {"dynamic_partition_list", f"super_{group}_partition_list"} - seen
        if missing:
            raise SystemExit(f"vblobs: {fn} has no {', '.join(sorted(missing))}")
        writes[p] = "\n".join(out) + "\n"
    for p, text in writes.items():
        with open(p, "w") as f:
            f.write(text)


# --- check-release -----------------------------------------------------------


def check_avb_coverage(dev: Device, target: str) -> bool:
    """Verify every ours_dynamic partition (e.g. my_product) is covered by a
    matching hashtree descriptor in our vbmeta / vbmeta_system chain."""
    ours = ours_dynamic(dev)
    if not ours:
        return True
    if os.path.isdir(target):
        def read_img(name: str) -> bytes | None:
            p = os.path.join(target, "IMAGES", f"{name}.img")
            if not os.path.exists(p):
                return None
            with open(p, "rb") as f:
                return f.read()
    else:
        z = zipfile.ZipFile(target)

        def read_img(name: str) -> bytes | None:
            try:
                return z.read(f"IMAGES/{name}.img")
            except KeyError:
                return None

    covered: dict[str, bytes] = {}
    for vb_name in ("vbmeta", "vbmeta_system"):
        raw = read_img(vb_name)
        if raw is None:
            print(f"  MISSING  {vb_name} (required to verify {', '.join(ours)})")
            return False
        covered.update(hashtree_digests(raw))

    bad = 0
    for name in ours:
        img = read_img(name)
        if img is None:
            print(f"  MISSING  {name}")
            bad += 1
            continue
        if name not in covered:
            print(f"  UNCOVERED {name} (not in vbmeta/vbmeta_system hashtree descriptors)")
            bad += 1
            continue
        try:
            footer_digests = hashtree_digests(footer_vbmeta(img))
        except ValueError as e:
            print(f"  BAD_AVB  {name} ({e})")
            bad += 1
            continue
        if footer_digests.get(name) != covered[name]:
            print(f"  MISMATCH {name} (vbmeta root digest != {name}.img AVB footer)")
            bad += 1
            continue
        print(f"  avb-ok   {name} (root {covered[name].hex()[:16]})")
    return bad == 0


def check_release(dev: Device, target: str) -> bool:
    """Every stock image in a target-files dir or zip (IMAGES/) must be
    byte-identical to the verified dump, and every ours_dynamic partition
    (my_product) must be covered by our vbmeta / vbmeta_system chain."""
    meta = dump_meta(dev)
    bad = 0
    if os.path.isdir(target):
        def digest(name):
            p = os.path.join(target, "IMAGES", f"{name}.img")
            return sha256_file(p) if os.path.exists(p) else None
    else:
        z = zipfile.ZipFile(target)

        def digest(name):
            try:
                info = z.getinfo(f"IMAGES/{name}.img")
            except KeyError:
                return None
            h = hashlib.sha256()
            with z.open(info) as f:
                while b := f.read(CHUNK):
                    h.update(b)
            return h.hexdigest()
    for name in stock_images(dev):
        want = expected_sha256(dev, name, meta)
        got = digest(name)
        state = "ok" if got == want else ("MISSING" if got is None else "MISMATCH")
        if state != "ok":
            bad += 1
        print(f"  {state:8} {name}")
    print(f"check-release: {len(stock_images(dev)) - bad}/{len(stock_images(dev))} stock images byte-identical")
    avb_ok = check_avb_coverage(dev, target)
    return bad == 0 and avb_ok


# --- partition lists for the flash scripts -----------------------------------

OUR_DYNAMIC = ["system", "system_ext", "product"]


def lists(dev: Device, what: str) -> bool:
    """Print one partition list, one name per line:
    firmware       A/B partitions releases never touch
    dynamic        logical partitions a release ships (ours + stock)
    static         non-logical partitions a release ships (stock + our vbmetas)
    dropped        stock logical partitions a release removes
    stock-dynamic  every logical partition of the stock dump
    stock-static   every non-firmware, non-logical A/B partition of the stock dump"""
    r = release_cfg(dev)
    out = {
        "firmware": firmware_partitions(dev),
        "dynamic": OUR_DYNAMIC + ours_dynamic(dev) + list(r["stock_dynamic"]),
        "static": list(r["stock_static"]) + ["vbmeta_system", "vbmeta"],
        "dropped": list(r.get("dropped", [])),
        "stock-dynamic": OUR_DYNAMIC + ours_dynamic(dev) + list(r["stock_dynamic"]) + list(r.get("dropped", [])),
        "stock-static": list(r["stock_static"]) + ["vbmeta_system", "vbmeta"],
    }
    if what not in out:
        print(f"vblobs: list what? {' '.join(out)}")
        return False
    print("\n".join(out[what]))
    return True
