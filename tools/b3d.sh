#!/bin/bash
# Compiles the pure generator and the 3D tools, then runs Blocks3D (see tools/README.md).
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; cd "$ROOT"
J=$(ls -d ~/.gradle/jdks/*25*/bin | head -1)
bash tools/cpure.sh
mkdir -p tools/out/preview/diag
"$J/javac" -nowarn -d tools/out/preview/diag -cp build/classes/java/main tools/preview/diag/Plumbing3D.java tools/preview/diag/Blocks3D.java 2>&1 | grep -v "^Note:"
"$J/java" -Xmx2g -cp "build/classes/java/main;tools/out/preview/diag" Blocks3D "$@"
