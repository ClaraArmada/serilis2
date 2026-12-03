# Reference scenes and generator revision 3

23 November 2026. Pinned scenes for comparing the same places before and after a terrain change, and the first
comparison made with them: generator revision 1 (existing Terran worlds) against revision 3 (new Terran worlds:
structural mountain belts and headwater streams; revision 4 is the same for the deep preset).

## Scenes

`docs/reference-scenes.tsv` (tab-separated: name, seed, circumference, x, z, section direction, section y range
or `0 0` for automatic framing, description). Run with:

```
bash tools/preview.sh diag/Scenes run docs/reference-scenes.tsv build/reports/scenes/after [revision] [scene...]
bash tools/preview.sh diag/Scenes compare build/reports/scenes/before build/reports/scenes/after build/reports/scenes/cmp
```

Per scene: `map.png` (exact columns, 192 px at 4 blocks), `context.png` (distant-terrain columns, 192 px at
32 blocks, map extent in red), `section.png` (one block per column, rock types by family colour),
`heights.bin`, and `metrics.json` (height range, wet fraction, checksum, routing startup, timings, heap, and the centre
column's generation stages). `compare` writes before | after | difference images (red higher, blue lower) and
`compare.json`. A full run of all twelve scenes takes about 3.5 minutes with a 2 GiB heap; run only the scenes a
change touches.

| Scene | Seed | Where | What it pins |
|---|---|---|---|
| cliff-coast | 42 | 1216, −7145 | andesite cliff coast, bench, sea caves |
| river-mouth | 42 | −13446, −756 | soft river mouth (the water-boundary section) |
| river-junction | 19 | 5150, −3724 | routed river with tributaries |
| pond | 42 | 10195, −3365 | sub-grid pond and banks |
| snow-chutes | 42 | −15502, 5361 | cold mountain face, gully snow |
| range-spine | 42 | −15872, 1536 | collision range crest |
| fold-belt | 42 | −13312, 2048 | foreland fold-and-thrust belt |
| fold-belt-2 | 19 | 14336, 5120 | fold belt at a boundary junction |
| fault-blocks | 6349830439679693665 | 7168, −1024 | rift flank fault blocks |
| seam | 42 | 16384, 2000 | mountains across the east–west seam |
| small-world | 42 (16,384 circumference) | −4000, 1000 | small planet |
| large-world | 42 (131,072 circumference) | −50000, −15000 | experimental large planet |

Structural candidates came from `Scenes scout`; no dry basin (playa) was found on seeds 42, 19 or
6349830439679693665, so that scene is still missing rather than substituted.

## Revision 1 → 3

| Scene | Changed columns | Mean / max change (blocks) | Water changed |
|---|---|---|---|
| cliff-coast | 1.9% | 0.02 / 1 | 0.02% |
| river-mouth | 28.9% | 0.68 / 47 | 0.21% |
| river-junction | 0.6% | 0.02 / 11 | 0.06% |
| pond | 0% | 0 / 0 | 0% |
| snow-chutes | 98.0% | 9.45 / 68 | 15.8% (lake edges move with the new base heights) |
| range-spine | 77.5% | 3.98 / 45 | 0% |
| fold-belt | 99.5% | 49.8 / 122 | 0% |
| fold-belt-2 | 99.9% | 109.5 / 349 | 1.7% |
| fault-blocks | 69.2% | 14.1 / 88 | 0.09% |
| seam | 14.0% | 1.13 / 63 | 0% |
| small-world | 0.2% | 0 / 2 | 0.05% |
| large-world | 16.6% | 0.29 / 17 | 0% |

Where a fold belt overlaps full mountain strength (fold-belt-2, at a boundary junction) the area drops by about
110 blocks on average: inside a belt the ridged peak relief is damped by up to 75% and replaced by fold ridges
(`TectonicTerrain`, in `sampleParts`). That and `FOLD_HEIGHT`/`RANGE_HEIGHT` are the main tuning values; they are
first values, not calibrated against references. Over three seeds, structure above 10 blocks covers about 3–12% of
land samples, above 30 blocks 0.3–1.9% (`Scenes coverage`).

Neutral relief views (`Scenes relief`) show the fold belts as elongated parallel ridges where revision 1 had chaotic
peaks, and a set of parallel scarp-bounded blocks on the rift flank. Sections show the cover arching with the folds.

## Existing worlds unchanged

`tools/preview/diag/RevisionChecksum` was compiled against the original commit (b1561b8) and the changed code.
Revisions 0, 1 and 2 give identical height/water/material checksums (seed 42, 1,500 columns; seed 19, 1,000 columns
including the deep basement from y −2032). Every new behaviour is gated on revision 3+.

## Generation cost

`./gradlew perfTest` (baseline in `src/test/resources/perf-baseline.properties`, second pass after warm-up, same
JVM; fails beyond 1.75× baseline):

| Measure | Revision 1 | Revision 3 |
|---|---|---|
| Routing startup | 8.0 s | 8.5 s |
| Chunk footprint, median | 16.2 ms | 16.0 ms |
| Chunk footprint, slowest (first in an area) | 78 ms | 244 ms |
| Distant column (isolated, sparse) | 1.33 ms | 1.19 ms |
| Sparse surface profile | 27.9 ms | 35.2 ms |

The first chunk in a new area routes the headwater streams of the surrounding cells (about 2.5–9 ms each, more near
rivers); later chunks reuse them. Distant terrain and the creation preview leave the streams out (they are a few
blocks wide), and karst site selection probes the stream-free ground, which kept those paths at revision-1 cost.
The stream caches are 8-way set-associative: direct-mapped, two active cells sharing a slot rebuilt each other on
alternate lookups and made exact maps near coasts up to 8× slower.

## Not yet checked

- In-game appearance of revision 3: fold belts, fault blocks, crest spines and streams while walking and flying,
  and how streams end at the distant-terrain boundary (distant levels coarser than 2 blocks omit them).
- Stream behaviour in arid climates (dry washes), near playas, and at large circumferences.
- Fold and fault amplitudes against the mountain reference matrix.
