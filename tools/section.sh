#!/bin/bash
# compile worldgen + section harness and render sections into $1
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; ROOTW="$(cygpath -m "$ROOT")"
S="$(cd "$(dirname "$0")" && pwd)"
J=$(ls -d ~/.gradle/jdks/*25*/bin | head -1)
bash "$S/cpure.sh"
OUT="$ROOTW/build/classes/java/main"
mkdir -p "$S/out"
"$J/javac" -nowarn -d "$(cygpath -w "$S/out")" -cp "$OUT" "$S"/harness/net/github/claraworlddom/serilis/common/world/tectonic/SectionHarness.java 2>&1 | head
"$J/java" -Xmx1500m -cp "$OUT;$(cygpath -w "$S/out")" net.github.claraworlddom.serilis.common.world.tectonic.SectionHarness "$ROOTW/build/generated/serilis-assets/assets/serilis/preview_colours.json" "$(cygpath -w "$1")"
