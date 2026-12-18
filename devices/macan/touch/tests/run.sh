#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of the touch app's pure-Rust logic (../rust/core): panel direction rotation
# mapping, smart touch 2-bit encoding, charger node mapping, reclining value formatting,
# 12 h timer helpers, AOD/lift/palm gestures, drawn gestures, and the XML-driven edge/effect
# touch parameter engine.
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/touch/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_touch_host.py). With the stock odm
# tree unpacked (~/.cache/vibeos/home/stock-fs, /home/builder in the container), the
# param-config test also parses stock's vnd_edge_touch_config_main.xml and
# vnd_touch_scene_config_main.xml.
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
    echo "ERROR: no in-tree rustc found to run vibeos_touch_core tests" >&2
    exit 1
fi

edge_xml=${EDGE_XML:-$HOME/stock-fs/CPH2771_17.0.1.200EX01/odm/firmware/tp/macan/vnd_edge_touch_config_main.xml}
effect_xml=${EFFECT_XML:-$HOME/stock-fs/CPH2771_17.0.1.200EX01/odm/firmware/tp/macan/vnd_touch_scene_config_main.xml}

"$rustc" --edition=2021 --crate-type=rlib --crate-name=xml \
    "$top/external/rust/android-crates-io/crates/xml-rs/src/lib.rs" \
    -o "$out/libxml.rlib"

"$rustc" --edition=2024 --test -D warnings -D missing-docs \
    --extern xml="$out/libxml.rlib" \
    "$here/../rust/core/src/lib.rs" \
    -o "$out/vibeos_touch_core_test"

EDGE_XML="$edge_xml" EFFECT_XML="$effect_xml" \
    "$out/vibeos_touch_core_test" --color=never
