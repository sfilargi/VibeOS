#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Runs the host gtest suite for devices/macan/sensors (MacanSensorsHalTest).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
top="$(cd "$here/../../../../../.." && pwd)"
bin="$top/out/host/linux-x86/nativetest64/MacanSensorsHalTest/MacanSensorsHalTest"

if [[ ! -x "$bin" ]]; then
    echo "MacanSensorsHalTest not built; run: ./vos build MacanSensorsHalTest" >&2
    exit 1
fi

export MACAN_FUSIONLIGHT_PROFILE="$here/../fusionlight_profile.json"
exec "$bin" "$@"
