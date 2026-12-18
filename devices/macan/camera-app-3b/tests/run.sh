#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of devices/macan/camera-app-3b core logic (Java mode config and
# preview/JPEG geometry/size selection, plus Rust ExtCamCmd 10015 protocol).
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/camera-app-3b/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_camera_app_3b.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" \
    org.junit.runner.JUnitCore $tests

rustc=""
for cand in "$top"/prebuilts/rust-toolchain/linux-x86/1.96.0/bin/rustc \
            "$top"/prebuilts/rust-toolchain/linux-x86/*/bin/rustc; do
    if [ -x "$cand" ]; then
        rustc="$cand"
        break
    fi
done
if [ -z "$rustc" ]; then
    echo "ERROR: no in-tree rustc found to run vibeos_extcamcmd_core tests" >&2
    exit 1
fi
"$rustc" --edition=2024 --test -D warnings -D missing-docs \
    "$here/../rust/core/src/lib.rs" \
    -o "$out/vibeos_extcamcmd_core_test"
"$out/vibeos_extcamcmd_core_test" --color=never
