#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"; base="$root/.deps/android-tools"; mkdir -p "$base/home/.android/cache" "$base/home/.config/.android/cache" "$base/sdk/cmdline-tools" "$base/downloads"
export HOME="$base/home" XDG_CONFIG_HOME="$HOME/.config" XDG_CACHE_HOME="$HOME/.cache" ANDROID_USER_HOME="$HOME/.android" ANDROID_HOME="$base/sdk" ANDROID_SDK_ROOT="$base/sdk" RUSTUP_HOME="$base/rustup" CARGO_HOME="$base/cargo"
if [ ! -x "$base/jdk17/bin/javac" ]; then
 curl -fsSL --retry 2 --max-time 300 'https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz' -o "$base/downloads/jdk17.tar.gz"
 echo "0b0ac5eab6db6abaec68c9913bcddb31321e5da411c45073d520d9c125e6f7b4  $base/downloads/jdk17.tar.gz" | sha256sum -c -
 mkdir -p "$base/jdk17"; tar -xzf "$base/downloads/jdk17.tar.gz" -C "$base/jdk17" --strip-components=1; rm "$base/downloads/jdk17.tar.gz"
fi
export JAVA_HOME="$base/jdk17" PATH="$base/jdk17/bin:$base/cargo/bin:$PATH"
if [ -n "${HTTPS_PROXY:-}" ]; then
 read -r h p < <(python3 -c 'import os,urllib.parse; u=urllib.parse.urlparse(os.environ["HTTPS_PROXY"]); print(u.hostname,u.port)')
 export JAVA_TOOL_OPTIONS="-Duser.home=$HOME -Dhttps.proxyHost=$h -Dhttps.proxyPort=$p -Dhttp.proxyHost=$h -Dhttp.proxyPort=$p -Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts"
 proxy=(--proxy=http --proxy_host="$h" --proxy_port="$p")
else export JAVA_TOOL_OPTIONS="-Duser.home=$HOME"; proxy=(); fi
cd "$base/downloads"
if [ ! -x "$ANDROID_HOME/cmdline-tools/19.0/bin/sdkmanager" ]; then
 curl -fsSL --retry 2 --max-time 300 https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip -o sdk-tools.zip
 echo '5fdcc763663eefb86a5b8879697aa6088b041e70  sdk-tools.zip' | sha1sum -c -
 unzip -q sdk-tools.zip -d sdk-unpack; mv sdk-unpack/cmdline-tools "$ANDROID_HOME/cmdline-tools/19.0"; rm sdk-tools.zip
fi
# Direct official SDK archives, using the published Google repository checksums.
# Use them as local compiler inputs; no system-wide SDK or IDE installation.
install_archive() {
 local name="$1" digest="$2" dest="$3" strip="$4"
 if [ -f "$dest/source.properties" ]; then return; fi
 curl -fsSL --retry 2 --max-time 600 "https://dl.google.com/android/repository/$name" -o "$name"
 echo "$digest  $name" | sha1sum -c -
 mkdir -p "$dest"; unzip -q "$name" -d "unpack-$name"
 cp -a "unpack-$name/$strip/." "$dest/"
 rm -rf "unpack-$name" "$name"
}
install_archive platform-34-ext7_r03.zip 1f2e9478d6a7601425ceaa553311dc43191f103d "$ANDROID_HOME/platforms/android-34" android-34
install_archive build-tools_r34-linux.zip d6d58e0c6925a9e4d9a541e84cd1f405c2f9d2a9 "$ANDROID_HOME/build-tools/34.0.0" android-14
install_archive android-ndk-r29-linux.zip 87e2bb7e9be5d6a1c6cdf5ec40dd4e0c6d07c30b "$ANDROID_HOME/ndk/29.0.14206865" android-ndk-r29
if [ ! -x "$CARGO_HOME/bin/rustup" ]; then
 curl -fsSL --retry 2 --max-time 120 https://static.rust-lang.org/rustup/dist/x86_64-unknown-linux-gnu/rustup-init -o rustup-init
 curl -fsSL --retry 2 https://static.rust-lang.org/rustup/dist/x86_64-unknown-linux-gnu/rustup-init.sha256 -o rustup-init.sha256
 echo "$(awk '{print $1}' rustup-init.sha256)  rustup-init" | sha256sum -c -
 chmod +x rustup-init; ./rustup-init -y --no-modify-path --default-toolchain none
fi
rustup toolchain install 1.101.0 --profile minimal --target aarch64-linux-android,x86_64-linux-android
printf 'TOOLCHAIN_READY\n'
