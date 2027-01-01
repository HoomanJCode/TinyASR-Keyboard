#!/usr/bin/env bash
# Host only. Requires scripts/build.sh, scripts/test-routing.sh, the public samples and detector.
set -euo pipefail
cd "$(dirname "$0")/.."
base="$PWD/.deps/android-tools"
export JAVA_HOME="$base/jdk17" PATH="$base/jdk17/bin:$PATH"
work="$PWD/build/v092"
t="${VIEW_DEPS:-$PWD/.deps/views}"
mkdir -p "$t" "$work/view-tests/com/android/tools"
t=$(realpath "$t")
test -s "$work/classes.jar"
test -s build/route-tests/libtinyasr_keyboard.so
test -s .deps/smoke/tinylid.bin

# Inputs to Robolectric's isolated class loader. No download or fixture reader in the APK.
fetch() {
    local url=$1 digest=$2 file="$t/${1##*/}"
    if [[ ! -s "$file" ]]; then curl -fsSL "$url" -o "$file"; fi
    echo "$digest  $file" | sha256sum -c -
    if [[ "$file" == *.aar ]]; then unzip -p "$file" classes.jar > "$file.jar"; fi
}
repo=https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented
for version in 14-robolectric-10818077-i7 15-robolectric-12650502-i7; do
    case $version in
        14-*) digest=3fdac2d463f431c6b8d83b9d0ca739e795de75fffedee648c6761bd4bd864701 ;;
        15-*) digest=33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f ;;
    esac
    fetch "$repo/$version/android-all-instrumented-$version.jar" "$digest"
done
google=https://dl.google.com/dl/android/maven2/androidx/test
fetch "$google/monitor/1.7.2/monitor-1.7.2.aar" 868cc120d10d024b886fa157e1e1eaee0e6a8e5d55e7f765ef41d8fc0fea775b
fetch "$google/espresso/espresso-idling-resource/3.6.1/espresso-idling-resource-3.6.1.aar" bc63a8780f1c707724e389f530cb2e1a6847da97f6a8114604c002aba2fd86ca
if [[ ! -s "$t/classpath" || tests/views/pom.xml -nt "$t/classpath" ]]; then
    mvn -B -ntp -f tests/views/pom.xml -Dmaven.repo.local="$t/repo" \
        org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath -Dmdep.outputFile="$t/classpath"
fi
pkg=io.github.hoomanjcode.tinyasrkeyboard
cp="$(cat "$t/classpath"):$t/monitor-1.7.2.aar.jar:$t/espresso-idling-resource-3.6.1.aar.jar:$t/android-all-instrumented-15-robolectric-12650502-i7.jar"
printf 'android_resource_apk=%s\nandroid_merged_manifest=%s\nandroid_custom_package=%s\n' \
    "${TINYASR_VIEW_APK:-$PWD/build/TinyASR-Keyboard-v0.9.2.apk}" "$PWD/app/src/main/AndroidManifest.xml" "$pkg" \
    > "$work/view-tests/com/android/tools/test_config.properties"
javac --release 11 -cp "$base/sdk/platforms/android-34/android.jar:$cp:$work/classes.jar" \
    -d "$work/view-tests" tests/views/ViewsTest.java
java -Djava.library.path="$PWD/build/route-tests:$PWD/build/ai" \
    -Drobolectric.offline=true -Drobolectric.dependency.dir="$t" \
    -cp "$work/view-tests:$work/classes.jar:$cp" org.junit.runner.JUnitCore "$pkg.ViewsTest"
