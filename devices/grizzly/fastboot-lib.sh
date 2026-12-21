# SPDX-License-Identifier: Apache-2.0
# Shared helpers for the Google Pixel 11 Pro (grizzly) flash scripts
# (sourced; run from the AOSP tree root).
#
# Modelled on:
#   vendor/vibeos/devices/macan/fastboot-lib.sh:1-28
# References:
#   - Stock factory zip grizzly-cp4a.261205.008.b2-factory-9702efe9.zip:
#       grizzly-cp4a.261205.008.b2/flash-all.sh:17-27
#       grizzly-cp4a.261205.008.b2/flash-base.sh:17-26
#       grizzly-cp4a.261205.008.b2/image-grizzly-cp4a.261205.008.b2.zip:android-info.txt:2-4
#   - AOSP fastboot getvar output format:
#       system/core/fastboot/fastboot.cpp:974-984 (DisplayVarOrError)
#   - Phone baseline dump (October CD1A.261005.003):
#       ~/.cache/vibeos/stock/grizzly-baseline-CD1A.261005.003/fastboot-getvar-unlocked.txt:506,546-548

V=${V:-./vos}
DEVICE=grizzly
BUILD=CP4A.261205.008.B2

# Container paths: `vos` mounts ~/.cache/vibeos/stock at /stock in both the
# build container (`vos shell`) and the privileged phone container (`vos fastboot`).
STOCK=${STOCK:-/stock/grizzly-$BUILD}
FACTORY_DIR=${FACTORY_DIR:-$STOCK/factory}
STOCK_JSON=${STOCK_JSON:-/src/vendor/vibeos/devices/grizzly/stock.json}

# Verified December CP4A.261205.008.B2 factory archive and member names
# (from grizzly-cp4a.261205.008.b2/flash-all.sh:21,24,27 and android-info.txt:2-4).
FACTORY_SUBDIR=grizzly-cp4a.261205.008.b2
FACTORY_ZIP=${FACTORY_ZIP:-grizzly-cp4a.261205.008.b2-factory-9702efe9.zip}
# Fallback SHA-256 from v38-common.md when devices/grizzly/stock.json is not yet present;
# the 8-hex prefix `9702efe9` matches the factory zip filename.
FACTORY_SHA256_DEFAULT=9702efe909f31bc974478dd718427db06048cd318d2828033b6cfe34ebc2efd5

BOOTLOADER_IMG=bootloader-grizzly-spacecraft-17.4-16778810.img
BOOTLOADER_VER=spacecraft-17.4-16778810
RADIO_IMG=radio-grizzly-a900a-qpr_261007-261007-m-16537144.img
RADIO_VER=a900a-QPR_261007-261007-M-16537144
IMAGE_ZIP=image-grizzly-cp4a.261205.008.b2.zip

# Set FLASH_DRY_RUN=1 to run read-only device/archive checks and print every
# mutating fastboot/staging command without executing it.
FLASH_DRY_RUN=${FLASH_DRY_RUN:-0}

# Always target an explicit USB serial; never guess a device when multiple
# phones (e.g. macan and grizzly) may be attached.
: "${VIBEOS_SERIAL:?VIBEOS_SERIAL is required (never guess a device; run './vos fastboot devices')}"

say() { printf '\n== %s\n' "$*"; }

# Read-only fastboot query against $VIBEOS_SERIAL (always runs, including in dry-run).
fb_query() { "$V" fastboot -s "$VIBEOS_SERIAL" "$@"; }

# Mutating fastboot command against $VIBEOS_SERIAL (printed only when FLASH_DRY_RUN=1).
fb() {
  if [ "$FLASH_DRY_RUN" = "1" ]; then
    printf '[dry-run]'
    printf ' %q' "$V" fastboot -s "$VIBEOS_SERIAL" "$@"
    printf '\n'
    return 0
  fi
  "$V" fastboot -s "$VIBEOS_SERIAL" "$@"
}

# Read a single fastboot variable (`<var>: <value>` on stderr per
# system/core/fastboot/fastboot.cpp:983); strip CR from docker exec TTYs.
getvar() {
  fb_query getvar "$1" 2>&1 | tr -d '\r' | sed -n "s/^$1: *//p" | head -1
}

# True iff $VIBEOS_SERIAL is listed in `fastboot devices` column 1.
fastboot_device_present() {
  "$V" fastboot devices 2>/dev/null | tr -d '\r' \
    | awk -v s="$VIBEOS_SERIAL" '$1 == s { found=1 } END { exit !found }'
}

# Wait for $VIBEOS_SERIAL in fastboot mode: $1 = no (bootloader) | yes (fastbootd).
# Modelled on devices/macan/fastboot-lib.sh:10-16, scoped to $VIBEOS_SERIAL.
wait_fastboot() {
  local want="$1" tries="${FASTBOOT_WAIT_TRIES:-90}" delay="${FASTBOOT_WAIT_SLEEP:-2}"
  for _ in $(seq 1 "$tries"); do
    if fastboot_device_present && [ "$(getvar is-userspace)" = "$want" ]; then
      return 0
    fi
    sleep "$delay"
  done
  echo "timed out waiting for fastboot device $VIBEOS_SERIAL (is-userspace=$want)" >&2
  return 1
}

# Reboot into the bootloader and wait until it re-enumerates in bootloader mode.
# Ref: flash-all.sh:22-23,25-26 and flash-base.sh:22-23,25-26.
reboot_wait_bootloader() {
  local delay="${REBOOT_SLEEP:-5}"
  fb reboot-bootloader
  if [ "$FLASH_DRY_RUN" = "1" ]; then
    echo "[dry-run] sleep $delay && wait_fastboot no"
    return 0
  fi
  sleep "$delay"
  wait_fastboot no
}

# Enforce fastboot >= 33.0.1 (flash-all.sh:17-20, flash-base.sh:17-20).
check_fastboot_version() {
  local out ver maj min pat
  out=$("$V" fastboot --version 2>&1 | tr -d '\r')
  ver=$(printf '%s\n' "$out" | sed -n 's/^fastboot version \([0-9][0-9]*\.[0-9][0-9]*\.[0-9][0-9]*\).*/\1/p' | head -1)
  if [ -z "$ver" ]; then
    echo "cannot parse fastboot version from: $out" >&2
    return 1
  fi
  IFS=. read -r maj min pat <<<"$ver"
  if (( 10#$maj < 33 || (10#$maj == 33 && 10#$min == 0 && 10#$pat < 1) )); then
    echo "fastboot too old ($ver < 33.0.1); rebuild host fastboot (./vos build fastboot)" >&2
    return 1
  fi
  echo "fastboot version: $ver (>= 33.0.1)"
}

# Verify the attached device is a grizzly with an unlocked bootloader.
require_grizzly_unlocked() {
  local prod unlocked
  prod=$(getvar product)
  unlocked=$(getvar unlocked)
  echo "product: ${prod:-<unknown>}, unlocked: ${unlocked:-<unknown>}"
  if [ "$prod" != "$DEVICE" ]; then
    echo "refusing to flash: device $VIBEOS_SERIAL reports product='${prod:-}', expected '$DEVICE'" >&2
    return 1
  fi
  if [ "$unlocked" != "yes" ]; then
    echo "refusing to flash: bootloader on $VIBEOS_SERIAL is not unlocked (unlocked='${unlocked:-}')" >&2
    return 1
  fi
}

# Extract the trailing numeric build id from a Pixel version-bootloader or
# version-baseband string, e.g.:
#   spacecraft-17.4-16262255          -> 16262255
#   a900a-MP_260716-260716-M-15880348 -> 15880348
version_build_id() {
  local raw="$1" id
  if [[ "$raw" != *-* ]]; then
    echo "cannot parse numeric build id from version string: '$raw'" >&2
    return 1
  fi
  id="${raw##*-}"
  if [[ ! "$id" =~ ^[0-9]+$ ]]; then
    echo "cannot parse numeric build id from version string: '$raw'" >&2
    return 1
  fi
  printf '%s\n' "$id"
}

# Anti-rollback guard: read the phone's version-bootloader and version-baseband,
# print both values alongside targets, and refuse to flash either image if its
# numeric build id is older than what the phone currently runs.
check_anti_rollback() {
  local target_bl="${1:-$BOOTLOADER_VER}" target_bb="${2:-$RADIO_VER}"
  local phone_bl phone_bb phone_bl_id target_bl_id phone_bb_id target_bb_id
  local refused=0

  phone_bl=$(getvar version-bootloader)
  phone_bb=$(getvar version-baseband)

  echo "version-bootloader: phone=${phone_bl:-<unknown>} target=$target_bl"
  echo "version-baseband:   phone=${phone_bb:-<unknown>} target=$target_bb"

  phone_bl_id=$(version_build_id "$phone_bl") || return 1
  target_bl_id=$(version_build_id "$target_bl") || return 1
  phone_bb_id=$(version_build_id "$phone_bb") || return 1
  target_bb_id=$(version_build_id "$target_bb") || return 1

  if (( 10#$target_bl_id < 10#$phone_bl_id )); then
    echo "anti-rollback refusal: target bootloader $target_bl ($target_bl_id) is older than phone $phone_bl ($phone_bl_id)" >&2
    refused=1
  fi
  if (( 10#$target_bb_id < 10#$phone_bb_id )); then
    echo "anti-rollback refusal: target baseband $target_bb ($target_bb_id) is older than phone $phone_bb ($phone_bb_id)" >&2
    refused=1
  fi
  if [ "$refused" -ne 0 ]; then
    return 1
  fi
  echo "anti-rollback ok: bootloader $phone_bl_id -> $target_bl_id, baseband $phone_bb_id -> $target_bb_id"
}

# Verify the outer factory zip SHA-256 inside the container via `./vos shell`
# against devices/grizzly/stock.json (or FACTORY_SHA256_DEFAULT before that
# file is committed), before touching the phone.
verify_stock_zip() {
  local expected source actual zip_path="$STOCK/$FACTORY_ZIP"
  if "$V" shell test -f "$STOCK_JSON"; then
    expected=$("$V" shell python3 -c '
import json, sys
with open(sys.argv[1]) as f:
    d = json.load(f)
s = d.get("sha256", "")
if not isinstance(s, str) or len(s) != 64:
    sys.exit("invalid or missing sha256 in " + sys.argv[1])
print(s)
' "$STOCK_JSON" | tr -d '\r')
    source="$STOCK_JSON"
  else
    expected="$FACTORY_SHA256_DEFAULT"
    source="v38-common.md (devices/grizzly/stock.json not present)"
  fi

  if ! "$V" shell test -f "$zip_path"; then
    echo "stock factory zip not found at $zip_path" >&2
    return 1
  fi
  echo "verifying $zip_path against $source ..."
  actual=$("$V" shell sha256sum "$zip_path" | tr -d '\r' | awk '{print $1}')
  if [ "$actual" != "$expected" ]; then
    echo "SHA-256 mismatch for $zip_path:" >&2
    echo "  expected ($source): $expected" >&2
    echo "  actual:             $actual" >&2
    return 1
  fi
  echo "sha256 ok: $actual"
}

# Verify the phone already runs at least the target stock bootloader and
# baseband (required by flash-vibeos.sh since VibeOS ships no firmware).
require_min_firmware() {
  local min_bl="${1:-$BOOTLOADER_VER}" min_bb="${2:-$RADIO_VER}"
  local phone_bl phone_bb phone_bl_id min_bl_id phone_bb_id min_bb_id
  local refused=0

  phone_bl=$(getvar version-bootloader)
  phone_bb=$(getvar version-baseband)

  phone_bl_id=$(version_build_id "$phone_bl") || return 1
  min_bl_id=$(version_build_id "$min_bl") || return 1
  phone_bb_id=$(version_build_id "$phone_bb") || return 1
  min_bb_id=$(version_build_id "$min_bb") || return 1

  if (( 10#$phone_bl_id < 10#$min_bl_id )); then
    echo "firmware too old: phone bootloader $phone_bl ($phone_bl_id) < required $min_bl ($min_bl_id); run flash-stock.sh first" >&2
    refused=1
  fi
  if (( 10#$phone_bb_id < 10#$min_bb_id )); then
    echo "firmware too old: phone baseband $phone_bb ($phone_bb_id) < required $min_bb ($min_bb_id); run flash-stock.sh first" >&2
    refused=1
  fi
  [ "$refused" -eq 0 ]
}

# Transition the target serial from bootloader into userspace fastbootd.
# Modelled on devices/macan/fastboot-lib.sh:17-21, scoped to $VIBEOS_SERIAL.
to_fastbootd() {
  if [ "$(getvar is-userspace)" = "yes" ]; then
    return 0
  fi
  fb reboot fastboot
  if [ "$FLASH_DRY_RUN" = "1" ]; then
    echo "[dry-run] wait_fastboot yes"
    return 0
  fi
  wait_fastboot yes
}

# Print a partition list from devices/grizzly/device.json via vblobs.
# Modelled on devices/macan/fastboot-lib.sh:22.
list() {
  "$V" blobs list "$DEVICE" "$1" | tr -d '\r'
}

# List logical partitions currently reported by fastboot/fastbootd.
# Handles both `(bootloader) is-logical:<p>:yes` and fastbootd's `is-logical:<p>:yes`.
# Modelled on devices/macan/fastboot-lib.sh:23.
logical() {
  fb_query getvar all 2>&1 | tr -d '\r' \
    | sed -n 's/^\((bootloader) \)\{0,1\}is-logical:\([^:]*\):yes$/\2/p'
}

# Cancel any pending Virtual A/B snapshot merge and delete stale *-cow logical
# partitions before flashing logical partitions in fastbootd.
# Ref: devices/macan/fastboot-lib.sh:24-27;
#      grizzly-baseline-CD1A.261005.003/fastboot-getvar-unlocked.txt:203-208.
drop_cow() {
  fb snapshot-update cancel || true
  local cow
  for cow in $(logical | grep -- '-cow$' || true); do
    fb delete-logical-partition "$cow"
  done
}
