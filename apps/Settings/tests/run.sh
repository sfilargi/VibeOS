#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host JUnit 4 tests for VibeSettings production logic
# (SettingsLogic, VibeKeyboardSettingsContract, DeviceHardwareSettingsContract, SettingsLauncherMigrationPolicy)
# compiled directly from the production source with the tree's kotlinc + JDK 21.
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

compile_cp="$kotlinc_lib/kotlin-stdlib.jar:$junit:$hamcrest"
runtime_cp="$out/classes:$kotlinc_lib/kotlin-stdlib.jar:$junit:$hamcrest"

"$jdk/java" -Xmx512m \
    -cp "$kotlinc_lib/kotlin-compiler.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib \
    -jvm-target 21 \
    -cp "$compile_cp" \
    -d "$out/classes" \
    "$app/src/org/vibeos/settings/SettingsLogic.kt" \
    "$app/src/org/vibeos/settings/NotificationSettingsLogic.kt" \
    "$app/src/org/vibeos/settings/DndSettingsLogic.kt" \
    "$app/src/org/vibeos/settings/AppsSettingsLogic.kt" \
    "$app/src/org/vibeos/settings/SecuritySettingsLogic.kt" \
    "$app/src/org/vibeos/settings/NetworkSettingsLogic.kt" \
    "$app/src/org/vibeos/settings/SystemSettingsLogic.kt" \
    "$app/src/org/vibeos/settings/DeveloperSettingsLogic.kt" \
    "$app/src/org/vibeos/settings/SoundThemes.kt" \
    "$here/src/org/vibeos/settings/SettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/NotificationSettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/DndSettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/AppsSettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/SecuritySettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/NetworkSettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/SystemSettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/DeveloperSettingsLogicTest.kt" \
    "$here/src/org/vibeos/settings/SoundThemesTest.kt"

"$jdk/java" \
    -cp "$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.settings.SettingsLogicTest \
    org.vibeos.settings.NotificationSettingsLogicTest \
    org.vibeos.settings.DndSettingsLogicTest \
    org.vibeos.settings.AppsSettingsLogicTest \
    org.vibeos.settings.SecuritySettingsLogicTest \
    org.vibeos.settings.NetworkSettingsLogicTest \
    org.vibeos.settings.SystemSettingsLogicTest \
    org.vibeos.settings.DeveloperSettingsLogicTest \
    org.vibeos.settings.SoundThemesTest
