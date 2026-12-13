# SPDX-License-Identifier: Apache-2.0
"""vblobs: VibeOS proprietary blob and firmware extractor.

    python3 -m vblobs <step> <device>

Steps: fetch, unpack (stock package) or dump (rooted phone), expand, inventory, propose, generate, verify, all
(all = expand .. verify; fetch/unpack/dump are separate because they are slow
and touch the network or the phone).
"""

import argparse
import sys

from . import dump, generate, images, inventory, propose, stock, verify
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
}
ALL = ["expand", "inventory", "propose", "generate", "verify"]


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="vblobs", description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("step", choices=list(STEPS) + ["all"])
    ap.add_argument("device")
    args = ap.parse_args(argv)
    dev = load_device(args.device)
    for step in ALL if args.step == "all" else [args.step]:
        print(f"== {step} {dev.codename}", flush=True)
        if STEPS[step](dev) is False:
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
