#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for SettingsProvider's CredentialServiceDefaultUpgrade v3
# (Passwords + stavfido2 + Autofill OTA upgrade) decision logic.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../.." && pwd)
prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/CredentialServiceDefaultUpgrade.java"
test_src="$here/BitwardenDefaultUpgradeTest.java"

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86"
junit="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
hamcrest="$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"

cp="$junit:$hamcrest"

"$jdk/bin/javac" \
    --release 17 \
    -cp "$cp" \
    -d "$out" \
    "$prod" \
    "$test_src"

"$jdk/bin/java" \
    -cp "$out:$cp" \
    org.junit.runner.JUnitCore \
    com.android.providers.settings.BitwardenDefaultUpgradeTest
