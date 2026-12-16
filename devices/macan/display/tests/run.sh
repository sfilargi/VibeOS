#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for devices/macan/display CCT and Adaptive/Natural tone:
#   1. OplusColorTemperatureMath (compiled directly from frameworks/base)
#   2. OplusNaturalToneUpgrade (compiled directly from frameworks/base SettingsProvider)
#   3. OplusFusionLightMath CCT math (compiled directly from frameworks/native)
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

math_src=$top/frameworks/base/services/core/java/com/android/server/display/color/OplusColorTemperatureMath.java
upgrade_src=$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/OplusNaturalToneUpgrade.java

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    "$math_src" \
    "$upgrade_src" \
    $(find "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests

cxx=${CXX:-}
if [ -z "$cxx" ]; then
    if command -v g++ >/dev/null 2>&1; then
        cxx=g++
    else
        cxx=$(ls -d "$top"/prebuilts/clang/host/linux-x86/clang-r*/bin/clang++ | tail -n 1)
    fi
fi
ss=$top/frameworks/native/services/sensorservice
"$cxx" -std=c++17 -Wall -Wextra -Werror -I"$ss" \
    "$ss/OplusFusionLightMath.cpp" \
    "$here/fusionlight_cct_test.cpp" \
    -o "$out/fusionlight_cct_test" -lm
"$out/fusionlight_cct_test" "$here/../../aod/fusionlight_profile.json"
