#!/bin/bash
# Compiles the pure-Java world generator and one preview tool from tools/preview, then runs it.
# Usage: bash tools/preview.sh <Tool or folder/Tool> [args...]   e.g. bash tools/preview.sh SoilMap soils.png 6349830439679693665 0 0 8
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; ROOTW="$(cygpath -m "$ROOT")"
S="$(cd "$(dirname "$0")" && pwd)"
J=$(ls -d ~/.gradle/jdks/*25*/bin | head -1)
OUT="$ROOTW/build/classes/java/main"
tool="$1"; shift
src="$S/preview/$tool.java"
[ -f "$src" ] || { echo "no such tool: $tool (see tools/README.md)"; exit 1; }
bash "$S/cpure.sh"
dest="$S/out/preview/$(dirname "$tool")"
mkdir -p "$dest"
"$J/javac" -nowarn -d "$(cygpath -w "$dest")" -cp "$OUT" "$src" 2>&1 | grep -v "^Note:" | head -20
"$J/java" -Xmx2g -cp "$OUT;$(cygpath -w "$dest")" "$(basename "$tool")" "$@"
