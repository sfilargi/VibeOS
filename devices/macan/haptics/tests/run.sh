#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of the haptics plain-Java logic (../core) and staged stock waveform XMLs
# (from `vos blobs ports macan` under vendor/oneplus/macan/ports/my_product/etc/vibrator).
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/haptics/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_haptics_host.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/misc/common/kxml2/kxml2-2.3.0.jar
cp=$cp:$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
etc_dir=${HAPTICS_ETC:-$top/vendor/oneplus/macan/ports/my_product/etc/vibrator}

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" \
    -Dhaptics.etc="$etc_dir" \
    org.junit.runner.JUnitCore $tests
