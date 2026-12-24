#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for VibePass's Kotlin unit tests (vendor/vibeos/apps/VibePass):
# compiles the pure-JVM / protocol / engine / caller-verifier sources and
# upstream tests (UnitTests + EngineTest + FakeKey) using the AOSP tree's
# kotlinc, JDK 21, JUnit 4, org.json, and kotlinx-coroutines-core-jvm.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../.." && pwd)
app="$top/vendor/vibeos/apps/VibePass"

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
guava="$top/prebuilts/metalava/com/google/guava/guava/33.4.0-android/guava-33.4.0-android.jar"
# Conscrypt for the host (ML-DSA, as on the phone) and JDK 25, whose own ML-DSA checks the passkey signatures.
conscrypt="$top/out/soong/.intermediates/external/conscrypt/conscrypt-unbundled/linux_glibc_common/javac/conscrypt-unbundled.jar"
conscrypt_jni_dir="$top/out/host/linux-x86/lib64"
jdk25="$top/prebuilts/jdk/jdk25/linux-x86"
if [ ! -f "$conscrypt" ] || [ ! -f "$conscrypt_jni_dir/libconscrypt_openjdk_jni.so" ]; then
    echo "host Conscrypt is not built yet. Run:" >&2
    echo "  flock ~/.cache/vibeos/build.lock ./vos build conscrypt-unbundled libconscrypt_openjdk_jni" >&2
    exit 1
fi
# Bitwarden import: AOSP's Bouncy Castle (host build of bouncycastle-unbundled) plus VibePass's five Argon2 files.
bouncycastle="$top/out/soong/.intermediates/external/bouncycastle/bouncycastle-unbundled/linux_glibc_common/javac/bouncycastle-unbundled.jar"
if [ ! -f "$bouncycastle" ]; then
    echo "host Bouncy Castle is not built yet. Run:" >&2
    echo "  flock ~/.cache/vibeos/build.lock ./vos build out/soong/.intermediates/external/bouncycastle/bouncycastle-unbundled/linux_glibc_common/javac/bouncycastle-unbundled.jar" >&2
    exit 1
fi
cred_aar="$top/prebuilts/sdk/current/androidx/m2repository/androidx/credentials/credentials/1.7.0-alpha03/credentials-1.7.0-alpha03.aar"

# Extract classes.jar from androidx.credentials AAR for CallerVerifier's compile-time
# CallingAppInfo reference (UnitTests exercises pure-JVM CallerVerifier/AssetLinks methods).
python3 -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extract("classes.jar", sys.argv[2])' \
    "$cred_aar" "$out"

# Minimal R stub so CallerVerifier.kt compiles without aapt2 resource generation.
mkdir -p "$out/stub/org/vibeos/vibepass"
cat > "$out/stub/org/vibeos/vibepass/R.kt" <<'EOF'
package org.vibeos.vibepass
object R {
    object raw {
        const val privileged_apps: Int = 0
    }
}
EOF

mkdir -p "$out/argon2"
"$jdk/bin/javac" -nowarn -cp "$bouncycastle" -d "$out/argon2" \
    $(find "$app/third_party/bouncycastle-argon2/src" -name '*.java' | sort)

# Compile-time classpath: org.json before android.jar so real org.json classes
# (not android.jar stubs) are resolved at both compile and run time.
compile_cp="$org_json:$guava:$junit:$hamcrest:$coroutines:$conscrypt:$bouncycastle:$out/argon2:$out/classes.jar:$android_jar"
# Runtime classpath: omit android.jar stubs so pure-JVM org.json and JDK APIs run cleanly.
run_cp="$out/tests.jar:$kotlin_stdlib:$org_json:$guava:$junit:$hamcrest:$coroutines:$bouncycastle:$out/argon2"

# Compile pure-protocol + engine + caller-verifier main sources (everything except
# Android UI activities, CredentialProviderService, and IsoDep NfcTransport) plus tests.
srcs=(
    "$out/stub/org/vibeos/vibepass/R.kt"
    "$app/src/org/vibeos/vibepass/cbor/Cbor.kt"
    "$app/src/org/vibeos/vibepass/core/FidoEngine.kt"
    "$app/src/org/vibeos/vibepass/ctap/Ctap.kt"
    "$app/src/org/vibeos/vibepass/ctap/PinUvAuth.kt"
    "$app/src/org/vibeos/vibepass/ctap/U2f.kt"
    "$app/src/org/vibeos/vibepass/nfc/NfcFramer.kt"
    "$app/src/org/vibeos/vibepass/provider/CallerVerifier.kt"
    "$app/src/org/vibeos/vibepass/util/Bytes.kt"
    "$app/src/org/vibeos/vibepass/webauthn/Cose.kt"
    "$app/src/org/vibeos/vibepass/webauthn/WebAuthn.kt"
    "$app/src/org/vibeos/vibepass/webauthn/Authenticator.kt"
    "$app/src/org/vibeos/vibepass/vault/Passkey.kt"
    "$app/src/org/vibeos/vibepass/vault/SavePasskey.kt"
    "$app/src/org/vibeos/vibepass/otp/Base32.kt"
    "$app/src/org/vibeos/vibepass/otp/Otp.kt"
    "$app/src/org/vibeos/vibepass/otp/OtpMigration.kt"
    "$app/src/org/vibeos/vibepass/vault/Hlc.kt"
    "$app/src/org/vibeos/vibepass/vault/FieldCrypto.kt"
    "$app/src/org/vibeos/vibepass/vault/Vault.kt"
    "$app/src/org/vibeos/vibepass/match/Matching.kt"
    "$app/src/org/vibeos/vibepass/gen/Generator.kt"
    "$app/src/org/vibeos/vibepass/autofill/FieldParser.kt"
    "$app/src/org/vibeos/vibepass/importer/BitwardenCrypto.kt"
    "$app/src/org/vibeos/vibepass/importer/BitwardenImport.kt"
    "$app/src/org/vibeos/vibepass/sync/SyncCrypto.kt"
    "$app/src/org/vibeos/vibepass/sync/SyncApi.kt"
    "$app/src/org/vibeos/vibepass/sync/SyncEngine.kt"
    "$app/src/org/vibeos/vibepass/sync/SyncClient.kt"
    "$app/src/org/vibeos/vibepass/sync/PhoneCredential.kt"
    "$app/tests/src/org/vibeos/vibepass/FakeKey.kt"
    "$app/tests/src/org/vibeos/vibepass/UnitTests.kt"
    "$app/tests/src/org/vibeos/vibepass/EngineTest.kt"
    "$app/tests/src/org/vibeos/vibepass/VaultTests.kt"
    "$app/tests/src/org/vibeos/vibepass/PasskeyTests.kt"
    "$app/tests/src/org/vibeos/vibepass/ImportTests.kt"
    "$app/tests/src/org/vibeos/vibepass/SyncTests.kt"
)

JAVA_HOME="$jdk" "$kotlinc" \
    -jvm-target 17 \
    -no-reflect \
    -cp "$compile_cp" \
    -d "$out/tests.jar" \
    "${srcs[@]}"

"$jdk/bin/java" -cp "$run_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.vibepass.CborTest \
    org.vibeos.vibepass.AuthDataTest \
    org.vibeos.vibepass.PinProtocolTest \
    org.vibeos.vibepass.FramerTest \
    org.vibeos.vibepass.OptionsTest \
    org.vibeos.vibepass.AssetLinksTest \
    org.vibeos.vibepass.EngineTest \
    org.vibeos.vibepass.OtpTest \
    org.vibeos.vibepass.MigrationTest \
    org.vibeos.vibepass.VaultTest \
    org.vibeos.vibepass.MatchingTest \
    org.vibeos.vibepass.GeneratorTest \
    org.vibeos.vibepass.FieldParserTest

# Passkeys: made with Conscrypt, verified with JDK 25's own ML-DSA and SunEC. The Bitwarden import's
# passkeys are signed the same way, so its tests run here too.
"$jdk25/bin/java" -Djava.library.path="$conscrypt_jni_dir" -Dvibepass.testdata="$app/tests/data" -cp "$run_cp:$conscrypt" \
    org.junit.runner.JUnitCore \
    org.vibeos.vibepass.PasskeyTest \
    org.vibeos.vibepass.PasskeyVaultTest \
    org.vibeos.vibepass.BitwardenCryptoTest \
    org.vibeos.vibepass.BitwardenImportTest \
    org.vibeos.vibepass.ImportVaultTest

# Sync: the client against the real sync server (services/vibepass-sync, built here with the tree's Go), X-Wing slots
# through Conscrypt's HPKE as on the phone.
"$top/vendor/vibeos/services/vibepass-sync/build.sh" server "$out/vibepass-sync"
"$jdk25/bin/java" -Djava.library.path="$conscrypt_jni_dir" -Dvibepass.syncserver="$out/vibepass-sync" -cp "$run_cp:$conscrypt" \
    org.junit.runner.JUnitCore \
    org.vibeos.vibepass.SyncCryptoTest \
    org.vibeos.vibepass.SyncFlowTest
