# Serilis roadmap

A living list of ideas, planned work, and things to fix. Add to it as you go; move items to **Done** with a date
when they land. Rome wasn't built in a day.

Legend: 🟢 small · 🟡 medium · 🔴 large / research

---

## World generation

### Terrain
- 🟡 **Rivers for unbounded worlds.** Rivers are routed once over bounded maps; unbounded flat worlds have none yet
  (would need tiled routing with consistent tile borders).
- 🟢 **Sub-grid shorelines.** Regional ocean and lake edges still come from the routing grid (warped, with ramped shores); low
  ground just outside an ocean cell is lifted to a beach, which occasionally leaves a flat sea-level apron.
- 🟢 **River tuning:** deltas and braided channels at mouths, waterfalls where rivers drop steeply, tributary junction
  shapes, rivers widening into lakes where they cross filled depressions (currently deep flat pools).
- 🟡 **Erosion filter polish.** It's an independent implementation from runevision's published description: tune it
  against the original Shadertoy, add the ridge map (for drainage streaks/vegetation), per-octave rounding, and the
  "smaller noise modulated by erosion" layering. Earlier probes found slopes up to ~29 blocks per block in ×4 terrain.
  Crest/saddle erosion now fades with directional coherence; the pinned pinnacle is rounded, but broader slope
  qualification is still needed.
- 🔴 **Physically based analytical erosion** (Eurographics 2024) for the very largest mountain shapes.
- 🟡 **Lake refinement follow-ups.** Small enclosed ponds are now found on a 9×9 sub-grid in candidate routing-cell
  minima, and river nodes inside lakes share the lake level. Ponds smaller than that sub-grid or straddling its tile
  edges can still be missed. Qualify outlet steps in play; fully adaptive basin refinement remains future work.
- 🟢 **Surface feature tuning.** Beaches, climate-selected soils, bare cliffs and graded water beds are implemented;
  cliff-foot debris, sheltered sediment pockets and dry-basin salt crusts now use landform/hydrology context. Tune
  their proportions against real places and inspect the coarse/fine distant-terrain transition.
- 🟢 **Ice over time at generation.** In the running world ice now freezes, thickens and melts with the seasons
  ([temperature](docs/temperature.md), 2026-12-03); generation still places it from the annual mean.
- 🟢 **Firn texture** is a placeholder.
- 🟢 **Fracture zones** across mid-ocean ridges (transform offsets), and trench segmentation by transform faults.
  Since revision 11 the abyssal-hill fabric exists on spherical worlds, aligned to a fixed axis per plate; real hills
  follow the ridge segments and fracture zones should offset them every 50–100 km.
- 🟡 **Earth-scale coastal ramp (hydrology).** The routing grid has at most 2^19 cells, about 39 km on an Earth-sized
  planet. Low ground on the land side of a coarse shoreline is lifted towards sea level across half a cell, so ~20 km
  wide sea-level flats remain. Where the coarse grid sees land, ground below sea level stays dry: 2.5% of the land
  on an Earth-sized planet in revision 10, 2.8% in 11 (`EarthGeo relief` counts it), e.g. a 20 km dry basin 10 blocks
  below sea level at −150516, 868663 (seed 5357740972244755353); near the sea these would really be lagoons and
  drowned valleys, inland lakes or (in deserts) dry depressions. Shallow shelves can still carry island clusters where
  the broad surface sits at sea level. Needs a finer coastal mask on large planets (e.g. a second, local
  ocean-connectivity level near coarse shorelines) rather than the half-cell ramp.
- 🟢 **Earth-scale local relief audit.** Revision 11 fills 1–270 km with regional relief; other local terms are still
  sized for the reference planet: sea-floor roughness (90 blocks), worn upland ridges (650), plateau terrace steps,
  hill amplitudes and the erosion filter's 640-block gullies, whose flow direction comes from the very smooth broad
  surface. Compare an Earth-sized world's slope and relief statistics with real DEMs (SRTM/GEBCO) per wavelength.
- 🟢 **Barren-world ground variety.** Revision 13 adds rock forms, desert pavement, wind-stripped rock, dunes, sand
  sheets and loess where dry and windy; elsewhere a barren world's regolith is still one material per rock and
  humidity class. Next: outcrops on ordinary ground, lag gravels on fans.
- 🟢 **Land-style follow-ups (revision 13).** River-mouth deltas with lobes and distributaries; barrier islands and
  lagoons on the land side of the coarse routed shoreline; star dunes; dunes in distant terrain (area-averaged);
  tuning the coast-style weights against real coastline statistics on more seeds.
- 🟡 **Geology shape follow-ups.** Finite plutons now have lobed roofs/floors, contact baking and patchy arc-related
  copper stockworks. Older chemical sedimentary packages carry chert/iron beds; preserved peat horizons pinch and
  split, with coal/anthracite/graphite rank. Basement complexes contain finite older mafic/metasedimentary bodies and
  granitoids. These are qualitative generation rules, not qualified ore-formation models; fuller intrusive phases,
  lateral alteration halos, enrichment and event ordering remain below.
- 🟡 **General caves / carvers.** Soluble-rock passages now use cached 3D lattice fields in the shared column/section
  path, with a sealed surface roof. Extend to non-soluble cave systems, entrances, aquifers and connected drainage;
  these are not implemented by the current generation-only karst/evaporite rule. Regional recharge/development,
  narrow passages and rare thick-host large-passage candidates now exist; calibration, connectivity and player
  headroom need the dedicated [cave realism work](#caves-and-karst) below.
- 🟢 **Continent shape tuning.** Continents now have seeded long axes, a continuous coastal crust field, paired young-rift
  margin profiles and patchy accreted relief on subduction margins. Compare several seeds/projections and land fractions;
  these are seeded landforms rather than a time-evolving reconstruction of continental breakup and accretion.
- 🟢 **Minimum land fraction.** Earlier terrain samples included seeds with ~7% land; optionally reroll plate types
  until land is in range, and remeasure the distribution after the continent-shape changes.
- 🟢 **Plate distribution qualification.** Plate/region spacing now scales with world width. Compare seeds and aspect
  ratios for useful continental coverage; the new scaling is not a minimum-land-fraction guarantee.

### Climate
Static climate tuning belongs here; the evolving atmosphere and cloud renderer are planned under
[Planetary clouds and meteorology](#planetary-clouds-and-meteorology-planned), with PMWeather and PMWeatherCM1 as the
primary references.

- 🟡 **Dynamic wind.** The climate's wind is static per 128-block cell; the [planetary weather](docs/weather.md) adds
  moving lows' winds on top (2026-12-03). Still to add: gusts, shelter, height-dependent wind.
- 🟡 **Seasons.** Temperatures follow the season and the day ([temperature](docs/temperature.md), 2026-12-03); still
  shift the circulation bands, humidity and wind with the time of year.
- 🟡 **Temperature, next**: (done 2026-12-03, see [weather](docs/weather.md): rain or snow drawn on the client by the
  model, local cloud and rain from the planetary weather rather than one rain state); magma blocks boiling water; the heat field refreshing
  its surroundings as the seasons turn; frozen ground (permafrost thaw, frost heave); snowpack from generation melting
  in temperate summers; sea ice drifting; ocean currents carrying heat (see below).
- 🟡 **Ocean currents** for better coastal temperatures (warm western boundary currents, cold upwelling).
- 🟢 **Better humidity transport.** The upwind trace is a fixed 7 km; scale it with wind speed and continent size.
- 🟢 **Rivers into the climate:** evaporation from rivers/lakes, wetter river valleys.
- 🟢 **Wind push tuning** — strength and ground factor (sheltering is done: [wind](docs/wind.md)). Wind next: a
  deflected direction (funnelling between buildings, lee eddies, speed-up over crests); particles far from the player
  still use the player's 128-block wind cell.

### World shape
- 🟡 **Generator revisions — implemented for mountain-width scaling.** New Terran presets save revision 1; absent
  revisions decode as 0 and retain the previous mountain widths. The revision is sent with distant-terrain settings.
  Changing circumference explicitly creates the current generator. Broader historical terrain/geology/hydrology
  versioning and upgrade/migration tools remain work; this does not reconstruct generator versions predating revision 0.
- 🟢 **Circumference control — implemented.** World Size has one numeric planet-circumference field, default/Earth
  shortcuts and the experimental-size warning. New selections use a complete 2:1 equirectangular planet. Aspect and
  projection controls were removed; legacy save fields and diagnostic projection tests remain supported. Circumferences
  must align both map halves to chunk boundaries (multiples of 32); sizes above 65,536 blocks remain experimental.
- 🟡 **Wrapping follow-ups** (see `common/world/wrap/WorldWrap`):
  - entity collision boxes (`Level.getEntityCollisions`: boats, shulkers) and projectile hits don't look across the
    seam yet; distances, pushing, area queries, melee reach and paths do;
  - a mob path planned past the seam is dropped when the mob is moved across it, and re-planned from the other side;
  - sign editing, compasses/lodestones, maps, waypoints and the debug renderers aren't mapped across the seam;
  - after hundreds of laps a client's x grows large (each lap adds the planet width); a respawn or long teleport
    resets it, but an occasional recentre would be tidier;
  - clients without the mod see the world without the seam mapping.
- 🟢 **Poles / north–south edges.** The world border was lifted for wrapping maps; beyond the poles is empty void.
  A rectangular or z-only border would close it off.

---

## Engine / performance

### Progressive optimization references (planned)
This is an inspiration/reference list for gradual performance work, not an implementation checklist or a list of
required dependencies. Study relevant techniques when profiling identifies a bottleneck, alongside other optimization
ideas that emerge during development. Further investigation/adaptation is planned; existing implemented optimizations
and their validation remain documented separately below.

- **Reference mods/projects:** Sodium, ImmediatelyFast, Entity Culling, More Culling, Lithium, C2ME, FerriteCore,
  ModernFix, Krypton, VeryManyPlayers, Dynamic FPS, Nvidium, VulkanMod, GPUShift, Moonrise, Packet Fixer, GPUBooster,
  Stutter Fix, Async, ParticleCore, BadOptimizations, Memory Leak Fix, Better Block Entities, ScalableLux, LazyDFU,
  ServerCore, Ixeris, and Entity View Distance. Preserve this broad reference pool; investigate each project's actual
  approach, supported versions, licensing and compatibility before adapting an idea. Inclusion does not promise that
  a mod works with this Minecraft version or that its techniques can be combined unchanged.
- **Progressive implementation:** make small, independently measurable changes to rendering/culling, entity and
  block-entity work, lighting, generation and chunk scheduling, memory layout/lifetimes, startup, packets and IO as
  evidence warrants. Also consider allocation reduction, bounded caches, batching, incremental updates, data locality,
  prioritised background work and avoiding duplicate computation. Keep correctness and existing terrain/gameplay
  behavior explicit; asynchronous work needs clear ownership, ordering, cancellation and save/shutdown behavior.
- **Additional configuration for every new optimization:** provide its own enable/disable control and relevant
  quality, distance, scheduling, concurrency or memory-budget settings. Explain defaults, effects and restart needs;
  assign client/server ownership appropriately and retain a working fallback. Expose hardware/backend-specific paths
  separately. Rendering-backend ideas must follow the Minecraft APIs available at implementation time rather than
  assuming a permanent graphics backend or vendor requirement.
- **Acceptance remains per change:** compare fixed before/after scenes and workloads for frame-time spikes, tick
  latency, memory/allocation, startup, IO and network costs as relevant. Check settings individually and in combination,
  including compatibility with the reference mods when applicable. Keep implemented changes, measured gains and
  pending wider validation separate; a promising technique alone is not a demonstrated improvement here.

### Forest showcase rendering references (planned)

**Source:** @tonimacaroniy, *Custom Engine Forest Showcase*, dated 2026-11-03 in the description supplied by the user,
with the accompanying author replies and [supplied screenshot](docs/references/rendering/tonimacaroniy-forest-2026-11-03.png).
The author describes moving from Godot to a handwritten engine designed around dense, high-polygon instancing,
CLODs/virtual geometry with far voxels rather than impostors, screen-space + voxel hybrid global illumination (GI),
and very distant proxies without per-instance data. These are attributed showcase claims; implementation details
and a canonical video/source link still need collecting. The adaptations below are proposals, not implemented work
or evidence of a performance gain in Serilis. They supplement the optimization references above.

- 🔴 **Geometry clusters and voxel forest LoD:** investigate hierarchical clusters with projected-error selection,
  GPU visibility/occlusion work and bounded geometry streaming. Compare detailed nearby vegetation, intermediate
  cluster geometry and far voxel canopy volumes against the current tile renderer. Preserve tree/canopy silhouettes,
  depth, shadows and coverage while refining, including from above and inside a forest. Treat the showcase's
  no-impostor approach as a candidate to compare, not an assumed requirement or an existing Serilis feature.
- 🔴 **Very distant proxies without individual instance records:** prototype aggregated forest patches or canopy
  volumes derived from deterministic vegetation distribution and terrain/climate. Avoid retaining every distant
  tree's transform; keep compact patch descriptors and bounded caches, then reconstruct finer instances on demand.
  Integrate with unseen-region vegetation and remembered player edits, clearing, fire and regrowth. Rendering proxies
  must not create authoritative trees or duplicate ecological simulation; record how edited patches invalidate them.
- 🔴 **Screen-space + voxel hybrid GI:** evaluate a local screen-space contribution with a bounded voxel lighting
  representation for off-screen surroundings, rather than requiring hardware RT. Test moving foliage, thin leaves,
  canopy interiors, caves, emissive sources and day/night changes for light leaks, ghosting and flicker. Explore
  sparse/local volumes and incremental updates instead of voxelizing the whole planet. Keep lighting approximation
  and simulation state separate; extend to distant geometry only after near-field stability and update costs pass.
- 🔴 **Water reflections and temporal stability:** the author reports planar reflections and screen-space reflections
  (SSR), with hardware-raytraced reflections only a possible future addition. Compare selective planar views and
  SSR with a cheap fallback for off-screen/missing information. Check reflection coverage, water/terrain depth and
  native/LoD joins above and below water. Include camera motion and wind-driven leaves, grasses and distant canopies
  when evaluating anti-aliasing/reconstruction; the showcase's AA method is unspecified, and viewer impressions of
  stable lighting do not establish how it works. Keep flat distant water as the current default while these are studied.
- 🔴 **Weather-aware rendering from the outset:** use the shared planned atmosphere to drive forest wind, changing
  illumination/cloud shadows, haze/fog, precipitation and surface wetness coherently across distance levels. Use the
  showcase as a visual reference for dense vegetation in overcast/misty conditions, without inferring a validated
  weather solver from its appearance. [PMWeather/PMWeatherCM1 remain the primary meteorology references](#planetary-clouds-and-meteorology-planned).
- 🔴 **Optional capability paths and measured acceptance:** investigate mesh shaders only behind runtime feature
  checks and an independently configurable path, retaining the existing renderer as a fallback. The author says no
  hardware RT is used anywhere and attributes the minimum specification to features such as mesh shaders; do not
  turn the quoted GPU models or third-party compatibility comments into Serilis requirements. Reported figures are
  1440p, RTX 3080 around 130 FPS average (roughly 80 in dense forest to 200 aerial), and RTX 3070 mobile maintaining
  60 FPS in most views; RTX 2060/RX 6400 are described as theoretical minima. These are unverified author figures,
  with insufficient settings/workload detail for a matched comparison. Reproduce ground/interior/aerial and moving
  weather views at fixed settings, measuring CPU/GPU frame-time distributions, streaming stalls, RAM/VRAM and
  representation transitions. Bound upload, residency, GI update and worker budgets; keep qualification runs below
  the established 4–5 GB RAM envelope. Apply the per-optimization configuration rules above. A custom-engine rewrite,
  a full-resolution planetary voxel volume and a frame-rate promise are not prerequisites for adapting useful ideas.

### Toward real cubic chunks
**Frozen (2026-11-23):** the opt-in cube paths stay behind their flags; only bug fixes until the terrain, geology
and water priorities need more height. Native 3D tickets and unbounded lighting are research-sized and nothing in
the current priorities depends on them, while every new experimental path multiplies the combinations to qualify.

Terrain generation and the client render window operate on 16³ sections. Opt-in deferred cube residency, disk reads
and vertical block streaming now run through the bounded column interface. Horizontal tickets, column headers,
entity storage and lighting still depend on finite world height; this is not native unbounded cubic chunks.
See [cube-height-checks.md](docs/cube-height-checks.md) for the current implementation and validation boundaries,
and [engine-and-scale-checks.md](docs/engine-and-scale-checks.md) for the earlier performance pass.
- 🟡 **Incremental client cube window — implemented.** The vertical ring now reassigns only entering slabs rather
  than visiting the entire render volume after each section move. Negative positions, diagonal moves, unchanged
  windows and teleports have exhaustive-difference fixtures. A 65×67×65 window visits 4,355 cells for a horizontal
  one-section move instead of 283,075; the CPU harness measures traversal, not total frame time.
- 🔴 **Experimental cube disk storage — implemented, opt-in.** `experimentalCubicDiskStorage` stores compressed section
  NBT, including block states, biomes and section light, in versioned 3D region records. Vanilla column manifests keep
  metadata and immutable record references. Versions 2/3 retain biomes/light metadata inline; version 3 stores complete
  uniform sections inline and ties untouched procedural cubes to saved generator settings, avoiding forced generation
  and unnecessary cube-file forces during saving. Edited mixed sections retain checksummed records;
  with deferred loading, mixed block palettes are fetched independently on access. Unchanged persisted palettes reuse
  their records without decoding; light metadata can change independently. Version 1 remains readable and older
  Minecraft data versions take the full decode/data-fix path. Coordinates/CRCs are checked, changed records are forced before their
  manifest can be committed, unchanged cached sections reuse their record, and open handles/cache bytes are capped.
  Old vanilla columns remain readable. Disabling the option writes subsequently saved columns back to vanilla format;
  existing cubic manifests still require the mod and cube files. Obsolete records need compaction and a complete
  offline export/migration tool. The backend is disabled by default and does not claim native cubic loading/networking.
- 🟡 **Bounded cube residency — implemented, opt-in; broader qualification pending.** `experimentalCubeLoading`
  defers mixed section generation and block-palette reads. A per-generator LRU limits decoded evictable sections;
  compressed cold snapshots and small column/section headers remain resident. Reads restore real blocks, edits survive
  eviction, queued save snapshots are immutable, and externally exposed mutable palettes are pinned rather than
  becoming stale. Pinned palettes, lighting, compressed data and active saves are outside the decoded-section limit.
- 🟡 **Vertical cube streaming — implemented, opt-in; broader qualification pending.** `experimentalCubeStreaming`
  negotiates a cube payload before replacing a full block-data packet with a column header and bounded nearby-cube
  batches. Per-player receipt windows handle negative heights, teleports, drops and wrapping; clients evict departed
  palettes and reject partial surfaces as LoD observations. Other clients retain full-column packets. Existing block
  delta/entity protocols and full bounded-column lighting remain; test separate clients, block entities, high-speed
  movement, config changes and force-load mods before enabling this path by default.
- 🔴 **Native 3D tickets and world lifecycle — remaining implementation.** Horizontal column tickets, full-height
  header/section arrays, entity storage and some scheduler/lighting paths still remain. Replace those dependencies
  with independently owned cube statuses, collision-safe load readiness, entity/tick persistence and sparse headers.
- 🔴 **Lighting for unbounded height — remaining implementation.** Preserve skylight/source relationships across
  unloaded cubes without a complete bounded column. Current streaming retains authoritative vanilla light metadata
  and refreshes each arriving cube; it does not make the vanilla light engine unbounded.
- 🟡 **Height formats — implemented groundwork; global coordinate migration pending.** Section save Y now uses an
  integer while accepting legacy bytes; cube payload coordinates are separate signed ints. LoD vertices use signed
  32-bit quarter-block Y and camera-relative vertical subtraction, and remembered terrain uses full int heights.
  Vertices grow from 12 to 16 bytes; existing byte budgets still apply. Minecraft packed block positions remain
  12-bit Y, and SectionPos/other packets still need migration before lifting the dimension codec limits.
- 🟡 **Deeper finite-world preset — implemented, experimental.** A separate `terran_deep` dimension type/preset uses
  Y −2032..2031 (4064 blocks), preserving original Terran settings and existing-world type references. Revision 2
  retains revision 1 surface heights and adds deeper folded basement domains. This uses the maximum current bounded
  format; it does not raise the ceiling. Broader seed/travel/geology and multiplayer checks remain.
  User testing on 2026-10-28 reported severe terrain visibility corruption. A reproduced visibility-tree fault is
  corrected; see the checks under Known issues below. Earlier block samples alone do not establish visual correctness.
- 🟡 **Client light engine in tall columns.** After the section ring buffer, the largest remaining client cost while
  travelling is vanilla's per-section light status bookkeeping (`LayerLightSectionStorage.updateSectionStatus`).
- 🟢 **First-load stalls.** Opening a world at render distance 32 still stalls for up to ~1 s while the integrated
  server loads/generates the initial ~4,000 chunks.
- 🟢 **First-area generation warm-up.** The first 256 chunks after start take ~20 s, later ones ~2 s: profile the
  first minute (JIT, hydrology, caches). Generator initialization now shares one terrain instance across parallel first
  requests; spawn search uses a bounded coarse-to-local search instead of billions of fixed-step probes on huge maps.
  Those changes do not complete first-minute latency qualification.
- 🟢 **Landslide tuning.** Loose blocks (`LooseBlock`) slide off drops of 3+ and, when disturbed, off drops of 2
  with a chance of 1 − cohesion. Worth playtesting: cascade sizes on scree, whether walking should disturb, rain or
  water saturation lowering cohesion, and sliding into water.
- 🟡 **Vertical simulation distance — implemented; tuning pending.** Terran worlds use nearby players' section heights
  for entity/random/block-entity ticks and defer scheduled block/fluid callbacks outside the window. Default 16 sections
  above/below, 0 restores whole-column simulation. Players/vehicles, no-player fixtures and forced chunks retain their
  existing ticking path; NeoForge forced tickets conservatively bypass filtering. Qualify multiple players, moving
  vehicles, force-load mods and resumed machinery; deferred callbacks currently resume on a 20-tick retry.

### Distant terrain (level of detail)
See `client/lod` and `common/world/lod`.
- 🟡 **Explicit memory budgets — implemented.** Configured job count, completed-mesh bytes (plus one upload retry),
  remembered-chunk count/bytes and actual GPU vertex-heap allocation are bounded. Remembered chunks use access-order
  eviction without whole-cache sorting. Work checks cancellation inside sample rows; closing a manager rejects late
  publication and releases queues/caches, and changing worker count retains one queue. GPU pools include arena slack
  in the budget and evict cold meshes under allocation pressure. Active builders, transfer buffers, palette/mask/index
  buffers and other game memory are separate. Broader slow-upload, rapid-toggle and long-travel stress checks remain.
- 🟢 **Memory telemetry in F3 — implemented:** queued jobs, completed mesh bytes, remembered bytes/count, live vertex
  bytes and reserved GPU pool bytes. Defaults: 128 queued jobs, 64 MiB completed meshes, 128 MiB remembered arrays and
  256 MiB reserved vertex heaps; automatic LoD builders are capped at four to leave CPU time for the game/server.
- 🟡 **Coverage before refinement — implemented; travel tuning pending.** Queue coarse roots before recursive fine
  requests, let coverage replace queued refinements, and invalidate coarse tiles only when their sampled chunks change
  (including border dependencies). A new parent may publish initial coverage while newer observations settle; an
  existing mesh stays visible during replacement. Sample coordinates wrap individually when circumference is not
  divisible by large tile spans, rather than clearing the far side of the planet.
- 🟡 **Native/LoD coverage and water — implemented; broader validation pending.** Distant terrain now draws after
  native opaque geometry with the actual terrain/underwater fog. A copied native depth buffer retains fallback at
  silhouettes; fog is evaluated per pixel so large merged faces do not produce triangle-shaped haze or prematurely
  hide nearby seabed. Native pixels take priority in ready columns. The mask covers the full square native ring,
  including corners which previously double-blended water. Default handover uses exclusive tiles with skirts;
  water yields only to current visible native draws with uploaded vertex/index data, rather than compilation alone.
  overlapping dither is experimental and off. Water stays untextured by default, matches native still-fluid height,
  and matches the native fluid's average colour/alpha rather than per-quad depth/distance opacity ramps. Extra
  scene-depth absorption remains experimental and off: tests still exposed a native-water colour boundary.
  Deep seabed meshes
  remain present; observations can jump to an actual solid bed via the heightmap instead of inventing a scan-limit
  floor, and submerged beds no longer receive full surface skylight. All new shading controls are configurable.
  See [coverage and underwater checks](docs/lod-water-checks.md) for implementation, matched surface/submerged views,
  memory records and reference techniques. Broader GPUs/backends, shader packs, multiplayer, long travel and cube
  combinations remain pending. Topology-aware bed stitching and full submerged caves are unfinished; absorption
  does not prove matching bed topology. A completed capture alone does not qualify a visually seamless join.
  The final 14-view OpenGL/classic-transparency run fills the coastal and wrapping water holes, removes the broad
  water band/fog wedges and preserves near-bed native detail. It passed 102 unit tests and stayed below 3,437 MiB
  private memory. Thin bright bed seams in the turned coast view remain open; improved transparency also needs
  runtime qualification.
- 🟡 **Bring back geomorphing as an option** for the block/polygon hand-over (tried 2026-10-24, replaced by the
  dither): the last blocky level slides into the smooth surface with distance, blocks melting into slopes. Liked for
  its look. It needs separate target height/shade data from the smooth mesher's corner tables (the current fourth
  vertex int now holds full-range Y), unmerged faces on that level (merged faces' T-junctions open into cracks while morphing),
  and the instance's hand-over distance. The pinhole fix must keep walls from rising (that caused slivers then).
  Could be a setting (dither / morph), or combined: morph first, dither the last stretch.
- 🟡 **Measure it in play**: frame time and GPU memory at large ranges, travelling fast, and the build backlog on slow
  machines. A bounded client fixture now covers mountain/vertical/seam travel at 128 chunks with small work/memory
  budgets and a JFR; its final backlog drained. Cold generation stalls and some joins/holes remain. This does not
  qualify sustained FPS, render distance 32, all settings or other hardware; see the engine checks.
- 🟡 **Vegetation where nobody has been**: forests show only in chunks you have seen; elsewhere trees could come from the
  climate (canopy colour and height over forested cells).
  Study [cluster/voxel canopies and aggregate far proxies](#forest-showcase-rendering-references-planned) as proposed
  representations; preserve edits and keep these visual proxies distinct from generated trees and ecological state.
- 🟡 **Remember seen chunks on disk** (now in memory only, capped), and let servers stream LoD data for terrain the
  client hasn't seen (players' builds far away).
- 🟢 **Blue shift with distance** (aerial perspective): very distant terrain takes on the sky's colour more than the
  game's flat fog does. Subtle; for very long ranges.
- 🟢 **Faster far tiles**: sampling the surface material costs ~250 µs per sample at coarse spacing (the generator's
  4-block caches don't help there); a direct path through geology and climate would make far tiles several times
  cheaper.
- 🟢 **Per-section mask — implemented; GPU culling remains planned.** The LoD mask is now a packed 3D section mask;
  compiled visible lower sections cannot hide mountains outside the vertical window. Updates are coalesced over four
  frames while stationary. Whole-tile pruning is conservative; measure mask cost and transition seams at large view
  distances. Tile frustum culling still runs on the CPU.
- 🟢 **Vulkan backend and shader packs**: written against the game's renderer abstraction, tested on OpenGL only; shader
  packs will need to opt in.

### Profiling
- 🟢 Measure GPU frame time (needs a run without the external 60 fps cap).
- 🟢 Measure real memory saved by single-value sections (estimated ~126 KB per loaded column in tall worlds).

### Preview and development tooling
- 🟡 **World-creation preview performance — implemented; broader validation pending.** (4 December 2026: superseded by
  the debug map's tile pipeline, see Done; the numbers below are the old per-pixel sampler's.) A coarse map now precedes one
  linear refinement, reusing each final sample. Painting has a soft per-tick time budget; view changes recolour the
  same sampled arrays. Preview-only fixed-capacity climate and cave-region caches reduce repeated working-set
  rebuilds. Client settings expose resolution, progression, workers, painting time and both cache budgets/fallbacks.
  Default longest side is 256 pixels; 512 restores the previous resolution. In separate bounded two-worker runs at
  512×256, final sampling fell from 158.365 to 121.910 seconds, with identical height/water/material/climate checksums
  and saved final diagnostic images. The initial whole map appears at 42.362 seconds, then refines; the new 256×128
  default shows its initial map at 20.142 seconds and finishes at 84.134 seconds. These are offline sampling times,
  not FPS or a guarantee of client completion time. A slower multi-pass prototype was rejected. Actual creation-screen
  checks and remaining qualification are recorded in [visibility/preview checks](docs/terrain-visibility-preview-checks.md).
  Continue profiling routing startup, circumference/preset changes, very large worlds and long sessions; retain
  exact generation rules rather than substituting a visually plausible but different final map.
- 🟢 **Cancel and bound preview revisions — implemented.** Workers capture each render's coordinate transform and
  arrays, check cancellation per sample, and publish through a 64-row queue. Obsolete queued tasks are coalesced;
  the shared pool has at most four workers. Odd dimensions, sample reuse, publication, cancellation under backpressure
  and sampling failure have focused tests. Rapid seed replacement, view changes and closure have a separate client
  fixture. Resize/reopen, extreme circumference churn and long-session memory behaviour still need broader validation;
  one expensive in-progress terrain sample may finish before noticing cancellation.
- 🟢 **Qualify a low-memory development profile**: the README documents single-worker, nonparallel builds with no
  persistent daemon. Measure peak process memory and runtime for build/unit tests separately from the game and game
  tests; use the results to choose optional heap/worker settings. Gradle and test heaps are separate (currently 1 GB
  each), and neither limits total process memory. Keep the profile optional and document its measured limits.

---

## Interface (planned)

### Main menu, graphics settings and loading screens
Design specialized, cohesive modern interfaces for these three areas, with Sodium and Embeddium's UI as the main
visual/usability references. This is planned design work; the existing settings screens and Terran loading text do
not constitute this redesign.

- **Visual direction:** a dark palette, restrained translucency and subtle background blur, clear typography,
  consistent spacing and readable focus/selection states. Build an identity appropriate to Serilis and Terran worlds.
- **Main menu:** a purpose-designed layout with clear access to play, worlds and settings; keep the presentation
  responsive and avoid letting decorative effects delay navigation.
- **Graphics settings:** organize rendering, LoD, culling and performance options into clear groups, inspired by the
  clarity of Sodium/Embeddium. Explain trade-offs and hardware requirements, show changed settings and restart needs,
  and provide apply/reset actions. Include the new per-optimization configuration controls as they are implemented.
- **Loading screens:** present useful progress and stage information where available, readable Terran splash text
  and a consistent visual style. Keep actual loading work responsive; do not invent progress percentages.
- **Configuration and validation:** make blur/effect intensity and animation configurable, including a low-cost
  option. Preserve GUI scaling, localization, keyboard navigation and accessible contrast; offer reduced motion and
  blur-free backgrounds. Review mockups first, then validate navigation, different resolutions/scales, loading
  responsiveness and the UI's own CPU/GPU cost before treating the redesign as complete.

## Gameplay

- 🟢 **Natural mob spawning is off** (config `naturalMobSpawning`). Design custom spawning that fits the world.
- Wattle and daub: right-click wattle with daub to make a wattle-and-daub block.
- Gravity and chemical debug blocks are placeholders (the systems don't exist yet).
- 🟢 **Geology probe ideas:** a 3D/rotatable cross-section, ore readings once ores exist, vertical exaggeration for
  flat country, saving readings as map items.

### Flint knapping rework (planned)

**Current implementation:** `ItemEventHandler.KNAPPING` converts a limestone flint rock or vanilla flint into fixed
flake/core outputs with a two-hand right-click recipe; bone sharpening is a separate recipe. The rework below is
proposed, not implemented or validated, and does not move crafting ahead of the terrain, geology and water priorities.
The goal is to read a particular stone, plan useful removals and retain the player's decisions in the finished tools.

- 🔴 **Find and read suitable stone:** give each nodule a persistent shape, weathered outer rind, grain and occasional
  cracks/inclusions. Inspection offers clues; opening a small face reveals more. Connect future toolstone sourcing
  to suitable chalk/limestone flint nodules, exposed chert beds and transported river gravels; obsidian comes later
  with appropriate volcanic deposits. Treat flint as part of the chert family, with meaningful source/specimen
  variation rather than a universal material ranking. Starting shape matters: a thin fragment can already be a knife
  blank, while a broad sound nodule can support repeated flake production. These sourcing extensions remain planned.
- 🟡 **Hold, turn, prepare, strike:** show the workpiece close enough to inspect both faces and its thickness, held
  over a support or placed on a work surface. Allow free rotation. Control contact point (including distance behind
  the edge), strike direction relative to the local surface and force. Hold to draw back to a stable strength and
  release to strike; offer selectable light/medium/heavy settings as an accessible alternative. Avoid a moving timing
  target. Keep platform geometry, blow direction and the finished cutting-edge angle distinct; rotating the stone
  changes the approach, while preparation changes its geometry. There is no single universally correct angle.
- 🔴 **Prepare the next removal:** let players trim projections, abrade fragile striking platforms and work from
  the opposite face to establish a better removal path. Hammerstones open nodules/remove substantial flakes; antler
  or hardwood billets support controlled thinning; antler pressure flakers, and copper later, handle fine edge work
  and notches; abrasive stones prepare platforms. Geometry strongly constrains flake size/shape and material affects
  the force needed to detach it. Additional force must not act as a reliable larger-chip control. Use a simplified,
  readable fracture model rather than requiring a full physical simulation.
- 🔴 **Every removal changes the core and produces a possible tool:** detached flakes can be immediate cutting
  tools, knife/point blanks, thick scraper blanks or waste. Their scars change the core's ridges, thickness and future
  platforms. Allow sacrificing a mediocre flake to prepare a better next one; planning a removal sequence is the main
  expression of skill. Prepared cores and useful blanks should retain their state for later work or trade.
- 🟡 **Function follows the finished shape:** allow stopping when a piece is useful. Optional guides explain
  functional requirements with several acceptable forms rather than requiring one exact outline. Thin acute edges
  favour slicing but are more vulnerable; supported edges suit scraping/rougher work. Tip thickness/alignment affects
  penetration and breakage; base shape/thickness affects hafting; body thickness affects strength and room for later
  sharpening. Tune these as bounded relationships appropriate to each tool, so asymmetry can remain functional and
  no shape wins every task. Resharpening removes material and gradually changes the object.
- 🟡 **Readable mistakes and recovery:** show crushed platforms, short flakes ending in raised steps, overshooting
  removals and snapped thin sections through persistent geometry/scars and distinct sound/animation cues. Optional
  inspection explains local causes, such as a flake stopping at a ridge. Generate flaws once and preserve them;
  uncertainty comes from unexposed stone, with inspectable clues wherever possible. A cracked spear-point blank can
  become a shorter knife and its fragment a scraper. Reward adaptation and player understanding of the stone.
- 🟡 **Quick essentials, optional mastery:** a usable cutting flake should require only a few meaningful actions.
  Elaborate thinning, matched projectile points and efficient core preparation justify longer sessions. Preserve the
  readability of TerraFirmaCraft's patterns and Vintage Story's physical work surface while making thickness,
  preparation, useful detached flakes and persistent consequences central. The user-provided smithing transcript
  inspires player-designed outcomes and lasting mistakes; its metal-working rules are not a knapping model.
- 🟡 **Prototype order and pending validation:** start with flint, a hammerstone, rotation, controlled strikes and
  usable detached flakes; establish the core/platform/removal loop before adding the other tools, hafting and broader
  sourcing. Try a compact representation of both faces and local thickness, with bounded scar/state storage and
  updates only during work. Measure memory before choosing the final representation; use small sequential scenes
  under the existing 4–5 GB process-tree budget. Check that players can explain successful/failed removals, achieve
  repeatable results from the same state/inputs, salvage damaged blanks and make a basic cutter quickly. Verify
  material accounting across core/flakes/waste, state preservation across save/reload and no duplication on interrupted
  or multiplayer interactions. Appearance, controls, accessibility, tool trade-offs and performance all await testing.

Design references: [TFC field guide](https://terrafirmacraft.github.io/Field-Guide/en_us/getting_started/introduction.html),
[Vintage Story knapping](https://wiki.vintagestory.at/Knapping),
[knapping tools and demonstrations](https://erareshide.github.io/lithics/docs/flintknapping-techniques/),
[controlled flaking experiments](https://link.springer.com/article/10.1007/s12520-019-00963-9) and
[chert geology](https://ohiodnr.gov/discover-and-learn/rock-minerals-fossils/common-rocks/chert).

---

## Future work (planned core mechanics)

The goal of this stage is core mechanics that later systems (climate, clouds, weather, wildlife...) will build on;
those come later as their own mechanics. Rough order: the terrain and geology work first, the water work next,
super events last (the hardest, and the base for climate change, explosions and weapons, and players reshaping the
world). Reference images are in `docs/references/` (sorted by topic, each described in its README).

Further ideas below are candidates for these priorities, not a change to their order. Prefer generation-time fields,
sparse regional state and bounded active work over permanent per-block simulation across the planet. Prototype and
measure the expensive parts before committing to a representation.
Development should keep the existing sequential memory guard: 2 GiB preview heaps, a process-tree stop below the
4–5 GB budget, small fixed scenes and capped caches/queues. Low RAM is not a runtime guarantee. In-game appearance
and frame-time qualification remain separate bounded Minecraft runs; offline previews cannot complete those checks.

### Terrain realism
The implementation and validation states below are independent. The coloured symbols still describe effort,
not completion. Reference choices, bounded check commands and remaining limitations are recorded in
[terrain-realism-checks.md](docs/terrain-realism-checks.md).

#### Implemented work
- **Shared erosion fields — implemented.** One analytical octave traversal returns displacement, signed gully/rib
  position and an approximate directional gradient. A bounded 16,384-entry four-block cache shares samples between
  heights and surface masks. Snow and sediment combine that mask with curvature; physical slopes still govern cliffs.
  This is not connected drainage or area-averaged distant snow coverage.
- **Regional tributaries — prototype implemented.** Lazy 9×9 catchments route rain-weighted side drainage to exact
  points/levels on existing river windows. Curved branches share nodes, descend to the trunk and taper at their heads.
  The cache holds 256 catchments. It does not route independent basins far from coarse rivers or reconcile arbitrary
  neighbouring catchment tiles; Earth-size drainage remains experimental.
- **Karst conduit graphs — prototype implemented.** Wet carbonate exposures seed selected inlet shafts and descending
  outlet-mouth candidates, with confined joint branches and rare widened trunk sections in thick hosts. Candidate
  paths are checked against generated rock and terrain at block-scale intervals. Caps and heightmaps respect selected
  openings; conservative section shortcuts retain voids. Existing sealed noise fissures remain a separate component.
  These are dry generation shapes, not simulated springs, groundwater transport or qualified player routes.
- **Province landform recipes — first pass implemented.** Smoothly blended clastic-basin, bedded-upland, worn-shield
  and mixed recipes vary hill wavelength/amplitude while active mountain belts retain their relief. This is a small
  terrain-family foundation, not a complete cuesta, karst-tower, dune or coastal-landscape catalogue.
- **Channel-coast references — first pass implemented.** Rocky coasts have short foreshore benches, steeper cliff
  toes, near-water notches and selected formation-grain sea caves, including non-soluble hosts. Chalk, marble and
  harder crystalline exposures retain their actual geology. Soft clay/shale coasts retain ordinary slopes. This is
  a static profile/opening approximation; arches, stacks, stumps, tides and sediment transport remain extensions.
  User photographs/diagrams and geological references are recorded in [terrain-systems.md](docs/terrain-systems.md).
- **Landform context and transition blending — implemented.** Cached 8-block near and 32-block distant derivatives
  feed gully snow, sediment pockets and cliff debris. Intermediate sampling spacings blend the derivatives smoothly;
  the distant sampler passes its actual cell size. Fine/coarse surface comparisons and a bounded footprint-cost
  harness are available. Coarse sampling still cannot preserve every narrow chute.
- **Generation-time glacial landforms — implemented.** Sparse cold/high-relief districts trace short downhill
  systems with U-shaped troughs, broader cirque heads, shallower hanging tributaries and lateral moraine ridges/till.
  Trunk floors descend to open outlets; moraine deposits are excluded from channels. Continuous segment cuts avoid
  bisector scarps at bends. Carving precedes hydrology, so routing sees the changed ground. This is a deterministic
  former-glacier landform model, not an ice-flow simulation. Terminal moraine dams are deliberately not generated.
- **Scale-test tooling — implemented.** `TerrainScaleStudy` compares the same seed at several widths/aspects using
  bounded overview images, height/land statistics, routing-cell counts, startup timings and seam checks. Unit tests
  check scaled continent geometry while keeping height and block detail fixed. Earth-size sampling is explicitly
  distinguished from qualification of an entire playable Earth-size world.
- **Reference-guided terrain iteration — first iteration implemented; ongoing.** The provided snow-chute image,
  Grand Canyon cliff/slope diagram and Kananaskis thrust-sheet photograph guide the checks. Differential weathering
  now uses qualitative rock resistance, mature interior uplands have broad worn ridges, and terracing follows broad
  plateau structure rather than every local hill. Further comparisons remain an iterative visual task, not a claim
  that all real-place landforms are now reproduced.
  A 21-image regional mountain comparison set (Alps through southern Andes) and fixed belt/massif/local previews
  now supplement those references; see [mountain-reference-comparisons.md](docs/mountain-reference-comparisons.md).
  The atlas/tooling is implemented; matching the range/drainage patterns is still pending validation or, for the
  missing structural systems below, pending implementation.
- **Process-shaped irregularity — implemented improvements.** Existing lobed plugs and asymmetric oxbows are joined
  by finite compound plutons with tapering roof apophyses and continuous joined glacial valleys. Terrain changes
  target repeated exposure rings and weak-versus-resistant rock response. Distinct bedding contacts, cut banks,
  resistant cliffs and glacial headwalls retain sharp edges; these changes do not smooth every contact.
- **Gully snow tuning — implemented.** Snow retention follows the visible face angle, concavity and a small
  poleward-aspect bias. The former division by full vertical exaggeration made x4-world cliffs behave like gentle
  slopes and over-covered convex ribs. `SnowStudy` compares identical heights with 8/16/32-block derivatives against
  `docs/references/mountains/01-snow-in-gullies.png`. This rule does not simulate avalanche transport.
- **World-size selection and scaling — implemented; drainage refinement is a prototype.** The preview's World Size
  screen now selects only circumference through 40,000,000 blocks, with warnings for experimental sizes. Legacy
  projection/aspect save fields remain readable. `WorldScales` separates plate/continent/province scale from ridge and
  massif scale: revision-1 mountain wavelengths broaden with circumference at square-root and 0.6-power rates, while
  height, rock thicknesses and block detail stay fixed. At Earth circumference the input ridge/massif wavelengths are
  about 11.9/78.2 km; these are generator wavelengths, not calibrated real mountain widths. Default-size relief remains
  unchanged. Full codec round trips preserve legacy/current revisions and unchanged vertical settings.
  Global routing stays capped; lazy local reach windows refine large cells while sharing exact outlets. Local
  catchments now add tributaries near those reaches, but do not cover independently routed basins at Earth scale. Terra/BTE's
  [projection trade-offs](https://github.com/BuildTheEarth/terraplusplus/wiki/Map-Projections) and
  [cubic storage approach](https://github.com/BuildTheEarth/terraplusplus) informed the separation of map extent,
  vertical storage and local detail; Serilis retains its current vertical limits.

#### Pending validation
- **New system acceptance:** qualify tributary junctions, occurrence and visit-order independence over more seeds;
  inspect cave entrances, confined passage clearance, rare enlarged trunks and surrounding host continuity. The
  bounded scout checks actual voxel connectivity in sampled trunks, not player headroom or worldwide cave frequency.
  Inspect rock benches and sea caves in paired plan/cross-section views against Cornwall/Brittany and Normandy
  references. A passing local fixture is not coastline-wide qualification.
- **In-game transition and cost checks:** visually cross exact/distant snow and material boundaries, profile
  generation and frame times during travel, and test preview cancellation/rapid resizing on the client. Offline
  derivative continuity and footprint timings do not complete these checks.
- **Glacial morphology:** inspect several real cold mountain districts in plan and cross-section, including hanging
  junctions, cirque headwalls and moraine material. Check more outlets for unwanted lakes, dams and water steps;
  a passing pinned section is not planet-wide drainage qualification.
- **Real-place appearance:** keep comparing cliffs/coastal cliffs, hills, worn mountains, flatlands and beaches.
  Inspect the pinned seed-42 mouth near x −13424, z −784 for residual repeated rounded forms; compare snow branching
  with the supplied reference in game. Broader realism claims remain open.
  Use the 21-image mountain set to distinguish continuous/branching belts, parallel folded ridges, separated
  fault-block ranges/basins, volcanic plateaus and glaciated coastal uplands. Compare neutral relief before materials
  at belt, massif and local scales. Uncalibrated screenshots do not provide numerical Earth-scale slope/spacing gates.
- **Revision 3 in play:** walk fold belts, fault-block flanks and range crests with the geology probe's "Built by"
  line; check headwater streams for continuity, banks and joins with rivers, lakes and the sea, and how they end at
  the distant-terrain boundary (distant terrain leaves them out). Offline scenes and tests do not replace this.
- **Large worlds:** qualify precision, wrapping, generation latency, local river character, distant terrain and
  save/reload through actual play at larger widths and alternate projections. Sizes beyond the bounded checks remain
  experimental even when their codec round trip passes. No full Earth-size world has been generated or certified.

#### Remaining implementation extensions
- Coherent regional mountain spines/structural fabric — **first pass implemented in generator revision 3** (see
  Done, 2026-11-23): a continuous crest spine, foreland and retro-arc fold-and-thrust belts with plunging, en-echelon
  anticlines whose strata fold with the relief, flexural foreland basins, and tilted fault-block ranges on continental
  rift flanks; belts vary along strike. Still open: range bends and junctions organised as a network, spines that
  branch and step, transpressional relief on transforms, volcanic plateaus, and family-scale organisation beyond the
  hill recipes. Fold amplitudes are conservative first values (structure above 10 blocks covers about 3–12% of land
  on three seeds); tune them against the mountain reference matrix in play.
- Independent basin routing away from coarse rivers — **first pass implemented in revision 3**: every routing cell
  without a river routes its own headwater streams on a 12×12 sub-grid, joined to neighbouring cells at shared
  outlet points and levels, with rain-weighted upstream area carried through the hierarchy until the coarse rivers
  take over. Still open: a cell draining into its own water does not feed the next cell; sub-grid pits on a shared
  outlet can leave small level steps; Earth-size cells (~156 km) need a second, finer level; streams follow base
  heights rather than the eroded gullies; distant terrain omits them.
- Coastal arches, neck breaches/isolated stacks/stumps and structurally controlled collapse; a distant-terrain void
  representation for cliff openings. The current one-span distant columns cannot show through-caves or arch holes.
- Area-averaged snow/material coverage at distant levels; sharing a fine mask alone does not resolve aliasing.
- Glacier transport/history, terminal-moraine dam/lake evolution and avalanche snow transport are separate future
  systems; they are not hidden behind a pending-validation label.

### Geology
- 🟡 **A small ordered geological history per province**: compact seeded province descriptors now record older
  chemical deposition, peat preservation, burial rank, a mineralizing pulse and basement phase. Extend these
  qualitative flags into deposition, folding, faulting, intrusion and erosion events with an explicit order. Keep a compact
  event description rather than a voxel history; verify a younger dike cuts older layers and is offset only by later
  faults. Evaluate how this fits `Geology` and `Strata` before replacing the current sampling path.
- 🟡 **Formation identity across rock changes — implemented foundation; validation pending.** `Strata` retains one
  packed identity/provenance/order tag per interval, separate from `RockType`. Thermal alteration and coal rank changes
  preserve formation identity; intrusion/mineralization events replace it within their bodies. Splices preserve tags
  and equal-rock contacts can remain distinct without disabling uniform-rock section classification. The geology
  probe has a formation cross-section and reports generated provenance. Orders are relative generation events,
  not geological dates. Qualify continuity through deformation, reload stability and probe interaction in play;
  richer ordered history, deposit grades and deformation chronology remain implementation work.
- 🟡 **Ore formation fidelity, beyond placement prototypes.** Use compact regional deposition/intrusion/burial and
  deformation history to constrain deposits; present-day rock type or climate alone is insufficient. A first pass now
  uses seeded past-environment descriptors and the rules below. Complete and qualify them rather than treating
  these qualitative proxies as a geological reconstruction:
  - **Porphyry copper:** intrusion-related magmatic/hydrothermal systems, fracture-controlled stockworks and
    disseminated mineralization, alteration/grade zones through stock and host rock, and irregular bodies tied to
    intrusive phases. Patchy intersecting fracture bands now replace the continuous roof rind, gated by an arc stock
    and a province mineralizing pulse; distinct alteration/grade shells and disseminated low-grade material remain.
    Reference:
    [USGS porphyry copper deposit model](https://pubs.usgs.gov/sir/2010/5070/b/).
  - **Banded iron:** ancient chemical sedimentary formations with iron-rich and silica-rich beds, coherent basin/age
    context and subsequent folding, faulting, metamorphism and possible enrichment. A shield is an exposure/tectonic
    setting, not a sufficient deposition rule. Older chemical-basin flags now place alternating chert/iron units below
    younger cover independently of shield exposure; enrichment and distinct low-grade iron-bearing rock remain.
    Reference:
    [USGS iron-formation facies](https://www.usgs.gov/publications/sedimentary-facies-iron-formation).
  - **Coal:** buried peat-forming environments within appropriate sedimentary basin history, seams that split,
    thin and pinch out, and rank tied to burial/thermal history. Preserved peat horizons now occur near fine-clastic
    unit bases, with lateral facies taper and shale partings. `COAL -> SCHIST` is removed: anthracite and graphite
    have explicit rock families, and burial/grade choose the rank. More ranks and quantitative maturation remain.
    Reference:
    [USGS Coal—A Complex Natural Resource](https://pubs.usgs.gov/circ/c1143/html/text.html).
  Check host exclusions, depositional/event order, continuity through deformation, and exposed versus buried deposits
  in fixed sections. Mining drops already work; geological fidelity remains unqualified.
- 🟡 **Deep basement structure.** Continental and oceanic stacks now paint a bounded set of finite, laterally varying
  older bodies into their basement: amphibolite, schist and granitoids on continents, mafic bodies in oceanic gabbro.
  Background bodies remain extensive, while five candidate events extend detail well below the cover. Refine older complexes, intrusive
  generations, mafic sheets/dikes, metamorphic domains and structural continuation below the cover. Retain large
  uniform bodies where appropriate; avoid extending a superficial layer cake or arbitrary noise bands indefinitely
  downward. Use compact event descriptions/strata intervals or bounded depth-aware sampling, not a full-volume voxel
  history. Pin sections well below the cover and verify cross-cutting order, finite bodies, seams, query cost and
  uniform-section shortcuts. Define the geological vertical compression explicitly rather than placing a mantle
  transition at the game's minimum build height.
- 🟡 **Geological controls for future water**: soluble host identification already drives generation-time caves.
  Add a small material-property table for relative permeability and erodibility. Later use it to prototype perched water,
  springs at contacts and karst drainage. Keep it qualitative until the water model is chosen; do not allocate an
  aquifer value for every underground block.
- 🟡 **Rock layers able to represent** what the cross-sections in `docs/references/rock-layers/` and
  `docs/references/structures/` show (subsurface water and lava aside). Existing folds, dipping contacts/faults, finite pluton
  lenses and metamorphism provide part of this already. Remaining extensions:
  - **Dikes and sills that cross faults and layers** at any angle, offset where a later fault cuts them (cross-cutting
    order: whichever is younger cuts the other).
  - **Unconformities**: tilted or folded older layers planed off flat and buried under younger flat layers (angular
    unconformity), erosion surfaces with relief, and nonconformities of sediment on eroded granite or gneiss.
  - **Tilted and folded sequences** beyond the existing smooth noise folds: whole packages dipping 20-60°, anticline/syncline pairs, tight
    chevron folds, monoclines (layers bending down a single step, as at Colorado National Monument).
  - **Plutons and stocks** beyond the finite lens bodies and roof/floor baking: irregular bulbous tops, a full lateral
    contact halo following their outline, and laccoliths doming the layers above them.
  - **Lateral facies changes**: layers that thin, pinch out or interfinger sideways (sandstone lenses in shale).
  - **Thin repeated beds**: many thin alternating layers (e.g. red/white banding) inside a formation, not just thick
    uniform units; and cliff-forming vs slope-forming layers (hard sandstone and limestone stand as cliffs and
    ledges, shale weathers to slopes: the stepped Grand Canyon profile).
  - **Thrust systems** beyond the current low-angle dipping fault: ramps and flats, duplexes (stacked horses between a floor and roof
    thrust), imbricate fans, fault-propagation folds, back thrusts, older rock thrust over younger.
  - **Normal-fault systems**: horsts and grabens, half-grabens with rotated blocks above listric faults and a
    detachment, synthetic and antithetic faults.
  - **Metamorphic setting polish**: contact, depth-related and tectonic grade rules are implemented. Refine their spatial
    transitions, lateral intrusion halos and grades toward the heat source.
  - **Erosion of layered rock into landforms**: mesas, buttes, hoodoos, arches, karst towers in limestone, granite domes
    and tors, danxia red-bed cliffs (`rock-layers/15-strata-eroded-into-landforms.png`).
- 🟡 **Geological provinces like the real world's** (`docs/references/provinces/01` to `03`): cratons and shields in continental interiors, wrapped by orogenic belts;
  passive margins along rifted coasts; volcanic arcs and accretionary complexes along subduction margins; foredeep and
  back-arc basins; narrow and wide rifts (East Africa: branching rift arms with volcanoes along them, the Red Sea and
  Gulf of Aden opening into a triple junction); large magmatic provinces; ophiolites; rifts of different ages forming
  linked chains along future ocean basins.
- 🟢 **Geology correctness references** (`rock-layers/14-classic-stratigraphic-column.jpg`, and the Idaho maps
  `provinces/04` and `05`): the classic stratigraphic
  column (granite and gneiss at the base, then schists, thick Cambrian/Silurian slates and sandstones, Devonian red
  beds, Carboniferous limestones and coal measures, younger clays and chalk) and real geological maps (Idaho: a large
  batholith in the centre, volcanic plains following a hotspot track, older sediments folded in belts), to check
  proportions, order and map patterns.

### Caves and karst
- 🟡 **Geologically variable cave occurrence.** `SolubleCaves` now gates narrow intersecting fields with smoothly
  interpolated recharge/development regions, keeping dry/poorly developed districts sparse. Its depth envelope is
  640 × sqrt(vertical scale) blocks; these noise fields keep a sealed roof. Separate host-checked conduit graphs now
  have selected surface openings and outlet-mouth candidates. Large candidates additionally require a thick contiguous
  soluble package, including marble. Refine occurrence, connectivity and void fraction with fractures and bedding,
  drainage/base-level history and burial/exhumation. Include sparse or nearly cave-free regions and exceptional
  karst districts, rather than one uniform caves-per-chunk rate. Calibrate against appropriate surveyed settings
  while recording survey bias; do not invent a universal real-world frequency. References:
  [USGS karst and geological structure](https://www.usgs.gov/publications/effects-karst-and-geologic-structure-circulation-water-and-permeability-carbonate),
  [NPS cave development](https://www.nps.gov/grba/planyourvisit/cave-geology-in-depth.htm).
- 🟡 **Mostly confined passages, varied by process.** Make most generated traversable passages feel enclosed or
  claustrophobic: low ceilings, narrow canyon slots, squeezes, bedding-plane crawls, fissures, shafts and changes in
  aperture, with occasional chambers. Distinguish inaccessible cracks from player routes and define crawling/headroom
  at block resolution. This is a design target, not a claim that a measured worldwide percentage is known. Circular
  or oval solution tubes/shafts can be natural; use them in the appropriate hydrological setting, alongside angular,
  fracture-controlled and vadose canyon forms. Avoid a planet of equally wide, clean tubes and rounded blob rooms.
  First-pass joint fields now vary slowly with depth and ordinary apertures are reduced; rounder versus slot-like
  sections vary around proxy development levels. Navigable routes and crawling/headroom are not guaranteed yet.
  Reference: [USGS Mammoth Cave passage forms](https://pubs.usgs.gov/sir/2008/5023/44toomey.htm).
- 🟡 **Rare giant systems with a geological setting.** Permit very large connected passages and breakdown chambers
  in suitable thick, jointed soluble formations with a credible river/recharge and development history. Use
  Sơn Đoòng and the wider Phong Nha–Kẻ Bàng system in Viet Nam as exceptional references; giants should be rare,
  spatially clustered systems rather than random oversized noise pockets. Preserve supporting pillars, irregular
  walls, debris and meaningful connections; do not make every region cavernous. Rare coarse-field passage candidates
  now require wet developed districts, a broad base-level envelope and ≥80 × sqrt(vertical scale) blocks of soluble
  host; river routing through these systems, breakdown chambers and qualification against giant caves remain. Reference:
  [UNESCO Phong Nha–Kẻ Bàng and Hin Nam No](https://whc.unesco.org/en/list/951).
- 🟡 **Entrances, levels and deeper continuity.** Selected inlet shafts and outlet mouths now interrupt the sealed
  roof of the new carbonate conduit graphs. Sinkholes, structurally controlled collapse and integration of isolated
  fissures into larger networks remain. Connect passages to sensible
  drainage/base levels, including abandoned upper levels and flooded/sump passages when the water model supports
  them. The envelope now reaches deeper, but base-level/recharge proxies do not simulate groundwater. Continue without carving every deep rock type or letting
  surface water drain into unsupported air voids. General fracture and lava-tube families need their own rules.
- 🟡 **Cave acceptance scenes and budgets.** Compare a tight crawl, canyon passage, shaft, bedding-plane network,
  rare large river cave, deep section and a nearly cave-free control. Measure aperture distribution, connectivity,
  occurrence/void fraction by geological setting, generation time and peak memory. Use seeded regional descriptors,
  section-local evaluation and bounded caches; test section seams, caps, solid-section shortcuts and navigable
  headroom. Validate large chambers with cropped sections/selected cubes rather than loading an entire giant system.

### Rivers and coasts (plants, wildlife and volcanoes aside)
References: `docs/references/rivers/`, `docs/references/ocean/`, and the ten user-provided images in
`docs/references/coasts/`; see [terrain-systems.md](docs/terrain-systems.md) for provenance and distinctions.
- 🟢 **Surface water-boundary fixes — implemented; bounded validation passed.** Coastal cuts use their full water
  footprint, river mouths meet the sea plane, and river/tributary heads respect finer eroded terrain. Small ponds no
  longer end at an interpolation-weight cutoff: constant-head candidates use full node support and must pass a lazy
  detailed-bank closure check. A one-block dry shoreline bevel accounts for neighbours that themselves lose water;
  chunk ring heights follow the same final columns. The three-seed, 328,536-column audit found no exposed water faces
  against lower dry ground after these fixes. This is not a planet-wide guarantee: live fluids, distant joins and
  old/new chunk boundaries remain pending validation. Fully graded confluences/waterfalls remain implementation work;
  small river head-step flags are recorded rather than declared solved. See [water-boundary-checks.md](docs/water-boundary-checks.md).
  Pond-bank checks are physically capped at 512 blocks per side; physical-scale sub-grid ponds at larger routing-cell
  sizes require further refinement. Global lakes are not disabled by that local-pond budget guard.
- 🟡 **Channel-style rocky coasts — implemented first pass; validation pending.** Physical-width rock benches,
  cliff toes, notches and joint-guided sea caves now complement beaches and coves. Distinguish Normandy/English
  chalk-and-flint cliff targets from marble exposures and harder fractured headland targets in Cornwall/Brittany;
  do not make all white coasts marble or every cliff the same profile. Compare broad cliff-top relief, pocket
  beaches, benches and cliff-foot debris in exact sections and plans. Tides, fetch/wave exposure, coastal sediment
  budgets, chalk flint bands/derived shingle, ria development, arches, stacks/stumps and collapse stages remain
  implementation extensions. Through-openings also need a distant representation, not merely visual tuning.
- 🟡 **Natural river-mouth transitions.** A first pass now samples qualitative substrate erodibility once per coastal
  river routing cell: soft low-gradient mouths flare with a gentler continuous submerged bank profile and reduced
  levees; resistant outlets retain steeper cuts. Coarse shoreline ramps can still leave raised aprons. Distinguish
  sedimentary deltas, tidal/wave-reworked estuaries and resistant bedrock outlets. Use
  substrate, gradient, discharge and sediment supply to govern flaring channels, bars, mudflats, local cliffs and
  shore continuity. Preserve genuine cut banks rather than rounding every edge. Check paired river-mouth maps and
  sections for water walls, raised aprons and accidental dams. Reference:
  [NPS delta landforms](https://home.nps.gov/articles/delta-landforms.htm).
- 🟡 **Sediment provenance along drainage paths**: carry a compact mixture of upstream rock families through the
  routing grid, then use it for downstream gravel, bars, alluvium and delta material. Start as a generation-time
  approximation with capped mixture size; check a river crossing a geological contact retains some upstream material
  and that the cost follows routing cells, not every block along the river.
- 🟡 **River profiles that constrain local detail**: derive a coarse downstream bed/water profile before adding
  meanders, confluences and waterfalls. Treat falls as explicit drops and lake outlets as shared constraints, so local
  decoration cannot make water climb upstream. Add branching-river and lake-outlet fixtures, including a seam crossing.
- 🟡 **River courses**: steep upper courses with rapids and waterfalls (a hard cap rock over soft rock, the soft rock
  undercut into an overhang above a plunge pool, the fall retreating upstream into a gorge); middle courses with
  confluences and meanders; lower courses across wide floodplains to deltas or estuaries.
- 🟡 **Meanders that behave like meanders**: traced bends and separate oxbow pools now exist. Add fast flow and a deep pool and steep cut bank on the outside of each bend,
  point bars of sand and gravel on the inside (with older bar ridges behind them as the bend migrates), time-dependent
  bend migration and cutoff, riffles between bends, the valley widened between bluff lines; scroll bars visible from
  above; levees and crevasse splays along the banks; floodplains that flood at high water.
- 🟡 **Deltas**: branching distributary channels (from a few to hundreds), with tidal-creek networks between them
  (Ganges/Sundarbans), sediment plumes into the sea, and the delta front built out onto the shelf (Yukon).
- 🟡 **Ocean floor**: continental shelf, shelf break, slope cut by submarine canyons that end in submarine fans on the
  rise, abyssal plains and abyssal hills, mid-ocean ridges, seamounts and flat-topped guyots, trenches with
  accretionary prisms, volcanic island arcs; and the sediment on it (coarse land-derived sediment on the shelf,
  turbidites down canyons, fine abyssal clay, siliceous ooze under cold productive water, calcareous ooze above the
  carbonate compensation depth on ridges, manganese nodules).

### Water
- 🟡 **Basin and connection model before full fluid simulation**: prototype water-body IDs, storage/level relations,
  outlets and connections on top of hydrology. A small fixture with two lakes and a sill should equalise or overflow
  predictably while accounting for added, removed and transferred water. Decide how the ocean reservoir behaves and
  how coarse bodies exchange volume with local block water before expanding the model.
- 🟡 **Budgeted active water regions**: separate resting bodies from local disturbances, waking bounded regions around
  edits, inflows and moving water. Test a dam opening at a loaded/unloaded boundary, conservation across region borders,
  save/reload and settling back to inactivity. Cap work per tick and expose delayed work; never require loading an
  entire catchment to resolve one edit. Compare resolutions before choosing a final solver.
- 🟡 **Water physics**: water that flows and finds its level rather than vanilla's static sources, but cheap; the
  expensive simulation and visuals are kept for where the game detects large bodies of water. *Look at mods with
  finite or flowing water (Flowing Fluids, and others) for what's affordable at scale.*
- 🟡 **Waves**: a mix; large waves act as temporary "blocks" (so players, entities and builds interact with them
  properly), smaller ones visual. *Look at existing wave and ocean mods for the visual side.*
- 🟡 **Sea level mechanic**: changing the level of whole oceans; the big test for large bodies of water and large events.
  Once it works, tides and waves are easier.

### Structural stability and collapse physics (future)
Inspired by TerraFirmaCraft, Create, Valkyrien Skies and related submods, with the goal of more convincing support
and collapse behaviour while keeping building enjoyable and simulation costs bounded. This is a future mechanic,
not a new priority ahead of the terrain, geology and water work. Start with grouped static support and material
failure; add moving collapse bodies later, then connect them to large events.

- 🔴 **Load-bearing capacity and cohesion**: give materials a load-bearing capacity (resistance to crushing under
  load), cohesion or connection capacity (how well neighbouring blocks hold together), and mass/density. Separate
  these from mining hardness. Use them to decide both whether a block can carry its own load and how much other
  material it can support; allow load to spread through several supports rather than checking only the block below.
  Begin with a small tunable material table and simple compression/bending/connection approximations, not a full
  engineering solver. Distinguish intact rock, fractured rock, rubble, loose soil and constructed connections.
- 🔴 **Grouped support calculations**: represent connected, mechanically compatible regions as support groups with
  aggregate mass and a smaller graph of contacts, supports and weak boundaries. A group is not automatically rigid
  merely because its blocks touch. Refine near overloaded contacts or fractures instead of simulating every block
  every tick. Cache resting groups; edits, excavation, explosions and impacts dirty only affected regions. Split/merge
  groups incrementally, cap traversal and solve work per tick, and avoid scanning an entire mountain after one edit.
- 🟡 **Material-dependent failure**: overloaded blocks can crush into cobblestone, rubble, gravel or another configured
  weaker variant, or disintegrate where appropriate. Recompute affected support paths so dependent material can crumble
  progressively. Failure products and drops must follow one accounting rule to avoid duplicating material. Make the
  transition readable through cracks, sounds and bounded dust effects rather than silently deleting whole structures.
- 🔴 **Cohesive collapse bodies**: when a detached group holds together strongly enough, convert it to a bounded
  physics body instead of making every block fall independently. Weakly connected material can crumble or split into
  a few smaller groups. Preserve block/material composition, mass and an approximate shape; use simplified collision
  geometry and grouped rendering/network updates. Bodies can fall, rotate, collide and push or hurt entities, with
  impact damage based on mass and relative impact speed and tunable gameplay caps.
- 🟡 **Settle back into the world**: once a body rests, or reaches a configurable maximum lifetime, convert it back
  into blocks or weaker debris in roughly its resulting shape; exact original block alignment is not required.
  Use a bounded placement pass that resolves occupied cells, water, entities and protected blocks without duplication
  or overwriting unrelated builds. If placement is blocked at timeout, use a defined bounded fallback such as nearby
  rubble placement or accounted drops, rather than retaining the physics body forever. Save enough state to recover
  safely across reloads; block entities and inventories need an explicit preservation policy before conversion is enabled.
- 🟡 **Server/world physics limits**: expose settings for enabling structural failure and body conversion separately,
  maximum blocks and dimensions per body, concurrent bodies per area/world, conversion rate, collision/solve work,
  lifetime and collapse propagation per tick. Define cheaper fallbacks when limits are reached: incremental crumbling,
  small falling groups or queued settlement, without spawning one entity per block. Bound queued work and memory as
  well as active entity counts; expose counters and use separate client limits for dust and other visual effects.
- 🟡 **Readable, forgiving structural gameplay**: support believable arches, overhangs and load sharing, with useful
  beams, braces and foundations rather than a repetitive support-post rule. Provide optional stress/support inspection
  and warning cues so players can learn why something fails. Tune for cave stability, excavation, avalanches and safe
  explosive placement while allowing ordinary building to remain fun; offer forgiving and stricter world settings.
  Existing natural terrain should not trigger a planet-wide collapse pass on load; define when generated structures
  become active and how edits can expose an unstable region.
- 🟡 **Focused acceptance scenes and budgets**: test a supported span, an arch, a pillar crushed by extra load, a cave
  roof losing support, a cohesive falling slab, a loose avalanche and an explosion near a build. Include wrap seams,
  chunk unload/reload, obstructed settlement and conversion caps. Check material/inventory accounting, mass/speed
  damage behaviour and convergence back to sleeping blocks. Measure worst-case tick time, peak RAM, collision cost
  and network traffic with bounded scenes before enabling large collapses; reuse the event revision system to keep
  heightmaps, lighting, water and distant terrain consistent.

### Volcanism (first pass done 2026-11-23; underground features paused after this)
- Implemented in generator revision 5: see [volcanism](docs/volcanism.md) and Done. Reworked 2026-11-29: one molten
  rock fluid with composition in its state and buckets that keep it; hydrothermal vents as places whose steam and water
  follow permeable paths through the live world; plumbing at the volcano's scale (Yellowstone-like plume calderas,
  Hawaii-like shields with rift zones and deep sill complexes, transcrustal mush columns); `/serilis find`, `Scenes find`
  and the `Plumbing3D` block diagram.
- 🟢 **In-game qualification**: molten rock rendering, buckets, cooling/quench, light and tick cost of large
  chambers, the look of cones, calderas, vents, cenotes and springs; melt meeting water (pillows, hyaloclastite,
  littoral bursts), the steam, bubbles and sounds round hot blocks in water (done 2026-12-03, not yet seen in game).
- 🟢 Melt-water, next: pillows as rounded lobed shapes (not a full block), hyaloclastite palagonitising and
  lithifying over time, lava deltas and bench collapses at ocean entries, laze as a real hazard (acid steam).
- 🟡 **Eruptions and events (planned, not started)**: effusive flows from conduits and fissures, explosive eruptions,
  ash fall, pyroclastic flows, gas, lahars, geyser eruptions; heat that changes over time instead of fixed steps.
- 🟢 Molten rock data beyond named compositions (silica, volatiles as stack components that the world state rounds
  to a few steps); hydrothermal paths that change the ground they pass through (alteration, sinter growth); thin dikes
  sampled properly in `Plumbing3D`.
- 🟢 Show lava lakes in distant terrain; travertine terraces on sloping hot springs; submarine cinder cones and
  seamount vent fields; a sheeted-dike/magma-lens section under mid-ocean ridges.

### Organisms and currents (next)
- 🟢 **In-game qualification**: shaders, instanced draw and interpolation in a client; organisms at scale near players.
- 🟡 **Ocean currents, for real** (the current field is a placeholder: smooth gyres, depth fade, tidal sloshing):
  wind-driven surface circulation from the climate's winds (Ekman drift, western boundary currents), density-driven
  flow from temperature and salinity (thermohaline overturning, upwelling and downwelling at coasts and fronts),
  tides from basin geometry (amplified in bays and straits, tidal races), river plumes, and currents that carry
  heat, nutrients, larvae and floating mats. Shared with the planned atmosphere and weather; a coarse cached field per
  basin, sampled cheaply.
- 🟡 **Dissolved nutrients**: dissolved organic matter, oxygen and plankton are done ([water chemistry](docs/water-chemistry.md),
  2026-12-03): carried by the currents, fed by decay and waste, taken in passively by organisms. Still to do: nitrate,
  phosphate and iron (plankton grows on an implicit background now), rivers carrying and bringing them, upwelling,
  hydrogen sulfide in anoxic water, a day and night swing in production (the water temperature is now real:
  [temperature](docs/temperature.md)).
- 🟢 Organisms: senses of neighbours and direction (light, food gradients, chemotaxis) so networks can steer; predation;
  recombination; natural seeding; pushing by players and entities; food bookkeeping saved with the world.
- 🔴 **Nervous systems** (deferred: other priorities first). A fast spiking controller behind the same `MuscleControl`
  interface, inspired by the ANS (grown from the genome, regional, local learning, value from the body) but cheap
  enough for thousands of organisms. Bodies and muscles stay as they are; the gene network stays the slow, hormonal
  layer. Design (2 December 2026):
  - **Neuron**: leaky integrate-and-fire, a refractory period of 1-2 steps, optional adaptation (bursting). Two or
    three dendritic branches per neuron, each passing its sum on only past its own threshold (coincidence detection,
    a cheap stand-in for the ANS's NMDA plateaus). Two neural steps per game tick (40 a second, 25 ms each): fast
    enough for swimming rhythms and a one-tick escape. Classes: sensory, motor, excitatory, inhibitory, pacemaker.
  - **Sparse and event-driven**: work only where spikes are.
    - Lazy leak: a neuron stores when it was last updated and decays from a table when input reaches it, so silent
      neurons cost nothing.
    - Pacemakers' next spike is computed exactly and kept in a timer wheel, not polled.
    - Axonal delays in a ring buffer of 8 slots (delay = parts travelled, so long bodies get travelling waves).
    - Lateral inhibition in pools (k-winners) and an energy cost per spike keep activity sparse.
    - Organisms with no queued events and no sensor changed past a step are skipped (like the heat field's settled
      cells); outside the detail range and in the regional model no neurons run at all.
    - The circuit (CSR synapse arrays) is built once per genome and body and shared by clones, like `Organs.Anatomy`;
      each organism keeps only its potentials, timers, traces and astrocyte state.
    - Estimate to check: 1000 organisms × 100 neurons × 5% firing × 8 fan-out ≈ 4000 deliveries per step, well under a
      millisecond per tick.
  - **Limits**: 150 neurons and 50 astrocytes per organism by default, both config settings (with synapses per
    organism); the genome's own size limits sit under them.
  - **Genome** (indirect encoding, format -10): neuron classes (which parts: every segment, head, tail; single or
    left-right pairs; ranges for threshold, leak, refractory, pacemaker period, drawn per neuron at birth, so no two
    are identical, as in the ANS's gene distributions) and wiring rules (class to class, in the same part, the next,
    the other side or all; probability, weight range, sign). Neurons = classes × parts. Every class and rule carries an
    innovation ID, so crossover and distance work as for nodes and links.
  - **Evolving from pre-neural organisms**: founders have no neurons. A mutation turns a gene-network link into the
    first sensory-to-motor neuron pair; muscles it drives get neural limits (contraction in about 2 ticks instead of
    60, long-range, in step). Nervous tissue is an organ (volume, upkeep per neuron, energy per spike) and takes
    damage like the rest; a damaged network misfires.
  - **Inputs and outputs**: per-part senses (touch, flow, chemicals, prey, later light), joint angle (proprioception).
    - **Hormones**: the nervous system sees every gene-network node at once, all of them broadcast like hormones in
      the blood, with no wiring needed. The neural genes decide what each neuron class (and each astrocyte) responds
      to and how: per class, receptor genes give a sensitivity to each node (none for most) and its effect (gain,
      threshold shift, plasticity rate, pacemaker period), so hunger can make feeding circuits easier to fire in one
      lineage and leave them alone in another. Receptors arise, are copied and lost by mutation, with innovation IDs.
    - **Links from the gene network** to the nervous system then don't choose who hears a node. Maybe they only set
      how much: a bias on the quantity of a hormone reaching the nervous system (its dose, or how much nervous tissue
      it grows), to be decided when this is built.
    - Out: joint excitation and cilia, and drive into gene-network nodes (feed, engulf, turn).
  - **Plasticity, genetic and varying**: how, how much and where each circuit learns is inherited and mutates, from
    none to a lot: per wiring rule a learning rate, an eligibility trace's time constant, a sign (Hebbian or
    anti-Hebbian) and which value signal gates it; per class ranges for short-term depression and facilitation,
    drawn per synapse. The kinds:
    - short-term depression (habituation) and facilitation, nearly free;
    - learning from consequences: an eligibility trace per synapse (updated only on spikes) turned into weight change
      by value signals the body makes, never injected (food reaching the gut, damage felt as pain, energy rising);
    - learned weights die with the organism; the capacity to learn is what's inherited (Baldwin effect). Learning has
      a cost (upkeep per plastic synapse), so lineages in stable worlds can lose it.
  - **Astrocytes** (an analogue, computational and metabolic; untested in the ANS, an experiment here): each covers a territory
    of synapses (a part or a class pair, by gene) and integrates their activity slowly (a calcium-like level, time
    constant of seconds). Past its threshold it releases into its territory, by gene: a gain change on those synapses
    (slow working memory: a recent burst keeps a circuit primed), a gate on their plasticity (learning only where
    there's been sustained activity), or a homeostatic pull (quieting runaway regions). Neighbouring astrocytes share
    their level (gap-junction waves), so a slow state can spread along the body. About 50 cheap updates per tick per
    organism; also cost energy. Watch: whether they evolve at all, and what for (persistence, mode switching between
    roaming and feeding).
  - **Energy per neuron**: every neuron has its own small energy store. Spikes draw on it (and plastic synapses' upkeep);
    a neuron running low fires less readily (its threshold rises) and an empty one can't fire until it refills, so
    a circuit that fires too much tires itself out, and quiet, efficient wiring is favoured.
    - **Refilling**: the organism's energy (through the nutrient supply its part gets: diffusion, hearts) reaches
      neurons slowly on its own. Astrocytes carry it faster and choose where (an analogue of the lactate shuttle):
      each splits what it draws among the neurons of its territory by gene (to the most active, to chosen classes such
      as the escape fibre, or evenly) and can draw harder when the hormones say so (hunger, damage). That gives the
      nervous system priorities: the circuits that matter stay supplied when energy is short, the rest dim first.
    - **Pressure**: a well-supplied territory costs the organism more; starving organisms lose behaviour gradually,
      the least protected circuits first; neurons outside any astrocyte's territory run on the slow trickle only.
    - **Cost**: refilling is lazy (worked out from the time since the neuron's last update, like the leak), so a
      silent neuron still costs nothing to simulate.
  - **Expected behaviours**: withdrawal reflex; escape by one giant fibre (whole-body contraction in step); swimming
    by pacemaker-driven waves; steering by comparing left and right (chemotaxis, towards prey); prey strike;
    habituation; associating a smell with food; holding a state (astrocytes).
  - **Order**: (1) `NeuralControl`, genome format, the first-neuron mutation, short-term plasticity, energy per neuron
    (slow refill only); tests (a reflex, a rhythm, an idle organism costing nothing, a 1000-organism profile).
    (2) Segmental and left-right copying of rules, bilateral senses. (3) Neuromodulators and learning from
    consequences. (4) Astrocytes, with energy distribution. (5) Inspector: spike raster, the circuit drawn on the body,
    astrocyte levels, neurons' energy.
  - Later: the full ANS for a few organisms near the player.
- **Early animals (Dickinsonia, sponges, jellyfish and the rest of the Ediacaran)** (plan of 3 December 2026). What
  organisms showed by then, and its analogues: cubes that start small and fast and end up immobile; two- and
  three-part tadpole-, fish- and worm-like bodies; two-part bodies with mollusc- or worm-like strategies (their
  muscles hard to read, cilia still doing most of the moving); floating cubes at the surface, fast colonisers; cubes
  that hug coasts and corners (a bug, fixed 3 December 2026: the placeholder currents ran into land; see Done); cubes
  that slowly drift. Building blocks, in order of payoff:
  - 🟡 **Life stages**: already emergent (small, fast young and slow, current-resistant adults, through development
    tied to network nodes). Loosened 3 December 2026: parts can start from nothing and appear as the organism grows,
    units are added with size, and the body graph holds 12 nodes and 16 connections (was 8 and 10). Next: a real
    change of body (larva to adult, polyp to medusa) triggered by a sensed condition; more network nodes where they pay
    (`organismHiddenNodes`).
  - 🟢 **Attachment** (sessile for life or for a while, holding on against currents): done 3 December 2026 (see Done).
    Next: attaching to walls and other organisms, not only the floor; cementing for life (a holdfast that can't let go).
  - 🟡 **Food in the water and on the floor**: suspended plankton and marine snow, dissolved organic matter, sea-floor
    microbial mats grazed bare and regrowing: done 3 December 2026 (see Done). Next: a pumping organ (choanocyte
    chambers) taking room in the body, instead of the filter trait; mats grazed bare shown on the block.
  - 🟡 **Tissue**: water content (jelly) and mineral skeletons done 3 December 2026 (see Done); oxygen through the
    skin done 3 December 2026 (see Done; a cuticle slows water loss and oxygen uptake). Skin covers (shell, spines,
    mucus, cilia, symbionts competing for each surface), endoskeleton kinds, mouths, teeth, jaws and breakable joints
    done 3 December 2026 (see Done). Gills next; skin colour (camouflage, warning colours) later.
  - 🟢 **Repeated units** cheaper than parts, glide (offset) symmetry, growth by adding units: done 3 December 2026.
  - 🟢 **Hydrostatic muscles** (flexing and stretching at constant volume, peristaltic crawling): done 3 December 2026.
  - 🟢 **Feeding through the body surface** with no mouth: done 3 December 2026 (see Done).
  - 🟡 **Nervous systems** (see above): for jellyfish's bells and fast muscles. Later.
  - 🟡 **Defences**: stinging cells and venom, toxins, spicules, toughness. Later.
  - 🟢 **Dormancy and budding**: resting buds (gemmules), budding, strobilation. Later.
  - Nothing here should be specific to the three: fronds (rangeomorphs, Charnia), triradial Tribrachidium,
    segmented Spriggina, grazing Kimberella, the mineralised tubes of Cloudina and cups of Namacalathus must stay
    reachable.
- 🟡 **Beyond animals: cell profiles** (plan of 3 December 2026; the building blocks and nucleation done the same day,
  see Done). Many multicellular lineages fit neither plants, fungi
  nor animals. Each lineage gets a cell profile, fixed for now (later emergent or partly so):
  - **Energy (trophic mode)**: phototrophy (light; needs surface, suits low mobility), osmotrophy / external digestion
    (enzymes into detritus and corpses, absorbing what dissolves: fungi and vendobionts), phagotrophy / internal
    digestion (whole particles and chunks: animals), chemotrophy (chemical gradients, vents, polymetallic nodules).
  - **Cell wall**: flexible membrane (muscles, stretching and cilia; fast, mobile, dries out) or rigid turgor wall
    (no contraction; load-bearing, resists currents, loses water slowly on land).
  - **Growth**: determinate (towards a body plan: animals) or indeterminate, modular (adds units with the nutrients
    it gets: plants, mycelial mats, fractal Ediacaran fronds).
  - **Nucleation**: multicellular organisms arise from the world, not from nothing: where microbial mats are dense and
    oxygen and nutrients pass a threshold, a small chance of a colonial cluster (2-4 identical nodes) with a random
    profile; most combinations fail at once (a rigid wall with no light or absorbing starves; a soft phototroph is
    eaten or swept away), the viable ones (a soft osmotroph on detritus, a rigid phototroph anchored in shallow lit
    water) reproduce and diverge. Done 3 December 2026 (see Done): profiles fixed per lineage, nucleation on mats in
    the Early Ediacaran. Next: profiles partly emergent (mixotrophs, a wall that can soften), plants and fungi as
    organisms (the regional model reads profiles since the fixes of the same day, see Done).
  - Plants don't evolve yet; fungi are the most complex and come last.
  - Kinds of life done 3 December 2026 (see Done): macroalgae, sponges, choanoflagellate colonies, slime moulds and
    lichens as evolving organisms with kind-gated traits, arising by period and place. Next: 🟡 true aggregation of
    amoebae into a slug (Dictyostelium) rather than a lone plasmodium fruiting; 🟢 alternation of generations for
    algae; 🟢 wind-borne spores and dew for lichens; 🟡 leaf litter and rotting wood as slime mould and fungus food;
    🟡 the regional model knowing land (lichens and slime moulds abstracted and brought back on land); 🟢 sponge
    gemmules and larvae; 🟢 land plants (mosses, then vascular plants) as organisms.
- 🟡 **Environmental gradients for organisms**: depth, light, salinity and (once it is simulated) temperature, each
  favouring different traits, as sensors and as costs (light for algal symbionts, salinity for osmoregulation,
  temperature for metabolism). With the food trade-offs, different regions would select for different optima.
- 🟡 **Isolation**: separate pools, island chains and slow currents between regions limit mixing; with sex and the
  compatibility threshold, isolation turns divergence into species. Mostly a matter of where organisms are seeded and
  how currents connect basins (the real ocean model).
- 🟡 **Disturbance and variability**: seasons, storms, sea-level changes; variable environments keep any single genome
  from staying optimal and reward higher mutation rates.
- 🟢 Predation, next: prey defences (size, toughness, toxins, fleeing on contact), kin recognition, and with neurons
  real hunting.
- 🟢 Heat field, next: flat arrays per region instead of hash maps (the shared field costs about four times the old
  demo per member), coarse regions for uniform blocks, GPU diffusion; heat in the surroundings themselves (air and
  water warming and carrying heat with the currents, rock heated by intrusions) instead of fixed reservoirs; freshly
  frozen rock keeping its heat; boiling and steam where melt meets water; saving the field's exact temperatures
  (block states keep only steps).
- 🟡 **Defences**: damage and repair exist now (per part, muscle, organ and network); next are defences (tough or
  spiny parts, toxins) that predation damages rather than ends outright, and a part's condition (raised by resorbing
  it) weakening them; other trade-offs will follow as mechanisms are added (parasites, disease).
- 🟡 **Regions, next**: measure each region's food budget from its real producers (plants, mats, floating algae and
  detritus counted when its chunks load) and calibrate the world's production rates against them, as the fitness
  rules are calibrated against detailed runs; read salinity (osmoregulation) and, once simulated, temperature in the
  fitness; armour once defences exist; abstract gametes and sexual compatibility between regions; a coarser model
  for very distant regions (per basin) if many regions get expensive.
- 🟢 Organs, next: vessels (a heart's reach falling with distance, so circulation layout matters); gills and
  respiration (oxygen as a second delivered resource); organs drawn in the inspector's body view.
- 🟢 Jointed bodies: touch over a part's faces rather than its centre; a per-organism (not per-plan) calibration for
  the simplified model; client checks of part poses; contacts between organisms; developing sizes for one-part bodies.
- 🟢 Reproduction: drawing gametes on clients; saving them; mate choice and sperm competition; internal
  fertilisation and brooding (later, with bodies that can); fitness-aware recombination (NEAT keeps the fitter
  parent's disjoint genes; here the egg's are kept).
- 🟢 Fungi beyond mould: mushrooms, fungal mats on land (lichens on bare rock done 3 December 2026; osmotrophs evolve
  hyphae and decomposing enzymes: see Done).
- 🟢 Detritus carried by currents and turbidity flows; oil and coal from buried black shale and peat (buried
  detritus compacting into black shale, mudstone, limestone and peat is done: see Done, 3 December 2026).
- 🟢 **Thrombolites** (clotted, unlaminated microbialites) as the Ediacaran's rising reef builders beside
  stromatolites, and dead/sub-fossil heads on raised shorelines of hypersaline lagoons (Hamelin Pool's old beach
  ridges) now that `biogenic/fossil_stromatolite_head` exists.
- 🟢 Mats and stromatolites, next: living stromatolites growing (a layer a long while), mats on ceilings and overhangs,
  flow (currents) as a condition for wall mats, grazers stripping mats, generation placing wall mats on cliffs.

### Super events
- 🔴 **Sparse persistent event descriptions**: prototype a spatially indexed journal of event IDs, bounds, parameters
  and ordering for the crater test. Query only intersecting events during generation and distant-terrain sampling;
  materialise affected loaded sections incrementally. Define how events interact with player edits and previously
  generated chunks, and prevent an event being applied twice after reload. Measure journal growth and query cost.
- 🟡 **One change revision across representations**: give affected regions a revision used by block updates, heightmaps,
  lighting, water and distant terrain. Reject worker results from an older revision and coalesce repeated invalidations.
  Check an event crossing a wrap seam or a loaded/unloaded boundary, including a client joining mid-update, for eventual
  agreement without forcing all affected chunks to load at once. This supports the later large-event implementation.
- 🔴 **Distant large-scale changes ("crater" as the debug event)**: test and optimise world-changing events: reload the
  affected chunks at low resolution, possibly encode the change so chunk generation takes it into account when the
  chunks are generated later, and show it at a distance only through the distant-terrain tiles. The precursor of the
  sea level mechanic. Do this last; it's the hardest, and needed later for climate change, explosions and weapons,
  and players reshaping the world.

### Planetary clouds and meteorology (planned)

**Primary inspiration / gold standard:** [PMWeather (ProtoManly's Weather)](https://modrinth.com/mod/protomanlys-weather)
and [PMWeatherCM1](https://modrinth.com/mod/pmweathercm1) are the main references above other weather mods for this
system: cloud appearance and scale, storm structure/evolution, atmospheric lighting, precipitation, wind and lightning.
Study their official galleries and demonstrations together with real weather observations when setting acceptance
targets. PMWeather documents raymarched storms; PMWeatherCM1 adds CM1 simulation scenarios, with packs hosted in its
[public repository](https://github.com/odvigajlo/PMWeatherCM1). That repository is a scenario distribution, not the
addon's engine source. Distinguish offline/replayed scenarios from a live solver in any implementation proposal.
[CM1 itself](https://www2.mmm.ucar.edu/people/bryan/cm1/) is a research model for processes such as thunderstorms,
not an existing whole-planet weather engine to run unchanged inside the game.

**Current implementation (first prototype, 2026-12-03, see [weather](docs/weather.md)):** vanilla weather is gone
from Serilis worlds. One coarse planetary grid (cells of ~256 blocks, capped at 256 × 128) carries vapour, cloud water,
a temperature anomaly and pressure, moved by the climate's wind plus a pressure-driven, rotation-turned wind;
evaporation, lifting (slopes, convergence, convection), condensation with a lapse-rate cloud base, Kessler rain-out
with virga, rain shadows, seeded lows deepening and filling, fronts from the climate's temperature gradient, and
afternoon convection with thunderstorms. It steps on a worker thread, saves with the level and moves through unloaded
regions. Local rain, snow and sleet follow it and the temperature model; vanilla's weather questions (farmland, fire,
getting wet, lightning) are answered from it; the client gets nearby cells and draws a raymarched 2.5D cloud layer.
Validation against PMWeather/PMWeatherCM1 and real references, and everything marked planned below, remain. This is later work after the terrain/geology, water
and supporting engine foundations, not a change to their current priority.

**Supplementary visual/architecture reference:** the [2026-11-03 forest showcase](#forest-showcase-rendering-references-planned)
adds inspiration for weather-aware vegetation, overcast illumination and mist across near/far representations.
It supplements PMWeather/PMWeatherCM1; a convincing rendered atmosphere alone does not establish physical simulation
or replace the shared atmospheric-state and storm-validation work below.

- 🔴 **Finer weather round players on big planets** (found 2026-12-10): the grid's 256 × 128 cap gives an
  Earth-sized planet 156 km cells, so the 3,000 blocks of drawn cloud lie inside one cell: the sky is uniformly clear
  or uniformly overcast, a seeded rain fills one cell, and the weather takes ~3 minutes to start (clear meanwhile). A
  second, finer grid (~256-block cells) over the few hundred km round each player, nested in the coarse one (its
  boundary and mean from the coarse cells, its own lifting from terrain), would give fronts, showers and cloud edges
  there. A client-side subgrid texture (cloud detail from the coarse cell's cover, instability and wind) is a cheaper
  first step.
- 🔴 **One atmosphere from planet to storm:** represent broad circulation on a bounded coarse planetary grid, with
  regional refinement and limited active storm volumes. Track temperature, moisture, pressure and wind, with enough
  vertical structure to express stability, cloud bases and wind shear. Derive changing weather from transported
  atmospheric state, solar/day-night heating, latitude, seasons, land/sea differences, terrain and surface moisture.
  Include pressure-gradient flow and planetary rotation/Coriolis effects, progressing toward circulation belts,
  jet streams and seasonal shifts rather than merely sliding a cloud texture over a fixed wind map. Surface heat
  exchange and ocean heat storage should support the land/sea contrast within the chosen approximation.
  Use the static climate as a background/initial condition rather than an unrelated second weather system. Preserve
  continuity across the east/west seam and define polar handling; weather should move through unloaded regions.
- 🔴 **Clouds that follow atmospheric conditions:** condensation/evaporation, lifting, cooling and transport should
  control cloud base, depth, coverage and evolution. Support fair-weather cumulus, stratus/stratocumulus, high cirrus,
  fog and deep cumulonimbus with anvils; distinguish ordinary weather from severe storms. Add orographic cloud/rain,
  rain shadows and coastal breezes. Shape clouds as coherent volumes with evolving detail, avoiding repeated blobs,
  flat discs and decorative cloud towers unrelated to the air around them. Cloud altitude must be independent of the
  solid-world build ceiling; use appropriate atmospheric distances and lapse-rate approximations.
- 🔴 **PMWeather-quality volumetric rendering:** prototype raymarched cloud density with depth, self-shadowing,
  sun/moon illumination and believable atmosphere/haze. Preserve cloud mass and silhouette from the ground, mountains,
  inside clouds and at a distance. Integrate cloud shadows, terrain/LoD depth, fog, water and precipitation without
  double rendering or sudden cutoffs; account for tall clouds in clipping/culling. Provide scalable sampling,
  temporal reconstruction and cloud detail/range settings; qualify OpenGL and future renderer/shader integrations.
- 🔴 **Coherent weather systems and storm lifecycles:** fronts, broad rain bands, showers and thunderstorms should
  form, organise, travel, weaken and dissipate according to available moisture, instability, lifting and shear.
  Progress toward squall lines, supercells and tropical cyclones with appropriate structure and environmental support;
  rotation and tornadoes must not appear in every storm. PMWeather and PMWeatherCM1 remain the primary comparison
  targets for cloud/storm morphology, scale and development. Weather-system sizes should have physical scales
  independent of circumference, within circulation patterns that adapt to the planet.
- 🟡 **Local precipitation, wind and electrical weather:** rain/snow/hail footprints, intensity and phase follow the
  atmospheric column; include precipitation that evaporates before reaching the ground. Connect gusts, storm outflow,
  local shelter and height-dependent wind to the existing wind interface. Build lightning occurrence from storm
  development, with plausible flashes, illumination, thunder distance/delay and later simplified charge separation.
  Drive sound and visibility from the same weather state. Couple surface wetness, snow accumulation/melt and runoff
  to the water systems once their storage/accounting supports it; do not silently create unlimited water.
- 🟡 **Observation and diagnostics:** extend the atmosphere probe with vertical temperature/moisture/wind profiles,
  cloud layers, precipitation and storm motion. Plan weather maps, radar-style precipitation/velocity views, weather
  stations and reproducible sounding/scenario fixtures, inspired by the reference mods' observation tools. Keep
  diagnostic/reference scenarios distinct from claims that storms emerge from the live planetary model.
- 🔴 **Persistent, bounded simulation and multiplayer:** the server owns weather evolution and gameplay effects;
  clients render interpolated snapshots with bounded subscriptions, update rates and caches. Separate simulation
  resolution from visual quality, conserve transported moisture within the chosen approximation, and bound time steps
  and work per tick. Save/reload and late joins must preserve moving systems. A larger circumference must not allocate
  a dense, storm-resolution 3D atmosphere over the whole planet. Evaluate simplified live dynamics and reusable
  scenario data as separate prototypes; a full CM1 simulation is not a prerequisite for ordinary play.
- 🟡 **Severe-weather effects after the weather works:** connect extreme wind, hail, flooding and other damage to
  structural stability, water and large-event systems later, with independent world settings for destructive effects.
  Establish convincing non-destructive everyday weather and storms before world-altering disasters.
- 🟡 **Prototype order and pending validation:** first establish the shared atmospheric state and moving ordinary
  cloud/precipitation fields (first prototype done 2026-12-03: single-column cells, seeded lows, 2.5D raymarched
  clouds; see [weather](docs/weather.md)); then volumetric rendering and terrain interaction; then organised storms, electrical
  weather and observation tools; finally destructive coupling. Compare fixed viewpoints/time sequences against
  PMWeather/PMWeatherCM1 and real cloud/storm references. Check a coastal breeze, mountain cloud/rain shadow, moving
  front, isolated thunderstorm and organised storm; include seam/pole crossings, unloaded regions, save/reload,
  multiplayer agreement and resolution transitions. Measure CPU/GPU frame/tick time, memory, network traffic and
  moisture accounting at several circumferences and quality levels before setting defaults or claiming realism.

### Plants
- 🟢 **Reusable plant, grass and fern models** in the style of Conquest Reforged: two overlapping cross models plus
  another set of planes, with different techniques for different plants, so several templates. *Study Conquest
  Reforged's models.*

### Debug and tooling
- 🟢 **Pinned reference scenes — implemented.** `docs/reference-scenes.tsv` pins twelve seed/coordinate scenes
  (cliff coast, river mouth and junction, pond, snow chutes, range spine, two fold belts, fault blocks, the seam, a
  small and a large planet); `tools/preview/diag/Scenes` renders exact maps, regional context, rock sections, timing
  and checksums per scene and compares two runs. See [reference scenes](docs/reference-scenes.md). No dry basin
  (playa) was found on the three scouted seeds; add one when a seed has it.
- 🟢 **Explain a sampled column — implemented for heights.** `TectonicTerrain.explain` breaks a column into regions,
  plate boundaries, structural relief, mountain relief, hills, terraces, glaciation, erosion, grid/detail and
  hydrology, ending at the exact column. The geology probe's block info shows it as a "Built by" line, and
  `Scenes explain` prints it offline. Still to add: which stage chose the surface material and cap.
- 🟢 **Temperature test — first version done** (heater, cooler, conductor; sparse active set, a block cache, colour
  steps; see [organisms](docs/organisms.md#temperature-test)). Still to try: grouping into regions, flat arrays, the
  GPU. *Look at temperature mods (Tough As Nails, Cold Sweat, Thermoo) for their models.*
- 🟢 **Debug minimap** shown by a command. *Look at Xaero's and JourneyMap for cheap map rendering.*
- 🟢 **Debug map (M) follow-ups**: draw at physical pixels instead of GUI units (sharper, scale² more tiles); build a
  coarser tile from four cached finer ones instead of rendering it; a cheaper climate path for far zooms (humidity's
  upwind walk is most of a far tile's cost).

---

## Known issues / tech debt

- 🟡 **Experimental preset terrain visibility corruption — reproduced fault corrected; broader validation pending.** User screenshots
  from 2026-10-28 show large sky/void-coloured gaps between terrain strips, exposed underside/interior-looking faces,
  dark rectangular planes and thin vertical seams. Preserve both references:
  [gaps and planes](docs/references/bugs/experimental-preset-2026-10-28/01-terrain-gaps-and-planes.png) and
  [terrain strips and gaps](docs/references/bugs/experimental-preset-2026-10-28/02-terrain-strips-and-gaps.png).
  On 2026-10-30 a fixed deeper-preset scene reproduced disappearing native terrain with cube options off. The reduced
  section-ring height was passed to Minecraft's octree as world height, anchoring its bounds near the world floor and
  aliasing unrelated sections into the same leaf slots. `ViewAreaMixin` now supplies full world height to that tree;
  its node map still uses the bounded resident count. The tree also encloses the configured vertical view distance.
  Before/after saved-world captures show nearby terrain restored with LoD enabled and disabled; 637 nearby lookups
  have no coordinate mismatch, with 254 world layers and 2,535 resident render sections. See
  [visibility/preview checks](docs/terrain-visibility-preview-checks.md) for the captures, client scenarios and memory.
  Remaining LoD silhouette gaps and underwater joins have a separate depth-aware handover/bed-lighting correction;
  see [coverage and underwater checks](docs/lod-water-checks.md). Flat distant water remains the default following
  the user's texture-artifact feedback; experimental fluid texturing is optional.
  The original images lack seed/coordinates/backend settings, so exact replay and other GPUs/backends remain pending.
  Continue qualifying cube-option combinations, multiplayer, maximal distances and long travel before promoting
  experimental paths. Earlier block-sample checks are not substitutes for visible mesh/LoD handover checks.
- 🟡 **Parse generated-resource inputs as JSON** (`AssetGen.writeLang`, `writeTag`): replace regex/string slicing with
  structural parsing, preserve object-form tag entries and supported `replace` semantics, and serialize strings with
  proper escaping. Add small fixtures for optional tag entries, escaped translations, malformed inputs and hand-written
  precedence; verify the merged outputs retain their meaning.
- 🟢 **Keep the README current**: update supported versions, implemented versus planned features, world creation,
  configuration defaults and development commands as they change. Add representative in-game screenshots of terrain,
  the preview and distant terrain; link limitations to this roadmap.
- 🟢 **Remaining hand-written JSON** (~100 files): limestone (the reference rock whose loose-rock and boulder shapes
  every rock reuses), one-off plants and items (driftwood, firn, pebble, twig, switchgrass, flint), worldgen, tags,
  and vanilla overrides (stone/cobblestone loot, cobblestone slab, stick). These are one of a kind, so templating them
  in `AssetGen` gains little.
- 🟡 **More tests.** Unit tests cover terrain consistency, the seam, strata and wrap maths (`./gradlew test`); game tests
  cover rock drops, cobblestone recipes and loose blocks (`./gradlew runGameTestServer`). A generation-cost check
  (`./gradlew perfTest`) compares routing startup, chunk footprints, distant columns and sparse profiles with a
  recorded baseline; it is machine-dependent, so it is not part of `test`. Still to add: knapping, wrapping on a real
  planet level (game tests run in a void world) and the client mixins.
- 🟢 **Prairie grass art.** Bluestem, grama, fescue and prairie grass have generated placeholder sprites (`GrassArt`).

---

## Done
- 2026-12-04 — Lag spikes on Earth-sized worlds ([weather](docs/weather.md#costs)): the planetary weather seeded lows
  per 3,000 × 3,000 blocks whatever the grid, ~10^8 on an Earth-sized planet (each a whole 156 km cell wide): over a
  gigabyte of them, minutes a step, and garbage-collector stalls of seconds on the server (the "Can't keep up" spikes)
  until it ran out of memory. Lows now form as many as the grid can draw (a few hundred there; planets under ~250,000
  blocks unchanged). The weather samples the surface with its own climate model (no cache eviction for chunk
  generation). Organisms' and the precipitation pass's "is this sea water" used the exact terrain column (~45 ms each
  on Earth, on the server thread); now the distant-view column (~60 µs). Headless harness:
  `-Dserilis.perfHarness=x,z,seconds,speed` with `-Dserilis.tickWatch=50` (`common/debug`).
- 2026-12-04 — Crusts follow moisture, generator revision 13 (deep: 14; [life](docs/life.md#crusts-follow-moisture-generator-revision-13-4-december-2026)):
  crust cover rises smoothly with humidity (none when hyperarid, scattered patches in deserts, near-continuous in
  semi-arid country) instead of 85% of all dry ground, with edges off the 128-block climate grid; distant terrain draws
  crusts and moss (the dark squares round seen chunks); crusts spread only inside their patches and only when wet
  (rain, or dew by humidity). Revisions 0-12 unchanged.
- 2026-12-04 — Look-at panel (`docs/look-at.md`; network protocol 15): a compact panel at the top centre naming what
  the crosshair targets (blocks, fluids seen from outside, organisms by their parts' spheres, entities), with block
  state, rock, melt, water temperature and chemistry, species and condition from the server (rate-limited, only while
  on); K cycles off/on/debug detail (air, wind, weather, light, period, revision, coordinates), G picks the target into
  the hotbar (creative: block item, fluid bucket, spawn egg; survival: vanilla pick).
- 2026-12-04 — World preview drawn with the debug map's tiles at its own scale (`docs/terrain-systems.md#world-creation-preview`):
  256 × 128 finishes in about 1.5 s on the default planet and 3 s on an Earth-sized one (was 30-90 s), first picture
  under a second; finished previews kept per settings.
- 2026-12-04 — Stromatolites by period, heads only in water, fossil heads, distant shores
  (`docs/surface-geology.md#stromatolites`, `docs/lod-water-checks.md#shores-stromatolites-and-sampled-cells-4-december-2026`).
  Generator revision 13/14 (`TectonicTerrain.REV_STROMATOLITE_RANGE`, presets moved to 13/14; to be merged with the
  other revision-13 terrain changes): reefs follow the fossil record (Tonian widespread on carbonate platforms, Early
  Ediacaran patch reefs on them, Cenozoic rare relicts; hypersaline lagoons and crater lakes in every period), living
  heads only on floors with 2+ blocks of water and a block out of it only from 3; revision 12 and older unchanged.
  Fossil stromatolite heads above the ground are a shaped `biogenic/fossil_stromatolite_head` (living forms,
  lithified textures, dead); the in-rock fossil block keeps its full block with the same laminae. Distant terrain no
  longer drowns sand flats flush with the sea, reads heads at the surface as ice plates, or lifts sampled cells on a
  head; coastlines run inside cells from sub-cell shore samples instead of cell edges; `lod.blockDetail` defaults
  to 1.
- 2026-12-04 — Varied land: generator revisions 13 (Terran) and 14 (deep), now the presets
  (`docs/terrain-systems.md#revision-13-additions-varied-land-4-december-2026`). Regional coast styles from tectonic
  setting, latitude (wave energy, polar coasts), provinces (sediment supply) and slow noise: smooth strands, drowned
  archipelagos, cliffed coasts, barrier islands with lagoons and inlets, flat deltaic plains with tidal mud flats.
  Smooth worn plains against rough dissected country. Inselbergs, kopjes, mesas and buttes of bare rock with boulder
  aprons. Wind-shaped ground where the climate is dry and windy (much more of it on barren worlds): transverse,
  barchan, linear and network dunes oriented by the wind, yardangs, sand sheets, desert pavement, wind-stripped rock
  and loess. Revisions 0–12 checksum-identical. Climate caches shared per terrain.
- 2026-12-03 — Water acidity: the carbonate system in the water chemistry (`docs/water-chemistry.md#carbonate-chemistry-ph-and-saturation-3-december-2026`,
  `docs/organisms.md#acid-water-shells-and-skeletons-3-december-2026`; water format 2, format 1 loads). DIC and
  carbonate alkalinity per cell, transported with the rest, give pH, pCO2 and the saturation of calcite and aragonite
  (real constants: Lueker 2000, Millero 1979, Weiss 1974, Mucci 1983 with pressure). Air-sea CO2 exchange toward the
  period's air (Cenozoic 280 µatm; Early Ediacaran 3,000 and Tonian 4,000 with far more alkaline, more supersaturated
  seas), respiration and rotting add CO2, photosynthesis takes it, vents, hot springs and lava add CO2 and acid,
  carbonate floors and loose shells buffer by dissolving, lit mats and stromatolites precipitate; cold, deep water is
  corrosive (aragonite horizon near 1 km, calcite near 2.7 km today). Shells (calcite or aragonite by a new trait)
  dissolve below Ω 1, losing armour, deterrence and support, and cost more to grow where barely saturated; organic
  cuticles, mucus-covered and silica (sponge) skeletons are spared or slowed; bone and teeth (apatite) only suffer in
  acid water, an acidotic body drawing on its bone's store; soft bodies pay for ion regulation outside pH 7-9.5;
  corpses' shells dissolve or are laid on the floor. Stromatolites grow only in strongly supersaturated water,
  carbonate detritus turns to limestone only where calcite is saturated. Probe and `/serilis water` show pH and Ω;
  `waterAcidity` config. Not done: a map overlay (needs a packet), borate alkalinity, nutrients' alkalinity, rivers.
- 2026-12-03 — Organisms: skin, skeletons, mouths and breakable joints (`docs/organisms.md#skin-skeletons-mouths-and-joints-3-december-2026`;
  genome format -12, older genomes load with founders' skin, an outer skeleton as a shell, inner mineral as solid bone).
  Each part's outer surface and sole are shared among bare skin, cilia, shell, spines, mucus and photosynthetic
  symbionts (genetic weights, fractions summing to 1), with real effects: gas and dissolved food through what is
  permeable, cilia thrust and pumping by their area, shell armour, support, joint limits, weight and drying
  resistance, spines deterring and wounding predators, mucus catching particles and gripping, symbionts feeding in the
  light. Endoskeletons of six kinds (hydrostatic, cartilage, bone, hollow, marrow, spongy) with their mass, stiffness,
  strength, cost and side roles (marrow fat and blood, a mineral store drawn on when starving that weakens the joints).
  A lineage toolkit gates mutation: cartilage after a hydrostatic skeleton, bone after cartilage and mineral in the skin
  or teeth, remodelled bone after bone, teeth after skin mineral, jaws after cartilage or bone. Mouths (ciliated,
  suction, rasping, toothed) with gape, teeth and a jaw that needs a skeleton at the mouth: what is eaten and how fast,
  engulfing limits, biting chunks off bigger organisms and corpses. Joints have a strength (skeleton, ligament gene,
  section) and break under currents, impacts, overextension and bites: limp, wounding, bleeding, healing; held bodies
  now feel the current. Weight from tissue, covers and skeleton feeds sinking, cilia speed and cost. Inspector, `inspect`
  and `stats` show it.
- 2026-12-03 — Kinds of life beyond animals (`docs/organisms.md#kinds-of-life-beyond-animals-3-december-2026`):
  green, brown and red macroalgae (holdfast, stipe and blades; gas bladders), sponges, choanoflagellate colonies,
  slime moulds and lichens as evolving organisms (`Lineage`, genome format -13: the cell profile carries the kind),
  arising by themselves where and when they plausibly would (none in the Tonian; algae, sponges and colonies beside
  mats in the Early Ediacaran; all in the Cenozoic; by light, depth, floor, temperature, oxygen and food), with
  colonisation near players, seeding on a player's first visit to a 64-block cell, and caps (config). Kind-gated
  traits: pigment for depth (red algae deepest), gas bladders, spores, drought tolerance (dormancy), aggregation
  threshold and dispersal (slime moulds fruit when starved), hyphae and enzymes (osmotrophs). Light read at the top
  of a thallus; macroalgae exude DOM and make the seas' oxygen; grazers bite living algae and lichens; land kinds feed,
  hold on and reproduce out of the water while moist. Drawn in their own colours (network protocol 12: a look byte).
  The static sea lettuce, kelp, red seaweed, seagrass, sponge and sargassum blocks are retired: not generated from
  generator revision 11 (revisions 9-10 unchanged), not spreading, rotting into detritus; mats and blooms stay.
  Census, stats, species tools and the map's kind overlay show the new kinds.
- 2026-12-03 — Planetary weather, first prototype ([weather](docs/weather.md)): vanilla weather and clouds removed from
  Serilis worlds; a moving, saved, whole-planet atmosphere (vapour, cloud, anomaly, pressure; wind with rotation; MUSCL
  transport conserving water; evaporation, lifting, condensation, rain-out, virga, rain shadows, seeded lows, fronts,
  convection and thunderstorms) on a worker thread; local rain/snow/sleet by the temperature model on server and client
  (fixing rain drawn by biome while snow settled by temperature); vanilla's weather questions answered locally; lightning
  from thunderstorms; raymarched 2.5D clouds; `/serilis weather`, `/weather` seeding local weather, a debug map overlay.
- 2026-12-03 — Procedural water surface (`docs/water-surface.md`): water's texture drawn every tick from wave trains
  that follow the wind at the camera (direction of crests, roughness after Cox and Munk, whitecaps after Monahan,
  real wave speeds plus wind drift); calm water shows a faint ripple network. Still water tiles over 4×4 blocks,
  flowing water and waterfalls run with the flow; sheltered-water sprite and a `windExposure` hook for wind shelter.
  Client config `waterFx.*` (on/off back to vanilla, 16 or 32 pixels per block, strength).
- 2026-12-03 — Molten rock and water (`docs/volcanism.md#molten-rock-meeting-water`): how quenched melt met the water
  decides what it becomes: basaltic melt set gently under water buds pillow basalt, melt at the surface gets a glassy
  rind, melt advancing into water shatters into hyaloclastite (a new loose block), silicic melt makes obsidian, and fast
  basaltic or andesitic melt pouring into shallow water (2 blocks or less) now and then bursts in a littoral explosion
  that throws a few hyaloclastite fragments (`littoralExplosions`, capped per second). Water beside hot blocks heats
  (at the boil at the contact, a plume warming the water above, felt by organisms and the probe) and boils off where
  its surface is within 4 blocks, at the rate film boiling allows (`WaterHeating`); magma blocks now random-tick and do
  this too (they didn't boil water before), as does bared crystal mush. Client effects from the blocks' display ticks:
  bubble streams and a shimmer under water, steam and plumes at the surface drifting with the wind, hiss bursts,
  crackle, glowing spatter and laze haze at melt-water contacts; four synthesised sounds (hiss, boil, quench crackle,
  steam burst), muffled under water. Runtime only: world generation unchanged.
- 2026-12-03 — Stromatolite shapes, second pass (`docs/life.md#stromatolite-forms-stromatoliteblock-geologystromatoliteform`):
  no more arches or lintels. Stromatolites grow up from below, so neighbours join sideways only where both stand on a
  full floor (the ground, an old full block, or a dome's filled block below): columns, cones, branches and stems join
  only by a ridge at their feet, domes grow together, nothing joins over open water (block, placement and
  generation alike; old saves' joins are re-derived as neighbours update). Heads are soft and convex instead of
  stepped tiers: thin rounded (octagonal) layers on a superellipse profile in half-pixel steps, with the mat over the
  whole cap, three head variants per form picked by position. Block states and models only: no revision bump.
  Renders: `tools/strom_render.py`.
- 2026-12-03 — Stromatolites: subtle laminae (seven fine, low-contrast bands to a block instead of dark lines) and a
  stemmed form after Hamelin Pool's club- and mushroom-shaped heads (narrow stems widening up into broad caps that
  merge with their neighbours'), grown by heads that reach the surface of columnar or domal reefs in warm, arid
  shallows (`docs/life.md#stromatolite-forms-stromatoliteblock-geologystromatoliteform`). Block state only: terrain,
  maps and checksums unchanged, no revision bump.
- 2026-12-03 — Wind shelter, blown sand and dust ([wind](docs/wind.md)): a shared per-block exposure (shelter from
  walls, roofs, caves and steep lee slopes by the windbreak rule, 2–5 heights strongest and back by ~15; the log wind
  profile with height), cached per level and invalidated by block changes. It scales the Wind effect and push, a new
  push on items, projectiles, boats and mobs, organisms' drying, the probes and `/serilis wind`. All particles drift
  with the local wind (light ones fast, heavy ones little, none under water or indoors). Sand hops from ~5.5 m/s and
  silt/loam dust hazes from ~7.5 m/s off dry, exposed, uncovered ground, in the ground's colour (client setting
  off/low/high). Optional slow aeolian sand transport (server config, off).
- 2026-12-03 — Species that mean something, and a divergence view (`docs/organisms.md#incipient-varieties-and-the-species-line-3-december-2026`):
  a lineage past the compatibility threshold is an incipient variety inside its parent species until it has lasted
  (still past the threshold, 3 censuses, 3 generations, 5 members; server config), then a species with its history
  from when it began to diverge; varieties that die out are never counted, those drifting back are absorbed. Hybrids
  lose fertility (1 - (d/T)^4) and viability (1 - (d/T)^8) towards the threshold (Dobzhansky-Muller, Orr's
  snowball), so the species line is the reproductive line; asexuals: distance and persistence. Old saves: tiny or
  close species merge into their parents, the rest keep their IDs. `species`, `tree` and `diversity` list varieties
  apart; V on the debug map or `/serilis organisms tree view` draws species as bands over time (width = numbers, gap
  and colour = genome distance, dashed = split confirmed, wisps = varieties; network protocol 14). In a simulated
  history the old rule counted 159 species, the new one 23.
- 2026-12-03 — Organism analysis tools (`docs/organisms.md#species-ancestry-and-analysis-3-december-2026`): species
  kept incrementally with stable IDs (a new genome joins its parent's species within the compatibility threshold, else
  the nearest, else splits off with its parent recorded), generated binomial names, genome lineage records (parent,
  generation), the regional model's abstract populations folded in; a phylogeny saved with the world (extinct leaves
  pruned after an hour, the backbone kept); population history per species and kind with deaths by cause.
  `/serilis organisms species [id]`, `tree [id]`, `history [species]` (sparklines), `where <species>` (clickable
  teleports), `diversity` (richness, Shannon index per region, also in `stats`) and `export` (CSV in the world folder).
  The debug map's organism overlay (O: density, dominant species, dominant kind, legend) and observation stations;
  the inspector shows species, parent, depth, generation and numbers, and H highlights the inspected species nearby
  (network protocol 11).
- 2026-12-03 — Organism fixes (`docs/organisms.md#fixes-to-bodies-on-the-floor-and-the-regional-model-3-december-2026`):
  floaters no longer climb out of the water diagonally over a shore's edge (the surface stops a rise before a sideways
  move is judged; 0 of 30 climbed out against 28 before, leaving the water is the waves' doing); one-part bodies lie on
  the floor at their half height and touch it (contact, `touch`, attachment and the sole work for blobs, Dickinsonia
  and clusters); a jointed body's crawl over the floor is measured under full physics and carried on by the simplified
  model (the plan's crawl until measured); the regional model judges lineages by their cell profile and feeding modes
  (mouth only for flexible phagotrophs; sole, light shared by floor area, vents, plankton and dissolved matter from the
  regions' water chemistry, which regions now carry and save; settled adults don't migrate), recalibrated (19 → 10
  large mismatches with three non-animal scenarios); nucleation tested on a tidal flat with currents, finite detritus,
  grazers and predators (12 of 16 profiles die out; walled osmotrophs, a walled phototroph and filter feeders persist),
  with walled tissue costing 40% more to grow and light giving phototrophs four times their upkeep (P:R of algae).
- 2026-12-03 — Organism sounds (`docs/organisms.md#sounds-3-december-2026`): subtle sounds from what the organisms are
  doing, client-side from the snapshots: cilia hiss, strokes as contractions start (soft pulses for jelly, clicks for
  skeletons, ripples for many repeated units), scrapes while crawling on the floor, squelches when food is swallowed or
  a stomach everted, gulps when one engulfs another, bubbles, plops at the surface. Louder, lower and farther-reaching
  with size; muffled across the water's surface; only the nearest 24 listened to, cooldowns per organism, 8 at once at
  most; client config and the Friendly Creatures slider. 48 clips synthesised by `SoundGen` (ffmpeg/libvorbis). The
  flags byte of the organism snapshot now carries cilia beat, swallowing, expelling, jelly, skeleton and contraction
  (network protocol 10).
- 2026-12-03 — Temperature (`docs/temperature.md`): one environmental model for air and water at any place and time:
  the climate's annual mean with seasons (the sun's declination answered as a first-order system: land a month
  behind, the sea two months and a third of the swing, lakes and ponds by their depth, larger inland and towards the
  poles), the day (larger in dry places, damped by rain, none in the polar night), the lapse rate, the ground damping
  the waves underground, the water's thermocline (4 °C in lakes, 2 °C in the deep sea), freezing points (fresh 0,
  sea -1.9) and hot water over vents. Used by organisms, water chemistry, the heat field, the probes, F3 and
  `/serilis temperature`. Water freezes over (Stefan's law), ice thickens and melts, snow settles (powder snow in deep
  cold) and melts by degree-days, replacing vanilla's biome-temperature freezing on Serilis worlds; lava and molten rock
  boil off water open to the air, dry mud and sponges. Seaweeds, seagrass, sponges, moss, crusts and floating mats grow
  by cardinal temperature curves, dormant in the cold, killed by heat.
- 2026-12-03 — Decay, detritus to rock, mats on walls, stromatolite forms (`docs/life.md#decay-mats-on-walls-and-stromatolite-forms`):
  corpses lie minutes to a game day by size for scavengers (carrion is food, as prey or as detritus at half efficiency;
  capped at `organismMaxCorpses`); microbes decay corpses and detritus at a rate from temperature (Q10 2) and oxygen
  (a third without), respiring oxygen and releasing DOM, mould five times faster; plants and mats beside detritus
  spread twice as often and fertilising finds its plant more often; buried or anoxic full piles compact over about
  three game days into mudstone, black shale, limestone (dolomite in barren worlds) or peat (`age` in the block state);
  crusts and moss grow on walls (glow-lichen-like faces in the block state; old carpets load as floor mats) and reach
  a higher top only by climbing its side; living stromatolites take columnar, conical, branching or domal shapes from
  their reef's form and their neighbours (old blocks load as the full "massive" form), with a living-mat top texture,
  laminated sides and oxygen bubbles from lit, submerged heads; new chunks generate the shaped heads.
- 2026-12-03 — Organisms: attachment, filtering, feeding through the surface, skin breathing, the shore, temperature,
  cell profiles and nucleation (`docs/organisms.md`; genome format -11, older genomes load with their networks
  remapped and behave as before). A holdfast (`attach` output, `touch` sensor) holds a body on the floor against the
  current by its contact area until torn off; held bodies pump water with their cilia. Plankton is its own food
  (filtering: pumped water and the current past a held body, a filter gene). Microbial mats, now with living
  stromatolites (the Ediacaran matgrounds), are grazed bare and grow back in about a day. Dissolved matter through the
  skin by its area; the mat or detritus under the body digested through the sole (osmotrophs always, others by a
  gene); each part feeds itself. Oxygen through the skin by surface, the water's oxygen and thickness (Harvey's limit;
  circulation helps), the rest anaerobic at five times the cost, hypoxic wear; hypoxic water kills. Stranding made
  physical: waves throw drifters near the surface up a beach; ashore, water loss by surface per volume, air, sun and
  wind (a cuticle or wall slows it, rain and spray re-wet), the moist breathing surface failing as it dries, and
  overheating in the sun. Thermal optimum and breadth (Q10 2.5 metabolism, performance, damage past the window;
  founders acclimated to their water). Cell profiles (phagotroph / osmotroph / phototroph / chemotroph, flexible /
  rigid, determinate / modular) with real effects, fixed per lineage; clusters of 2-4 units with random profiles
  nucleate on dense mats in the Early Ediacaran (`organismNucleation`, `organismNucleationRate`); which survive is
  left to the rules (in a lit pool with detritus: walled phagotrophs and chemotrophs die out, osmotrophs and grazers
  breed, phototrophs hold on). `stats`, the census report and the inspector show kinds and profiles.
  Founders stay viable (survival report re-run); 1000 blobs 0.48 → 0.45 ms/tick, worms 3.1 → 3.7 (core; in the world
  1.0 → 1.0-1.3 and 7.1 → 5.1-8.2, noisy). GameTests: filter feeder, mats grazed bare, beach, hypoxic pit, nucleation.
- 2026-12-03 — Earth-sized geology, generator revision 11 (deep: 12; [terrain systems](docs/terrain-systems.md)):
  hills no longer sample one noise at a blended wavelength (on Earth-sized planets that stretched them ~30-fold into
  parallel streaks and aligned islands); the abyssal-hill fabric works on spherical worlds (it was a constant offset
  per plate, applied on shelves and lowlands) and stays on the deep ocean floor, kilometres wide on Earth; regional
  relief fills 1–270 km on large planets (fractal coastlines, undulating lowlands); hills flatten near sea level and
  the shoreface steepens the coast (no land/water mazes over shallow shelves); beaches are at most ~40 blocks wide and
  barren lowlands get patchy sand sheets over gravel. Revisions 0–10 unchanged (checksums). `tools/preview/diag/EarthGeo` and
  `EarthChecksum` work at any planet width and period.
- 2026-12-03 — Water chemistry (`docs/water-chemistry.md`): a sparse, saved field of 4-block water cells with
  dissolved oxygen (saturation from temperature and salinity, Weiss 1970), suspended food (plankton growing in the
  light, dying into DOM, sinking as marine snow onto the floor) and dissolved organic matter (respired by bacteria,
  feeding plankton blooms, taken up by plants, which then spread; replaces the in-memory nutrient pool in water).
  Mixing (fast in the wind-mixed surface layer, slow below), advection by the current, re-aeration at the surface from
  the wind; producers (seaweeds, kelp, seagrass, moss, floating mats, living stromatolites and algal mats, a little
  dark oxygen from nodules) and consumers (rotting and mouldy detritus, sponges, ochre mats); stagnant deep water goes
  hypoxic, lit beds supersaturate. Cells sleep when settled; capped. API for organisms on `Habitat` (oxygen, breathe,
  suspended, filter, dissolved, absorb, release) and for blocks (`WaterChemistry.produce`, `production`,
  `blockProduction`); the heat probe shows it, `/serilis water` reports it. About 0.35 ms a tick for a fully
  materialised 160-block sea.
- 2026-12-03 — Bodies for early animals (`docs/organisms.md`; genome format -10, older genomes load unchanged):
  hydrostatic muscles (parts lengthen and thin or shorten and thicken at constant volume; a peristaltic wave crawls a
  worm along the floor, thick segments gripping); tissue per part: water content (jelly: cheap, nearly neutral, weak
  muscles, elastic recoil) and mineral skeletons inside or outside, joined or free (costly, heavy, armour as a hook for
  predation; tall and slender parts stand in currents where soft ones bend over; articulated bones stiffen joints and
  stop them past their range); repeated units (1-128 per part, drawn as units, glide rows, added as the organism grows);
  glide symmetry and radial counts up to 8; parts that start from nothing; the body graph's caps raised (12 nodes, 16
  connections); cilia limited by size (muscles the better deal for big bodies), cold water, currents and rough floors
  (`Habitat.temperature` from the climate); per-part surface, volume and floor contact exposed. Presets showing the
  range: frond, dickinsonia, tribrachidium, cloudina, namacalathus, medusa, crawler. Audit fixes: currents follow coasts
  instead of running into land (why organisms hugged coasts and corners) and vertical drift fades at the surface and
  floor; a bounce turns a heading back only if it points into the face; floaters rest at the surface instead of bobbing
  out and drying; the simplified model no longer learns contacts as swimming; a muscle's strength gene now strengthens
  it (it only cost energy); touch is sensed over a part's box; long parts can't sink through a block between their
  sample points.
- 2026-12-03 — Debug map (M) fixed and faster: mouse controls work again (26.3 numbers the left button 1, not 0), zoom
  stays around the cursor, arrows/WASD pan, +/- zoom, teleports wrap round the planet and stay on the map, zoom reaches
  the whole planet. Coastal land in the far zooms no longer drowns (Earth-sized worlds were flat blue). Tiles come from
  a bounded worker pool, nearest first, quick drafts before full tiles, coarser/finer tiles as placeholders, off-screen
  work cancelled; full tiles go to a disk cache (`serilis/mapcache`, keyed by every terrain setting, LRU-bounded,
  `map.diskCache*` client settings). See [terrain systems](docs/terrain-systems.md#debug-map).
- 2026-12-03 — World preview about ten times faster per pixel (58-64 ms to 5-6 ms at every planet size): it samples
  the surface rules without the underground (caves, aquifers, bodies a pixel can't show); terrains of the last three
  previews are kept, so cancelling the size screen or cycling the period back doesn't route rivers again; routing
  starts at once and the legend says "Routing rivers..."; workers default to half the processor's threads.
- 2026-12-03 — Geological periods replace the `biosphere` setting: Cenozoic (modern, default), Early Ediacaran (barren
  but mat-covered land and shallow seas, multicellular life may arise, 2.5 °C colder), Tonian (the old barren). Old
  worlds unchanged (checksums). See [life](docs/life.md#periods).
- 2026-11-30 — A real sky on Serilis planets (`docs/sky.md`): the sun on a Keplerian orbit with an axial tilt
  (seasons, polar day and night), the moon on its orbit with its main perturbations, parallax and node regression
  (phases lit from the sun's real direction, each world's moon drawn from its seed), solar and lunar eclipses,
  distances and sizes scaled with the planet, about 140 real bright stars and 6,000 generated fainter ones crowding to
  the galactic plane, the Milky Way with its dust lanes, the Magellanic Clouds, Andromeda and the bright nebulae, deep
  time (a nearer moon, precession, dissolving constellations); local time by longitude, and vanilla's sky colour and
  light following the real sun on the client.
- 2026-11-30 — Organisms can leave the water (they fall, dry out and die unless they get back); rendering: organisms
  write depth and are drawn far to near (no more water or translucent plants painted over them), distant terrain no
  longer shows surface cross-sections to a camera inside rock; magma held hot by the heat flowing out of it into the
  rock round it (no pinned melt); runtime: organisms (1000 blobs 1.54 → 0.74-0.98 ms/tick, worms 9.1 → 6.1) and the heat
  field (2.5 → 1.15 ms/tick on the test slab), profiled.
- 2026-11-30 — Heat: one conservative heat field for the temperature test and molten rock (no decay; exchange with
  the climate's air and water, geothermal rock, lava, magma and fed melt by both materials' conductivities;
  sub-stepped when it would be unstable; tested for conservation across sleep and wake and for stability against
  strong sources); a heat probe; molten rock cooling by its surroundings, with latent heat, freezing by composition
  and cooling rate into obsidian, glassy or pillow basalt, fine-grained volcanic or coarse-grained plutonic rock.
- 2026-11-30 — Organisms: damage and repair instead of an age limit (disposable soma: per part, muscle, organ and
  gene network; repair genetic and network-controlled; vital failures kill; network drift as the end of a life;
  growth dilutes damage); `damage`, `fat` sensors and a `repair` output (age links migrated to size or damage, counted
  and reported); organs as genes occupying their parts' volume and taking room from muscles (stomach chambers in a
  connected tract, an intestine needed for a through-gut, hearts pumping nutrients; diffusion over a short distance
  otherwise); external digestion losing to the water; founders checked viable (survival report before and after).
  An abstract population model for regions beyond the detailed areas (species as representative genomes with
  variants, fitness from traits, food budgets, predation, statistical mutation and speciation, migration on currents,
  marine snow; handoff both ways), calibrated against detailed runs (report with mismatches flagged), and the
  observation station block (keeps the detailed simulation running in a radius, chunk tickets, per-station cost).
- 2026-11-30 — Organisms: digestive openings (blind gut with batch feeding, or mouth and anus; positions genetic),
  the stomach as a body part (size, peristalsis, eversion: external digestion, drawn and exposed), autotomy and
  genetic regrowth, cancer (burden from cell divisions and mutation rate; tumour suppression and immunity with
  upkeep and autoimmune risk; a network input), enzyme upkeep for broad diets.
- 2026-11-29 — Organisms against stagnation: food trade-offs (five foods, digestion specialised by diet traits,
  eating the best food in reach), pre-neural predation (engulfing smaller organisms on contact: a prey sensor and an
  engulf output), buoyancy regulation (so surface food is reachable again), a mutation-rate floor (1%), bounces that
  don't line organisms up on block faces. Fixes: detritus stuck in mid-air or see-through, the wind push after a
  pause, corpses drifting through walls. Temperature test blocks (sparse, cached heat diffusion).
- 2026-11-29 — Organisms: switch genes (sex and any number of morph switches: drawn at the start of life from
  evolvable ranges and thresholds, biased by the gene network, read as network inputs; they arise, duplicate and
  are lost); growing body parts costs energy, resorbing them is slower, returns a fifth and weakens the part (its
  condition).
- 2026-11-29 — Organisms: every part of a jointed body collides with blocks (impulses through the whole body,
  friction, no free motion, pushed out of blocks), body state saved exactly, sex and morph switches (drawn at birth
  from genetic ranges and thresholds, read by the gene network), body parts whose size develops from the network,
  and an inspector overlay (key I, cheats).
- 2026-11-29 — Organisms, sex and organs: broadcast spawning beside splitting (genetic sex, gamete traits,
  network-controlled timing and sex), gametes drifting with the currents, NEAT-style recombination with innovation
  IDs for network and body genes, compatibility distance and species counts; a stomach (capacity, digestion, gut
  sensor), fat stored per part (buoyancy, posture, mass, drag, muscle load) and waste feeding the plants' nutrients.
  See [organisms](docs/organisms.md#reproduction).
- 2026-11-29 — Organisms, jointed bodies: Sims-style body genomes (recursive graphs with repeats, mirror and radial
  symmetry, thin parts), muscles as springs with controllable rest angles costing energy, drag per face (quadratic,
  so asymmetric strokes give thrust), currents on every part, full physics near players and a simplified single-body
  model elsewhere. Pre-neural muscle control only: slow, local, conducted joint by joint. See
  [organisms](docs/organisms.md#bodies-and-muscles).
- 2026-11-29 — Organisms, second pass: population control by crowding (deaths, not caps) with the hard cap as a
  fallback or manual choice, all settable by command. Detritus is poor food, rots (feeding nearby plants), grows mould
  (simple fungi, in barren worlds too), falls and stacks, and settles only under water, spreading down
  slopes. Muted, translucent, diet-tinted colours with the vivid lineage view on a key. See [organisms](docs/organisms.md).
- 2026-11-29 — Organisms: tiny blobs with gene regulatory networks (capped, user-configurable), feeding on organic
  blocks, splitting to reproduce, dying into piling detritus. No vanilla entities: one flat-array population per
  dimension, compact snapshots, one instanced draw call. 1000 organisms cost ~0.4 ms/tick in a real world. Simple
  currents. See [organisms](docs/organisms.md).
- 2026-11-29 — Generator revision 9 (deep: 10): sea lettuce, kelp, red seaweed, seagrass, sea sponges, moss (damp land
  and cold fresh water), floating sargassum, blooms and red tides, and microbial crusts, each spreading extremely slowly
  where its conditions hold and dying where they don't. New `biosphere` setting: barren worlds (no plants, animals or
  fungi beyond simple moulds; no soil, coal, shell limestone, chalk or siliceous ooze; microbes and algae only). See [life](docs/life.md).
- 2026-11-29 — Generator revision 7 (deep: 8): glacial erratics and granite tors with stacked and balancing boulders;
  kimberlite pipes, pegmatite dikes, skarn and massive sulfide lenses with gossans and float rocks; polymetallic nodule
  fields; living stromatolites in hypersaline lagoons and saline crater lakes, sub-fossil ones on crater shores, and
  ancient domes, columns, cones and branching heads in old dolomite platforms. Findable with `/serilis find`; see
  [surface geology](docs/surface-geology.md). Revisions 1–2 checksum-identical; 121 unit tests, 15 GameTests.
- 2026-11-23 — Generator revision 5 (deep: 6): volcanism and underground features. Molten rock as Serilis's own
  fluid (four compositions, heat steps driving colour, light, flow speed and freezing; quench in water; procedural
  textures), crystal mush, hydrothermal deposits and vents. Stratovolcanoes, shields, calderas with resurgent domes
  and crater lakes, cinder fields and ridge vent fields placed by plate setting; reservoirs, lobed chambers, sills,
  conduits and lava lakes shaped by the host rock's layers; fumaroles, hot springs, geysers, lake-floor vents and
  black smokers; aquifers filling permeable beds, with cenotes, springs and oases. No eruptions or events. Revisions
  1–2 checksum-identical; 114 unit tests, 13 GameTests. Not yet seen in game; see [volcanism](docs/volcanism.md).
- 2026-11-23 — Consolidation and generator revision 3: structural mountain belts (crest spines, fold-and-thrust belts
  with folded strata, foreland basins, rift fault blocks) and headwater streams in every river-free routing cell, for
  new Terran (revision 3) and deep (revision 4) worlds; revisions 0–2 checksum-identical to before. Pinned reference
  scenes and comparison tool, column stage breakdown (`explain`, probe "Built by"), `perfTest` cost baseline and
  revision checksum tool. Cubic-chunk work frozen behind its flags. 107 unit tests and 13 GameTests pass; in-game
  appearance of the new revision is still pending (see Pending validation).
- 2026-10-28 — Bounded cube residency/streaming and height-format pass: opt-in decoded-cube eviction, deferred
  mixed-cube generation and reads, versioned immutable/procedural saves, inline uniform sections, per-player vertical
  block streaming, int section-Y persistence and widened LoD heights. Added a separate deeper experimental preset
  at Y −2032..2031 and revision-2 lower-basement domains, preserving normal Terran bounds and prior revisions.
  Unit/server fixtures and isolated fresh/reloaded client checks cover edits, skylight, negative/deep heights and
  wrapping. Native 3D tickets, unbounded coordinate/light migration and broader gameplay qualification remain open;
  see [cube-height-checks.md](docs/cube-height-checks.md). Preview tooling handles fixture warnings automatically.

- 2026-10-28 — Engine/scale pass: entering-slab client section rotation, configurable vertical simulation,
  experimental opt-in 3D cube disk records, LoD work/byte budgets and telemetry, coverage-first scheduling,
  per-section masking, clean water handover and wrapped sampling. Fixed seam entity-load checks that stalled reload.
  Added a bit-preserving noise optimization, bounded huge-world spawn search, generator revisions, circumference-only
  world-size selection, broader mountain/massif scales and 18 Terran loading messages. Native cube loading/networking,
  unbounded lighting and remaining visual/performance qualification stay open above. Build, 88 unit tests, eight
  server GameTests and the bounded cube-world client reload/travel fixture passed; see the engine checks.
- 2026-10-25 — Terrain realism implementation pass: sparse generation-time glacial valley systems with cirque heads,
  hanging branches and lateral moraine till; continuous valley joins and open trunk outlets; rock-sensitive weathering,
  broad worn interior ridges and broad-structure terracing; physical-angle gully snow and blended landform sampling.
  World-size controls persist width/aspect/projection through the generator codec, with experimental-size warnings;
  planet/province geometry scales while height, strata thicknesses and local detail stay fixed. Large river reaches
  have bounded lazy refinement windows with shared outlets. Reference/scale/cost tools and pinned previews support
  [separate pending validation](#pending-validation); local tributary-basin routing remains a genuine extension.
- 2026-10-25 — First bounded realism pass: seeded asymmetric oxbows, lobed plugs/stocks and erodibility-sensitive
  soft river mouths; compact province deposition/burial/mineralization descriptors, patchy copper fracture bands,
  older chert/iron packages, tapering/split peat horizons with anthracite/graphite rank, and finite basement complexes
  including amphibolite. Soluble caves now vary with regional recharge/development, have narrower ordinary passages,
  deeper envelopes and rare thick-host large-passage candidates. These are qualitative rules; full event histories,
  groundwater, entrances and connected giant systems remain above. Build, 51 unit tests, five GameTests and 4,229
  asset references checked; previews use fixed seeds/coordinates and sequential monitored runs below the RAM budget.
- 2026-10-25 — Preview artifact fixes: erosion fades where opposing broad slopes make its direction unreliable;
  the pinned crest's 16-block prominence fell from 66 to 21 blocks without removing the mountain. Surface cover uses
  smooth landform slopes and seeded beach/scree/soil transition bands instead of quantized slope strips. Geological
  candidate searches cover their full influence radius, and dipping contacts/faults curve deeper as migration saturates
  instead of ending at an arbitrary depth and leaving vertical walls. Same-coordinate before/after previews accompany
  focused regressions; distinct bedrock formations still meet at geological contacts.
- 2026-10-24 — River courses at player scale: seeded Hermite reaches traced into short chords, shared main-stem
  tangents, stronger low-gradient bends and abandoned oxbow pools beside selected cutoffs; routing remains regional.
- 2026-10-24 — Lake polish: bounded sub-grid ponds at candidate minima, lake-level river nodes/outlets, dry closed-basin
  playas with evaporite crusts. Existing lake ice and terrain-aware shores retained; refinement limits are listed above.
- 2026-10-24 — More surface features: hydrology distinguishes lake mud from river gravel; landform curvature supplies
  cliff-foot scree/boulders and sheltered sediment pockets. Beaches, parent-rock/climate soils and bare cliffs already existed.
- 2026-10-24 — Geology polish: finite sloping pluton lenses and baked roofs/floors, low-angle collision thrusts,
  porphyry copper above arc intrusions, shield banded iron, coal/copper/iron mining products and soluble-host 3D caves.
- 2026-10-24 — Continent shapes, round two: seeded anisotropy, continuous crust-controlled coastal detail, shared
  rift-margin embayments and accreted subduction-margin relief. These are generation-time shape rules.
- 2026-10-24 — Game-test scene bounds: a generated 10³ empty template contains the 9×9 falling-block fixtures,
  preventing neighbouring test scenes from overlapping outside vanilla's 1³ template.
- 2026-10-24 — Initial shared landform derivatives and terrain-shaped snow retention: cold mountain chutes retain
  snow, exposed steep ribs shed it, and gentle polar ground retains snow/firn/packed-ice caps. Preview and distant
  material samples use coarse derivatives instead of assuming flat ground. That initial snow step preserved heights and hydrology;
  visual tuning and performance qualification remain above.
- 2026-10-23 — Ported to Minecraft 26.3 / NeoForge 26.3.0.95.
- 2026-10-23 — Plate-tectonic terrain: plates with multiple sites, microplates, continuous boundary profiles
  (collision ranges, subduction trenches and coastal ranges, island arcs, rifts, ridges), hotspot islands.
- 2026-10-23 — World shape: flat / equirectangular / mercator projections, terrain generated on the sphere.
- 2026-10-23 — World creation preview (Customize button) with terrain, temperature, humidity and wind views.
- 2026-10-23 — Tall worlds (y −1024..2031), section-based generation, single-value storage for uniform sections,
  configurable vertical view distance.
- 2026-10-23 — Climate model (temperature, humidity with latitude belts and rain shadows, wind) and the Wind status effect.
- 2026-10-23 — Natural mob spawning disabled by default (config).
- 2026-10-23 — Erosion filter (branching gullies, after runevision) and globally routed rivers with carved valleys.
- 2026-10-23 — Fixed terrain seams: third-plate boundary jumps (plate views blended across edges) and the hard
  boundary cut-off (profiles now taper out).
- 2026-10-23 — Hydrology: ocean = large connected low ground; inland basins can lie below sea level dry; lakes fill
  depressions to their spill height (above sea level) or, by water balance in dry climates, stay closed and lower;
  shallow basins are breached; paleo-lake plains and outburst flood channels at high latitudes.
- 2026-10-23 — Natural plate boundaries (along-strike variation, trench outer rise, collision plateaus, ridge axial
  valleys), warped mountain massifs, sea floor (abyssal hills aligned with spreading, seamount provinces, submarine
  canyons), land character (plains, hills, uplands, terraced plateaus).
- 2026-10-23 — Playtest fixes: Terran first in the world type list and selected by default; Customize crash (hovering
  unrendered preview rows); spawn on temperate continental land; terrain generated on the parallel worker pool
  instead of the single worldgen thread (~110 chunks/s on a dedicated server); client section storage is a vertical
  ring buffer (travel stalls >300 ms: 15 → 4 of 30 hops, 80% more frames at render distance 32).
- 2026-10-23 — Surface features at generation time (per-chunk valid-feature list): snow, sea-floor gravel, sea and
  lake ice thickening with cold into firn over packed ice; new Firn block.
- 2026-10-23 — Playtest fixes: no thin walls (erosion flow direction from a smooth 64-block gradient lattice, smooth
  gully wall sign, offset smoothing, rounded ridges), no water walls or floating rivers (rivers kept in the ground,
  cone-shaped banks, capped levees, two-sided shores on curved warped shorelines, per-column water containment),
  player-scale detail noise scaled by slope.
- 2026-10-23 — Procedural textures at build time (`src/assetgen`): every rock, gravel, loose-rock sprite, soil and sand
  is drawn from its petrology (fabric, minerals, grain, layering) into 4 seamlessly mixing variants with shared
  palettes; layered rocks get top textures. Blockstates, models, item definitions, loot, lang and tags are generated
  too; hand-made files always win.
- 2026-10-23 — 23 rock types (stone, gravel and loose rock each) and 6 new sand colours registered.
- 2026-10-23 — Geology (`Geology`, `Strata`): province rock sequences over basements and shields; folded,
  metamorphosed, uplifted ranges with plutons and foreland basins; volcanic arcs with necks, hotspot flood basalts,
  rift fills; oceanic crust (ooze over pillow basalt over gabbro), ridges and accretionary wedges; faults, dike swarms,
  sills, coal seams, salt layers and domes, contact aureoles.
- 2026-10-23 — Ground from the rock below and the climate: soils by parent rock and climate (red clay, peat,
  permafrost, alluvium), scree, beaches and deserts of the local rock's sand colour, graded sea, lake and river beds,
  loose rocks.
- 2026-10-23 — Performance: all mod blocks are in the vanilla motion-blocking tags (26.x heightmaps only count tagged
  blocks, so every heightmap scan went through the terrain to y −1024 and heightmaps were wrong); the generator fills
  the final heightmaps itself and vanilla's rescan is skipped (`HeightmapMixin`), ~45% of chunk-generation CPU before;
  random-tick walk skipped for chunks with nothing to tick (`ServerLevelMixin`, ~10% of tick time with many loaded
  chunks): 2,048 force-loaded chunks tick in 6.4 ms. Steady generation ~95 → ~135 chunks/s.
- 2026-10-23 — Continents decoupled from plates: each plate carries a continent over part of its area (oceanic plates
  none or a fragment) from its own noise field, so plates hold both ocean and land, with passive shelf margins inside
  plates and active margins at their edges; boundary profiles blend by the crust each side brings to the edge.
- 2026-10-23 — Soil and rock contacts wind instead of meeting at sharp angles (province contacts warped and frayed;
  ground humidity interpolated smoothly from a warped position); paleo-lake plains no longer step along the 128-block
  hydrology grid.
- 2026-10-23 — Loose blocks: soil, sand and gravel fall and slide off over-steep slopes, with per-material cohesion
  (clays hold steep banks until disturbed, sand runs to 45°); boulders for every rock, placed on scree and slopes;
  gravel textures redrawn as packed contrasting pebbles; switchgrass loot table.
- 2026-10-23 — Preview screen redesign (side panel with views, legend of the most common surfaces, hover details,
  typed seeds, progress bar), map colours from the textures (`preview_colours.json`); terran world type description
  and loading-screen messages; vanilla's dev-only "TW" button hidden unless enabled in the client config.
- 2026-10-23 — East–west wrapping on planet maps: one canonical copy of every chunk, block and entity on the
  server; each client lives in its own continuous frame, so crossing the seam reloads nothing on the client. Chunk
  tickets, tracking, sending order, entity tracking, generation neighbourhoods, block access, scheduled ticks and reach
  checks are periodic; entities that cross are moved by one width; the server maps client positions and teleports
  through each player's frame offset, and clients place everything at its nearest copy. The terrain itself was made
  periodic (unclamped longitude, erosion/seamount/plug/dike grids that tile the planet, province grid with margins):
  the seam differs no more than any other line of columns.
- 2026-10-23 — Memory and saving in tall worlds: palette containers share one unused threading detector (6.2 million
  detectors were ~1 GB of a 3 GB server heap); single-block sections are packed for saving without unpacking 4,096
  entries (~3 MB of garbage per chunk save); full saves keep at most 384 chunk writes in flight (shutdown used to copy
  every loaded chunk at once and run out of memory); region files no longer force each write to disk when "Sync
  Chunk Writes" is on (the Windows default; config `batchedChunkSync`, files still forced on flush and close).
- 2026-10-23 — Cobblestone for every rock (stone drops it unless mined with silk touch; it smelts back to stone and
  counts as stone tool and crafting material): dark rocks use vanilla's cobblestone tinted with the rock's colour,
  lighter rocks get their own generated cobble texture.
- 2026-10-23 — Debug tab: atmosphere probe block (temperature, humidity, dew point, pressure, air density, wind, light),
  working temperature and wind probes, and the handheld geology probe (cross-section ahead, rock map, ground map,
  plate map, block info with the generated layers below).
- 2026-10-23 — Stability pass: unit tests for the world generation (same seed same terrain, chunk vs column vs section
  agreement, uniform sections, solid ground and water, seam continuity, strata vs a naive column, wrap maths) and game
  tests (drops of every rock block, cobblestone recipes, loose-block collapse); CI fixed for Java 21/25 and runs both;
  `mavenLocal()` removed; bluestem, grama, fescue and prairie grass now have placeholder art, items and loot;
  `raw_chalcocite.png` renamed to lowercase.
- 2026-10-23 — Seam follow-ups: block and sky light spread across the seam; entity distances (targeting, selectors,
  sorting), pushing, entity area queries (item pickup, hoppers, AI sensing), melee reach and path targets use the
  nearest copy. Soils, boards, plank recipes, flat log items and leaf loot moved into `AssetGen` (134 hand-written files
  removed, built output identical apart from the fixes: the jungle log item showed the oak sprite; board recipes
  share one recipe-book group).
- 2026-10-24 — Rocks: loose rocks, flint rocks, boulders and pebbles fall when undermined and can be waterlogged.
  Geology: contacts between provinces and fault planes are inclined instead of vertical (provinces stack by rank, so
  formations dip under their neighbours and crop out beyond; reverse faults where plates converge, normal in rifts).
- 2026-10-24 — Distant terrain (LoD): tiles built on background threads from the terrain functions (no chunks needed;
  `lodColumnAt` is ~8x cheaper than an exact column) and from chunks the player has seen (overhangs, trees, builds);
  blocks up close (textured, greedy-merged, pinhole-free), smooth simplified polygons far off (quadtree merging,
  crack-free fans, skirts), dithered hand-over between the two; water clear like the game's near by and opaque far
  off; drawn into the game's depth buffer with a mask over the game's own chunks, fog and far plane pushed out;
  lightmap lighting; wraps east-west; settings in Video Settings and a debug line (F3).
- 2026-10-24 — Small fixes: vanilla clouds removed from the Terran dimension (cloud colour alpha 0, until the cloud
  mechanic exists); stronger humidity colour ramp in the world preview, over neutral water; empty
  `ItemEventHandler.onBlockClicked` handler removed.
- 2026-10-30 — Corrected the visibility octree's world-height input for the vertical section ring, with deeper/ordinary
  Terran turn/height/seam captures. Creation previews reuse a coarse pass, refine linearly and retain configurable
  bounded climate/cave working sets; 512-pixel sampling is about 23% faster with identical final data in the pinned
  comparison. 98 unit tests and actual creation-screen checks passed. Build and client runs can be separated to
  reduce peak memory. Coarse distant-water joins and broader hardware/cube-option qualification remain open; see
  [visibility/preview checks](docs/terrain-visibility-preview-checks.md).
