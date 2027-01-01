#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=$(realpath "${VIEW_DEPS:-.deps/views}")
sdk=${ANDROID_JAR:-.deps/android-tools/sdk/platforms/android-34/android.jar}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
pkg=io/github/hoomanjcode/tinyasrkeyboard
cp="$(cat "$base/classpath"):$base/monitor-1.7.2.aar.jar:$base/espresso-idling-resource-3.6.1.aar.jar:$base/android-all-instrumented-15-robolectric-12650502-i7.jar"
javac -source 11 -target 11 -encoding UTF-8 -cp "$sdk:$cp" -d "$work" app/src/main/java/$pkg/*.java tests/views/{SettingsDependenciesTest,VoiceNoteViewsTest}.java
java -Dsettings.shots="${SETTINGS_SHOTS:-}" --add-opens=java.base/java.io=ALL-UNNAMED -Drobolectric.offline=true -Drobolectric.dependency.dir="$base" -cp "$work:$cp" org.junit.runner.JUnitCore io.github.hoomanjcode.tinyasrkeyboard.{SettingsDependenciesTest,VoiceNoteViewsTest}
