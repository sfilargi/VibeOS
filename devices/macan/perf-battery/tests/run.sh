#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for perf-battery framework policies, RAM Expansion UI logic,
# and per-SKU ZRAM configuration:
#   - OplusAlarmAlignmentPolicy (W7.12)
#   - OplusScreenOffPowerPolicy (W7.18)
#   - OplusBatterySaverPolicy (W7.18 stock Battery Saver profile)
#   - vibeos_ramexpand_core (W7.9 RAM Expansion Settings logic, Rust)
#   - zram_config.h (W7.9 per-SKU ZRAM & RAM Expansion -> mmd mapping)
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/perf-battery/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_perf_battery_host.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

alarm_policy="$top/frameworks/base/apex/jobscheduler/service/java/com/android/server/alarm/OplusAlarmAlignmentPolicy.java"
power_policy="$top/frameworks/base/services/core/java/com/android/server/power/OplusScreenOffPowerPolicy.java"
bs_policy="$top/frameworks/base/services/core/java/com/android/server/power/batterysaver/OplusBatterySaverPolicy.java"
lpm_brightness="$top/frameworks/base/services/core/java/com/android/server/display/brightness/clamper/OplusLowPowerBrightnessConfig.java"

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    "$alarm_policy" \
    "$power_policy" \
    "$bs_policy" \
    "$lpm_brightness" \
    $(find "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -Dvibeos.top="$top" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests

rustc=""
for cand in "$top"/prebuilts/rust-toolchain/linux-x86/1.96.0/bin/rustc \
            "$top"/prebuilts/rust-toolchain/linux-x86/*/bin/rustc; do
    if [ -x "$cand" ]; then
        rustc="$cand"
        break
    fi
done
if [ -z "$rustc" ]; then
    echo "ERROR: no in-tree rustc found to run vibeos_ramexpand_core tests" >&2
    exit 1
fi
"$rustc" --edition=2024 --test -D warnings -D missing-docs \
    "$here/../app/rust/core/src/lib.rs" \
    -o "$out/vibeos_ramexpand_core_test"
"$out/vibeos_ramexpand_core_test" --color=never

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
