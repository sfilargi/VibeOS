# SPDX-License-Identifier: Apache-2.0
"""vblobs: VibeOS proprietary blob and firmware extractor.

    python3 -m vblobs <step> <device>

Steps: fetch, unpack (stock package) or dump (rooted phone), expand, inventory, propose, generate, verify, all
(all = expand .. verify; fetch/unpack/dump are separate because they are slow
and touch the network or the phone).

Release steps (see release.py): stage <device>; assemble <device> <target-files dir> <avb key>;
check-release <device> <target-files dir|zip>; firmware <device> (lists the partitions left on the phone);
list <device> firmware|dynamic|static|dropped|stock-dynamic|stock-static;
sepolicy <device> (system_ext compat mapping for the stock vendor policy, see sepolicy.py);
ports <device> (stock system-side files VibeOS carries, see ports.py);
ports-check <device> <target-files dir|zip> (they are still the stock files);
gapps <device>, gapps-check <device> <target-files dir|zip> (Google apps, see gapps.py);
vendor-apps <device> (platform permissions the stock vendor apps keep);
overlays <device> (stock device configuration as source overlays, see overlays.py);
policy-check <device> (compile our policy with the stock vendor policy as init will, see policycheck.py).

Vendor-specific extractors live under tools/vblobs/vendors/<vendor>/ and are discovered
automatically (e.g. carrierconfig, displayconfig, oemprops, rfconfig, touchconfig, chargerconfig).
"""

import argparse
import sys

from . import (
    dump,
    gapps,
    generate,
    images,
    inventory,
    overlays,
    policycheck,
    ports,
    propose,
    release,
    sepolicy,
    stock,
    vendorapps,
    vendors,
    verify,
)
from .config import load_device

CORE_STEPS = {
    "fetch": stock.fetch,
    "unpack": stock.unpack,
    "dump": dump.dump,
    "expand": images.expand,
    "inventory": inventory.run,
    "propose": propose.propose,
    "generate": generate.generate,
    "verify": verify.verify,
    "stage": release.stage,
    "assemble": release.assemble,
    "check-release": release.check_release,
    "firmware": lambda dev, *a: release.lists(dev, "firmware"),
    "list": release.lists,
    "sepolicy": sepolicy.sepolicy,
    "policy-check": policycheck.policy_check,
    "overlays": overlays.overlays,
    "ports": ports.ports,
    "ports-check": ports.ports_check,
    "gapps": gapps.gapps,
    "gapps-check": gapps.gapps_check,
    "vendor-apps": vendorapps.vendor_apps,
}
STEPS = {**CORE_STEPS, **vendors.all_steps()}
ALL = ["expand", "inventory", "propose", "generate", "verify"]


def main(argv=None) -> int:
    steps = {**CORE_STEPS, **vendors.all_steps()}
    ap = argparse.ArgumentParser(prog="vblobs", description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("step", choices=list(steps) + ["all"])
    ap.add_argument("device")
    ap.add_argument("args", nargs="*", help="step arguments (assemble, check-release, ports-check, etc.)")
    args = ap.parse_args(argv)
    dev = load_device(args.device)
    for step in ALL if args.step == "all" else [args.step]:
        fn = CORE_STEPS.get(step) or vendors.step_for_device(dev, step)
        if fn is None:
            vendor = dev.raw.get("vblobs_vendor") or dev.oem
            raise SystemExit(f"vblobs: step {step!r} is not available for {dev.codename} (vendor={vendor})")
        if step not in ("firmware", "list"):
            print(f"== {step} {dev.codename}", flush=True)
        if fn(dev, *args.args) is False:
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
