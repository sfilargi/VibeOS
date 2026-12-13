# SPDX-License-Identifier: Apache-2.0
# Shared helpers for the macan flash scripts (sourced; run from the tree root).
V=./vos
BUILD=CPH2771_17.0.1.200EX01
STOCK=/stock/$BUILD/unpacked/IMAGES            # as seen by the phone container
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
to_fastbootd() {
  if [ -n "$($V fastboot devices 2>/dev/null)" ]; then fb reboot fastboot; else $V adb reboot fastboot; fi
  wait_fastboot yes
  [ "$(getvar current-slot)" = "$SLOT" ] || { echo "current slot is not $SLOT" >&2; exit 1; }
}
list() { $V blobs list macan "$1"; }
logical() { fb getvar all 2>&1 | sed -n 's/^(bootloader) is-logical:\([^:]*\):yes$/\1/p'; }
drop_cow() {  # stale snapshot COW partitions from the last OTA
  fb snapshot-update cancel || true
  for cow in $(logical | grep -- '-cow$' || true); do fb delete-logical-partition "$cow"; done
}
