#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host unit tests for RamsLedgerLib classifier, Direct Boot RAM-only count safety,
# retention state machine, time formatting, and Release 18 -> 19 OTA upgrade logic.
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

mkdir -p "$out/classes"

"$jdk/java" -Xmx512m \
    -cp "$kotlinc_lib/kotlin-compiler.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib \
    -jvm-target 21 \
    -cp "$runtime_cp" \
    -d "$out/classes" \
    "$here/../src/org/vibeos/rams/ledger/LedgerModels.kt" \
    "$here/../src/org/vibeos/rams/ledger/LedgerClassifier.kt" \
    "$here/../src/org/vibeos/rams/ledger/LedgerStateEngine.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/javac" -cp "$out/classes:$runtime_cp" -d "$out/classes" \
    "$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/RamsHeadsUpUpgrade.java" \
    "$top/frameworks/base/services/core/java/com/android/server/notification/RamsLedgerListenerUpgrade.java" \
    $(find "$here/src" -name '*.java' | sort)

"$jdk/java" -cp "$out/classes:$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.rams.ledger.LedgerEngineTest \
    com.android.providers.settings.RamsHeadsUpUpgradeTest \
    com.android.server.notification.RamsLedgerListenerUpgradeTest
