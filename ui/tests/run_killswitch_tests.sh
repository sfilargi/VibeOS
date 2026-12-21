#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for VibeUiGate (Kotlin) and VibeSystemUiCrashGuard (Java):
# compiles both production files directly from frameworks/base together with their
# JUnit 4 unit tests against the AOSP tree's JDK 21, kotlinc, and JUnit 4.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../.." && pwd)
gate_prod="$top/frameworks/base/packages/SystemUI/src/com/android/systemui/vibe/VibeUiGate.kt"
guard_prod="$top/frameworks/base/services/core/java/com/android/server/am/VibeSystemUiCrashGuard.java"
test_src="$here/VibeSystemUiKillSwitchTest.java"

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86"
kotlinc_lib="$top/external/kotlinc/lib"
junit="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
hamcrest="$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
runtime_cp="$kotlinc_lib/kotlin-stdlib.jar:$junit:$hamcrest"

"$jdk/bin/java" -Xmx512m \
    -cp "$kotlinc_lib/kotlin-compiler.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib \
    -jvm-target 17 \
    -cp "$runtime_cp" \
    -d "$out" \
    "$gate_prod"

"$jdk/bin/javac" \
    --release 17 \
    -cp "$out:$runtime_cp" \
    -d "$out" \
    "$guard_prod" \
    "$test_src"

"$jdk/bin/java" \
    -cp "$out:$runtime_cp" \
    org.junit.runner.JUnitCore \
    com.android.server.am.VibeSystemUiKillSwitchTest
