# VibeOS Bitwarden (Passwords) build environment: JDK 21, Android SDK 37 + NDK,
# Rust 1.99.0 + aarch64-linux-android + cargo-ndk for bitwarden-sdk.
# Runs as the invoking user's UID:GID (build args), never as root.
FROM debian:bookworm@sha256:1d04200c2ece1d4d75a2a6f8e11ebce7d86a2ae28b34bb2c9cbb3ee9f4953e75

ARG userid=1000
ARG groupid=1000
ARG username=builder

# Eclipse Temurin OpenJDK 21.0.13.1+2 (linux x64)
ARG JDK_URL=https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz
ARG JDK_SHA256=bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e

# Android command-line tools (rev 17093898)
ARG CMDLINE_TOOLS_URL=https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip
ARG CMDLINE_TOOLS_SHA256=c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3

# Rustup launcher (x86_64-unknown-linux-gnu) and toolchain matching sdk-internal/rust-toolchain.toml
ARG RUSTUP_URL=https://static.rust-lang.org/rustup/dist/x86_64-unknown-linux-gnu/rustup-init
ARG RUSTUP_SHA256=dd881cd289f588cae10e098b675fe77e2dc66cba7246a2ef2381f33a0f363c13
ARG RUST_VERSION=1.99.0
ARG CARGO_NDK_VERSION=4.1.2
# NDK version matches AGP 9.5.1 default (NdkLocatorKt) so both cargo-ndk and stripDebugSymbols use it.
ARG ANDROID_NDK_VERSION=28.2.13676358

RUN apt-get update && apt-get install -y --no-install-recommends \
      git curl ca-certificates zip unzip build-essential pkg-config libssl-dev \
      python3 python-is-python3 file \
 && rm -rf /var/lib/apt/lists/*

# JDK 21
RUN curl -fsSL "$JDK_URL" -o /tmp/jdk.tar.gz \
 && echo "${JDK_SHA256}  /tmp/jdk.tar.gz" | sha256sum -c - \
 && mkdir -p /opt/jdk21 \
 && tar -xzf /tmp/jdk.tar.gz -C /opt/jdk21 --strip-components=1 \
 && rm -f /tmp/jdk.tar.gz

ENV JAVA_HOME=/opt/jdk21
ENV ANDROID_HOME=/opt/android-sdk
ENV ANDROID_SDK_ROOT=/opt/android-sdk
ENV ANDROID_NDK_HOME=/opt/android-sdk/ndk/${ANDROID_NDK_VERSION}
ENV PATH=/opt/cargo/bin:/opt/jdk21/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

# Android SDK 37 + build-tools 37.0.0 + NDK 28.2.13676358
RUN curl -fsSL "$CMDLINE_TOOLS_URL" -o /tmp/cmdline-tools.zip \
 && echo "${CMDLINE_TOOLS_SHA256}  /tmp/cmdline-tools.zip" | sha256sum -c - \
 && mkdir -p /opt/android-sdk/cmdline-tools/latest \
 && unzip -q /tmp/cmdline-tools.zip -d /tmp/cmdline-unpack \
 && mv /tmp/cmdline-unpack/cmdline-tools/* /opt/android-sdk/cmdline-tools/latest/ \
 && rm -rf /tmp/cmdline-tools.zip /tmp/cmdline-unpack \
 && yes | sdkmanager --sdk_root="$ANDROID_HOME" --licenses >/dev/null || true \
 && sdkmanager --sdk_root="$ANDROID_HOME" \
      "platform-tools" \
      "platforms;android-37.0" \
      "build-tools;36.0.0" \
      "build-tools;37.0.0" \
      "ndk;${ANDROID_NDK_VERSION}" \
 && chmod -R a+rX /opt/android-sdk

# Rust toolchain + aarch64-linux-android target + cargo-ndk
ENV RUSTUP_HOME=/opt/rustup
RUN curl -fsSL "$RUSTUP_URL" -o /tmp/rustup-init \
 && echo "${RUSTUP_SHA256}  /tmp/rustup-init" | sha256sum -c - \
 && chmod 0755 /tmp/rustup-init \
 && CARGO_HOME=/opt/cargo /tmp/rustup-init -y --profile minimal \
      --default-toolchain "${RUST_VERSION}" \
      --target aarch64-linux-android --no-modify-path \
 && rm -f /tmp/rustup-init \
 && CARGO_HOME=/opt/cargo /opt/cargo/bin/cargo install "cargo-ndk@${CARGO_NDK_VERSION}" --locked \
 && rm -rf /opt/cargo/registry /opt/cargo/git \
 && chmod -R a+rX /opt/rustup /opt/cargo

RUN groupadd -g "$groupid" "$username" \
 && useradd -M -d /home/builder -u "$userid" -g "$groupid" -s /bin/bash "$username"

USER ${userid}:${groupid}
ENV HOME=/home/builder USER=builder LANG=C.UTF-8 \
    CARGO_HOME=/home/builder/.cargo \
    GRADLE_USER_HOME=/home/builder/.gradle
WORKDIR /home/builder/bitwarden
