#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
pkg=io/github/hoomanjcode/tinyasrkeyboard
javac -source 11 -target 11 -encoding UTF-8 -d "$work" app/src/main/java/$pkg/{AudioPipeline,FilePcm,LanguageRouter}.java tests/$pkg/FilePcmTest.java
java -Xmx48m -cp "$work" io.github.hoomanjcode.tinyasrkeyboard.FilePcmTest
