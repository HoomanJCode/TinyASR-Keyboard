#!/usr/bin/env bash
# Run scripts/test-stream.sh at least once to materialize the pinned native archive and host org.json.
set -euo pipefail
cd "$(dirname "$0")/.."; base="$PWD/.deps/android-tools"; export JAVA_HOME="$base/jdk17" PATH="$base/jdk17/bin:$PATH"
d=build/route-tests; mkdir -p "$d"; pkg=io/github/hoomanjcode/tinyasrkeyboard; jar=.deps/test-libs/json.jar
echo "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796  $jar" | sha256sum -c -
g++ -std=c++17 -O2 -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I.deps/engine/include native/bridge.cpp build/native-host/release/libtinyasr.a -lpthread -ldl -lm -o "$d/libtinyasr_keyboard.so"
javac -cp "$jar" -d "$d" app/src/main/java/$pkg/{NativeSpeech,NativeLid,MixedTail,StreamingText,PendingSpeech,ParallelSpeech,SpeechRoute,LanguageRouter,DictationState,PackPlanner,SpeechMode,VoiceComposition}.java tests/$pkg/{RouterTest,ModeReplayTest,PauseTest}.java
if [[ ${1:-} == --pause ]]; then
    shift
    exec java -Djava.library.path="$PWD/$d" -cp "$d:$jar" io.github.hoomanjcode.tinyasrkeyboard.PauseTest "$@"
fi
if [[ $# == 1 ]]; then
    exec java -Djava.library.path="$PWD/$d" -cp "$d:$jar" io.github.hoomanjcode.tinyasrkeyboard.ModeReplayTest "$1"
fi
java -Djava.library.path="$PWD/$d" -cp "$d:$jar" io.github.hoomanjcode.tinyasrkeyboard.RouterTest "$@"
