#!/bin/bash
# Renders labelled LoD panels of one view and stacks them:
#   lodpanels.sh out.png "camX camZ camY yaw pitch distance blockMax minLevel" "label|JOPTS[|extraClassDir]" ...
# Labels use _ for spaces. An extra class directory goes first on the classpath (e.g. an older LoD core, compiled
# from a past commit, for "before" panels).
# e.g. bash tools/lodpanels.sh cmp.png "-372007 538650 -60 0 -15 3000 2 3" "before|-Drevision=12|/tmp/oldlod" "after|-Drevision=14"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; ROOTW="$(cygpath -m "$ROOT")"
S="$(cd "$(dirname "$0")" && pwd)"
J=$(ls -d ~/.gradle/jdks/*25*/bin | head -1)
OUT="$ROOTW/build/classes/java/main"
SRC="$ROOT/src/main/java/net/github/claraworlddom/serilis/common/world"
bash "$S/cpure.sh"
mkdir -p "$S/out"
"$J/javac" -nowarn -d "$OUT" -cp "$OUT" "$SRC"/lod/*.java 2>&1 | head -20
"$J/javac" -nowarn -d "$(cygpath -w "$S/out")" -cp "$OUT" "$S"/harness/net/github/claraworlddom/serilis/common/world/lod/LodRenderHarness.java 2>&1 | head -20
out=$1; view=$2; shift 2
parts=(); k=0
for spec in "$@"; do
  IFS='|' read -r label opts extra <<< "$spec"
  cp="$OUT;$(cygpath -w "$S/out")"; [ -n "$extra" ] && cp="$extra;$cp"
  start=$(date +%s)
  "$J/java" -Xmx2g $opts -Dlabel="$label" -cp "$cp" net.github.claraworlddom.serilis.common.world.lod.LodRenderHarness \
    "$ROOTW/build/generated/serilis-assets/assets/serilis/preview_colours.json" "$(cygpath -w "$out.part$k.png")" $view | grep -E "L[0-9]:|total" | tr '\n' ';'
  echo " [$label, $(( $(date +%s) - start )) s]"
  parts+=("$out.part$k.png"); k=$((k+1))
done
python - "$out" "${parts[@]}" <<'P'
import sys, os
from PIL import Image
out, parts = sys.argv[1], sys.argv[2:]
ims = [Image.open(p) for p in parts]
o = Image.new('RGB', (max(i.width for i in ims), sum(i.height for i in ims) + 6 * (len(ims) - 1)), 'white')
y = 0
for i in ims:
    o.paste(i, (0, y)); y += i.height + 6
o.save(out)
for p in parts: os.remove(p)
P
