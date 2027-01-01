#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=$(realpath "${TINYASR_TOOLS:-.deps/android-tools}")
dir=$(realpath "${VIEW_DEPS:-.deps/views}")
apk=$(realpath "${TINYASR_VIEW_APK:?Provide a pre-existing test resource APK}")
export PATH="$base/jdk17/bin:$PATH"
pkg=io/github/hoomanjcode/tinyasrkeyboard
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/com/android/tools"
cp="$(cat "$dir/classpath"):$dir/monitor-1.7.2.aar.jar:$dir/espresso-idling-resource-3.6.1.aar.jar:$dir/android-all-instrumented-15-robolectric-12650502-i7.jar"
printf 'android_resource_apk=%s\nandroid_merged_manifest=%s\nandroid_custom_package=%s\n' "$apk" "$PWD/app/src/main/AndroidManifest.xml" "io.github.hoomanjcode.tinyasrkeyboard" > "$work/com/android/tools/test_config.properties"
javac --release 11 -encoding UTF-8 -cp "$base/sdk/platforms/android-34/android.jar:$cp" -d "$work" app/src/main/java/$pkg/*.java tests/views/{SettingsDependenciesTest,VoiceNoteViewsTest}.java
java -Drobolectric.offline=true -Drobolectric.dependency.dir="$dir" -cp "$work:$cp" org.junit.runner.JUnitCore io.github.hoomanjcode.tinyasrkeyboard.VoiceNoteViewsTest
