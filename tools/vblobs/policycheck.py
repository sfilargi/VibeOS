# SPDX-License-Identifier: Apache-2.0
"""policy-check: compile our SELinux policy with the stock vendor policy, as init will.

On the phone init compiles plat + system_ext + product policy (ours) with the
vendor and odm policy (stock) on every boot; a policy that does not compile
stops the boot, and on an unattended phone the A/B fallback is the only way
back. The AOSP build checks our half alone. This step checks the whole: the
same files init picks (system/core/init/selinux.cpp), the same secilc flags,
the stock vendor half read from the staged, dump-verified images; then the
merged property contexts (property_info_checker) and file contexts (checkfc)
against the result.

Step:
  policy-check   needs a build of vibeos_<dev> (out/target/product/<dev>)
"""

import os
import re
import subprocess
import tempfile

from .config import SRC, Device, tool
from .release import images_dir
from .sepolicy import _read_from_image

SEL = "etc/selinux"


def _check_nonempty_mappings(cils_paths: list[str], plat_pub_cil: str, vendor_cil: str,
                             ver: str, ctx_texts: dict[str, str]) -> list[str]:
    """Return sorted versioned types that vendor contexts or typetransitions
    depend on but that have no non-empty (typeattributeset <t>_<ver> (...))
    in the compiled CIL set (catching silent empty-attribute breaks)."""
    ver_attrs = set(re.findall(rf"\(typeattribute\s+([A-Za-z0-9_]+)_{re.escape(ver)}\)", plat_pub_cil))
    if not ver_attrs:
        return []
    parts = []
    for p in cils_paths:
        with open(p) as f:
            parts.append(f.read())
    combined = "\n".join(parts)
    mapped = set(re.findall(rf"\(typeattributeset\s+([A-Za-z0-9_]+)_{re.escape(ver)}\s+\([^)]+\)\)", combined))
    vendor_types = set(re.findall(r"\(type\s+([A-Za-z0-9_]+)\)", vendor_cil))

    needed: set[str] = set()
    for text in ctx_texts.values():
        for line in text.splitlines():
            line = line.split("#", 1)[0].strip()
            if not line:
                continue
            m = re.search(r"u:object_r:([A-Za-z0-9_]+):s0", line)
            if m:
                needed.add(m.group(1))
    # Also require typetransition targets (e.g. vendor daemon domains declared in
    # system_ext/public such as edgetpu_tachyon_server) to be mapped or defined.
    for target in re.findall(r"\(typetransition\s+\S+\s+\S+\s+\S+\s+([A-Za-z0-9_]+)\)", vendor_cil):
        if target not in vendor_types:
            needed.add(target)

    return sorted((needed & ver_attrs) - mapped)


def policy_check(dev: Device) -> bool:
    out = os.path.join(SRC, "out/target/product", dev.codename)
    imgs = images_dir(dev)
    vend = _read_from_image(os.path.join(imgs, "vendor.img"), [
        f"/{SEL}/plat_sepolicy_vers.txt", f"/{SEL}/genfs_labels_version.txt", f"/{SEL}/plat_pub_versioned.cil",
        f"/{SEL}/vendor_sepolicy.cil", f"/{SEL}/vendor_property_contexts", f"/{SEL}/vendor_file_contexts",
        f"/{SEL}/vendor_service_contexts", f"/{SEL}/vendor_hwservice_contexts", f"/{SEL}/vndservice_contexts"])
    ver = vend[f"/{SEL}/plat_sepolicy_vers.txt"].strip()
    genfs = vend[f"/{SEL}/genfs_labels_version.txt"].strip()

    def ours(part: str, name: str) -> str | None:
        p = os.path.join(out, part, SEL, name)
        return p if os.path.exists(p) else None

    with tempfile.TemporaryDirectory() as tmp:
        def stock_file(name: str) -> str:
            p = os.path.join(tmp, os.path.basename(name))
            with open(p, "w") as f:
                f.write(vend[f"/{SEL}/{name}"])
            return p

        required = [ours("system", "plat_sepolicy.cil"), ours("system", f"mapping/{ver}.cil")]
        if None in required:
            print(f"vblobs: no built policy under {out} (build vibeos_{dev.codename} first)")
            return False
        cils = required + [ours("system", f"mapping/{ver}.compat.cil"),
                           ours("system_ext", "system_ext_sepolicy.cil"),
                           ours("system_ext", f"mapping/{ver}.cil"),
                           ours("system_ext", f"mapping/{ver}.compat.cil"),
                           ours("product", "product_sepolicy.cil"),
                           ours("product", f"mapping/{ver}.cil"),
                           stock_file("plat_pub_versioned.cil"), stock_file("vendor_sepolicy.cil"),
                           ours("system", f"plat_sepolicy_genfs_{genfs}.cil")]
        cils = [c for c in cils if c]
        policy = os.path.join(tmp, "policy")
        r = subprocess.run([tool("secilc"), "-m", "-M", "true", "-G", "-N", "-c", "30",
                            *cils, "-o", policy, "-f", "/dev/null"], capture_output=True, text=True)
        if r.returncode:
            print(f"policy-check: secilc failed:\n{r.stderr.strip()}")
            return False
        print(f"policy-check: policy compiles ({len(cils)} CIL files, vendor {ver}, genfs {genfs})")

        missing_map = _check_nonempty_mappings(
            cils,
            vend[f"/{SEL}/plat_pub_versioned.cil"],
            vend[f"/{SEL}/vendor_sepolicy.cil"],
            ver,
            {
                "vendor_file_contexts": vend[f"/{SEL}/vendor_file_contexts"],
                "vendor_property_contexts": vend[f"/{SEL}/vendor_property_contexts"],
                "vendor_service_contexts": vend[f"/{SEL}/vendor_service_contexts"],
            },
        )
        if missing_map:
            print(f"policy-check: empty {ver} mappings for vendor-referenced types: {', '.join(missing_map)}")
            return False
        print(f"policy-check: vendor context/transition mappings ({ver}) non-empty OK")

        pcs = [c for c in (ours("system", "plat_property_contexts"),
                           ours("system_ext", "system_ext_property_contexts"),
                           ours("product", "product_property_contexts")) if c]
        pcs.append(stock_file("vendor_property_contexts"))
        r = subprocess.run([tool("property_info_checker"), policy, *pcs], capture_output=True, text=True)
        if r.returncode:
            print(f"policy-check: property contexts:\n{(r.stdout + r.stderr).strip()}")
            return False
        print(f"policy-check: {len(pcs)} property_contexts files OK")

        fcs = [c for c in (ours("system", "plat_file_contexts"),
                           ours("system_ext", "system_ext_file_contexts"),
                           ours("product", "product_file_contexts")) if c]
        fcs.append(stock_file("vendor_file_contexts"))
        for fc in fcs:
            r = subprocess.run([tool("checkfc"), "-e", policy, fc], capture_output=True, text=True)
            if r.returncode:
                print(f"policy-check: {fc}:\n{(r.stdout + r.stderr).strip()}")
                return False
        print(f"policy-check: {len(fcs)} file_contexts files OK")

        for flag, name in (("-s", "vendor_service_contexts"),
                           ("-l", "vendor_hwservice_contexts"),
                           ("-v", "vndservice_contexts")):
            ctx = stock_file(name)
            r = subprocess.run([tool("checkfc"), flag, policy, ctx], capture_output=True, text=True)
            if r.returncode:
                print(f"policy-check: {name}:\n{(r.stdout + r.stderr).strip()}")
                return False
        print("policy-check: vendor service/hwservice/vndservice contexts OK")
    return True
