#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="$PWD/.deps/android-tools/jdk17/bin:$PATH"
pkg=io/github/hoomanjcode/tinyasrkeyboard
tmp=$(mktemp -d)
trap 'rm -f "$tmp"/io/github/hoomanjcode/tinyasrkeyboard/*.class; rmdir "$tmp"/io/github/hoomanjcode/tinyasrkeyboard "$tmp"/io/github/hoomanjcode "$tmp"/io/github "$tmp"/io "$tmp"' EXIT
javac --release 11 -d "$tmp" app/src/main/java/$pkg/{CaptureOwner,DictationState,VoiceNote}.java tests/$pkg/VoiceNoteTest.java
java -cp "$tmp" io.github.hoomanjcode.tinyasrkeyboard.VoiceNoteTest
