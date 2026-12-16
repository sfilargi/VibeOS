#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host unit tests for RamsMail: RFC 5322 / MIME parser & builder,
# HTML sanitizer & remote-image blocker, IMAP4rev1 & SMTP TLS protocol clients,
# and British-English mail formatting.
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
    "$here/../src/org/vibeos/mail/MailModels.kt" \
    "$here/../src/org/vibeos/mail/HtmlMailSanitizer.kt" \
    "$here/../src/org/vibeos/mail/Rfc5322MimeParser.kt" \
    "$here/../src/org/vibeos/mail/MailFormatting.kt" \
    "$here/../src/org/vibeos/mail/MailTransport.kt" \
    "$here/../src/org/vibeos/mail/ImapClient.kt" \
    "$here/../src/org/vibeos/mail/SmtpClient.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/java" -cp "$out/classes:$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.mail.Rfc5322MimeParserTest \
    org.vibeos.mail.HtmlMailSanitizerTest \
    org.vibeos.mail.ImapSmtpProtocolTest \
    org.vibeos.mail.MailFormattingTest
