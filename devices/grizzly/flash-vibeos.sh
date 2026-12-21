#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# First install of a signed VibeOS release on a Google Pixel 11 Pro (grizzly).
# Run from the AOSP tree root:
#   VIBEOS_SERIAL=<serial> vendor/vibeos/devices/grizzly/flash-vibeos.sh <build>
#   FLASH_DRY_RUN=1 VIBEOS_SERIAL=<serial> vendor/vibeos/devices/grizzly/flash-vibeos.sh <build>
#   SLOT=b VIBEOS_SERIAL=<serial> vendor/vibeos/devices/grizzly/flash-vibeos.sh <build>
#
# Modelled on vendor/vibeos/devices/macan/flash-vibeos.sh:1-49 and reusing
# vendor/vibeos/devices/grizzly/fastboot-lib.sh.
#
# Flashes our system/system_ext/product and vbmeta/vbmeta_system plus the
# byte-identical stock vendor/dlkm/boot-chain images from
# /releases/grizzly/<build>/images onto the target slot (default: current-slot,
# which flash-stock.sh leaves with matching CP4A.261205.008.B2 bootloader and
# radio). Firmware is never shipped or flashed (ship_firmware=false).
# Then userdata and metadata are wiped (new platform keys), the target slot is
# activated, and the device reboots. Undo with flash-stock.sh.
#
# Safety guarantees:
# - Requires explicit VIBEOS_SERIAL, product=grizzly, unlocked=yes, fastboot >= 33.0.1.
# - Anti-rollback + minimum-firmware guard against CP4A.261205.008.B2 bootloader/baseband.
# - Cancels stale Virtual A/B snapshots and removes *-cow partitions before flashing.
# - Never flashes firmware partitions (bootloader/radio stay as flashed on the phone).
# - Never passes --disable-verity or --disable-verification.
# - Never locks the bootloader.
set -euo pipefail

n=${1:?usage: flash-vibeos.sh <build>}
. "$(dirname "$0")/fastboot-lib.sh"

RELEASES_HOST="${RELEASES_HOST:-$HOME/.cache/vibeos/releases}"
RELEASES_CONTAINER="${RELEASES_CONTAINER:-/releases}"
IMG_HOST="$RELEASES_HOST/$DEVICE/$n/images"
IMG="$RELEASES_CONTAINER/$DEVICE/$n/images"
[ -f "$IMG_HOST/vbmeta.img" ] || { echo "no signed release $n (missing $IMG_HOST/vbmeta.img)" >&2; exit 1; }

say "check fastboot version"
check_fastboot_version

say "wait for bootloader on $VIBEOS_SERIAL"
wait_fastboot no
require_grizzly_unlocked

say "anti-rollback and firmware check"
check_anti_rollback "$BOOTLOADER_VER" "$RADIO_VER"
require_min_firmware "$BOOTLOADER_VER" "$RADIO_VER"

SLOT="${SLOT:-$(getvar current-slot)}"
case "$SLOT" in
  a|b) ;;
  *) echo "invalid or unknown target slot '${SLOT:-}' (expected a or b)" >&2; exit 1 ;;
esac
echo "target slot: $SLOT"

# Boot chain and vbmeta are written from the bootloader, before fastbootd:
# Pixel fastbootd does not expose vendor_boot (flashing it there fails with
# "No such file or directory"). Same order as Google's factory image,
# image-grizzly-cp4a.261205.008.b2.zip:fastboot-info.txt (boot, init_boot,
# dtbo, vendor_kernel_boot, pvmfw, vendor_boot, vbmeta*, then
# `reboot fastboot` and the logical partitions).
say "boot chain and vbmeta (slot $SLOT, bootloader)"
static_parts=$(list static)
[ -n "$static_parts" ] || { echo "empty static partition list for $DEVICE" >&2; exit 1; }
for p in $static_parts; do
  fb flash "${p}_$SLOT" "$IMG/$p.img"
done

say "to fastbootd"
to_fastbootd

say "clear COW and dropped logical partitions"
drop_cow
existing=$(logical)
dropped_parts=$(list dropped)
for p in $dropped_parts; do
  if grep -qx "${p}_$SLOT" <<<"$existing"; then
    fb delete-logical-partition "${p}_$SLOT"
  fi
done

say "logical partitions (slot $SLOT)"
existing=$(logical)
dynamic_parts=$(list dynamic)
[ -n "$dynamic_parts" ] || { echo "empty dynamic partition list for $DEVICE" >&2; exit 1; }
for p in $dynamic_parts; do
  grep -qx "${p}_$SLOT" <<<"$existing" || fb create-logical-partition "${p}_$SLOT" 0
  fb flash "${p}_$SLOT" "$IMG/$p.img"
done

say "wipe userdata and metadata"
fb -w

say "set active slot $SLOT and reboot"
fb set_active "$SLOT"
fb reboot
