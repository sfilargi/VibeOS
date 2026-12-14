#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for devices/macan/aod:
#   1. Plain-Java AOD panel state machine (../core, JUnit 4)
#   2. C++17 OplusFusionLightMath screen-light CWB compensation & median filter
#      (frameworks/native/services/sensorservice/OplusFusionLightMath.cpp) tested
#      against macan's fusionlight_profile.json.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

# 1. Java host tests (AodPanelLogic)
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests

# 2. C++ host tests (OplusFusionLightMath)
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
    "$here/fusionlight_math_test.cpp" \
    -o "$out/fusionlight_math_test" -lm
"$out/fusionlight_math_test" "$here/../fusionlight_profile.json"
