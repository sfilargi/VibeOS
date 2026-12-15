#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of both the framework refresh-rate policy (OplusRefreshRateConfig)
# and the Settings UI helper (RefreshRatePolicyHelper).
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/refresh-rate/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_refresh_rate_host.py).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/misc/common/kxml2/kxml2-2.3.0.jar
cp=$cp:$top/prebuilts/misc/common/json/json-prebuilt.jar
cp=$cp:$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

fw_cfg="$top/frameworks/base/services/core/java/com/android/server/display/mode/OplusRefreshRateConfig.java"
rr_xml=${REFRESH_RATE_XML:-$HOME/cam/my_product/etc/refresh_rate_config.xml}
vrr_json=${OPLUS_VRR_JSON:-$HOME/cam/my_product/etc/oplus_vrr_config.json}
thermal_xml=${THERMAL_POLICY_XML:-$HOME/cam/odm/etc/temperature_profile/sys_thermal_control_config.xml}

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    "$fw_cfg" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" \
    -Drefresh.xml="$rr_xml" -Dvrr.json="$vrr_json" -Dthermal.xml="$thermal_xml" \
    org.junit.runner.JUnitCore $tests
