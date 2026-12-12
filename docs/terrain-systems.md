# Terrain systems: first implementation pass

25 October 2026. This follows the mod/technique research proposal, in order: share erosion signals and profile;
route bounded regional tributaries; add host-checked karst graphs; introduce formation provenance and small terrain
recipes. The user's subsequent coastal photographs and diagrams add a rocky-coast prototype to this pass.

The later [water-boundary follow-up](water-boundary-checks.md) fixes exposed water edges discovered after this pass;
the reports below preserve their original snapshots and measurements.

World height (−1024 through 2031), vertical scale and the accepted temporary rock-thickness settings are unchanged.
Existing generated chunks are not rewritten. Newly generated terrain changes, so existing/new chunk joins in old
saves are not qualified by these checks.

## Implemented behavior

| Area | Implementation | Boundary |
|---|---|---|
| Shared erosion | `ErosionFilter.Sample` returns displacement, signed stripe position and an approximate gradient in one traversal. `TectonicTerrain` caches 16,384 four-block samples. Snow and sediment reuse the position mask with curvature. | Analytical stripes are not water routes. Distant coverage is not area averaged. |
| Tributaries | `RegionalDrainage` priority-floods 81 jittered samples to fixed trunk points/levels, accumulates rain and traces curved, connected branches. 256 cached catchments; 1024-block maximum trunk windows. | Limited to neighbourhoods of existing coarse reaches. No independent basin hierarchy, arbitrary tile reconciliation or calibrated stream-power simulation. |
| Karst | `KarstNetwork` tests up to 12 inlet/outlet pairs from 16 carbonate exposures per 512-block district. Accepted paths descend from an inlet shaft to an outlet-mouth candidate; small side joints share nodes. Rare widened sections require sustained recharge and thick hosts. 128 cached graphs. | Qualitative recharge and development, not measured occurrence or groundwater flow. Existing noise fissures/large candidates are still separate and need integration. |
| Column contracts | Selected graph openings bypass caps. Top-solid/non-air queries scan through openings; section shortcuts remain conservative. Coastal openings contain sea water below the static sea surface. | Actual play, player clearance and distant joins remain unqualified. |
| Formation provenance | One packed long per strata interval records a stable seeded ID, origin and relative event order. Alteration preserves it; intrusive/mineralizing bodies replace it. Equal-rock formations can remain distinct while uniform-rock queries still work. | IDs are procedural labels and orders are relative generation events, not geological ages or a complete deformation history. |
| Probe | Formation cross-section appended to the geology probe's mode list; block info reports generated formation ID, origin and relative order. | Build checked; client interaction and save/reload behavior need play validation. |
| Terrain recipes | Province geology selects mixed, clastic-basin, bedded-upland and worn-shield hill wavelength/amplitude recipes, blended across provinces. Active mountain belts retain their relief. | This first pass does not supply complete cuesta, tower-karst, dune or real-place landscape systems. |
| Rocky coasts | A bounded 32-block context lattice estimates shore distance/normal and retains actual rock/provenance. Physical-width cliff toes/benches, near-water notches and formation-grain sea caves complement existing shores. | No wave/tide/transport simulation, explicit arches, stack/stump sequence, or distant void geometry. Soft-cliff landsliding is not modeled. |

## Revision 3 additions (23 November 2026)

| Area | Implementation | Boundary |
|---|---|---|
| Structural relief | Plate-boundary profiles add a crest spine (a continuous floor under the ridged peaks along the range axis), a foreland fold-and-thrust belt and flexural basin ahead of collision ranges, a retro-arc belt behind ocean-continent ranges, and tilted fault blocks on continental rift flanks. Folds are narrow anticlines between broad synclines, each plunging out along strike independently (continuous because folds meet on syncline axes). Inside fold belts the chaotic peak relief gives way to the folds. Belts vary along strike. Kept out of the broad surface, so gullies still drain across belts. | First values; no range network, branching spines or transform relief yet. |
| Folded strata | `TectonicTerrain.structuralHeight` (8-block lattice) lifts and folds the continental cover in `Geology`, 1.1× the relief, so ridges are anticlines carrying their strata and the highest crests are breached. | Fault blocks lift their cover rather than tilting it. |
| Headwater streams | `LocalDrainage` routes each river-free routing cell on a 12×12 jittered sub-grid by a multi-sink priority flood: existing water (sea, lakes, ponds, tributaries) is a sink; otherwise one outlet on the border towards the routed downstream cell, at a point and level both cells derive from the same two routing points. Upstream cells' catchments enter as inflows, so stream width follows rain-weighted area (from 40,000 blocks²) up to the coarse river size; streams into river, lake or sea cells run on to them. Water only in humid cells and 2+ block channels. 1,024 tiles cached (8-way set-associative). | Base (pre-erosion) heights; no feed-through from cells that drain into their own water; omitted by distant terrain and previews; Earth-size cells need a finer level. |
| Diagnostics | `TectonicTerrain.explain` (probe "Built by", `Scenes explain`), pinned scenes, `perfTest`, `RevisionChecksum`. | Material/cap stages not explained yet. |

Revisions 3 (Terran) and 4 (deep) carry these; 0–2 are checksum-identical to before (`RevisionChecksum`, seeds 42 and
19, including the deep basement). Measurements and images: [reference scenes](reference-scenes.md).

## Revision 11 additions: Earth-sized geology (3 December 2026)

User screenshots of an Earth-sized barren world (seed −2153224236331416861, terrain seed 5357740972244755353, deep
preset revision 10) showed, at −30693, 790341, a flat orange plain with grey stone streaks all running north-west to
south-east, and shallow seas full of small islands elongated the same way. `tools/preview/diag/EarthGeo` (`explain`,
`line`, `stage`) traced it to three generator faults and one surface rule; revisions 11 (Terran) and 12 (deep) fix them.

| Fault | Cause | Revision 11 |
|---|---|---|
| Parallel streaks and aligned islands | Hills were one noise sampled at the province-blended wavelength, at p / wavelength with p the point on the planet. Noise there shifts by &#124;p&#124; times the wavelength's relative change: at Earth size (&#124;p&#124; ≈ 6.4 million blocks) a 220→520 blend across a 270 km region edge squeezed it about 30-fold along the blend direction. Harmless on the reference planet (&#124;p&#124; ≈ 5,000). | Each landform recipe's hills at its own fixed wavelength, mixed by weight and normalised (`blendedHills`). |
| No abyssal hills on spherical worlds; a plate-wide offset instead | The fabric's across/along directions were projected onto the tangent plane at the point itself, which is perpendicular to p, so both coordinates were zero: each plate got one constant of up to ±18 blocks, applied on every shelf and lowland near sea level (it decided whether a whole coastal plain was land or archipelago). | 3D noise squeezed along the plate's motion axis and domain-warped: separate hills about three times as long as wide, lying across the motion; only on the deep ocean floor (with the seamounts); widened with the mountain scale, about 7 by 20 km on Earth (real abyssal hills: 1–10 km by 10–50 km, en echelon). A first try with ridged noise (1 − &#124;n&#124;) traced unbroken lines that ringed the motion axis like fingerprints across whole oceans. |
| Dead-flat lowlands, coastlines as smooth arcs | Province-scale features grow with the planet, local hills do not; on Earth nothing filled 1–270 km. | Regional relief: noise octaves from half a province down to 1,024 blocks, gain 0.6 per octave (amplitude ∝ wavelength^0.74, coastline dimension about 1.25 as measured for real coasts). None on the reference planet. Near sea level hills are damped by 75% (coastal plain and inner-shelf sediment), and the shoreface steepens the broad surface across sea level (± 3 units, tanh over 2: waves plane shoals to wave base, coastal plains build just above the sea), so the shore is a line rather than a land/water maze over a shallow shelf. |
| Whole coastal lowlands of beach sand | Beaches used the routing grid's ocean weight, which falls off over a fraction of a cell: tens of kilometres on Earth. | Beach sand only within 40 blocks of the routed shoreline (fading over 24 more), from the coastal context's physical shore distance. Barren worlds get patchy sand sheets instead on low, gentle ground (an isotropic 180-block field, more sand lower down, gravel lag on slopes): before land plants, rivers spread as sheet-braided sand and gravel and wind gathered the sand. |

Before/after renders (Earth size, the user's seed, 4 to 1,024 blocks per pixel) are in
`build/reports/geo-2026-12-03/`. Revisions 0–10 checksum identically to before (`RevisionChecksum` seed 42, and
`EarthChecksum` at Earth size for revisions 9 and 10, barren and alive). The planet's land fraction is unchanged (33%
on the user's seed). `EarthScaleReliefTest` measures the hills' anisotropy over a 768-block patch at the reported
place (structure-tensor eigenvalue ratio, 1 = isotropic): 3.0 in revision 10, 1.1 in revision 11.

Cost (one process, revisions interleaved, a loaded machine): `sampleParts` 13.9 → 14.1–14.9 µs at Earth size and
19.0–19.2 → 19.9–20.8 µs on the reference planet; isolated Earth-size `columnAt` 1,794 → 1,913 µs (+7%) and cold
sparse surface profiles +10%, mostly the shore-distance lattice behind the beach rule (skipped far inland). The abyssal
fabric is worked out only on the deep ocean floor. `EarthGeo perf` reproduces these.

Not fixed: the routing grid's coastal ramp still lifts low ground on the land side of the coarse shoreline to sea level
across half a routing cell (about 20 km on Earth), so wide flat sea-level flats remain there, and land/sea mazes where
the broad surface sits within a few blocks of sea level; see the roadmap.

## Revision 13 additions: varied land (4 December 2026)

The user, looking at an Earth-sized Early Ediacaran world (terrain seed −3229385190920398495, deep preset revision
12): coasts were too uniform and too island-covered, lowlands all equally noisy, nothing showed the wind on bare
land, and there were no large exposed rocks. Revisions 13 (Terran) and 14 (deep) add regional styles; the presets now
use them. Code: `tectonic/LandStyle`, `tectonic/AeolianLandforms`, the style profiles in `CoastalLandforms`, ground
covers in `TerrainSections.markCover` and `SurfaceFeatures.GROUND`. Mountain belts, volcanoes, rivers, caves and the
existing rocky-coast profiles are unchanged; mountain relief is not touched by any of it.

| Area | Revision 13 | Driven by |
|---|---|---|
| Coast styles | Five styles mixed by a softmax: **strand** (strong shoreface, coastal sediment buries 97% of hills near sea level, short regional octaves halved; a clean shoreface out to ~600 blocks with no islets), **archipelago** (drowned topography: hills kept, short octaves ×1.7, a weak shoreface: skerries and rias), **cliffed** (steep shoreface, land lifted ~14 blocks at the shore, full rocky cliff profile), **barrier** (a low sand island ~280 ± 130 blocks offshore, a lagoon 2–3 blocks deep behind it, tidal inlets), **deltaic** (a very flat plain just above the sea up to ~1,500 blocks inland, wide shallow tidal flats and delta front, mud). Strand, barrier and deltaic coasts lose most of the hard-rock cliff profile. | Plate-boundary relief (active margins), latitude (storm-belt wave energy, low equatorial swell, polar fjord/skerry coasts), shield and clastic-basin provinces (sediment supply), and slow noise for relative sea level and the rest. On the user's planet, near-sea-level samples: strand 18%, archipelago 23%, cliffed 25%, barrier 21%, deltaic 13% (`LandStyleTest` requires each between 3% and 50%). |
| Land texture | A regional field from smooth (worn shields, sediment basins: hills traded for broad low swells, short regional octaves ×0.45, gullies 55% shallower) to rough (near mountain belts: sharp incised valleys from inverted ridged noise, short octaves ×1.4). | Provinces, mountain-belt proximity, slow noise. |
| Rock forms | Bornhardts (inselbergs, 90–230 blocks across, up to 85 high, steep domes on a short apron), kopjes (18–40, rounded piles), mesas (140–320, flat cap, scarp, talus) and buttes (28–60). Bare rock on the forms, a gravel and boulder apron at their feet. Only on dry land above the coastal plain, away from mountain belts. | Lattice cells (640 and 200 blocks) with clustering and latitude dryness; domes weighted by shield provinces, mesas by flat-lying sedimentary ones, where each form stands. |
| Wind | Transverse dunes (84-block spacing, gentle stoss, steep lee) where sand is plentiful and the wind steady; barchans (crescents, horns downwind) where it is scarce; linear dunes (190-block spacing) under two winds (the subtropical calm belts); crossing networks under variable winds; yardangs (32-block spacing) in low, soft, sand-starved ground; sand sheets, desert pavement (gravel lag over sand), bare wind-stripped rock on higher or sloping ground; loess (silt) on the moister margin. Up to ~6–10 blocks; never digs hollows. 16 fixed orientations blended by wind direction, blended across the east-west seam. | `ClimateModel` wind and humidity on a 64-block lattice: activity = dryness × (0.35 + 0.65 windiness) (barren worlds below humidity 0.29, living worlds only deserts below 0.24), a sand-supply field, directionality from the circulation band; field edges warped and dithered so they don't follow the climate's 128-block cells. Microbial crusts stay off moving sand. |

Before/after renders are in `build/reports/terrain2-2026-12-04/` (`compare-*.png`: revision 12 left, 14 right;
`after-*` alone for forms and dunes, which have no before). `EarthGeo style` colours the coast styles and textures;
`EarthGeo exact` draws exact columns (dunes); `TectonicTerrain.explain` has a "land style" line. Revisions 0–12 are
checksum-identical (`RevisionChecksum` seed 42 for 0–12, `EarthChecksum` on the user's planet for 11 and 12, alive
and barren; `RevisionChecksumTest` keeps 1, 3, 9–12 pinned). The climate's wind and humidity caches are now shared by
every `ClimateModel` of a terrain (values unchanged).

Reference scenes (`docs/reference-scenes.tsv`, revision 11 against 13, `Scenes compare`): mountain scenes keep their
heights (range spine mean change 0.03 blocks, snow chutes 0.03, seam 0.4, second fold belt 0.3, first fold belt 3.1);
the fault-block, river and coast scenes change by 5–9 blocks on average (coast styles, texture), with their faults,
rivers, cliffs and sea caves still in place. Planet land fraction on the user's seed is unchanged (13%).

Physical-width profiles (barrier islands, strand shorefaces, deltaic flats) follow the routed shoreline from
`CoastalLandforms`; on an Earth-sized planet the routing cells are ~39 km, and where the real coast lies well seaward
of the routed line (on low shelves) only the regional part of the style applies.

Not done: river-mouth deltas proper (lobes, distributaries; deltaic coasts are a style of the whole stretch), barrier
islands along the land side of the coarse routed shoreline, star dunes as such, tors at block scale beyond the
revision 7 ones, distant terrain shows no dunes (they are smaller than its cells), and the style weights are first
values tuned on two seeds.

## Inspiration and attribution

These are independent implementations of the proposed adaptations, not imported mod code or assets.

- [Runevision's analytical erosion](https://blog.runevision.com/2026/03/fast-and-gorgeous-erosion-filter.html): reusable
  shape signals beside displacement. Retain connected river graphs separately from visual erosion stripes.
- [TerraForged](https://github.com/TerraForged/terraforged.github.io/blob/master/index.html) and
  [Cordonnier et al.'s drainage/erosion work](https://onlinelibrary.wiley.com/doi/full/10.1111/cgf.12820): coordination
  of drainage, shape and decoration. The local rooted flood here is not their global erosion simulation.
- [Geologically coherent cave networks](https://aparis69.github.io/public_html/projects/paris2021_Karsts.html):
  constrain conduit structure by geological hosts and endpoints. The current short candidate paths are much simpler
  than anisotropic network synthesis.
- [TerraFirmaCraft geology](https://terrafirmacraft.github.io/Documentation/1.21.x/worldgen/world-preset/) and
  [host-dependent veins](https://terrafirmacraft.github.io/Documentation/1.21.x/worldgen/features/veins/): explicit
  geological rules. Formation identity/provenance is our adaptation; realistic deposit grades remain future work.
- [Tectonic](https://modrinth.com/datapack/tectonic), [Terralith](https://www.stardustlabs.net/terralith) and
  [Terra samplers](https://terra.polydev.org/config/documentation/objects/NoiseSampler.html): landform variety and
  composable profiles. The present recipes are a small foundation, not a general scripting engine or density rewrite.

## Coastal references supplied by the user

Local reference copies are `references/coasts/01-user-coast.png` through `10-user-coast.png`, in attachment order.
They are reference images, not game assets. Their original photographers, exact locations and reuse licences are
not established; do not redistribute them as mod assets or infer rock type solely from colour.

| Images | Useful target | Current implementation versus missing work |
|---|---|---|
| 01 | Fractured pale rock foreshore, pools and exposed bedding/joints | Bare benches and sea openings are a first approximation. Actual joint surfaces, rock pools and marble-specific weathering remain. The photograph alone does not establish its rock type. |
| 02, 06, 07 | Headlands, pocket beaches, coves and varied cliff-foot debris | Existing coast relief plus new cliff/bench profiles and sea caves. Fetch-controlled beach supply, rias and coherent headland/bay development remain. |
| 03, 04, 05 | Normandy-style chalk cliffs, cliff-top plateaus, coves, arches and a detached needle | Chalk stays chalk. Notches/benches/caves exist; flint horizons and derived shingle, dry valleys/valleuses, arches and isolated stacks remain implementation work. |
| 08, 10 | Wave undercutting, retreating walls and shore platforms | Static cliff/bench/notch geometry. No time-stepped retreat, dynamic collapse or tidal exposure. |
| 09 | Cave → arch → stack → stump teaching sequence | Sea-cave prototype only. Through-headland arch geometry, collapse/isolation and stumps remain explicit extensions. |

The chalk distinction is supported by [BRGM's account of differing Channel cliff rocks and resistance](https://www.brgm.fr/fr/actualite/video/littoral-surveiller-erosion-gerer-trait-cote).
[CNES's Étretat study](https://cnes.fr/geoimage/etretat-un-site-remarquable-niche-creux-falaises-de-cote-dalbatre)
also relates the plateau, dry valley, chalk formations and differential erosion. The
[Geological Society's coastal erosion overview](https://www.geolsoc.org.uk/ks3/gsl/education/resources/rockcycle/page3584.html)
links shore platforms, shingle and sediment transport. These support process choices, not claims of reproducing
Cornwall, Brittany or Normandy quantitatively. The Channel's outline alone does not explain all their coast forms.

## Validation and budgets

The local report is `build/reports/terrain-systems-2026-10-25/index.html`, with metrics, images, source hashes,
commands and per-run process-tree memory logs. `tools/RunTerrain.ps1` runs jobs sequentially with two active Java
processors, 2 GiB preview heaps, 1 GiB Gradle/child JVM defaults and a 3840 MiB process-tree stop threshold at 500 ms.
It stops children if monitoring fails. The guard measures this run's process tree, not total desktop RAM.

The full build and all 66 unit tests pass, including formation-preserving alteration/splicing, same-rock uniform
classification, finite intrusion provenance, downhill rooted tributaries, erosion-signal bounds and continuous
coastal profile weights/support. All six server GameTests pass. The measured maximum across this pass is
1522.4 MiB (1.49 GiB) process-tree private memory; final scout previews stayed below 400 MiB. These are sampled
process peaks with a guard, not a formal hard allocation bound.

The fixed 16-footprint patch near (−15502, 5361), seed 42, measured roughly 14.0 ms cold median before this pass,
9.9 ms after the shared cache alone, and 13.0 ms after adding the systems. Routing startup was about 1.44 versus
2.14 seconds before/after. These small sequential measurements include new work; they are not controlled benchmarks
or game frame times. The microsecond second pass reuses complete footprint objects and is only a cache lookup.

The bounded final scout found three actual karst systems in 87 stratified districts: 887 sampled trunk centres
contained no solid blocks, and six-neighbour flood checks reached each selected outlet through generated non-solid
voxels. One of 154 side-fissure centres was solid; narrow joints are not guaranteed traversable routes. This does
not prove player clearance, cave water behavior, global connectivity or a real-world occurrence distribution.
Eight sampled tributary catchments contained 92 branches; 36/92 sampled heads were wet after final terrain and
water containment. Branch existence is not a guarantee of perennial flow. A pinned andesite coast near (1216, −7145)
contains an actual notch. These are bounded positive examples, not global coverage claims.

The fixed snow patch at (−15502, 5361), seed 42, has 17.04% fine/coarse material disagreement, versus the earlier
19.26% at this location. Fine sampling retains snow at 1789/1917 steep concave samples and 238/964 steep convex
samples, compared with 1917/1917 and 206/964 before. Better agreement alone does not establish better snow morphology:
some concave cover was lost and some convex cover gained. Retain reference/in-game tuning. A separate maximum-slope
scout moved to another patch and measured 23.27%; it is not a matched before/after comparison.

The bounded coastal scout found an andesite notch but no qualifying chalk notch. The Normandy chalk/coastal-arch
references are therefore targets, not positively validated generated counterparts in this report.

## Pending validation

- More seeds, catchments, mouth junctions and coastal sections; warm chalk coasts versus cold volcanic/hard coasts.
- Cave headroom/crawling, entrances, host contacts and exposed water behavior in play. Wider trunks and sparse controls
  need their own fixed acceptance scenes.
- Fine/distant snow and material joins, cancellation, concurrent travel cost and probe interaction in the client.
- Reload/visit-order consistency, world wrapping and larger widths with the added systems.
- Shape comparisons against the supplied photos. The schematic scout colours are not an in-game visual comparison.

## Remaining implementation

Independent off-network basins; cross-tile drainage reconciliation; richer geological event/deposit models; caves
following complete formation/fault histories; integration of noise fissures and conduit graphs; groundwater/sumps;
full landform families; coastal arches, detached stacks/stumps and collapse; flint/shingle and coastal sediment
transport; waves/tides; area-averaged distant snow and a distant representation for cliff voids. These are missing
systems, not pending-validation labels.

## Debug map
The M key (operators, or single player with cheats) opens a map drawn from the terrain functions
(`client/map/DebugMapScreen`). Drag, arrows or WASD pan (shift: faster); scroll or +/- zoom, keeping the block under
the cursor in place; R comes back to you; a click teleports there (wrapped round the planet, clamped inside the map;
the server picks the height). Zoom runs from 1 block a pixel to the whole planet across the screen.

- **Maths** (`MapView`, unit-tested): doubles throughout (Earth-sized coordinates are past float precision), tile
  positions from the tile index so neighbours meet exactly, the centre kept over the map north-south and brought back
  by whole turns round a wrapping planet.
- **Tiles** (`MapTileRenderer`, 64 pixels, no client classes so tests and benchmarks call it): hillshaded surface
  materials and water by depth, as in the world preview. Zoomed out (16+ blocks a pixel) heights are the base height
  per pixel with the sea where `Hydrology.column` would put it (low ground on the sea side of the coarse shoreline,
  shores rising to a beach); relief is exaggerated by sqrt(blocks per pixel / 8) so far zooms aren't flat colour.
  Surface materials come from `TerrainSections.mapSurface` on a lattice 2-8 pixels apart, blended. A draft (heights
  every 4-8 pixels, materials every 16) shows first.
- **Scheduling**: a bounded pool (`map.threads`, default half the processor's threads, 2-6) takes the nearest visible
  tiles first, every draft before any full tile; the queue is replaced whenever the view moves, and a tile that left
  the screen stops mid-render. Missing tiles show a coarser tile enlarged (up to 4 levels) or four finer ones shrunk.
  The map has its own `TerrainSections` with a large climate cache, leaving the server's caches alone.
- **Disk cache** (`MapTileCache`): `<game>/serilis/mapcache/<key>/z<level>/<x>_<z>.tile`, deflated, about 3-5 KiB a
  tile. The key hashes the terrain seed, sea level, shape, vertical and erosion scales, generator revision, period and
  `MapTileRenderer.VERSION` (bump it when the picture changes). Least recently used tiles are deleted past
  `map.diskCacheMiB` (256); `map.diskCache = false` turns it off. Resource-pack colour changes are not in the key.
- **Costs** (`perfTest --tests *MapTileBenchmark*`, one thread, full tiles): 25-160 ms on the default planet, 30 ms to
  1.4 s on an Earth-sized one (far zooms cost most: humidity's upwind walk at points kilometres apart); four workers
  give 11-100 tiles/s; a cached tile reads back in 1-3 ms.

## World creation preview
The preview (Customize on the world creation screen, `client/preview/TerrainPreviewScreen`) draws with the debug
map's tile renderer since 4 December 2026 (`PreviewTiles`, no client classes): `MapTileRenderer.renderArea` renders a
64-pixel tile at any scale and origin, so the preview's own scale (the planet across `preview.resolution` pixels,
centred on 0, 0) gets the map's cheap far-zoom path (base heights with the hydrology's sea, materials on a sparse
lattice) instead of the full surface rules at every pixel. Workers (`preview.threads`) take a draft of every tile,
nearest the centre first, then the full tiles (`preview.progressive = false` skips the drafts); each finished tile is
copied into the texture within `preview.paintMillis` a tick. The temperature is worked out at every pixel (it follows
the ground and is cheap); humidity and wind on a lattice every 8 pixels, blended. The legend and the readout under
the cursor use the renderer's material lattice (nearest point). The last three finished previews are kept in memory,
keyed by the terrain settings, the size and `MapTileRenderer.VERSION`, so going back to one shows it at once.

Same size, four threads (`perfTest --tests *PreviewPipelineBenchmark*`, 256 × 128, rivers routed beforehand; a busy
machine, so ±30%): default planet, old preview first picture 1.0-1.2 s and finished 31-52 s, new 0.2-0.3 s and
1.5 s, the debug map 0.1-0.3 s and 0.8-1.5 s; Earth-sized, old 1.6 s and 72-93 s, new 0.4-0.7 s and 2.6-3.2 s, the
debug map (384 × 256, its nearest zoom) 0.7 s and 3.0 s. Routing the rivers (10-22 s) still comes first for a new
seed. The old per-pixel sampler (`PreviewSampler`, `ProgressivePreview`) is kept for the benchmark's comparison.
