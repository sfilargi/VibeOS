# SPDX-License-Identifier: Apache-2.0
"""sepolicy: the system_ext compat mapping the stock vendor policy expects.

The stock vendor policy was built against the OEM platform. That platform's
system_ext public policy declares OEM types, and the vendor's rules name them
through the versioned attributes in vendor/etc/selinux/plat_pub_versioned.cil.
Only the OEM system_ext mapping file (system_ext/etc/selinux/mapping/<ver>.cil)
puts the types into those attributes; without it, vendor rules written against
them match nothing.

The same OEM system_ext also labels vendor-side objects (block devices,
mounted vendor directories, and OEM properties) with those types so vendor
daemons can read board/radio calibration data. Device-specific extra vendor
path prefixes are configured in devices/<dev>/device.json under
``sepolicy.extra_vendor_paths``.

Step:
  sepolicy   from the verified stock images (system_ext, product, system), write
             devices/<dev>/sepolicy/private/:
             compat/<ver>/<ver>.cil  the stock system_ext + product mapping lines
                                     whose attribute and type the vendor declares
                                     (installed as our system_ext mapping)
             oem_types.te            those types, with their stock AOSP attributes
             file_contexts           stock labels for vendor-side paths
             property_contexts       stock labels for every name our platform does
                                     not define itself, where the type exists here
           and devices/<dev>/sepolicy/labels-report.txt: the stock property labels
           not carried over, and why. Hand-written policy lives in
           sepolicy/local/ and is never touched.
"""

import glob
import hashlib
import os
import re
import subprocess
import tempfile

from .config import SRC, Device, tool
from .release import images_dir

SET = re.compile(r"^\(typeattributeset (\S+) \(([^()]*)\)\)$")
EXPAND = re.compile(r"^\(expandtypeattribute \((\S+)\) true\)$")
ATTR = re.compile(r"^\(typeattribute (\S+)\)$")


def _read_from_image(img: str, paths: list[str]) -> dict[str, str]:
    """Read text files out of an EROFS image (fsck.erofs, compressed files)."""
    out = {}
    with tempfile.TemporaryDirectory() as d:
        for p in paths:
            dest = os.path.join(d, p.strip("/").replace("/", "_"))
            subprocess.run([tool("fsck.erofs"), f"--extract={dest}", f"--path={p}", "--no-preserve",
                            img], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            with open(dest, encoding="utf-8") as f:
                out[p] = f.read()
    return out


def compat_lines(stock_map: str, vendor_pub: str) -> list[str]:
    """The stock system_ext mapping, restricted to what the vendor policy declares.

    For each kept versioned attribute, the stock typeattributeset /
    expandtypeattribute / typeattribute lines. The types themselves are
    declared by oem_types.te (as the stock system_ext policy does; the vendor's
    plat_pub_versioned.cil declares them too, init allows that)."""
    types = set(re.findall(r"^\(type (\S+)\)$", vendor_pub, re.M))
    attrs = set(re.findall(r"^\(typeattribute (\S+)\)$", vendor_pub, re.M))
    keep = {}
    for line in stock_map.splitlines():
        if not line.startswith("(typeattributeset "):
            continue
        m = SET.match(line)
        if not m:
            raise SystemExit(f"vblobs: stock mapping line not understood: {line}")
        if m.group(1) not in attrs:
            continue
        members = m.group(2).split()
        if len(members) != 1:
            raise SystemExit(f"vblobs: stock mapping {m.group(1)} has {len(members)} members "
                             f"({' '.join(members)}); compat_lines handles one")
        if members[0] in types:
            keep[m.group(1)] = members[0]
    out = []
    for line in stock_map.splitlines():
        m = SET.match(line) or EXPAND.match(line) or ATTR.match(line)
        if m and m.group(1) in keep:
            out.append(line)
    return out


# AOSP attributes carried over from the stock declarations. Domain-ish ones are
# left out: the OEM daemons they describe do not exist on VibeOS.
ATTRS = {"file_type", "mlstrustedobject", "property_type", "system_property_type", "data_file_type",
         "core_data_file_type", "system_public_property_type", "system_internal_property_type",
         "system_restricted_property_type", "service_manager_type", "fs_type", "system_file_type",
         "proc_type", "sysfs_type", "dev_type", "system_api_service", "app_api_service",
         "hwservice_manager_type", "hal_service_type", "protected_service", "protected_hwservice",
         "coredomain_hwservice", "coredomain_socket"}
VENDOR_PATHS = ("/dev/", "/mnt/vendor/", "/sys/", "/proc/", "/data/vendor/")
CTX = re.compile(r"u:object_r:([^:\s]+):s0")


def vendor_paths_for_device(dev: Device | None = None) -> tuple[str, ...]:
    extra = ()
    if dev is not None:
        extra = tuple((dev.raw.get("sepolicy") or {}).get("extra_vendor_paths") or ())
    return VENDOR_PATHS + extra


def mapped_types(compat: list[str]) -> set[str]:
    return {SET.match(l).group(2) for l in compat if SET.match(l)}


def type_decls(types: set[str], stock_se: str, platform_attrs: set[str]) -> list[str]:
    mem = {t: set() for t in types}
    for a, body in re.findall(r"^\(typeattributeset (\S+) \((.*)\)\)$", stock_se, re.M):
        if a in ATTRS and a in platform_attrs:
            for t in body.split():
                if t in mem:
                    mem[t].add(a)
    return [f"type {t}{''.join(', ' + a for a in sorted(mem[t]))};" for t in sorted(types)]


def file_contexts(stock_fc: str, known: set[str],
                  vendor_paths: tuple[str, ...] = VENDOR_PATHS) -> list[str]:
    out = []
    for l in stock_fc.splitlines():
        f = l.split()
        m = CTX.search(l)
        if f and not l.startswith("#") and f[0].startswith(vendor_paths) and m and m.group(1) in known:
            out.append(l)
    return out


def property_contexts(stock_pcs: list[str], oem: set[str], platform_types: set[str],
                      ours: set[str]) -> tuple[list[str], list[str]]:
    """Stock labels for the names our own contexts do not define, where the type
    exists here (OEM or platform). The stock vendor policy and binaries were
    validated against exactly these labels. The first stock file naming a
    property wins; `ours`: names our built platform/system contexts define."""
    out, residue, seen = [], [], set()
    for stock_pc in stock_pcs:
        for l in stock_pc.splitlines():
            f = l.split()
            m = CTX.search(l)
            if not f or l.startswith("#") or not m or f[0] in seen:
                continue
            seen.add(f[0])
            t = m.group(1)
            if f[0] in ours:
                continue                      # defined by our platform: theirs wins
            if t in oem or t in platform_types:
                out.append(l)
            else:
                residue.append(f"{f[0]}: stock type {t} not in this policy")
    return out, residue


def target(dev: Device, ver: str) -> str:
    return os.path.join(dev.dir, "sepolicy", "private", "compat", ver, f"{ver}.cil")


def _names(contexts: str) -> set[str]:
    return {l.split()[0] for l in contexts.splitlines() if l.strip() and not l.startswith("#")}


def sepolicy(dev: Device) -> bool:
    imgs = images_dir(dev)
    vendor = _read_from_image(os.path.join(imgs, "vendor.img"),
                              ["/etc/selinux/plat_sepolicy_vers.txt", "/etc/selinux/plat_pub_versioned.cil"])
    ver = vendor["/etc/selinux/plat_sepolicy_vers.txt"].strip()
    if not re.fullmatch(r"\d{6}|\d+\.\d+", ver):
        print(f"vblobs: unexpected vendor sepolicy version {ver!r}")
        return False
    stock = dev.path("unpacked", "IMAGES")
    sel = "/etc/selinux"
    se = _read_from_image(os.path.join(stock, "system_ext.img"),
                          [f"{sel}/mapping/{ver}.cil", f"{sel}/system_ext_sepolicy.cil",
                           f"{sel}/system_ext_file_contexts", f"{sel}/system_ext_property_contexts"])
    pr = _read_from_image(os.path.join(stock, "product.img"),
                          [f"{sel}/mapping/{ver}.cil", f"{sel}/product_sepolicy.cil",
                           f"{sel}/product_file_contexts", f"{sel}/product_property_contexts"])
    sy = _read_from_image(os.path.join(stock, "system.img"), [f"/system{sel}/plat_property_contexts"])
    stock_map = se[f"{sel}/mapping/{ver}.cil"] + "\n" + pr[f"{sel}/mapping/{ver}.cil"]
    lines = compat_lines(stock_map, vendor["/etc/selinux/plat_pub_versioned.cil"])
    total = sum(1 for l in stock_map.splitlines() if l.startswith("(typeattributeset "))

    plat, plat_path, ours = _platform_policy(dev)
    plat_types = set(re.findall(r"^\(type (\S+)\)$", plat, re.M))
    plat_attrs = set(re.findall(r"^\(typeattribute (\S+)\)$", plat, re.M))
    oem = mapped_types(lines)
    decls = type_decls(oem, se[f"{sel}/system_ext_sepolicy.cil"] + "\n" + pr[f"{sel}/product_sepolicy.cil"],
                       plat_attrs)
    fcs = file_contexts(se[f"{sel}/system_ext_file_contexts"] + "\n" + pr[f"{sel}/product_file_contexts"],
                        oem | plat_types, vendor_paths_for_device(dev))
    pcs, residue = property_contexts([se[f"{sel}/system_ext_property_contexts"],
                                      pr[f"{sel}/product_property_contexts"],
                                      sy[f"/system{sel}/plat_property_contexts"]], oem, plat_types, ours)

    base = os.path.join(dev.dir, "sepolicy", "private")
    with open(plat_path, "rb") as f:
        plat_sum = hashlib.sha256(f.read()).hexdigest()[:16]
    head = (f"Generated by vblobs sepolicy from {dev.build} (stock system_ext, product, system) "
            f"against {os.path.relpath(plat_path, SRC)} ({plat_sum}). Do not edit.")
    outputs = {
        target(dev, ver): (";; " + head, lines),
        os.path.join(base, "oem_types.te"): ("# " + head, decls),
        os.path.join(base, "file_contexts"): ("# " + head, fcs),
        os.path.join(base, "property_contexts"): ("# " + head, pcs),
        os.path.join(dev.dir, "sepolicy", "labels-report.txt"):
            ("# " + head + "\n# Stock property labels not carried over.", residue),
    }
    for path, (h, body) in outputs.items():
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w") as f:
            f.write(h + "\n" + "\n".join(body) + "\n")
    kept = sum(1 for l in lines if SET.match(l))
    print(f"compat {ver}: {kept} of {total} stock mappings; {len(decls)} types; "
          f"{len(fcs)} file contexts; {len(pcs)} property contexts ({len(residue)} not carried)")
    return True


def _platform_policy(dev: Device) -> tuple[str, str, set[str]]:
    """This device's built plat_sepolicy.cil, its path, and the property names
    our own platform and system_ext contexts define."""
    sel = os.path.join(SRC, "out/target/product", dev.codename, "system/etc/selinux")
    p = os.path.join(sel, "plat_sepolicy.cil")
    if not os.path.exists(p):
        raise SystemExit(f"vblobs: {p} missing; build vibeos_{dev.codename} (m selinux_policy) first")
    with open(p) as f:
        cil = f.read()
    ours = set()
    with open(os.path.join(sel, "plat_property_contexts")) as f:
        ours |= _names(f.read())
    for d in glob.glob(os.path.join(SRC, "vendor/vibeos/sepolicy/*/property_contexts")):
        with open(d) as f:
            ours |= _names(f.read())
    return cil, p, ours
