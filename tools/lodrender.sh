#!/bin/bash
# compile worldgen + LoD core + render harness, then render: lodrender.sh out.png camX camZ camY yaw pitch distance [blockMax] [minLevel]
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; ROOTW="$(cygpath -m "$ROOT")"
S="$(cd "$(dirname "$0")" && pwd)"
J=$(ls -d ~/.gradle/jdks/*25*/bin | head -1)
OUT="$ROOTW/build/classes/java/main"
SRC="$ROOT/src/main/java/net/github/claraworlddom/serilis/common/world"
bash "$S/cpure.sh"
mkdir -p "$S/out"
"$J/javac" -nowarn -d "$OUT" -cp "$OUT" "$SRC"/lod/*.java 2>&1 | head -20
"$J/javac" -nowarn -d "$(cygpath -w "$S/out")" -cp "$OUT" "$S"/harness/net/github/claraworlddom/serilis/common/world/lod/LodRenderHarness.java 2>&1 | head -20
out=$1; shift
"$J/java" -Xmx2g $JOPTS -cp "$OUT;$(cygpath -w "$S/out")" net.github.claraworlddom.serilis.common.world.lod.LodRenderHarness "$ROOTW/build/generated/serilis-assets/assets/serilis/preview_colours.json" "$(cygpath -w "$out")" "$@"
