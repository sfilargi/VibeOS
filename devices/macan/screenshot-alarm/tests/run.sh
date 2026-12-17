#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JUnit tests for screenshot-alarm:
# - PowerOffAlarmPolicy & ScreenshotSettingsDefaults (../core)
# - OplusThreeFingerGestureDetector & OplusScreenRecordPrivacyPolicy (frameworks/base WMS)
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

wm_dir="$top/frameworks/base/services/core/java/com/android/server/wm"
scroll_dir="$top/frameworks/base/packages/SystemUI/src/com/android/systemui/screenshot/scroll"
"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort) \
    "$wm_dir/OplusThreeFingerGestureDetector.java" \
    "$wm_dir/OplusScreenRecordPrivacyPolicy.java" \
    "$scroll_dir/OplusLongshotPolicy.java" \
    "$scroll_dir/OplusLongshotStitcher.java"

tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -Dvibeos.top="$top" -cp "$out/classes:$cp" \
    org.junit.runner.JUnitCore $tests
