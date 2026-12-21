#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host unit tests for RamsAppStore: RFC 8259 JSON parser, F-Droid signed entry.jar
# verification (real keytool + jarsigner), Index v2 parsing, A-to-Z search, permission-delta
# update hold policy, and RamsOS formatting.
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
    "$here/../src/org/vibeos/appstore/JsonParser.kt" \
    "$here/../src/org/vibeos/appstore/FDroidModels.kt" \
    "$here/../src/org/vibeos/appstore/FDroidSignatureVerifier.kt" \
    "$here/../src/org/vibeos/appstore/FDroidIndexV2Parser.kt" \
    "$here/../src/org/vibeos/appstore/StoreCatalogMerger.kt" \
    "$here/../src/org/vibeos/appstore/AppStoreFormatting.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/java" \
    -Dvibeos.jdk.bin="$jdk" \
    -cp "$out/classes:$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.appstore.FDroidSignatureAndParserTest \
    org.vibeos.appstore.AppStoreFormattingTest
