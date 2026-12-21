#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for per-SKU ZRAM configuration (zram_config.h -> AOSP mmd.zram.*).
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/perf-battery/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_perf_battery_host.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

cxx=""
for cand in clang++ g++ "$top"/prebuilts/clang/host/linux-x86/clang-*/bin/clang++; do
    if command -v "$cand" >/dev/null 2>&1 || [ -x "$cand" ]; then
        cxx="$cand"
        break
    fi
done
if [ -z "$cxx" ]; then
    echo "ERROR: no host C++ compiler found to run zram_config_test.cpp" >&2
    exit 1
fi
"$cxx" -std=c++17 -Wall -Wextra -Werror \
    -I "$here/../zram-config" \
    "$here/../zram-config/zram_config_test.cpp" \
    -o "$out/zram_config_test"
"$out/zram_config_test"
