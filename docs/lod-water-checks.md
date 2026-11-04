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
