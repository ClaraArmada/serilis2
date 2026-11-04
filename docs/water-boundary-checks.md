# Water-boundary correctness

25 October 2026. This is a follow-up to the terrain/reference passes. It checks surface water against real adjacent
generated columns, rather than assuming the existing containment helper proves that every body is closed.

## Reproduced causes and changes

- **Coastal carving versus water classification:** the new wave-cut profile could lower a partially weighted bench
  below sea level without satisfying the narrower bare-platform material predicate. `CoastalLandforms.marineOpening`
  now uses the full connected cut footprint for sea water. Sediment classification no longer determines that extent.
- **River-mouth head mismatch:** projected river water could remain several blocks above the sea where its footprint
  overlapped the coast. A continuous shore-distance head cap meets the sea plane; the bed descends with it rather
  than becoming a dam or a dry shelf. Lakes are excluded from this mouth rule.
- **Coarse heads above fine erosion:** river and tributary heads came from broader terrain than the final eroded
  columns. They could paint deep water ribbons over already lower terrain, terminating at the nominal channel width.
  Main and side courses now constrain the projected head to local ground before cutting their beds.
- **Small-pond mask cutoff:** `SmallLakeGrid` ended water at 50% interpolation weight. That was not necessarily a
  terrain shoreline. Its constant head now extends through the candidate nodes' full support; actual terrain decides
  which columns are wet. A lazy block-resolution perimeter check uses detailed pre-water terrain plus existing
  channel/shore carving. Candidates with uncontained banks are rejected, without tilting the lake or building tall
  retaining walls. This check rejects a whole local candidate, so some otherwise usable sub-basins may be lost.
- **Containment after a neighbour dries:** a raw-neighbour check can miss a neighbour that itself loses water.
  A final shoreline bevel checks that neighbour's first containment result. This changes a dry collar by at most
  one block; larger defects must be fixed at their source. Chunk ring heights and isolated columns use the same rule.

The pond checks are capped at 512×512 physical blocks. Larger coarse routing cells do not generate these sub-grid
ponds; global lakes remain available. Independent physical-scale local ponds on huge worlds remain an extension.
No full-world fine water array, new background simulation, or allocation proportional to total world volume is used.

## Bounded validation

`WaterBoundaryStudy` checks 18 patches per terrain seed: eight fixed locations including the two reproductions and
the wrap seam, eight deterministic traced-river samples, and two actual regional-lake locations. Each patch checks
78×78 interior columns with real neighbours built by `chunkColumns`. Potential failures are then inspected through
actual `ColumnProfile.material` values, including snow/ice caps, rather than calling every height difference a leak.

Final terrain seeds: 42, 6349830439679693665 and 19. Together these cover 328,536 columns. All three final scans report
zero dry-boundary candidates and zero actual water/air faces against lower dry terrain. Sparse body-classification
samples include sea, lake and river water in every seed; these counts demonstrate coverage, not occurrence rates.

The expanded intermediate audit found inland river/pond curtain heights up to 8, 15 and 16 blocks respectively.
The final scans' largest water/air faces are 3, 3 and 2 blocks. River steps and terrain-following falls are not the
same as an unsupported body-mask edge. The diagnostic separately flags head changes larger than bed descent plus
one block: five in seed 42, twelve in the default terrain seed, zero in seed 19. These remain confluence/grade
follow-ups; this pass does not certify a complete hydraulic profile model or pretend every vertical river face vanished.

The full build, 73 unit tests and six server GameTests pass. New regressions cover partial coastal cuts, continuous
mouth heads, bounded shoreline correction, exact/chunk ring agreement, the reproduced inland cutoff, a flat enclosed
pond, a subsequently breached bank and the oversized-pond budget guard. Existing terrain/section consistency tests
also pass.

Runs use `tools/RunTerrain.ps1`: sequential jobs, two active Java processors, capped heaps and a 3840 MiB process-tree
stop threshold at 500 ms. The measured peak for this pass is 1504.6 MiB (1.47 GiB) private memory; preview scans remain
below 400 MiB. Pond-bank validation adds CPU work, and the build/test pass took about 97 seconds; this is not an
in-game travel benchmark. Check first-visit pond cost and concurrent chunk generation in play.

## Artifacts and limits

`build/reports/water-boundaries-2026-10-25/index.html` contains matched exact-material sections, before/intermediate/
final metrics, source hashes, commands and memory records. The mouth section is pinned at (−13446, −756), directed
west, y 36..79. The pond section is pinned at (10195, −3365), directed east, y 88..140. Each has 128 columns with the
anchor at pixel 64. Colours distinguish actual water, air, ice/snow and ground; they are schematic rather than textures.

These are bounded generation checks, not a planet-wide proof. Distant tile joins, arbitrary coarse sampling, finite
map outer borders and live fluid updates still need client checks. Subsurface water/karst flow and fully constrained
cross-reach hydraulic grades remain separate implementation work. Existing chunks are not rewritten; old/new terrain
boundaries in existing saves are not repaired by changing the generator.
