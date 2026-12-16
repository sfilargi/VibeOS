#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host unit tests for RamsStatusLineLogic (condition table, 1.3x font-scale
# truncation, Lockscreen/Home suppression, call duration formatting, cutout split math).
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86/bin"
kotlinc_lib="$top/external/kotlinc/lib"
junit_cp="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
junit_cp="$junit_cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
runtime_cp="$kotlinc_lib/kotlin-stdlib.jar:$junit_cp"

"$jdk/java" -Xmx512m \
    -cp "$kotlinc_lib/kotlin-compiler.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib \
    -jvm-target 21 \
    -cp "$runtime_cp" \
    -d "$out/classes" \
    "$top/vendor/vibeos/ui/design/src/org/vibeos/rams/design/Spec.kt" \
    "$here/../src/org/vibeos/rams/systemui/statusbar/RamsStatusLineLogic.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/java" -cp "$out/classes:$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.rams.systemui.statusbar.RamsStatusLineLogicTest
