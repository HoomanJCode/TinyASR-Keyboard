#!/usr/bin/env bash
# Host JVM only. Requires benchmark-language.sh, SDK 34 and test-views.sh dependencies.
set -euo pipefail
cd "$(dirname "$0")/.."
base="$PWD/.deps/android-tools"
export JAVA_HOME="$base/jdk17" PATH="$base/jdk17/bin:$PATH"
bt="${BUILD_TOOLS:-$base/sdk/build-tools/34.0.0}"
jar="${ANDROID_JAR:-$base/sdk/platforms/android-34/android.jar}"
t="${VIEW_DEPS:-$PWD/.deps/views}"
w="$PWD/build/ai-view"
mkdir -p "$w/com/android/tools"
pkg=io.github.hoomanjcode.tinyasrkeyboard
cp="$(cat "$t/classpath"):$t/monitor-1.7.2.aar.jar:$t/espresso-idling-resource-3.6.1.aar.jar:$t/android-all-instrumented-15-robolectric-12650502-i7.jar"
"$bt/aapt2" compile --dir app/src/main/res -o "$w/resources.zip"
"$bt/aapt2" link -I "$jar" --manifest app/src/main/AndroidManifest.xml -A app/src/main/assets -o "$w/resources.apk" "$w/resources.zip"
printf 'android_resource_apk=%s\nandroid_merged_manifest=%s\nandroid_custom_package=%s\n' \
    "$w/resources.apk" "$PWD/app/src/main/AndroidManifest.xml" "$pkg" > "$w/com/android/tools/test_config.properties"
javac --release 11 -cp "$jar:$cp" -d "$w" app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/*.java tests/views/LanguageViewsTest.java
java -Djava.library.path="$PWD/build/ai" -Drobolectric.offline=true -Drobolectric.dependency.dir="$t" \
    -cp "$w:$cp" org.junit.runner.JUnitCore "$pkg.LanguageViewsTest"
