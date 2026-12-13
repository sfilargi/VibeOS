#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Put the booted slot of a OnePlus 15R (macan) back to the AVB-verified stock
# images from `vos stock dump macan` (undoes flash-gsi.sh). Run from the tree root.
set -euo pipefail

V=./vos
BUILD=CPH2771_17.0.1.200EX01
STOCK=/stock/$BUILD/unpacked/IMAGES
SLOT=${SLOT:-b}

fb() { $V fastboot "$@"; }
getvar() { fb getvar "$1" 2>&1 | sed -n "s/^$1: *//p" | head -1; }
wait_fastboot() {
  for _ in $(seq 1 90); do
    if [ -n "$($V fastboot devices 2>/dev/null)" ] && [ "$(getvar is-userspace)" = "$1" ]; then return; fi
    sleep 2
  done
  echo "timed out waiting for fastboot (is-userspace=$1)" >&2; exit 1
}

if [ -n "$($V fastboot devices 2>/dev/null)" ]; then fb reboot fastboot; else $V adb reboot fastboot; fi
wait_fastboot yes
fb flash system "$STOCK/system.img"
for p in my_stock; do
  if ! fb getvar "partition-size:${p}_$SLOT" 2>&1 | grep -q 0x; then
    fb create-logical-partition "${p}_$SLOT" "$(stat -c %s ~/.cache/vibeos/stock/$BUILD/unpacked/IMAGES/$p.img)"
  fi
  fb flash "$p" "$STOCK/$p.img"
done
fb reboot bootloader
wait_fastboot no
fb flash "vbmeta_$SLOT" "$STOCK/vbmeta.img"
fb flash "init_boot_$SLOT" "$STOCK/init_boot.img"
fb -w
fb reboot
