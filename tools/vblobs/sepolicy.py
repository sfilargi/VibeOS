# SPDX-License-Identifier: Apache-2.0
"""sepolicy: the system_ext compat mapping the stock vendor policy expects.

The stock vendor policy was built against the OEM platform. That platform's
system_ext public policy declares OEM types (OnePlus: oppo_reserve_file,
oppo_reserve_radio_file, ...), and the vendor's rules name them through the
versioned attributes in vendor/etc/selinux/plat_pub_versioned.cil
(oppo_reserve_file_202504). Only the OEM system_ext mapping file
(system_ext/etc/selinux/mapping/<ver>.cil) puts the types into those
attributes. Without it, every vendor rule written against them matches
nothing: on macan the eSIM HAL, vendor_init, the engineer daemon and
mdm_feature are all denied /mnt/vendor/oplusreserve.

The same OEM system_ext also labels vendor-side objects with those types:
/dev/block/by-name/oplusreserve* (oppo_block_device) holds the signed PCBA
record that subsys_daemon must read before the modem reports the real IMEI,
and ro.build.version.svn & co. are exported_default_prop so vendor daemons may
read them. Unlabelled, macan reports Qualcomm's placeholder IMEI.

Step:
  sepolicy   from the verified stock images, write devices/<dev>/sepolicy/private/:
             compat/<ver>/<ver>.cil  the stock system_ext mapping lines whose
                                     attribute and type the vendor declares
                                     (installed as our system_ext mapping)
             oem_types.te            those types, with their stock AOSP attributes
             file_contexts           stock system_ext labels for vendor-side paths
             property_contexts       stock system_ext labels with an OEM type,
                                     exported_default_prop, or an oplus/oppo name
"""

import os
import re
import subprocess
import tempfile

from .config import Device, tool
from .release import images_dir

SET = re.compile(r"^\(typeattributeset (\S+) \((\S+)\)\)$")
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
        m = SET.match(line)
        if m and m.group(1) in attrs and m.group(2) in types:
            keep[m.group(1)] = m.group(2)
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
VENDOR_PATHS = ("/dev/", "/mnt/vendor/", "/mnt/oplus", "/sys/", "/proc/", "/data/vendor/")
CTX = re.compile(r"u:object_r:([^:\s]+):s0")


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


def file_contexts(stock_fc: str, known: set[str]) -> list[str]:
    out = []
    for l in stock_fc.splitlines():
        f = l.split()
        m = CTX.search(l)
        if f and not l.startswith("#") and f[0].startswith(VENDOR_PATHS) and m and m.group(1) in known:
            out.append(l)
    return out


def property_contexts(stock_pc: str, oem: set[str], platform_types: set[str]) -> list[str]:
    out = []
    for l in stock_pc.splitlines():
        f = l.split()
        m = CTX.search(l)
        if not f or l.startswith("#") or not m:
            continue
        t = m.group(1)
        if t in oem or t == "exported_default_prop" or (
                t in platform_types and re.search(r"oplus|oppo", f[0])):
            out.append(l)
    return out


def target(dev: Device, ver: str) -> str:
    return os.path.join(dev.dir, "sepolicy", "private", "compat", ver, f"{ver}.cil")


def sepolicy(dev: Device) -> bool:
    imgs = images_dir(dev)
    vendor = _read_from_image(os.path.join(imgs, "vendor.img"),
                              ["/etc/selinux/plat_sepolicy_vers.txt", "/etc/selinux/plat_pub_versioned.cil"])
    ver = vendor["/etc/selinux/plat_sepolicy_vers.txt"].strip()
    if not re.fullmatch(r"\d{6}|\d+\.\d+", ver):
        print(f"vblobs: unexpected vendor sepolicy version {ver!r}")
        return False
    stock_se = os.path.join(dev.path("unpacked", "IMAGES"), "system_ext.img")
    stock_map = _read_from_image(stock_se, [f"/etc/selinux/mapping/{ver}.cil"])[f"/etc/selinux/mapping/{ver}.cil"]
    lines = compat_lines(stock_map, vendor["/etc/selinux/plat_pub_versioned.cil"])
    total = sum(1 for l in stock_map.splitlines() if SET.match(l))
    se = _read_from_image(stock_se, ["/etc/selinux/system_ext_sepolicy.cil", "/etc/selinux/system_ext_file_contexts",
                                     "/etc/selinux/system_ext_property_contexts"])
    plat = _platform_policy()
    plat_types = set(re.findall(r"^\(type (\S+)\)$", plat, re.M))
    plat_attrs = set(re.findall(r"^\(typeattribute (\S+)\)$", plat, re.M))
    oem = mapped_types(lines)
    decls = type_decls(oem, se["/etc/selinux/system_ext_sepolicy.cil"], plat_attrs)
    fcs = file_contexts(se["/etc/selinux/system_ext_file_contexts"], oem | plat_types)
    pcs = property_contexts(se["/etc/selinux/system_ext_property_contexts"], oem, plat_types)

    base = os.path.join(dev.dir, "sepolicy", "private")
    head = f"Generated by vblobs sepolicy from {dev.build} (stock system_ext). Do not edit."
    outputs = {
        target(dev, ver): (";; " + head, lines),
        os.path.join(base, "oem_types.te"): ("# " + head, decls),
        os.path.join(base, "file_contexts"): ("# " + head, fcs),
        os.path.join(base, "property_contexts"): ("# " + head, pcs),
    }
    for path, (h, body) in outputs.items():
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w") as f:
            f.write(h + "\n" + "\n".join(body) + "\n")
    kept = sum(1 for l in lines if SET.match(l))
    print(f"compat {ver}: {kept} of {total} stock mappings; {len(decls)} types; "
          f"{len(fcs)} file contexts; {len(pcs)} property contexts")
    return True


def _platform_policy() -> str:
    """Our platform's plat_sepolicy.cil (built), for the AOSP types and attributes."""
    from .config import SRC
    import glob
    for p in sorted(glob.glob(os.path.join(SRC, "out/target/product/*/system/etc/selinux/plat_sepolicy.cil"))):
        with open(p) as f:
            return f.read()
    raise SystemExit("vblobs: no built plat_sepolicy.cil under out/ (build first)")
