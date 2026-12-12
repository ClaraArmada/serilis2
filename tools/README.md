# Development tools

Offline harnesses and scripts used while developing. They expect a built project (`./gradlew build` once, so
`build/classes/java/main` and `build/generated/serilis-assets` exist) and the Java 25 toolchain Gradle downloads
(`~/.gradle/jdks/*25*`). Run from Git Bash, from anywhere (paths are relative to the repository).

## Offline renders (no game needed)
- `lodrender.sh out.png camX camZ camY yaw pitch distance [blockDetail] [minLevel]` — builds the distant-terrain
  tiles a camera would see (seed 777's terran world) and draws them with a software rasteriser; prints tile counts,
  build times and quads per level. `camY` negative = that many blocks above the ground. `JOPTS=-Dexpand=true`
  emulates the shader's pinhole expansion. Example: `bash tools/lodrender.sh lod.png 8000 2000 -60 0 -4 6000`.
- `lodpanels.sh out.png "camX camZ camY yaw pitch distance blockMax minLevel" "label|JOPTS[|classDir]" ...` — the
  same renders as labelled panels stacked in one image (labels use `_` for spaces); a class directory first on the
  classpath (an older LoD core compiled from a past commit) makes "before" panels. `lodrender.sh` and this take
  `-Dseed= -Dwidth= -Drevision= -Dperiod=` for other worlds; water opacity is per pixel, as in game (`-DquadWater=true`
  for the old per-quad opacity).
- `section.sh outdir` — renders vertical cross-sections through province contacts and faults (`SectionHarness`).
- `montage.py dir out.png` — puts every png in a folder side by side. `cmp.py dir a b ...` — counts sky-coloured
  pixels (holes) in renders and puts crops side by side.
- `cpure.sh` — recompiles only the pure-Java worldgen (`common/world/tectonic`, `geology`) into the main classes dir;
  the LoD core needs `javac` on `common/world/lod` too (lodrender.sh does both).
- `harness/` — the Java sources: render and section harnesses, and benchmarks (`ColumnBench`, `SampleBench`,
  `FootprintBench`, `LodSampleBench`, `HeightProfile`, `ProfileProfile`), `FindCoast`/`FindSpot` (viewpoints).

## Map previews (`preview/`, run with `preview.sh`)
For constrained Windows runs, `./tools/RunTerrain.ps1 -Label check -ToolArguments @('diag/SystemsStudy','42','build/reports/systems-check')`
wraps a preview in process-tree RAM monitoring, capped JVM settings and a 3840 MiB stop threshold. Windows must allow
read-only CIM process queries. `-Gradle -ToolArguments @('--offline','--no-daemon','--no-parallel','--max-workers=1','-Dorg.gradle.jvmargs=-Xmx1g','test')`
runs Gradle with the same guard. Logs go to `-ReportDirectory`; the default is the dated terrain-systems report.

`bash tools/preview.sh <Tool> [args]` recompiles the generator and the tool, then runs it. Seeds are **terrain** seeds:
world seed 777 has terrain seed `6349830439679693665`. Most tools assume the default terran planet (equirectangular,
32768 wide, aspect 2, vertical scale 4); x/z are block coordinates, `bpp` is blocks per pixel.
- `Preview seed bpp size out.png cx cz [PROJECTION width aspect [verticalScale [erosion]]]` — whole-world or regional
  terrain map: hillshaded heights, sea depth, plate boundaries; prints land fraction and height range. Example:
  `Preview 6349830439679693665 64 512 world.png 0 0 EQUIRECTANGULAR 32768 2.0 4.0`.
- `SoilMap out.png seed cx cz bpp [w h]` — surface materials (rock, soil, sand, snow...), each in its own colour.
- `HydroView out.png seed width [cx cz [bpp]]` — rivers, lakes and seas (hydrology).
- `ClimatePreview outDir` — temperature, humidity and wind maps of the whole planet (`clim_*.png`).
- `Mountains out.png cx cz bpp` and `Closeup out.png cx cz [seed]` — hillshaded relief of a region, close views.
- `GullyView out.png bpp cx cz` — gully/erosion detail.
- `geo/GeoImages generatedAssets handMadeResources outDir seed "x,z,len,yMin,yMax;..." "cx,cz,n;..."` — geology
  cross-sections and rock maps in block colours; `geo/Layers`, `geo/Expect`, `geo/ExpectHeights`, `geo/FindSettings`,
  `geo/Verify` — text checks of strata and settings.
- `Probe seed x0 z0 x1 z1 steps` — prints the surface material and rock layers along a line.
- `FindPolish terrainSeed [samples]` — bounded search for actual wet river/lake sites, exposed playas, ore-bearing
  columns and soluble-host cave sections. Prints verified coordinates; omitted features were not found within the
  sample budget. Use these coordinates with `geo/GeoImages` for exact column/footprint renders in texture colours.
- `diag/SystemsStudy seed outputDirectory` — bounded actual-system scouts, six-neighbour cave connectivity,
  tributary head wetness, a rocky-coast notch section and formation colours. Scout images are schematic; use
  `geo/GeoImages` for texture-average material colours. A failure/negative search is recorded, not filled with a
  fabricated landform.
- `diag/MountainReferenceStudy seed centreX centreZ outputDirectory` — fixed 8192/2048/512-block mountain crops,
  separate neutral relief and schematic material masks. Regional images use LoD heights; the four-block/pixel image
  uses exact generated column heights. It records the actual sampler, clipping, moisture/temperature and timing.
  Use with the 21-image matrix in `docs/mountain-reference-comparisons.md`; reference screenshots lack calibrated scale.
  Use `seed scout 0 outputDirectory` to select an interior candidate from 448 centres with explicit nine-probe
  dry-highland criteria; `selection.json` records the result and a negative search does not manufacture a sample.
  `AssembleMountainReferences.ps1` builds the local reference/crop comparison atlas and source/RAM manifest.
- `diag/WaterBoundaryStudy seed outputDirectory` — fixed and routed river/lake/coast/seam patches, exact neighbouring
  columns, actual water/air face checks and separate river head/bed-step metrics. It does not equate every river fall
  with an unsupported lake edge. `diag/WaterBoundaryFrames seed x z dx dz bottom top output.png` renders a matched
  exact-material 128-column section with explicit framing. See `docs/water-boundary-checks.md` for evidence and limits.
- Checks: `SeamCheck`, `SeamCheck2`, `SeamCheck3`, `Seam` (east-west seam), `Continuity`, `PondCheck`, `SpawnCheck`,
  `Steps`, `Predict`; diagnostics for past terrain artefacts in `diag/` (`Cliff`, `Fins`, `FinDissect`, `RiverWalls`,
  `Thin`, `WaterWalls`); benchmarks `Bench2`, `DsyncBench`. Several of these were one-off investigations: read the
  source for their arguments.
- `diag/ArtifactProbe` and `diag/MaterialEdges` pin the 2026-10-25 mountain/river artifacts: height before/after erosion
  and long straight surface-cover borders. `diag/ArtifactImageMetrics` reads crest measurements back from the saved
  before/after section images under `build/reports/terrain-artifact-fix`.
- `diag/RealismSurvey terrainSeed [candidateBudget]` — bounded land-column survey of coal ranks, iron, copper and
  soluble-host openings down to the current −1024 build floor; also prints a low coastal river site for mouth
  inspection. Counts describe this seeded sample, not real-world deposit/cave frequencies. A long vertical opening
  can be a narrow fissure; it is not proof of a giant cave or a navigable connected route.
- `diag/TerrainScaleStudy seed width aspect outDir [imageWidth]` — bounded height-only overview, routing/startup
  statistics and east/west seam samples. Default 96 pixels wide, including when testing huge map extents.
- `diag/GlacierStudy seed outDir` — 4096-point scout plus a 625-point local refinement, then glaciation-off/on relief
  maps and a routed cross-section at the same seed/settings. Reports a missing candidate rather than inventing one;
  records newly deep water samples and water-level steps for inspection.
- `diag/SnowStudy seed outDir` — fixed-budget cold-face scout and actual surface rules at 8/16/32-block derivative
  spacings, with the same exact column heights. Outputs snow masks and concave/convex retention statistics.
- `diag/Scenes` — pinned reference scenes ([docs/reference-scenes.md](../docs/reference-scenes.md)):
  `run docs/reference-scenes.tsv outDir [revision] [scene...]` renders each scene's exact 768-block map, 6 km context,
  rock section, heights, checksum, timings and centre-column stages; `compare dirA dirB outDir` writes height
  differences and before/after/difference images; `scout seed revision` finds fold-belt, fault-block, spine and
  playa candidates; `explain seed revision x z` prints one column's generation stages; `transect`, `relief`
  (neutral hillshade), `streams` (local stream branches per routing cell) and `coverage` (land share with structural
  relief) support tuning. Revision defaults to the latest. Volcanism (revision 5+): `volcanoes seed revision [width]`
  lists every volcano; `aquifers seed revision x0 z0 x1 z1` lists aquifers, cenotes and springs; `surface seed revision
  x z size out.png` draws exact surface materials at one block per pixel (lake floors shown under a blue tint) and counts
  deposits; `deepsection seed revision x z width yBottom yTop out.png` draws a deep section at two blocks per pixel;
  `find seed revision feature x z [count [radius]]` lists the nearest examples of a feature (as `/serilis find` in game).
- `b3d.sh seed revision x z size yBottom yTop out.png [all|special] [yaw pitch]` (`diag/Blocks3D`) — the exact blocks
  of a small box in 3D: boulders, tors, stromatolite heads, nodules; `special` shows only deposits, melt, mush and ore
  rocks under a translucent ground skin.
- `python tools/strom_render.py <assets root> out.png [old|new] [heads]` — living stromatolite forms drawn from the
  generated block models (`gradlew generateAssets`, root `build/generated/serilis-assets`), half-pixel voxels in
  isometric view: lone heads, columns, pairs, clumps and a block over a gap, joined by the current rule (`new`) or
  the old any-neighbour rule (`old`); `heads` draws every head variant larger.
- `diag/Plumbing3D seed revision x z size out.png [yaw pitch [yBottom yTop [exaggeration]]]` — a 3D block diagram of
  the melt, crystal mush and aquifer water under a place, the terrain as a translucent skin (2× vertical by default).
- `diag/RevisionChecksum seed revision [columns]` — heights/water/material checksum using only long-standing API.
  Compile it against an older checkout's classes too: identical output shows a change left that revision untouched.
  `diag/EarthChecksum seed revision period width [columns]` does the same for any planet width and period.
- `diag/EarthGeo` — the Scenes checks at any planet width and period (Scenes assumes the 32768 planet):
  `explain|line|stage|relief|surface|perf seed revision period width x z ...` (see the source for each mode's
  arguments). `relief` draws distant-terrain heights, `surface` exact top materials at any blocks per pixel, `stage`
  one `explain` stage as grey, `perf` the `perfTest` measures for two revisions in one process. A world seed's terrain
  seed is `SLChunkGenerator.terrainSeed` (Xoroshiro, `serilis:terrain`): 777 → 6349830439679693665.
- `diag/TerrainCostStudy seed outFile x z` — 16 adjacent cold-local footprints, then the same 16 through the complete
  footprint cache; separates routing startup and reports median/max milliseconds. The second pass measures cached
  lookups, not warmed rebuilds. This is an offline generation check, not frame time.

## Dev server (RCON)
Configure RCON in the ignored local `run/server.properties` on port 25575. Set `SERILIS_RCON_PASSWORD` in the
shell environment to match that server's password; the helper requires it before connecting. Keep the actual
password out of the repository. Start `./gradlew runServer`, then:
- `python tools/rcon_check.py "<command>"` — runs one command; stop with `python -c "from rcon_check import Rcon; Rcon().send(2,'stop')"`.
- `rcon_wrap.py`, `rcon_seam2.py`, `rcon_slide.py` — scripted wrap/seam, light/entity and loose-block checks
  (argument: this folder). For ticking tests set `pause-when-empty-seconds=0` while testing (restore 60 after).

## Other
- `diag/EnginePerformanceStudy output.json`, `diag/NoisePerformanceStudy output.json` and
  `diag/MountainScaleStudy outputDirectory` under `preview/` provide the engine-pass traversal/noise benchmarks and
  paired base-relief width study. Compile them against built main classes (the first also uses `common/world/cubic`
  and `common/world/lod`); the noise tool contains the frozen pre-optimization baseline and checks exact parity.
- `./gradlew --init-script tools/engine-smoke.gradle runClient` opts in to the client fixture under
  `build/reports/engine-2026-10-27/client`, creates an isolated Terran world, captures mountain/vertical/seam views,
  records LoD telemetry/frame intervals and a JFR, saves, then exits. `-PengineSmokeWorld=<fixture-folder-name>` reopens
  a fixture instead. `tools/client` is included only by this init script and is excluded from ordinary builds.
  The fixture config can enable experimental cubic disk storage; see `docs/engine-and-scale-checks.md` for its limits.
- `--init-script tools/terrain-bug-smoke.gradle prepareTerrainBugLaunch --no-configuration-cache` prepares the
  visibility/preview fixture without keeping the builder running during Minecraft. Select output with
  `-PbugRun=<label>`, a saved fixture with `-PbugWorld=terrain-bug-<id>`, ordinary Terran with `-PbugRegular`,
  a larger vertical radius with `-PbugVertical=12`, or the creation preview with `-PbugPreview`.
  Then run `./tools/RunTerrain.ps1 -Label <label> -ClientLaunchFile build/reports/terrain-bugs-2026-10-30/<label>/launch.json
  -ReportDirectory build/reports/terrain-bugs-2026-10-30` for the same process-tree RAM guard. See
  `docs/terrain-visibility-preview-checks.md` for successful checks, guard-stopped attempts and pending visual work.
- `diag/PreviewCostStudy progressive width outDir [climateCacheCells [caveCacheRegions]]` measures the actual creation
  preview sample path, initial overview and final data checksum. Run each comparison in a separate process.
- `AssembleTerrainBugChecks.ps1` verifies the completed client/unit/packaging artifacts and builds the visibility and
  preview report. Test hooks stay outside the ordinary mod jar.
- `./gradlew -I tools/batch3-smoke.gradle runClient [-Pbatch3World=<save in build/reports/batch3-2026-12-10/client/saves>] [-Pbatch3Settle=ticks]`
  (`client/Batch3Smoke.java`): with a world, the look-at panel, crusts round loaded chunks, the 2026-12-04 bug-report coast
  and clouds; without, a fresh revision-13 world with each coast style, rock forms, dunes and smooth/rough land found by
  `TectonicTerrain.landStyleProbe`, each shot at local noon (Serilis skies keep time by longitude). Output in
  `build/reports/batch3-2026-12-10`.
- `validate_assets.py build/generated/serilis-assets src/main/resources build/moddev/artifacts/minecraft-patched-<ver>.jar`
  — checks every model/texture reference resolves.
- `resdiff.py before after` — semantic diff of two built resource trees.
- `patchlib.py` — exact-match text patching that keeps line endings (`Patch(path).rep(old, new); .save()`).

## In-game screenshots
A temporary client hook did timed teleports and screenshots (run config with `--quickPlaySingleplayer <world>` and a
system property, the hook calling `Screenshot.grab`); it was removed after testing. Notes: set `pauseOnLostFocus:false`
in `run/options.txt`, give the client `-Xmx2200m`, and wait a minute or more after teleporting far: the integrated
server generates new chunks slowly on this machine, so at first only distant terrain shows there.
