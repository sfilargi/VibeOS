#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# First install of a signed VibeOS release on a OnePlus 15R (macan), all from
# fastbootd. Run from the tree root:
#   vendor/vibeos/devices/macan/flash-vibeos.sh <build>
#
# Slot b gets the release (vos release sign: /releases/macan/<build>/images):
# our system/system_ext/product and vbmeta/vbmeta_system, plus the stock
# images it ships byte-identical. The OnePlus my_* partitions are deleted
# (releases don't ship them). Slot a gets the stock firmware from the verified
# dump, so both slots match before the first over-the-air update writes slot a.
# Then userdata is wiped (new platform keys). Undo with flash-stock.sh.
set -euo pipefail
n=${1:?usage: flash-vibeos.sh <build>}
. "$(dirname "$0")/fastboot-lib.sh"
IMG=/releases/macan/$n/images
[ -f "$HOME/.cache/vibeos/releases/macan/$n/images/vbmeta.img" ] || { echo "no signed release $n" >&2; exit 1; }

say "to fastbootd"
to_fastbootd

say "clear COW partitions and the OnePlus my_* partitions"
drop_cow
existing=$(logical)
for p in $(list dropped); do
  if grep -qx "${p}_$SLOT" <<<"$existing"; then fb delete-logical-partition "${p}_$SLOT"; fi
done

say "logical partitions (slot $SLOT)"
existing=$(logical)
for p in $(list dynamic); do
  # my_product is not in super until a release creates it.
  grep -qx "${p}_$SLOT" <<<"$existing" || fb create-logical-partition "${p}_$SLOT" 0
  fb flash "$p" "$IMG/$p.img"
done

say "boot chain and vbmeta (slot $SLOT)"
for p in $(list static); do fb flash "${p}_$SLOT" "$IMG/$p.img"; done

say "stock firmware to slot a (from the verified dump; slot b already has it)"
for p in $(list firmware); do fb flash "${p}_a" "$STOCK/$p.img"; done

say "wipe userdata and metadata"
fb -w

say "reboot"
fb set_active "$SLOT"
fb reboot
