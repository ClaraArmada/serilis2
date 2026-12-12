# Distant terrain coverage and water checks

Work dated 2026-10-30 follows the remaining holes and underwater/LoD joins reported after the
[native visibility-tree correction](terrain-visibility-preview-checks.md). It changes rendering and remembered
surface data; it does not regenerate saved terrain.
The supplied [coastal hole](references/bugs/lod-water-2026-10-30/01-coastal-hole.png),
[texture artifact](references/bugs/lod-water-2026-10-30/02-distant-texture-artifacts.png) and
[water band](references/bugs/lod-water-2026-10-30/03-water-lod-band.png) references are preserved byte-for-byte.

## Implemented

- Native opaque terrain draws first. `LevelRendererLodPassMixin` then closes that render pass, copies its depth,
  draws distant opaque terrain and water, and resumes native transparency. Both classic and improved transparency
  call paths use the same insertion point. The actual terrain fog, including underwater fog, is active here.
- Fog distance is calculated from the fragment's camera-relative position. Interpolating distances measured at
  corners of huge merged faces produced diagonal haze wedges across water and made nearby underwater terrain
  completely fogged when the face's corners were all outside the visibility range. Surface texture changes cannot
  correct that geometric interpolation error.
- A compiled section alone no longer establishes opaque pixel coverage. The section mask records fully faded-in
  native sections and whether a native section is available in a column. Opaque LoD yields only where native depth
  contains a pixel in such a column; fallback remains at sky-facing silhouettes. This does not depend on a water
  surface far above the bed or on every section of a steep column being compiled. The mask covers the square native
  section ring, including corners beyond a circular distance estimate; omitting them double-blended native/LoD water.
  Native water has a separate readiness bit: its section must be in the current visible draw list, fully faded in,
  and have a live translucent draw/vertex slice plus any required sorted-index buffer. The mask updates every frame;
  compilation alone does not justify removing fallback water while a native upload or index sort is pending.
- LoD parents remain available until children cover them. Overlapping block/smooth dithering is disabled by default:
  complementary pixel masks on different silhouettes could expose gaps, and overlapping water blends twice.
- Transparent water retains a procedural seabed. Remembered water-only columns no longer invent a solid plane at
  the 96-block scan limit or erase the procedural floor. Existing byte/GPU budgets still bound retained meshes.
  A solid `OCEAN_FLOOR` heightmap entry lets observation jump directly to a deep bed and scan the existing bounded
  96-block window there. Deep procedural beds lose skylight through water; observed beds use actual light. Previously
  full surface daylight made submerged coarse geometry visibly brighter than native ground.
- Water surfaces match native still-fluid height, use exclusive tile ownership and avoid opaque-face corner expansion.
  Flat colour is the default: repeated distant fluid textures caused distracting patterns and minification artifacts.
  Flat colour/alpha use the average of all frames of the actual fluid sprite, rather than treating the full biome
  tint as albedo. Experimental texture sampling uses that fluid sprite rather than its block particle sprite.
- Water opacity no longer changes with tile distance or interpolated corner-depth estimates. The default matches
  the native fluid's average alpha. **Extra depth absorption is experimental and off by default:** enabling it still
  creates a visible native-water colour boundary, so it is not part of the qualified default fix. An optional second
  depth copy, reusing the same texture after opaque LoD completes, measures the ray's actual water segment for
  exponential absorption. Deep seafloor approximation walls become submerged in opaque water; shallow beds remain
  visible. Camera-underwater views use Minecraft's terrain fog, without applying the above-water absorption again.
  The reflected surface term stays constant as transmission decreases; raising alpha alone brightened deep flat
  water relative to native water and made the boundary visible even after the geometry/fog correction.

The depth texture is one screen-sized depth image, reused on resize and released on shutdown. At 853×480, a
four-byte depth format costs about 1.56 MiB. Depth copies add GPU bandwidth; this is a correctness change, not a
measured rendering speedup. The native insertion point targets Minecraft 26.3's main-pass implementation.

## Inspiration and independent implementation

[Voxy's official fragment shader](https://raw.githubusercontent.com/MCRcortex/voxy/dev/src/main/resources/assets/voxy/shaders/lod/gl46/quads.frag)
checks distant fragments against native depth rather than treating chunk availability as pixel coverage.
[Iris's Distant Horizons integration documentation](https://shaders.properties/current/reference/mod-support/distant_horizons/)
documents separate distant terrain/water programs and depth inputs. These informed depth-aware ownership and
separate water ordering here; no renderer code was copied. This does not provide compatibility with those mods
or implement their complete water, shader or terrain pipelines.

## Controls

All are in `config/serilis-client.toml`:

| Setting | Default | Effect |
| --- | --- | --- |
| `lod.depthHandover` | `true` | Retain opaque fallback unless native pixels exist in a ready column. |
| `lod.seafloor` | `true` | Keep deep seabed geometry within existing mesh budgets. |
| `lod.waterAbsorption` | `false` | Experimental scene-depth optics; currently reveals a native-water colour boundary. |
| `lod.waterClarity` | `48` | Blocks per absorption length; higher is clearer. |
| `lod.waterOpacity` | `1` | Overall opacity multiplier after absorption. |
| `lod.texturedWater` | `false` | Experimental animated fluid texturing; keep off for flat distant water. |
| `lod.ditherTransitions` | `false` | Experimental overlapping block/smooth handover. |

The default path preserves the existing `lod.textureDistance` control for opaque terrain. Changing seafloor retention
rebuilds the manager; the shading controls apply to subsequent frames. Disabling quality controls can restore the
corresponding artifacts and is not a qualified alternative mode.
Extra absorption was tested with both raw tint and actual fluid albedo. Both exposed a native/LoD boundary; it stays
optional until native and distant water can share the same optical model. The final `water-ready` run disables it.

## Reproduction and scope

Artifacts are in `build/reports/lod-water-2026-10-30`. `tools/client/LodWaterSmoke.java`, included only by
`tools/terrain-bug-smoke.gradle -PbugWater`, opens the existing isolated seed-777 deeper-world fixture, with
cube loading/storage/streaming off. The first eight views match the earlier baseline: coast, turn, ocean,
waterline, underwater, underwater looking up, east-west seam and high coast. Wrapping aliases differ by exactly
32,768 blocks; these are the same canonical locations. The ocean camera is near `(16352.5,81.62,4608.5)`.

Additional settled/native-only ocean captures distinguish coarse fallback from actual land. A height probe finds
land up to Y=267 east of that ocean camera: the triangular emergent shape in initial captures refines into real
terrain, rather than being a water wedge. This is distinct from the rectangular underwater colour/geometry bands.
The initial underwater camera at Y=54.62 is over a bed near Y=-69; fog alone hides that bed. Additional native-only,
LoD, turn and upward views near the bed at camera Y=-60.38, with native distance two chunks, expose the submerged
handover within visible range. A successful capture list only proves fixture completion; images require inspection.

Use `prepareTerrainBugLaunch --no-configuration-cache` with the init script, `-PbugReport=build/reports/lod-water-2026-10-30`,
`-PbugRun=<label>`, `-PbugWater` and `-PbugWorld=terrain-bug-1793385137825`. After Gradle exits, launch its saved
invocation with `tools/RunTerrain.ps1 -Label <label> -ClientLaunchFile <report>/<label>/launch.json -ReportDirectory <report>`.
The client uses a 1,400 MiB heap, one LoD worker, 64 MiB GPU mesh budget, 8 MiB completed meshes, 16 MiB remembered
columns and 16 queued jobs. The wrapper checks process-tree private and resident memory every 500 ms and stops at
3,840 MiB. These fixture limits do not change shipped mesh budgets. Sampling is not a hard instantaneous RAM bound.
The final fixture also forces texturing/extra absorption/dither off, depth handover/seafloor on and opacity to 1.
These are runtime overrides: the saved on-disk config is not a readback of the in-memory values. `metrics.json`
records the applied fixture overrides separately.

Four unit regressions cover deep seabed retention without translucent corner expansion, the distinction between
native column availability and individual ready sections, and submerged skylight loss across large signed heights.
The fourth keeps compiled-section readiness distinct from uploaded/visible water-draw readiness.
Tool classes and experimental warning helpers must remain
absent from normal packaging.

## Pending validation

The final `water-ready` run completed 14 captures on OpenGL (RTX 4060 Laptop GPU), with classic transparency.
The matched coastal hole and the isolated sky-coloured water patch after wrapping are filled. The broad dark water
band and triangular fog wedges no longer appear in the ocean comparison. Near-bed views retain the native dark
seabed instead of the bright, smooth plate seen in the intermediate `refined` capture. Distant water is untextured;
the visible nearby texture is native Minecraft water. Early coarse terrain still refines visibly.

All 102 unit tests passed. The final client took 191.46 seconds including startup and capture waits; this is not
an FPS benchmark. It peaked at 3,436.9 MiB private memory and 2,165.1 MiB resident working set, without triggering
the 3,840 MiB guard. Other client attempts in this report also stayed below that peak. The normal build and packaging
checks, exact jar hash, all memory records and paired images are recorded by `tools/AssembleLodWaterChecks.ps1`
in `build/reports/lod-water-2026-10-30/index.html` and `metrics.json`.

Thin bright lines remain over the distant bed in `coast-turn`; this is not a claim that every seam has disappeared.
Topology-aware bed stitching remains open. Improved transparency runtime checks, broader GPU/backend coverage,
shader packs, multiplayer, experimental cube combinations, long travel and maximum distances remain pending.
Extra absorption requires an optical model shared with native water before it can become a default.
This is still a simplified surface renderer: refraction, reflection, waves, biome-dependent water colour, fine
underwater vegetation, full submerged cave geometry and topology-aware mesh stitching are separate work. Deep-water
absorption must not be used as proof that the underlying coarse/fine bed meshes have identical topology.

## Shores, stromatolites and sampled cells (4 December 2026)
On the play-tested Early Ediacaran coast (sand flats flush with the sea, laced with shallow channels and pools, and
stromatolite reefs) distant terrain first drew the flats as water and the reefs as flat green plates, and only showed
sand and heads once their chunks had been seen. Three causes, all in the procedural tiles:
- **Shores drowned, and square coastlines** (`LodMesher.shore`, `TerrainLodSampler.shores`). A smooth corner
  averaged its cells' tops: a flat at 62 (top 63) beside a channel floor at 61 (top 62) gave 62.5, under the water
  drawn at 62.75 over the shore ring, so every flat cell touching water went under. A corner where dry ground meets
  water now takes its height from how much of the land around it is dry: half a block above the water's surface for
  each half of dry land over half, below it for less (ground already higher, or lower on the wet side, keeps its
  height). The sampler measures that share inside shore cells (a cell whose wetness differs from a neighbour's,
  neighbours past the tile's border looked up so every tile agrees): eight more points of distant-terrain height in a
  three-by-three pattern. The coastline, where the smooth ground crosses the water's plane, lies where half the land
  around is dry: inside the cells and following the sampled shore, not along cell edges and diagonals. Corners of dry
  cells under the shore ring's water (low dry land beside the sea) are raised the same way, except on a tile's edge,
  where the tile beside it couldn't agree; that removed the ring's square edges. (Removing the shore ring instead
  kept the sand but made square, cell-edged coastlines.)
- **Heads as ice** (`TerrainLodSampler.frozenSurface`). A column whose material at the water's level was solid was
  taken for a frozen lake and drawn as a flat plate of that material: a stromatolite head reaching the surface became
  a cell-wide stromatolite "ice" plate. Only ice, packed ice, firn and snow count now.
- **Heads lifting whole cells** (sampled levels, cells over 2 blocks). One donor profile serves two by two cells; a
  donor on a head raised the cells out of the water. A head now gives a submerged cell its colour only (at the floor's
  height), and a dry neighbour sharing the donor keeps its own ground. Exact levels (cells of 1-2 blocks) still draw
  heads as blocks.

`lod.blockDetail` now defaults to 1 (cells up to 2 blocks drawn as blocks; 4-block boxes read as squares at a
distance). Existing client configs keep their value; set Block detail to 1 (or 0) in the LoD options to match.

Offline renders: `tools/lodpanels.sh` draws labelled panels of one view, each with its own settings and,
optionally, an older LoD core compiled from a past commit first on the classpath (`tools/lodrender.sh` also takes
`JOPTS="-Dseed= -Dwidth= -Drevision= -Dperiod="`). The render harness now takes water's opacity per pixel from the
water its ray crosses, as the game's shader does: its old per-quad opacity drew tile-shaped rectangles on distant
water that the game doesn't have (`build/reports/strat-2026-12-04/water_quad_vs_pixel.png`, labelled). Camera 60
blocks up at -372007, 538650 looking north, levels 3 and up, three labelled panels (base LoD on the revision 12 world;
this branch, same world; this branch, revision 14 world): `build/reports/strat-2026-12-04/lod_oblique_before_after.png`;
top-down from 400 up over the coast at -372300, 538500: `build/reports/strat-2026-12-04/lod_topdown_before_after.png`.

Cost: shore cells are 10% of the cells of coastal level-3 tiles and 7% of level-4 ones, each eight more height
samples. Filling the same six coastal tiles with and without shore sampling on this (shared, busy) machine: level 3
568 against 591 ms a tile, level 4 1,134 against 1,001 ms, means of two runs each, differences within the run-to-run
noise (up to 2x). Meshing is unchanged (a few comparisons per corner). Quads at the oblique view: 174,449 before,
171,354 after (revision 12 world), 169,401 (revision 14, fewer heads).

Not done: a faint step in water tint can remain where tiles of two levels meet over a sea floor whose sampled
depths differ; seen chunks drew microbial crusts and moss (thin carpets) that procedural tiles left out, so on crusted
Ediacaran land they showed as squares of a darker tone (found and fixed on `ws/perf` in `TerrainLodSampler`, not
repeated here: merge both); the colour of reef heads in sampled cells shows as small cell-sized smudges.
