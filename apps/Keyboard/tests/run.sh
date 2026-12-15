#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host tests for the RamsKeyboard engine (Dictionary, KeyboardLanguage,
# KeyboardSettingsCore, ClipboardHistoryCore, InputPolicy, ComposingController)
# compiled directly from the production sources with the tree's kotlinc + JDK 21.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
app=$(cd "$here/.." && pwd)
top=$(cd "$app/../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86/bin"
kotlinc_lib="$top/external/kotlinc/lib"
junit="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
hamcrest="$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
org_json="$top/prebuilts/misc/common/json/json-prebuilt.jar"
coroutines="$top/prebuilts/metalava/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar"
android_jar="$top/prebuilts/sdk/current/public/android.jar"

# Compile-time classpath places org.json ahead of android.jar so real org.json
# classes are bound; runtime omits android.jar stubs so pure-JVM APIs run cleanly.
compile_cp="$kotlinc_lib/kotlin-stdlib.jar:$org_json:$junit:$hamcrest:$coroutines:$android_jar"
runtime_cp="$out/classes:$kotlinc_lib/kotlin-stdlib.jar:$org_json:$junit:$hamcrest:$coroutines"

"$jdk/java" -Xmx512m \
    -cp "$kotlinc_lib/kotlin-compiler.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib \
    -jvm-target 21 \
    -cp "$compile_cp" \
    -d "$out/classes" \
    "$app/src/org/vibeos/keyboard/KeyboardLanguage.kt" \
    "$app/src/org/vibeos/keyboard/Dictionary.kt" \
    "$app/src/org/vibeos/keyboard/ClipboardHistoryCore.kt" \
    "$app/src/org/vibeos/keyboard/InputPolicy.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/java" \
    "-Drams.keyboard.dictDir=$app/assets/dict" \
    -cp "$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.keyboard.RamsKeyboardEngineTest
