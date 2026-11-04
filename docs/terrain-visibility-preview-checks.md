# Terrain visibility and creation preview checks

The October 28 screenshots are preserved under `references/bugs/experimental-preset-2026-10-28`.
Work on October 30 isolated a visibility-tree fault and profiled creation-preview sampling. Implementation and
bounded checks below do not qualify every graphics backend, seed, world size or experimental cube combination.

## Visibility fault

The client stores a camera-following ring of render sections. `ViewArea.sectionCount()` previously exposed that
ring's height to `SectionOcclusionGraph.GraphStorage`, alongside the full world's minimum Y. Minecraft's `Octree`
interprets a short section count as a short world and anchors its bounds at that minimum. Sections near the camera
can then lie outside the tree: its subdivision aliases unrelated sections into the same leaf slots, and its bounds
are culled at the wrong height. This explains disappearing terrain without requiring missing authoritative blocks.

`ViewAreaMixin` now reports the full world section count to the octree. The section-to-node array still uses the
resident storage's `size()`. `SectionOcclusionGraphStorageMixin` encloses the greater of horizontal and configured
vertical view distances when constructing the octree, without increasing the section ring or horizontal traversal.
No save conversion or terrain regeneration is needed for this rendering correction.

The initial fixed-camera reproduction uses world seed 777, the deeper preset, and camera approximately
`1290.5, 180, 1272.5`, looking down at 45 degrees. Cube loading, disk storage and streaming remain at their defaults
(off). Render distance is six chunks; distant terrain reaches 48 chunks with two workers. Before the correction,
turning distant terrain off leaves sky where native terrain should appear. After it, the same saved scene displays
continuous native terrain with distant terrain both enabled and disabled. All 637 nearby section lookups resolve
to the requested coordinates; 581 sections are compiled in this bounded sample. The world reports 254 vertical
sections while retaining only 2,535 render-section slots.

The final travel checks repeat six views in each of two worlds: deeper Terran with the default six-section vertical
radius, and ordinary Terran with twelve sections vertically and six horizontally. World section counts are 254 and
191 respectively; resident render-section counts are 2,535 and 4,563. Turning, higher camera positions, east-seam
approach and the wrapped continuation all retain correct nearby section coordinates. These runs use the same seed
and explicitly keep cube loading/storage/streaming off. They ran on OpenGL with an NVIDIA RTX 4060 Laptop GPU;
other backends and hardware remain unqualified.

Artifacts: `build/reports/terrain-bugs-2026-10-30/before` and `after`. The original screenshots have no recorded seed,
coordinates or graphics configuration, so the fixed scene establishes the reproduced fault, not exact replay of
the original images. Movement, vertical windows, wrapping, other presets and the creation UI have separate runs.

The initial deeper-world seam captures still show coarse distant-water colour/shape joins while fine tiles build.
Zero section-coordinate mismatches and completed captures do not establish a visually seamless LoD transition.
The subsequent [coverage and underwater checks](lod-water-checks.md) address the remaining mask, water ordering,
deep-bed observation and lighting issues separately from this native visibility-tree correction.

## Creation preview implementation

- A coarse map is published first, followed by one linear refinement. Every final pixel is sampled exactly once;
  coarse anchors are reused. Intermediate samples are approximate spatial coverage, not a changed terrain model.
- A maximum of four background workers exists; each render uses the configured one to four workers. Revisions
  capture their own arrays and coordinate transform, check cancellation per sample, and publish through a
  64-row queue. Seed replacement and screen closure cancel obsolete work.
- Completed rows are painted in order, so north-west shading never reads an unpublished row. Painting has a
  configurable time budget per tick, with a minimum of one row for progress. Texture upload and final legend
  counting are separate from this soft budget. View changes reuse sampled terrain and climate.
- Preview-only climate and cave-region caches avoid rebuilding spatial working sets across the map and its
  refinement. Capacity is fixed. Ordinary world generation keeps its existing cache sizes and climate equations.
  Cave geometry, geology, height and water rules are unchanged.

Client options in `config/serilis-client.toml`:

| Option | Default | Meaning |
| --- | --- | --- |
| `preview.resolution` | 256 | Longest image side; 64–1024. Set 512 for the previous resolution. |
| `preview.progressive` | true | Coarse map followed by a linear final pass; false uses final rows directly. |
| `preview.threads` | 2 | Background sampling workers, 1–4. |
| `preview.paintMillis` | 4 | Soft row-painting budget per client tick, 1–16 ms. |
| `preview.climateCache` | true | Enable the larger climate working set; false uses ordinary caches. |
| `preview.climateCacheCells` | 65536 | Entries in each humidity/wind cache, rounded down to a power of two. |
| `preview.caveCacheRegions` | 4096 | Cave-region entries, rounded down to a power of two; zero uses the ordinary cache. |

The preview caches use four-way replacement. The ordinary direct-mapped cache retains a dedicated fast path.
These are entry budgets for bounded small records, not a total process memory limit. A cave region has at most ten
short passage records; even regions with no passages retain the expensive negative result until eviction.

## Measurement method

`tools/preview/diag/PreviewCostStudy.java` exercises the actual preview's `sampleColumn`, `profile`,
`surfaceMaterial` and `climateAt` paths. Each run starts a separate JVM, uses two workers and the same terrain seed
derived from world seed 777, 32,768-block circumference, vertical scale four and generation revision two. It records
time to first completed row, complete initial overview, final sampling, per-stage CPU time and a checksum over every
pixel's height, water, material, temperature, humidity and wind. Its PNGs use schematic material colours. They are
sampling diagnostics; actual client screenshots separately validate texture colours and screen behaviour.

The old 512×256 row-order path took 158.365 seconds for final sampling in this run, with 283.702 CPU-seconds spent
inside profiles. A four-stage progressive prototype reduced initial coverage time but regressed total time to
338.196 seconds, so it was not retained. Stack snapshots exposed repeated humidity calculations and cave-conduit
construction. Larger climate caches alone did not remove the regression; retaining negative cave-region results
and using one linear refinement address those repeated working-set rebuilds. Intermediate measurements are
retained in the report and must not be reported as measurements of the final scheduler.

| Run | Initial whole map | Final sampling | Final samples |
| --- | ---: | ---: | ---: |
| Previous 512×256 row order | 158.270 s | 158.365 s | 131,072 |
| Final 512×256, same detail | 42.362 s | 121.910 s | 131,072 |
| New default 256×128 | 20.142 s | 84.134 s | 32,768 |

At the same resolution, final sampling is about 23% faster in this comparison; the earlier coarse overview is
approximate and the final data checksum is identical (`3802124232983850157`). Final 512×256 diagnostic PNGs are
also byte-identical. The lower default resolution reduces final map detail as well as cost; it is a separate quality
choice, not evidence of an equivalent-resolution speedup. These single cold runs are not statistical confidence
intervals. Timing excludes compilation and actual GUI painting. Final offline runs peaked below 540 MiB private memory.

Every run uses `tools/RunTerrain.ps1`, which samples descendant-process working set and private memory every 500 ms
and stops at 3,840 MiB. Offline JVM heaps are at most 2 GiB. Initial client fixtures use a separate 2 GiB game heap
plus the Gradle launcher/daemon; their monitored aggregate, rather than the Java heap, is the RAM check. Sampling is not a
guarantee against a transient allocation between polls. The initial rendering runs peaked at 3,253.3 and
3,493.8 MiB private memory respectively, without triggering the guard.

Two extended travel attempts reached 3,938.8 and 3,900.0 MiB private memory and were automatically stopped at the
next poll. Those failed qualifications remain in `travel-deep-guard.memory.json`, `travel-deep-guard-lower.memory.json`
and their logs. Later clients run only after Gradle exits, using a prepared invocation rather than overlapping the
builder with the game. Travel uses a 1,400 MiB game heap, one LoD worker, 64 MiB GPU vertex budget, 8 MiB completed
meshes, 16 MiB remembered columns and 16 queued jobs. These are fixture settings; shipped LoD defaults are unchanged. The sampled overall
peak was below 4 GiB, but exceeded the guard by 98.8 MiB before termination; no claim of a hard instantaneous RAM
ceiling is made. The creation-screen fixture initially peaked at 2,205.4 MiB private memory including its build/tests.
The successful separated travel clients peaked at 3,208.1 MiB (deeper) and 3,343.4 MiB (ordinary) private memory;
resident working sets were 2,067.2 and 2,071.8 MiB respectively. All 98 unit tests passed with no failures or errors.
The final separated creation-screen run peaked at 1,358.8 MiB private memory and 1,072.8 MiB resident memory.
After opening the preview, its coarse map appeared at 18.865 seconds and final terrain at 68.936 seconds. All climate
views reused the sampled data; rapid replacement of seeds 123, 456 and 777 returned the same seed-777 checksum.
Closing a newly started render also passed. Captures wait for completed texture uploads and the legend to reach a
rendered frame, including wind arrows. These times exclude the client's resource-loading startup.
The ordinary mod build passed afterward with `build -x test`; the already-passing 98 unit tests were not repeated
because production source had not changed. Packaging checks confirm the two visibility mixins and preview scheduler
are present and all temporary smoke/warning hooks are absent. The report records the resulting jar's SHA-256.

## Reproduction tools

- `tools/terrain-bug-smoke.gradle`: isolated client directory under the report. `-PbugRun=<label>` selects output;
  `-PbugWorld=terrain-bug-<id>` reopens an isolated fixture. `-PbugRegular` selects ordinary Terran for a new world,
  and `-PbugVertical=<sections>` sets the vertical view. The fixture captures on/off, turn, height and seam views.
- `-PbugPreview` runs the real world-creation preview fixture instead: terrain and climate views, repeated seed
  replacement, final-data checksums and closing during an active render. No playable world is created by that run.
- `ProgressivePreviewTest` covers uneven dimensions, single evaluation of each final pixel, publication,
  cancellation with a full queue and sampler failure. `PreviewClimateCacheTest` checks replacement and climate parity.
- `prepareTerrainBugLaunch` (with `--no-configuration-cache`) prepares dependencies and writes the chosen report's
  `launch.json` and argument snapshots, then exits. Run the saved invocation with
  `RunTerrain.ps1 -Label <label> -ClientLaunchFile <report>/<label>/launch.json -ReportDirectory <report>` to avoid
  keeping Gradle resident during the game check. Preparation and the client each retain their own RAM records.

Tool classes are excluded from normal builds. First-run onboarding is disabled only in the isolated client's
options. The fixture warning helper only acknowledges experimental-world prompts for explicitly enabled report
fixtures. It does not interact with normal saves or backup/version decisions.

## Remaining qualification

The original reporter's exact scene, other GPUs/backends, maximum view settings, multiplayer and combinations of
experimental cube loading/streaming still need broader testing. Startup routing remains work that must happen
before accurate rivers can be shown. Faster sampling and a painting budget do not establish an FPS guarantee;
large circumferences and long sessions require separate measurements. Native unbounded cubic chunks remain unfinished.
