#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."; base="$PWD/.deps/android-tools"; export PATH="$base/jdk17/bin:$PATH"; mkdir -p build/logic-tests
javac -d build/logic-tests app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/{KeyboardLogic,TypingLayouts}.java tests/io/github/hoomanjcode/tinyasrkeyboard/LogicTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.LogicTest
pkg=io/github/hoomanjcode/tinyasrkeyboard
javac -d build/logic-tests app/src/main/java/$pkg/{TypingLayouts,PackPlanner,SpeechMode,SetupStatus}.java tests/$pkg/{PreferencesTest,SpeechModeTest,SetupStatusTest}.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.PreferencesTest
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.SpeechModeTest
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.SetupStatusTest
python3 tests/check_catalog.py
javac -d build/logic-tests app/src/main/java/$pkg/{LanguageModel,LanguageFiles,ModelTransfer,NativeLanguage,Writing}.java tests/LanguageLogicTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.LanguageLogicTest
javac -cp build/logic-tests -d build/logic-tests app/src/main/java/$pkg/PersianPairs.java tests/persian/IndexTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.IndexTest

javac -d build/logic-tests app/src/main/java/$pkg/{LanguageRouter,RollingPcm}.java tests/$pkg/RollingRouterTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.RollingRouterTest


javac -d build/logic-tests app/src/main/java/$pkg/ClipboardParts.java tests/ClipboardPartsTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.ClipboardPartsTest

javac -cp build/logic-tests -d build/logic-tests tests/ModelTransferTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.ModelTransferTest

javac -cp build/logic-tests -d build/logic-tests \
  app/src/main/java/$pkg/{TypingLexicon,TouchStrictness}.java tests/TypingStrictnessTest.java
java -cp build/logic-tests io.github.hoomanjcode.tinyasrkeyboard.TypingStrictnessTest
