#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Put the booted slot of a OnePlus 15R (macan) back to stock: every logical
# partition (including the OnePlus my_* ones), the boot chain and the stock
# vbmeta images, all from the AVB-verified dump (`vos stock dump macan`).
# Undoes flash-gsi.sh and flash-vibeos.sh. Run from the tree root.
set -euo pipefail
. "$(dirname "$0")/fastboot-lib.sh"
HOST_STOCK=$HOME/.cache/vibeos/stock/$BUILD/unpacked/IMAGES

say "to fastbootd"
to_fastbootd
drop_cow

say "logical partitions (slot $SLOT)"
existing=$(logical)
for p in $(list stock-dynamic); do
  if ! grep -qx "${p}_$SLOT" <<<"$existing"; then
    fb create-logical-partition "${p}_$SLOT" "$(stat -c %s "$HOST_STOCK/$p.img")"
  fi
  fb flash "$p" "$STOCK/$p.img"
done

say "boot chain and vbmeta (slot $SLOT)"
for p in $(list stock-static); do fb flash "${p}_$SLOT" "$STOCK/$p.img"; done

say "wipe userdata and metadata"
fb -w
fb set_active "$SLOT"
fb reboot
