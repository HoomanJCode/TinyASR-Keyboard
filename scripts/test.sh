#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."; base="$PWD/.deps/android-tools"; export PATH="$base/jdk17/bin:$PATH"; mkdir -p build/logic-tests
javac -d build/logic-tests app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/{KeyboardLogic,TypingLayouts}.java tests/io/github/hoomanjcode/tinyasrkeyboard/LogicTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.LogicTest
pkg=io/github/hoomanjcode/tinyasrkeyboard
javac -d build/logic-tests app/src/main/java/$pkg/{TypingLayouts,PackPlanner,SpeechMode}.java tests/$pkg/{PreferencesTest,SpeechModeTest}.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.PreferencesTest
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.SpeechModeTest
python3 tests/check_catalog.py
