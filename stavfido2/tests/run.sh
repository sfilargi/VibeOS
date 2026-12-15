#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for stavfido2's Kotlin unit tests (packages/apps/StavFido2):
# compiles the pure-JVM / protocol / engine / caller-verifier sources and
# upstream tests (UnitTests + EngineTest + FakeKey) using the AOSP tree's
# kotlinc, JDK 21, JUnit 4, org.json, and kotlinx-coroutines-core-jvm.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../.." && pwd)
app="$top/packages/apps/StavFido2/app/src"

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86"
kotlinc="$top/external/kotlinc/bin/kotlinc"
kotlin_stdlib="$top/external/kotlinc/lib/kotlin-stdlib.jar"
junit="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
hamcrest="$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
org_json="$top/prebuilts/misc/common/json/json-prebuilt.jar"
coroutines="$top/prebuilts/metalava/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar"
android_jar="$top/prebuilts/sdk/current/public/android.jar"
cred_aar="$top/prebuilts/sdk/current/androidx/m2repository/androidx/credentials/credentials/1.7.0-alpha03/credentials-1.7.0-alpha03.aar"

# Extract classes.jar from androidx.credentials AAR for CallerVerifier's compile-time
# CallingAppInfo reference (UnitTests exercises pure-JVM CallerVerifier/AssetLinks methods).
python3 -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extract("classes.jar", sys.argv[2])' \
    "$cred_aar" "$out"

# Minimal R stub so CallerVerifier.kt compiles without aapt2 resource generation.
mkdir -p "$out/stub/org/stavkey/fido2"
cat > "$out/stub/org/stavkey/fido2/R.kt" <<'EOF'
package org.stavkey.fido2
object R {
    object raw {
        const val privileged_apps: Int = 0
    }
}
EOF

# Compile-time classpath: org.json before android.jar so real org.json classes
# (not android.jar stubs) are resolved at both compile and run time.
compile_cp="$org_json:$junit:$hamcrest:$coroutines:$out/classes.jar:$android_jar"
# Runtime classpath: omit android.jar stubs so pure-JVM org.json and JDK APIs run cleanly.
run_cp="$out/tests.jar:$kotlin_stdlib:$org_json:$junit:$hamcrest:$coroutines"

# Compile pure-protocol + engine + caller-verifier main sources (everything except
# Android UI activities, CredentialProviderService, and IsoDep NfcTransport) plus tests.
srcs=(
    "$out/stub/org/stavkey/fido2/R.kt"
    "$app/main/java/org/stavkey/fido2/cbor/Cbor.kt"
    "$app/main/java/org/stavkey/fido2/core/FidoEngine.kt"
    "$app/main/java/org/stavkey/fido2/ctap/Ctap.kt"
    "$app/main/java/org/stavkey/fido2/ctap/PinUvAuth.kt"
    "$app/main/java/org/stavkey/fido2/ctap/U2f.kt"
    "$app/main/java/org/stavkey/fido2/nfc/NfcFramer.kt"
    "$app/main/java/org/stavkey/fido2/provider/CallerVerifier.kt"
    "$app/main/java/org/stavkey/fido2/util/Bytes.kt"
    "$app/main/java/org/stavkey/fido2/webauthn/Cose.kt"
    "$app/main/java/org/stavkey/fido2/webauthn/WebAuthn.kt"
    "$app/test/java/org/stavkey/fido2/FakeKey.kt"
    "$app/test/java/org/stavkey/fido2/UnitTests.kt"
    "$app/test/java/org/stavkey/fido2/EngineTest.kt"
)

JAVA_HOME="$jdk" "$kotlinc" \
    -jvm-target 17 \
    -no-reflect \
    -cp "$compile_cp" \
    -d "$out/tests.jar" \
    "${srcs[@]}"

"$jdk/bin/java" -cp "$run_cp" \
    org.junit.runner.JUnitCore \
    org.stavkey.fido2.CborTest \
    org.stavkey.fido2.AuthDataTest \
    org.stavkey.fido2.PinProtocolTest \
    org.stavkey.fido2.FramerTest \
    org.stavkey.fido2.OptionsTest \
    org.stavkey.fido2.AssetLinksTest \
    org.stavkey.fido2.EngineTest
