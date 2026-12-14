#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of the charging app's plain-Java logic (../core): the setChgConfig strings,
# the Smart charging schedule, the thermal policy tables, bypass charging's decisions and
# the battery health display. Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/charging/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_charging_host.py). With the stock odm
# tree unpacked (~/.cache/vibeos/home/stock-fs, /home/builder in the container), the
# thermal test also reads stock's sys_thermal_control_config.xml.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/misc/common/kxml2/kxml2-2.3.0.jar
cp=$cp:$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
xml=${THERMAL_XML:-$HOME/stock-fs/CPH2771_17.0.1.200EX01/odm/etc/temperature_profile/sys_thermal_control_config.xml}

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" -Dthermal.xml="$xml" org.junit.runner.JUnitCore $tests
