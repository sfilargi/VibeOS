#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Runs the macan AIDL vibrator HAL host gtest suite (MacanVibratorHalTest).
# Build first with:
#   flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
#     ./vos build MacanVibratorHalTest
set -euo pipefail

top=$(cd "$(dirname "$0")/../../../../../.." && pwd)
bin="$top/out/host/linux-x86/nativetest64/MacanVibratorHalTest/MacanVibratorHalTest"
if [ ! -x "$bin" ]; then
  echo "MacanVibratorHalTest is not built yet. Run:" >&2
  echo "  flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build MacanVibratorHalTest" >&2
  exit 1
fi

export MACAN_VIBRATOR_DATA_DIR="$top/vendor/oneplus/macan/ports/my_product/etc/vibrator"
exec "$bin" "$@"
