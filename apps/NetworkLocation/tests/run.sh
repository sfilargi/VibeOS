#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for VibeOSNetworkLocation's Rust core (../rust/core):
# Wi-Fi BSSID/SSID filtering, cell validation, Ichnaea/BeaconDB request building,
# response parsing, in-memory LRU cache, and client rate limiter.
# Run in the build container:
#   ./vos shell vendor/vibeos/apps/NetworkLocation/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_network_location_host.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

toolchain_bin=""
for cand in "$top"/prebuilts/rust-toolchain/linux-x86/1.96.0/bin \
            "$top"/prebuilts/rust-toolchain/linux-x86/*/bin; do
    if [ -x "$cand/rustc" ] && [ -x "$cand/cargo" ]; then
        toolchain_bin="$cand"
        break
    fi
done
if [ -z "$toolchain_bin" ]; then
    echo "ERROR: no in-tree rustc/cargo found to run vibeos_netloc_core tests" >&2
    exit 1
fi

crates_dir="$top/external/rust/android-crates-io/crates"
cat > "$out/Cargo.toml" <<EOF
[package]
name = "vibeos_netloc_core"
version = "0.1.0"
edition = "2024"

[lib]
name = "vibeos_netloc_core"
path = "$here/../rust/core/src/lib.rs"

[dependencies]
serde = { path = "$crates_dir/serde" }
serde_json = { path = "$crates_dir/serde_json" }

[lints.rust]
missing_docs = "deny"
warnings = "deny"

[patch.crates-io]
serde = { path = "$crates_dir/serde" }
serde_core = { path = "$crates_dir/serde_core" }
serde_derive = { path = "$crates_dir/serde_derive" }
serde_json = { path = "$crates_dir/serde_json" }
itoa = { path = "$crates_dir/itoa" }
memchr = { path = "$crates_dir/memchr" }
zmij = { path = "$crates_dir/zmij" }
proc-macro2 = { path = "$crates_dir/proc-macro2" }
quote = { path = "$crates_dir/quote" }
syn = { path = "$crates_dir/syn" }
unicode-ident = { path = "$crates_dir/unicode-ident" }
EOF

CARGO_HOME="$out/.cargo" \
RUSTC="$toolchain_bin/rustc" \
RUSTDOC="$toolchain_bin/rustdoc" \
"$toolchain_bin/cargo" test --offline --lib \
    --manifest-path "$out/Cargo.toml" \
    --target-dir "$out/target" \
    -- --color=never
