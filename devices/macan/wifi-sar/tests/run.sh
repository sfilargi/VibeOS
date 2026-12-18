#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of the Wi-Fi SAR v2 pure-Rust core (../rust/core).
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/wifi-sar/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_wifi_sar_host.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

rustc=""
for cand in "$top"/prebuilts/rust-toolchain/linux-x86/1.96.0/bin/rustc \
            "$top"/prebuilts/rust-toolchain/linux-x86/*/bin/rustc; do
    if [ -x "$cand" ]; then
        rustc="$cand"
        break
    fi
done
if [ -z "$rustc" ]; then
    echo "ERROR: no in-tree rustc found to run vibeos_wifisar_core tests" >&2
    exit 1
fi

"$rustc" --edition=2021 --crate-type=rlib --crate-name=xml \
    "$top/external/rust/android-crates-io/crates/xml-rs/src/lib.rs" \
    -o "$out/libxml.rlib"
"$rustc" --edition=2024 --test -D warnings -D missing-docs \
    --extern xml="$out/libxml.rlib" \
    "$here/../rust/core/src/lib.rs" \
    -o "$out/vibeos_wifisar_core_test"
"$out/vibeos_wifisar_core_test" --color=never
