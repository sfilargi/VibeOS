#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for RamsHomeRoleUpgrade and RamsImeDefaultUpgrade decision logic:
# compiles the production Java classes directly from frameworks/base together with their
# JUnit 4 unit tests against the AOSP tree's JDK 21 and JUnit 4.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../.." && pwd)
home_prod="$top/frameworks/base/services/core/java/com/android/server/policy/role/RamsHomeRoleUpgrade.java"
ime_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/RamsImeDefaultUpgrade.java"
home_test="$here/RamsHomeRoleUpgradeTest.java"
ime_test="$here/RamsImeDefaultUpgradeTest.java"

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
    "$home_prod" \
    "$ime_prod" \
    "$home_test" \
    "$ime_test"

"$jdk/bin/java" \
    -cp "$out:$cp" \
    org.junit.runner.JUnitCore \
    com.android.server.policy.role.RamsHomeRoleUpgradeTest \
    com.android.providers.settings.RamsImeDefaultUpgradeTest
