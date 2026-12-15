#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for the perf-battery framework policies:
#   - OplusAlarmAlignmentPolicy (W7.12)
#   - OplusScreenOffPowerPolicy (W7.18)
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

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    "$alarm_policy" \
    "$power_policy" \
    $(find "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests
