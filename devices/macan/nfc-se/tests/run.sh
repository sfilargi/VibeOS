#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for nfc-se plain-Java logic (../core): NFC chip table, Multi-SE
# routing and SIM1 restore rules, HCE Type-A access-card NCI payload encoding,
# and OMAPI eSE access-control / nfcee_access.xml / CPLC parsing.
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/nfc-se/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_nfc_se_host.py).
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
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests
