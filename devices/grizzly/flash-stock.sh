#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Restore a Google Pixel 11 Pro (grizzly) to the verified stock December
# CP4A.261205.008.B2 factory image via `./vos fastboot` (container paths).
# Run from the AOSP tree root:
#   VIBEOS_SERIAL=<serial> vendor/vibeos/devices/grizzly/flash-stock.sh
#   FLASH_DRY_RUN=1 VIBEOS_SERIAL=<serial> vendor/vibeos/devices/grizzly/flash-stock.sh
#
# Modelled on vendor/vibeos/devices/macan/flash-stock.sh:1-31 and Google's
# official grizzly factory scripts:
#   grizzly-cp4a.261205.008.b2/flash-all.sh:17-27
#   grizzly-cp4a.261205.008.b2/flash-base.sh:17-26
#   grizzly-cp4a.261205.008.b2/image-grizzly-cp4a.261205.008.b2.zip:fastboot-info.txt:1-22
#
# Note on *.ec.bin (gb00.ec.bin, pi01.ec.bin):
#   The outer factory archive includes gb00.ec.bin and pi01.ec.bin (1 MiB GSC /
#   OpenTitan security chip images), but NEITHER flash-base.sh (lines 1-26) nor
#   flash-all.sh (lines 1-27) nor flash-all.bat (lines 1-27) nor fastboot-info.txt
#   flashes them. Following flash-base.sh and flash-all.sh verbatim, this script
#   does not flash *.ec.bin.
#
# Safety guarantees:
# - Checks the outer factory zip SHA-256 before touching the phone.
# - Requires explicit VIBEOS_SERIAL, product=grizzly, and unlocked=yes.
# - Anti-rollback guard refuses to flash bootloader or radio older than the phone.
# - Does NOT pass --disable-verity or --disable-verification (stock AVB intact).
# - Never locks the bootloader.
set -euo pipefail
. "$(dirname "$0")/fastboot-lib.sh"

# Step 1: verify the outer factory zip SHA-256 BEFORE touching the phone.
say "verify stock factory zip"
verify_stock_zip

# Step 2: check fastboot >= 33.0.1 (flash-all.sh:17-20, flash-base.sh:17-20).
say "check fastboot version"
check_fastboot_version

# Step 3: wait for the target serial in bootloader mode (is-userspace=no),
# confirm product=grizzly and unlocked=yes, and check anti-rollback.
say "wait for bootloader on $VIBEOS_SERIAL"
wait_fastboot no
require_grizzly_unlocked

say "anti-rollback check"
check_anti_rollback "$BOOTLOADER_VER" "$RADIO_VER"

# Step 4: extract only the three files flash-all.sh:21,24,27 uses from the
# verified outer zip into $FACTORY_DIR (/stock/grizzly-<BUILD>/factory).
# Never execute scripts from the zip.
say "stage factory images into $FACTORY_DIR"
stage_cmd=(
  unzip -j -o -d "$FACTORY_DIR" "$STOCK/$FACTORY_ZIP"
  "$FACTORY_SUBDIR/$BOOTLOADER_IMG"
  "$FACTORY_SUBDIR/$RADIO_IMG"
  "$FACTORY_SUBDIR/$IMAGE_ZIP"
)
if [ "$FLASH_DRY_RUN" = "1" ]; then
  printf '[dry-run]'
  printf ' %q' "$V" shell mkdir -p "$FACTORY_DIR"
  printf '\n[dry-run]'
  printf ' %q' "$V" shell "${stage_cmd[@]}"
  printf '\n'
else
  "$V" shell mkdir -p "$FACTORY_DIR"
  "$V" shell "${stage_cmd[@]}"
fi

# Step 5: flash bootloader, then reboot back to bootloader so the new
# bootloader handles the remaining flashes.
# Ref: flash-all.sh:21-23, flash-base.sh:21-23.
say "flash bootloader ($BOOTLOADER_VER)"
fb flash bootloader "$FACTORY_DIR/$BOOTLOADER_IMG"
reboot_wait_bootloader

# Step 6: flash radio (baseband), then reboot back to bootloader so
# android-info.txt `require version-baseband=...` sees the new baseband.
# Ref: flash-all.sh:24-26, flash-base.sh:24-26.
say "flash radio ($RADIO_VER)"
fb flash radio "$FACTORY_DIR/$RADIO_IMG"
reboot_wait_bootloader

# Step 7: flash all boot/vbmeta/super/logical partitions per fastboot-info.txt
# (fastboot automatically transitions to fastbootd for update-super and logical
# partitions, wipes userdata and metadata via -w, and reboots to Android).
# Ref: flash-all.sh:27. No --disable-verity/--disable-verification; never lock.
say "flash OS/vendor/boot images and wipe userdata ($IMAGE_ZIP)"
fb -w update "$FACTORY_DIR/$IMAGE_ZIP"

say "done"
