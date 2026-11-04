#!/bin/bash
# compiles the pure-Java worldgen packages into the main classes dir (for offline harnesses)
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; ROOTW="$(cygpath -m "$ROOT")"
J=$(ls -d ~/.gradle/jdks/*25*/bin | head -1)
SRC="$ROOT/src/main/java/net/github/claraworlddom/serilis/common/world"
OUT="$ROOTW/build/classes/java/main"
JS=$(cygpath -w "$(ls ~/.gradle/caches/modules-2/files-2.1/org.jspecify/jspecify/1.0.1/*/jspecify-1.0.1.jar | grep -v javadoc | head -1)")
"$J/javac" -nowarn -d "$OUT" -cp "$OUT;$JS" "$SRC"/tectonic/*.java "$SRC"/geology/*.java "$SRC"/preview/*.java 2>&1 | grep -v "^Note:" | head -40
