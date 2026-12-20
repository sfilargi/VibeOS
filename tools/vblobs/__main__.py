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
oemprops <device> (the OEM radio properties the vendor side reads, see oemprops.py).
ports <device> (stock system-side files VibeOS carries, see ports.py);
ports-check <device> <target-files dir|zip> (they are still the stock files);
vendor-apps <device> (platform permissions the stock vendor apps keep);
rfconfig <device> (the stock SAR HAL contract for devices/<dev>/rfexposure, see rfconfig.py);
touchconfig <device> (the stock touch HAL contract for devices/<dev>/touch, see touchconfig.py);
chargerconfig <device> (the stock charger HAL contract for devices/<dev>/charging, see chargerconfig.py);
displayconfig <device> (the AOSP display config from the stock brightness tables, see displayconfig.py);
overlays <device> (stock device configuration as source overlays, see overlays.py);
policy-check <device> (compile our policy with the stock vendor policy as init will, see policycheck.py);
carrierconfig <device> [list] (convert stock carrier-config XMLs into the AOSP RRO in devices/<dev>/carrierconfig, see carrierconfig.py).
"""

import argparse
import sys

from . import carrierconfig, chargerconfig, displayconfig, dump, generate, images, inventory, oemprops, overlays, policycheck, ports, propose, release, rfconfig, sepolicy, stock, touchconfig, vendorapps, verify
from .config import load_device

STEPS = {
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
    "oemprops": oemprops.oemprops,
    "policy-check": policycheck.policy_check,
    "overlays": overlays.overlays,
    "ports": ports.ports,
    "ports-check": ports.ports_check,
    "vendor-apps": vendorapps.vendor_apps,
    "rfconfig": rfconfig.rfconfig,
    "touchconfig": touchconfig.touchconfig,
    "chargerconfig": chargerconfig.chargerconfig,
    "displayconfig": displayconfig.displayconfig,
    "carrierconfig": carrierconfig.carrierconfig,
}
ALL = ["expand", "inventory", "propose", "generate", "verify"]


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="vblobs", description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("step", choices=list(STEPS) + ["all"])
    ap.add_argument("device")
    ap.add_argument("args", nargs="*", help="step arguments (assemble, check-release, ports-check, carrierconfig)")
    args = ap.parse_args(argv)
    dev = load_device(args.device)
    for step in ALL if args.step == "all" else [args.step]:
        if step not in ("firmware", "list"):
            print(f"== {step} {dev.codename}", flush=True)
        if STEPS[step](dev, *args.args) is False:
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
