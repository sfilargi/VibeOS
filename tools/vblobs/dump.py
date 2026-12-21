# SPDX-License-Identifier: Apache-2.0
"""dump: read the stock partitions straight off a rooted phone.

Produces the same layout as `stock unpack` (unpacked/IMAGES/<name>.img,
unpacked/META/ab_partitions.txt), so expand..verify run unchanged, and then
proves every image is the phone's own with AVB:

* the vbmeta chain we read must hash to the phone's ro.boot.vbmeta.digest
  (the bootloader computed that from flash on this boot), and
* every image must verify against that chain (avbtool verify_image), which
  covers hash partitions (boot, vendor_boot, dtbo, ...) and the hashtree
  roots of vendor, odm, system, ...

Only the booted slot is read. Logical partitions come from
/dev/block/mapper/<name><slot>; physical ones from /dev/block/by-name.
Slotless partitions are device-unique (persist, modem NV, ...): they go to
private/ for backup only, never into the pipeline or git.

init_boot on the phone is Magisk-patched (that is how we have root), so the
pipeline gets the verified stock copy given by device.json
"stock"."init_boot", and the AVB check uses that copy.

Runs in the vibeos-phone container (adb on PATH via HOST_TOOLS).
"""

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys

from .config import SRC, Device, tool
from .stock import _make_readonly

CHUNK = 1 << 20
# Slotless partitions we never read: the user's data, the raw container of
# the logical partitions (read per partition instead), and scratch space.
SKIP = {"userdata", "super", "metadata"}
PRIVATE_MAX = 512 << 20


def _adb(*args: str, **kw) -> subprocess.CompletedProcess:
    return subprocess.run([tool("adb"), *args], check=True, **kw)


def _sh(cmd: str) -> str:
    return _adb("shell", cmd, capture_output=True, text=True).stdout


def _su(cmd: str) -> str:
    out = _adb("exec-out", f"su -c '{cmd}'", capture_output=True, text=True).stdout
    return out


def _props() -> dict[str, str]:
    props = {}
    for m in re.finditer(r"^\[([^\]]+)\]: \[(.*)\]$", _sh("getprop"), re.M):
        props[m.group(1)] = m.group(2)
    return props


def build_name(props: dict[str, str]) -> str:
    """Sanitize a stock display version into a filesystem-safe build directory name."""
    return re.sub(r"[()]", "", props["ro.build.display.id"])


def _sizes(glob: str) -> dict[str, int]:
    out = _su(f"for f in {glob}; do echo $(basename $f) $(blockdev --getsize64 $f); done")
    sizes = {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 2 and parts[1].isdigit():
            sizes[parts[0]] = int(parts[1])
    return sizes


def _read(devnode: str, size: int, out: str) -> str:
    """Stream a block device to out; check our sha256 against the phone's."""
    want = _su(f"sha256sum {devnode}").split()[0]
    h = hashlib.sha256()
    tmp = out + ".part"
    with open(tmp, "wb") as w:
        p = subprocess.Popen([tool("adb"), "exec-out", f"su -c 'cat {devnode}'"],
                             stdout=subprocess.PIPE)
        n = 0
        while chunk := p.stdout.read(CHUNK):
            h.update(chunk)
            w.write(chunk)
            n += len(chunk)
        if p.wait() != 0:
            raise SystemExit(f"dump: reading {devnode} failed")
    got = h.hexdigest()
    if n != size or got != want:
        raise SystemExit(f"dump: {devnode}: read {n}/{size} bytes, sha256 {got} != phone {want}")
    os.replace(tmp, out)
    return got


def _avb(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run([sys.executable, os.path.join(SRC, "external/avb/avbtool.py"), *args],
                          capture_output=True, text=True)


def avb_check(images: str, want_digest: str) -> bool:
    r = _avb("calculate_vbmeta_digest", "--image", os.path.join(images, "vbmeta.img"),
             "--hash_algorithm", "sha256")
    digest = r.stdout.strip()
    ok = digest == want_digest
    print(f"  vbmeta chain digest {digest} {'==' if ok else '!='} phone {want_digest}")
    r = _avb("verify_image", "--image", os.path.join(images, "vbmeta.img"),
             "--follow_chain_partitions")
    print("  " + (r.stdout + r.stderr).strip().replace("\n", "\n  "))
    return ok and r.returncode == 0


def dump(dev: Device) -> bool:
    props = _props()
    build = build_name(props)
    if build != dev.build:
        raise SystemExit(f"dump: phone runs {build}, device.json expects {dev.build}")
    if _su("id -u").strip() != "0":
        raise SystemExit("dump: no root over adb (su not granted to shell?)")
    if props["ro.boot.vbmeta.digest"] != dev.raw["stock"]["vbmeta_digest"]:
        raise SystemExit("dump: phone's vbmeta digest differs from the one recorded on a locked boot")
    slot = props["ro.boot.slot_suffix"]
    stock_init_boot = os.path.join(dev.work, dev.raw["stock"]["init_boot"])

    dest, private = dev.path("unpacked"), dev.path("private")
    for d in (dest, private):
        if os.path.isdir(d):
            for dirpath, _, files in os.walk(d):
                os.chmod(dirpath, 0o755)
                for n in files:
                    os.chmod(os.path.join(dirpath, n), 0o644)
            shutil.rmtree(d)
    images, meta = os.path.join(dest, "IMAGES"), os.path.join(dest, "META")
    for d in (images, meta, private):
        os.makedirs(d)

    plan = []  # (name, devnode, size, outdir)
    for n, size in sorted(_sizes("/dev/block/mapper/*").items()):
        if n.endswith(slot) and "-" not in n:
            plan.append((n[:-len(slot)], f"/dev/block/mapper/{n}", size, images))
    logical = {p[0] for p in plan}
    skipped = []
    for n, size in sorted(_sizes("/dev/block/by-name/*").items()):
        if n.endswith(slot):
            name = n[:-len(slot)]
            if name not in logical:
                plan.append((name, f"/dev/block/by-name/{n}", size, images))
        elif n.endswith(("_a", "_b")) or n in SKIP:
            continue
        elif size <= PRIVATE_MAX:
            plan.append((n, f"/dev/block/by-name/{n}", size, private))
        else:
            skipped.append(f"{n} ({size >> 20} MiB)")

    record = {"build": build, "slot": slot, "fingerprint": props["ro.build.fingerprint"],
              "vbmeta_digest": props["ro.boot.vbmeta.digest"], "partitions": {}}
    total = sum(p[2] for p in plan)
    print(f"  {len(plan)} partitions, {total / 2**30:.1f} GiB; skipped (too big): {', '.join(skipped) or '-'}")
    for name, node, size, outdir in plan:
        out = os.path.join(outdir, f"{name}.img")
        if outdir == images and name == "init_boot":
            out = os.path.join(private, "init_boot.patched-on-phone.img")
        print(f"  {name:<20} {size >> 20:>6} MiB  {node}", flush=True)
        sha = _read(node, size, out)
        record["partitions"][name] = {"node": node, "size": size, "sha256": sha,
                                      "private": outdir == private}
    shutil.copyfile(stock_init_boot, os.path.join(images, "init_boot.img"))
    record["partitions"]["init_boot"]["pipeline_copy"] = dev.raw["stock"]["init_boot"]

    with open(os.path.join(meta, "ab_partitions.txt"), "w") as f:
        f.write("\n".join(sorted(props["ro.product.ab_ota_partitions"].split(","))) + "\n")
    with open(os.path.join(meta, "props.txt"), "w") as f:
        f.writelines(f"{k}={v}\n" for k, v in sorted(props.items()))
    with open(os.path.join(meta, "lpdump.txt"), "w") as f:
        f.write(_su("lpdump"))
    with open(os.path.join(meta, "dump.json"), "w") as f:
        json.dump(record, f, indent=1, sort_keys=True)

    print("== avb")
    ok = avb_check(images, record["vbmeta_digest"])
    _make_readonly(dest)
    _make_readonly(private)
    print(("ok" if ok else "FAILED") + f": {len(plan)} partitions from the phone into {dest}")
    return ok
