#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JUnit tests for screenshot-alarm device core (PowerOffAlarmPolicy &
# ScreenshotSettingsDefaults). OxygenOS WMS/SystemUI 3-finger/Longshot/privacy
# framework classes were removed in v37-aosp-policies in favour of unmodified AOSP.
# Run in the build container or directly on host:
#   bash vendor/vibeos/devices/macan/screenshot-alarm/tests/run.sh
# `./vos test` runs it via tools/vblobs/tests/test_screenshot_alarm_host.py.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src/org" -name '*.java' | sort)

tests=$(cd "$here/src" && find org -name '*Test.java' | sed 's|\.java$||; s|/|.|g' | sort)
"$jdk/java" -Dvibeos.top="$top" -cp "$out/classes:$cp" \
    org.junit.runner.JUnitCore $tests
