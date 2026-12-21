# SPDX-License-Identifier: Apache-2.0
"""myproduct: our own small /my_product, carrying stock files the vendor side reads.

Stock OnePlus has a 3.9 GB /my_product (OnePlus and Google apps, OEM config).
VibeOS does not ship it: the stock vendor fstab overlays its app/, priv-app/,
lib64/ and framework/ into /product, so its apps would be installed. But stock
vendor code reads a few files from it by absolute path, e.g. the display
composer reads the panel's brightness map
(/my_product/vendor/etc/display_apollo_list_<panel>.xml), and without them it
falls back to non-stock behaviour.

So a release ships a VibeOS-built my_product image holding exactly the files
listed in devices/<dev>/my_product.txt, each byte-identical to the stock dump
(sha256 checked), labelled as stock labels them (our file_contexts, the
/my_product lines). assemble adds an AVB hashtree footer signed with our key
and includes my_product's hashtree descriptor in our vbmeta_system image
(chained from vbmeta), so the full AVB chain cryptographically covers
my_product.img. Note: stock vendor_boot's immutable first_stage_ramdisk/fstab.qcom
mounts /my_product with nofail,avb_keys=/vendor/etc/oplus_avb.pubkey (no avb=
flag), so on a relocked bootloader fs_mgr would still require OnePlus's OEM key
unless /my_product is served without a separate logical partition.

  build_image(dev, dest)   stage: extract, check, build my_product.img (unsigned)
  sign_image(img, key)     assemble: add the AVB hashtree footer
"""

import hashlib
import os
import re
import subprocess
import tempfile

from ...config import Device, tool

NAME = "my_product"
MOUNT = "/my_product"


def file_list(dev: Device) -> dict[str, str]:
    """devices/<dev>/my_product.txt: '<path> <sha256>' per line, path relative to /my_product."""
    out = {}
    with open(os.path.join(dev.dir, "my_product.txt")) as f:
        for n, line in enumerate(f, 1):
            line = line.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split()
            if len(parts) != 2 or not re.fullmatch(r"[0-9a-f]{64}", parts[1]):
                raise SystemExit(f"my_product.txt:{n}: expected '<path> <sha256>'")
            path = parts[0].strip("/")
            if ".." in path.split("/") or path in out:
                raise SystemExit(f"my_product.txt:{n}: bad or duplicate path {parts[0]}")
            out[path] = parts[1]
    return out


def contexts(dev: Device) -> list[str]:
    """The /my_product lines of our system_ext file_contexts (the labels stock gives)."""
    p = os.path.join(dev.dir, "sepolicy", "local", "private", "file_contexts")
    lines = [l.strip() for l in open(p) if l.startswith(MOUNT)]
    if not lines:
        raise SystemExit(f"{p}: no {MOUNT} labels")
    return lines


def _extract(img: str, inner: str, dest: str) -> None:
    r = subprocess.run([tool("fsck.erofs"), f"--extract={dest}", f"--path={inner}", "--no-preserve", img],
                       capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(f"myproduct: cannot extract {inner} from {img}: {r.stderr.strip()}")


def _sha(path: str) -> str:
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


def build_image(dev: Device, stock_img: str, dest_img: str) -> bool:
    """Extract the listed files from the (already checked) stock my_product image
    and build a deterministic erofs image of exactly those files."""
    want = file_list(dev)
    with tempfile.TemporaryDirectory() as tmp:
        root = os.path.join(tmp, "root")
        os.makedirs(root)
        for path, sha in sorted(want.items()):
            out = os.path.join(root, path)
            os.makedirs(os.path.dirname(out), exist_ok=True)
            _extract(stock_img, "/" + path, out)
            got = _sha(out)
            if got != sha:
                print(f"myproduct: {path}: sha256 {got} != my_product.txt {sha}")
                return False
            os.chmod(out, 0o644)
        for dirpath, _, _ in os.walk(root):
            os.chmod(dirpath, 0o755)
        ctx = os.path.join(tmp, "file_contexts")
        with open(ctx, "w") as f:
            f.write("\n".join(contexts(dev)) + "\n")
        if os.path.exists(dest_img):
            os.unlink(dest_img)
        # Fixed timestamps, owner and UUID: the same files give the same image,
        # so incrementals carry nothing for an unchanged my_product.
        r = subprocess.run([tool("mkfs.erofs"), "-T", "0", "--all-root",
                            "-U", "00000000-0000-0000-0000-000000000000",
                            f"--mount-point={MOUNT}", f"--file-contexts={ctx}",
                            dest_img, root], capture_output=True, text=True)
        if r.returncode != 0:
            print(f"myproduct: mkfs.erofs failed: {r.stderr.strip()}")
            return False
    print(f"  {NAME:14} {_sha(dest_img)[:16]}  {os.path.getsize(dest_img):>12}  ({len(want)} stock files)")
    return True


BLOCK = 4096


def min_partition_size(image_size: int, max_image_size) -> int:
    """The smallest block-aligned partition size whose max_image_size (what
    avbtool --calc_max_image_size reports: room left after the hashtree and
    footer) holds image_size. max_image_size grows with the partition size."""
    lo = -(-image_size // BLOCK) * BLOCK          # the image alone never fits
    hi = lo + BLOCK
    while max_image_size(hi) < image_size:
        lo, hi = hi, hi + 2 * (hi - lo)
    while hi - lo > BLOCK:                          # max_image_size(lo) < image_size <= max_image_size(hi)
        mid = (lo + hi) // 2 // BLOCK * BLOCK
        if max_image_size(mid) >= image_size:
            hi = mid
        else:
            lo = mid
    return hi


def sign_image(img: str, avb_key: str, algorithm: str = "SHA256_RSA4096") -> None:
    """Add an AVB hashtree footer signed with our key; assemble also includes
    this hashtree descriptor in vbmeta_system so our AVB chain covers
    my_product. Like stock's my_product: sha256 hashtree, no FEC. avbtool sizes
    hashtree footers only from --partition_size, so the partition is the
    smallest that fits (as AOSP's verity_utils computes it). The salt is derived
    from the image so the result is reproducible."""
    with open(img, "rb") as f:
        salt = hashlib.sha256(b"vibeos-my_product" + f.read()).hexdigest()
    common = ["--partition_name", NAME, "--hash_algorithm", "sha256", "--salt", salt,
              "--do_not_generate_fec"]

    def max_image_size(partition_size: int) -> int:
        r = subprocess.run([tool("avbtool"), "add_hashtree_footer", "--partition_size",
                            str(partition_size), "--calc_max_image_size"] + common,
                           check=True, capture_output=True, text=True)
        return int(r.stdout.strip())

    size = min_partition_size(os.path.getsize(img), max_image_size)
    subprocess.run([tool("avbtool"), "add_hashtree_footer", "--image", img,
                    "--partition_size", str(size)] + common +
                   ["--key", avb_key, "--algorithm", algorithm, "--rollback_index", "0"],
                   check=True, stdout=subprocess.DEVNULL)
