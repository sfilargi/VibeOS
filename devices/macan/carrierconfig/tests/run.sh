#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host replay of the CarrierConfig merge against stock (see ../README). In the
# build container, after `./vos blobs carrierconfig macan`:
#   ./vos shell vendor/vibeos/devices/macan/carrierconfig/tests/run.sh
# gen_expected.py (Python, separate from the app's Java) writes the stock
# bundles of every Oplus carrier's representative SIM; ReplayTest runs the
# app's merge (core/, compiled with the tree's JDK against kxml2, the parser
# Android uses) on the same SIMs and compares.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
gen=$top/vendor/oneplus/macan/carrierconfig
data=$gen/data
[ -d "$data" ] || { echo "run.sh: no $data; run ./vos blobs carrierconfig macan" >&2; exit 1; }
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/misc/common/kxml2/kxml2-2.3.0.jar
cp=$cp:$top/prebuilts/misc/common/json/json-prebuilt.jar
cp=$cp:$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

python3 -I "$here/gen_expected.py" "$data" "$gen/test/carrier_list.textpb" \
    "$top/packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb" \
    "$out/expected.json" ${CC_ROWS:+"$CC_ROWS"}
"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
"$jdk/java" -cp "$out/classes:$cp" -Dcarrierconfig.data="$data" \
    -Dcarrierconfig.expected="$out/expected.json" \
    org.junit.runner.JUnitCore com.android.carrierconfig.stock.ReplayTest
