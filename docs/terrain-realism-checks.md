# Terrain realism: implementation and validation

25 October 2026. This records generation behavior and bounded checks, not certification of every landform or a full
Earth-size playable world. The roadmap keeps implemented work, pending validation and missing extensions separate.
Existing geology thickness settings and the Terran vertical range (−1024 through 2031) are retained.

This page preserves the earlier completion pass and its measurements. The subsequent mod-inspired tributaries,
conduit graphs, formation metadata, terrain recipes and coastal prototype are recorded separately in
[terrain-systems.md](terrain-systems.md); use that page for the latest implementation boundary.

## Implemented

| Area | Behavior |
|---|---|
| Landform context | Cached 8/32-block derivatives; intermediate sampling spacings blend continuously. Distant donors pass their actual cell size. |
| Glacial systems | Sparse cold/high-relief source districts, short downhill trunks, U-shaped cuts, cirque heads, shallower hanging branches, lateral moraine ridges and gravel caps. |
| Drainage safety | Descending trunk floors meet open outlets; deposits are excluded from active cuts. Continuous segment cuts avoid artificial bend-bisector scarps. Hydrology runs after carving. |
| Terrain character | Qualitative rock resistance modulates weathering. Mature interior uplands retain broad worn ridges. Plateau terracing follows broad structure instead of every small hill. |
| Irregular intrusions | Finite tapering roof apophyses make compound stocks; existing anisotropic plugs and asymmetric oxbows remain. Distinct formation contacts remain sharp. |
| Gully snow | Visible face angle, concavity and a small poleward-aspect bias control retention. Steep x4-world ribs no longer become gentle slopes by dividing slope by four. |
| World size | World creation preview → World Size edits width/circumference, aspect and projection, including an experimental 40,000,000-block option. |
| Scale separation | Plate/continent/province geometry follows circumference. Heights, strata thicknesses, local valleys, gullies and block detail retain physical sizes. Huge worlds retain local drainage gradients instead of relying only on almost-flat continental slopes. |
| Large-world routing prototype | Capped global routing and a 1024-entry lazy cache of local reach windows. Adjacent windows share exact coarse outlets and water levels. It does not discover independently routed local tributary basins. |
| Preview work budget | Two preview workers, coalesced queued revisions, per-pixel cancellation checks and captured render dimensions. Old revisions cannot publish into the current buffers. |

The glacial model is a deterministic former-glacier shape approximation. It does not simulate ice transport, glacier
age, terminal-moraine lakes or avalanche snow transport. Geological resistance is qualitative, not measured strength.

## Reference choices and observations

| Reference inspected | Target and resulting change | What remains |
|---|---|---|
| `references/mountains/01-snow-in-gullies.png` | White branching chutes separated by exposed dark ribs. The first actual-face check found excessive rib cover; the snow rule now uses physical face angle. | Exact branching, snow extent and the distant transition need in-game comparison. |
| `references/structures/03-thrust-sheets-kananaskis-photo.jpg` | Steep bedded walls above a broader valley floor, with locally sharp summits. Sparse glacial troughs broaden floors without rounding every ridge. | This is a morphological comparison, not a reconstruction of Kananaskis. More hanging junctions and headwalls need inspection. |
| `references/rock-layers/04-grand-canyon-cliffs-and-slopes.jpg` | Resistant beds form cliffs, weaker beds slopes. Relative rock resistance now affects erosion instead of only changing the surface colour. | The 32-block resistance lattice can miss thin beds. Coastal cliff profiles and material transitions still need play checks. |
| `references/ocean/03-shelf-slope-canyon-fan.jpg` | Keep coastal plains, shelves and slopes distinct from small shoreline detail. Scale overviews are paired with fixed physical shore crops. | No new submarine sediment transport/fan simulation is implied. |

Additional primary references: [NPS glacial troughs and hanging valleys](https://www.nps.gov/articles/ushapedvalleysfjordshangingvalleys.htm),
[USGS Glacier National Park landforms](https://www.usgs.gov/geology-and-ecology-of-national-parks/geology-glacier-national-park),
and [NPS Rocky Mountain National Park erosion and glaciation](https://www.nps.gov/romo/learn/nature/geologicactivity.htm).
These guide process relationships; they are not evidence that generated terrain quantitatively matches a real site.

## Bounded evidence

- Full build and 60 unit tests passed. Regressions cover scaled continent geometry, physical local gradients at Earth
  size, map bounds, continuous landform blending, glacial floor/outlet ordering, valley-bend continuity, finite
  intrusion branches, and shared local-river window outlets.
- Six server GameTests passed, including full generator codec round trips at Earth-size width in flat,
  equirectangular and Mercator projections. The test checks unchanged height/minimum Y/vertical scale. It does not
  instantiate an entire Earth-size world.
- The 25 pinned views are rerendered against the preceding realism snapshot. Separate glaciation-off/on views use
  the same seed and other settings, so that comparison isolates glacial carving.
- Seed 42's glacial scout/refinement found a roughly 96-block raw cut and roughly seven-block moraine relief near
  (1099, −3888). Its 768-block final routed section had zero newly deep-water samples and zero adjacent water-level
  jumps over four blocks. This is a single acceptance section, not a general no-dam proof.
- The default terrain seed's 4096-point scout found no glacial cut over eight blocks. That is a bounded negative
  sample, not proof that the entire world lacks glacial features; no valley was inserted to make the preview pass.
- The actual snow-face check near (−15502, 5361), seed 42, retained snow at 1917/1917 sampled steep concave points and
  206/964 steep convex points. Fine/coarse material disagreement was 19.26% across the 128² patch. The 8/16/32 views
  show the gradual sampling change, but this disagreement is a reason to retain distant-transition validation.
- Same-seed scale checks cover widths 16,384, 32,768, 65,536 and 40,000,000, with square and 2:1 aspects. Global
  overviews use 64–96 pixels of width; highland and coast crops use the same four blocks per pixel at every size.
  Five latitude samples check each east/west seam. Reports record routing/startup cost and the exact crop centres.
- `TerrainCostStudy` measures two passes over 16 adjacent footprints, separately from global routing startup.
  The second pass reuses the complete footprint cache: its microsecond timings are lookups, not warmed rebuilds.
  Cold-local medians were about 17–18 ms per footprint in these two patches, with first-pass maxima of 106–192 ms.
  These CPU timings are not game frame times or evidence of travel performance under concurrent chunk loading.

The local report contains commands, hashes, metrics and per-process RAM records:
`build/reports/terrain-realism-completion-2026-10-25/index.html` and `manifest.json`. Runs are sequential, with two-CPU
preview JVMs, 2 GiB preview heaps, one-worker Gradle jobs and a 3840 MiB process-tree stop threshold polled every 500 ms.
The measured peak across this pass was 1868.5 MiB process-tree private memory; the highest preview was 738.9 MiB.
The same 512×256 whole-world frame took 244.5 s, compared with roughly 122 s in the preceding run. This records
additional CPU cost despite low RAM use; the pair is not a controlled hardware benchmark.

The final scale matrix used terrain seed 42 and vertical scale 4:

| Width / aspect | Overview samples | Sampled land | Global routing cells | Routing cell width | Startup seconds |
|---|---:|---:|---:|---:|---:|
| 16,384 / 1 | 9,216 | 27.04% | 16,384 | 128 | 0.86 |
| 32,768 / 2 | 4,608 | 26.91% | 32,768 | 128 | 1.87 |
| 65,536 / 2 | 4,608 | 26.91% | 32,768 | 256 | 1.94 |
| 65,536 / 1 | 9,216 | 27.00% | 65,536 | 256 | 4.38 |
| 40,000,000 / 2 | 2,048 | 26.86% | 32,768 | 156,250 | 23.81 |

All five sampled east/west seams had zero height and water differences, and each frame includes a bracketed actual
ocean-shore crop and a highland crop at four blocks per pixel. Stable sampled land coverage is useful evidence for
the macro scale separation; it does not qualify local rivers, coastal geomorphology or the full height distribution.

## Reproduce small checks

Run from Git Bash after building, using the cached Java 25 toolchain:

```sh
bash tools/preview.sh diag/GlacierStudy 42 build/reports/glacier-check
bash tools/preview.sh diag/SnowStudy 42 build/reports/snow-check
bash tools/preview.sh diag/TerrainScaleStudy 42 65536 2 build/reports/scale-check
bash tools/preview.sh diag/TerrainCostStudy 42 build/reports/cost.json -15502 5361
```

Use the session's process-tree memory guard for constrained runs. Do not replace the bounded Earth-size overview
with a high-resolution full-world image or a full-world chunk generation pass.

## Pending validation and genuine extensions

**Validation:** client control layout and interaction, rapid cancellation/size changes, generation and frame-time
profiling in play, fine/distant snow and material joins, more glacial outlet sections, and broader comparisons of
cliffs, old mountains, hills, flatlands and beaches. Residual round exposure patterns in the pinned mouth view still
need judgement against real terrain; reducing terracing does not make every round shape an artifact.

**Missing extensions:** independent basin routing away from coarse reaches and cross-tile drainage reconciliation;
local rooted tributaries are now implemented in the subsequent pass. Glacier transport
and history; terminal-moraine lake/dam evolution; avalanche snow transport. These are implementation work, not
validation items.

**Earth-size limits:** coarse global cells are still very large even though local reach windows preserve narrow
river geometry. The later rooted catchments add nearby tributaries but cannot guarantee off-network basin routing. Five seam
samples and codec round trips cannot qualify all precision, projection, shoreline, storage and distant-rendering
behavior at tens of millions of blocks. World height remains finite and storage remains chunk-column based.
[Terra/BTE projection trade-offs](https://github.com/BuildTheEarth/terraplusplus/wiki/Map-Projections) and its
[CubicChunks-based approach](https://github.com/BuildTheEarth/terraplusplus) are relevant comparisons, not capabilities
Serilis inherits. Untested extents remain experimental.
