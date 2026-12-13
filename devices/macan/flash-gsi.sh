#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Flash the VibeOS arm64 GSI onto a OnePlus 15R (macan) that runs its stock
# vendor side. Run from the tree root: vendor/vibeos/devices/macan/flash-gsi.sh
#
# Writes only the booted slot: system (ours), vbmeta (stock, verification
# disabled), init_boot (verified stock); then wipes userdata. Everything else
# (vendor, odm, kernel, firmware) stays the phone's own. Undo with
# flash-stock.sh, using the AVB-verified dump in the stock cache.
set -euo pipefail

V=./vos
BUILD=CPH2771_17.0.1.200EX01
STOCK=/stock/$BUILD/unpacked/IMAGES            # paths as seen by the phone container
SYSTEM=/src/out/target/product/generic_arm64/system.img
SLOT=${SLOT:-b}

say() { printf '\n== %s\n' "$*"; }
fb() { $V fastboot "$@"; }
getvar() { fb getvar "$1" 2>&1 | sed -n "s/^$1: *//p" | head -1; }
wait_fastboot() {  # $1 = yes (fastbootd) | no (bootloader)
  for _ in $(seq 1 90); do
    if [ -n "$($V fastboot devices 2>/dev/null)" ] && [ "$(getvar is-userspace)" = "$1" ]; then return; fi
    sleep 2
  done
  echo "timed out waiting for fastboot (is-userspace=$1)" >&2; exit 1
}

[ -f "out/target/product/generic_arm64/system.img" ] || { echo "no system.img; build vibeos_gsi_arm64 first" >&2; exit 1; }

say "to fastbootd"
if [ -n "$($V fastboot devices 2>/dev/null)" ]; then fb reboot fastboot; else $V adb reboot fastboot; fi
wait_fastboot yes
[ "$(getvar current-slot)" = "$SLOT" ] || { echo "current slot is not $SLOT" >&2; exit 1; }

say "snapshot state: $(getvar snapshot-update-status); clearing stale COW partitions"
# The last OTA merged (status none) but left its *-cow partitions in super,
# eating ~5 GiB. Cancelling drops snapshot state; delete any COW left after.
fb snapshot-update cancel || true
for cow in $(fb getvar all 2>&1 | sed -n 's/^(bootloader) is-logical:\([^:]*-cow\):yes$/\1/p'); do
  fb delete-logical-partition "$cow"
done

say "flash system ($(du -h out/target/product/generic_arm64/system.img | cut -f1))"
if ! fb flash system "$SYSTEM"; then
  # super is full of OnePlus partitions: free the preloaded-apps partition
  # (AOSP never mounts it; the verified dump keeps a copy) and retry.
  fb delete-logical-partition "my_stock_$SLOT"
  fb flash system "$SYSTEM"
fi

say "to bootloader"
fb reboot bootloader
wait_fastboot no
fb --disable-verity --disable-verification flash "vbmeta_$SLOT" "$STOCK/vbmeta.img"
fb flash "init_boot_$SLOT" "$STOCK/init_boot.img"

say "wipe userdata"
fb -w

say "reboot"
fb reboot
