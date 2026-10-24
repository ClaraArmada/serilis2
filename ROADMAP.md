# Serilis roadmap

A living list of ideas, planned work, and things to fix. Add to it as you go; move items to **Done** with a date
when they land. Rome wasn't built in a day.

Legend: 🟢 small · 🟡 medium · 🔴 large / research

---

## World generation

### Terrain
- 🟡 **Rivers for unbounded worlds.** Rivers are routed once over bounded maps; unbounded flat worlds have none yet
  (would need tiled routing with consistent tile borders).
- 🟡 **River courses at player scale.** River centrelines are still the 128-block routing grid's polyline with mild
  noise meanders; trace real meander bends (and oxbows) instead, so rivers don't run in long straight reaches.
- 🟢 **Sub-grid shorelines.** Ocean and lake edges come from the 128-block grid (warped, with ramped shores); low
  ground just outside an ocean cell is lifted to a beach, which occasionally leaves a flat sea-level apron.
- 🟢 **River tuning:** deltas and braided channels at mouths, waterfalls where rivers drop steeply, tributary junction
  shapes, rivers widening into lakes where they cross filled depressions (currently deep flat pools).
- 🟡 **Erosion filter polish.** It's an independent implementation from runevision's published description: tune it
  against the original Shadertoy, add the ridge map (for drainage streaks/vegetation), per-octave rounding, and the
  "smaller noise modulated by erosion" layering. Steepest eroded slopes reach ~29 blocks per block in ×4 terrain.
- 🔴 **Physically based analytical erosion** (Eurographics 2024) for the very largest mountain shapes.
- 🟡 **Lake polish.** Lakes are worked out on a 128-block grid: shorelines follow the real terrain, but tiny lakes
  are missed and outlets can show small water steps. Salt flats / playas for dry basins; lake ice already freezes.
- 🟡 **More surface features** in `SurfaceFeatures.ALL`: sand beaches, clay and silt in lakes and river beds,
  bare rock on steep slopes, the existing soil blocks chosen by climate, scree below cliffs.
- 🟢 **Ice over time.** Ice thickness follows temperature only; let it grow and shrink with seasons once those exist.
- 🟢 **Firn texture** is a placeholder.
- 🟢 **Fracture zones** across mid-ocean ridges (transform offsets), and trench segmentation by transform faults.
- 🟡 **Geology polish.** Plutons are vertical-sided columns (a 2D field); give them sloping walls and roofs. Faults
  are vertical; add dipping thrust faults in ranges. Ore bodies (porphyry copper over arc plutons, banded iron in
  shields, coal mining) and caves that follow soluble limestone/salt.
- 🟡 **Caves / carvers** in a section-friendly form (3D noise evaluated per 16³ section).
- 🟡 **Continent shapes, round two.** Continents are now each plate's own warped noise field (pulled to the plate's
  centre and leading side), so they no longer fill their plates; coastlines still come from 448-block region cells.
  Ideas: elongated / anisotropic continents, rifted margins that mirror across young oceans, terranes accreted onto
  active margins.
- 🟢 **Minimum land fraction.** Some seeds come out ~7% land; optionally reroll plate types until land is in range.
- 🟢 **Plate count scaling with world size.** Plate/region spacing are fixed in blocks; tiny worlds get few plates and
  huge worlds a great many.
- 🟡 **Biomes from the climate model.** Temperature + humidity (+ altitude) → biome, replacing the vanilla multi-noise
  biome source, whose climate doesn't match the terrain.

### Climate
- 🟡 **Dynamic wind.** Wind is static per 128-block cell; add slow variation over time (gusts, weather fronts).
- 🟡 **Seasons.** Shift the circulation bands and temperatures with the time of year.
- 🟢 **Wind affects more than players** — items, particles, projectiles, boats, flying mobs.
- 🟡 **Ocean currents** for better coastal temperatures (warm western boundary currents, cold upwelling).
- 🟢 **Better humidity transport.** The upwind trace is a fixed 7 km; scale it with wind speed and continent size.
- 🟢 **Rivers into the climate:** evaporation from rivers/lakes, wetter river valleys.
- 🟢 **Wind push tuning** — strength, ground factor, sheltering (currently "can see the sky").

### World shape
- 🟡 **World-shape controls in the preview screen** (projection, width, aspect ratio) with live re-render.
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

### Toward real cubic chunks
The terrain is generated per 16³ section (`TerrainSections`) and nothing assumes a world height, so real cubic storage
should mostly mean replacing what sits underneath.
- 🔴 **Cube-based storage, loading, saving and networking** (the actual Cubic Chunks part).
- 🔴 **Lighting for unbounded height.**
- 🟡 **Client light engine in tall columns.** After the section ring buffer, the largest remaining client cost while
  travelling is vanilla's per-section light status bookkeeping (`LayerLightSectionStorage.updateSectionStatus`).
- 🟢 **First-load stalls.** Opening a world at render distance 32 still stalls for up to ~1 s while the integrated
  server loads/generates the initial ~4,000 chunks.
- 🟢 **First-area generation warm-up.** The first 256 chunks after start take ~20 s, later ones ~2 s: profile the
  first minute (JIT, hydrology, caches).
- 🟢 **Landslide tuning.** Loose blocks (`LooseBlock`) slide off drops of 3+ and, when disturbed, off drops of 2
  with a chance of 1 − cohesion. Worth playtesting: cascade sizes on scree, whether walking should disturb, rain or
  water saturation lowering cohesion, and sliding into water.
- 🟡 **Vertical simulation distance** — don't tick entities/blocks far above or below players.

### Distant terrain (level of detail)
See `client/lod` and `common/world/lod`.
- 🔴 **Water in the block/polygon hand-over band** shows a dotted pattern and darker patches: the dither that hands
  the last blocky level over to the smooth tiles also runs on translucent water, and where both tiles' water is
  drawn the blending doubles up. Fix: don't dither water; cut it over cleanly at the hand-over distance (block tile's
  water nearer, the smooth tile's beyond: both are flat at the same level, so a clean cut doesn't show).
- 🟡 **Bring back geomorphing as an option** for the block/polygon hand-over (tried 2026-10-24, replaced by the
  dither): the last blocky level slides into the smooth surface with distance, blocks melting into slopes. Liked for
  its look. It needs a fourth int per vertex (the vertex's height and shade on the smooth surface, from the smooth
  mesher's corner tables), unmerged faces on that level (merged faces' T-junctions open into cracks while morphing),
  and the instance's hand-over distance. The pinhole fix must keep walls from rising (that caused slivers then).
  Could be a setting (dither / morph), or combined: morph first, dither the last stretch.
- 🟡 **Measure it in play**: frame time and GPU memory at large ranges, travelling fast, and the build backlog on slow
  machines (tested so far only at the default 256 chunks on the development machine).
- 🟡 **Vegetation where nobody has been**: forests show only in chunks you have seen; elsewhere trees could come from the
  climate (canopy colour and height over forested cells).
- 🟡 **Remember seen chunks on disk** (now in memory only, capped), and let servers stream LoD data for terrain the
  client hasn't seen (players' builds far away).
- 🟢 **Blue shift with distance** (aerial perspective): very distant terrain takes on the sky's colour more than the
  game's flat fog does. Subtle; for very long ranges.
- 🟢 **Faster far tiles**: sampling the surface material costs ~250 µs per sample at coarse spacing (the generator's
  4-block caches don't help there); a direct path through geology and climate would make far tiles several times
  cheaper.
- 🟢 **GPU-side culling and a per-section mask**: tiles are culled on the CPU; the mask that hides distant terrain under
  the game's own chunks works per chunk column (with a vertical view distance, mountains above the drawn sections
  are hidden too).
- 🟢 **Vulkan backend and shader packs**: written against the game's renderer abstraction, tested on OpenGL only; shader
  packs will need to opt in.

### Profiling
- 🟢 Measure GPU frame time (needs a run without the external 60 fps cap).
- 🟢 Measure real memory saved by single-value sections (estimated ~126 KB per loaded column in tall worlds).

---

## Gameplay

- 🟢 **Natural mob spawning is off** (config `naturalMobSpawning`). Design custom spawning that fits the world.
- Wattle and daub (sketched in `ItemEventHandler.onBlockClicked`).
- Gravity and chemical debug blocks are placeholders (the systems don't exist yet).
- 🟢 **Geology probe ideas:** a 3D/rotatable cross-section, ore readings once ores exist, vertical exaggeration for
  flat country, saving readings as map items.

---

## Future work (planned core mechanics)

The goal of this stage is core mechanics that later systems (climate, clouds, weather, wildlife...) will build on;
those come later as their own mechanics. Rough order: the terrain and geology work first, the water work next,
super events last (the hardest, and the base for climate change, explosions and weapons, and players reshaping the
world). Reference images are listed by their local path; their content is described here so the notes stand alone.

### Terrain realism
- 🟡 **Iterate against real places.** Compare generated terrain with photographs and maps of real mountains, polar ice
  features and other landforms, and close the gaps. Focus first on cliffs and coastal cliffs, hills, old (worn-down)
  mountains, flatlands and beaches.
- 🟡 **Snow in mountain gullies** (`Screenshot 2026-10-24 054936.png`): on steep rock faces, snow lies in branching
  couloirs and chutes that run down the slope, white streaks in the gullies between dark rock ribs, rather than as a
  uniform cap above a snow line.
- 🟢 **Humidity preview is too faint**: the humidity view of the world preview barely shows the differences; it needs a
  stronger, clearer colour ramp.
- 🟡 **Choose the world size**, up to the real Earth's size (circumference ~40,000 km), with a warning that sizes
  beyond those tested may misbehave. Continents, plates, provinces and similar features scale with the world; world
  height and block-scale features don't. *Look at Terra/BTE-style 1:1 Earth mods for what breaks at huge scales.*

### Geology
- 🟡 **Rock layers able to represent** what these cross-sections show (subsurface water and lava aside):
  `ytygtfryfgu.jpg`, `assessment3.gif`, `Geological-history_NO1720.png`, `uyguhiygtu.jpg`,
  `Steno-laws-stratigraphy.webp`, `hqdefault.jpg`, `gytfgutfrfruytg.jpg`, `efrtgrygerfeefrget.jpg`,
  `Cany-Geographic-Strata-With-Color.jpg`, `frgthyrtgrferegt.jpg`, `monumentxc.jpg`, `vbythhjgyugi.jpg`,
  `fvrgtrhbynjrhtegrv.jpg` (Downloads); `Thrust-faults-*.jpg`, `b6a23c5f8f31e1bb22a539160f1364a9.jpg`,
  `vhp_img6228.jpg` (E:\references); `D:\conjugate_faults.jpeg`. Missing today:
  - **Dikes and sills that cross faults and layers** at any angle, offset where a later fault cuts them (cross-cutting
    order: whichever is younger cuts the other).
  - **Unconformities**: tilted or folded older layers planed off flat and buried under younger flat layers (angular
    unconformity), erosion surfaces with relief, and nonconformities of sediment on eroded granite or gneiss.
  - **Tilted and folded sequences** at the surface: whole packages dipping 20-60°, anticline/syncline pairs, tight
    chevron folds, monoclines (layers bending down a single step, as at Colorado National Monument).
  - **Plutons and stocks** with irregular, bulbous tops cutting up through layers, with a baked contact halo (contact
    metamorphism) following their outline, and laccoliths doming the layers above them.
  - **Lateral facies changes**: layers that thin, pinch out or interfinger sideways (sandstone lenses in shale).
  - **Thin repeated beds**: many thin alternating layers (e.g. red/white banding) inside a formation, not just thick
    uniform units; and cliff-forming vs slope-forming layers (hard sandstone and limestone stand as cliffs and
    ledges, shale weathers to slopes: the stepped Grand Canyon profile).
  - **Thrust systems**: low-angle thrusts with ramps and flats, duplexes (stacked horses between a floor and roof
    thrust), imbricate fans, fault-propagation folds, back thrusts, older rock thrust over younger.
  - **Normal-fault systems**: horsts and grabens, half-grabens with rotated blocks above listric faults and a
    detachment, synthetic and antithetic faults.
  - **Metamorphic settings**: contact (around intrusions), burial (by depth) and regional (along plate collisions and
    subduction) metamorphism, with grade rising toward the heat source.
  - **Erosion of layered rock into landforms**: mesas, buttes, hoodoos, arches, karst towers in limestone, granite domes
    and tors, danxia red-bed cliffs (`Erosion-of-strata-leading-to-the-diversification-of-landforms-and-formation-of-floras-a.png`).
- 🟡 **Geological provinces like the real world's** (`tectonic-models.png`, `timing-and-location-of-continental-rifting...png`,
  `Tectonical_map_of_East_Africa.png`): cratons and shields in continental interiors, wrapped by orogenic belts;
  passive margins along rifted coasts; volcanic arcs and accretionary complexes along subduction margins; foredeep and
  back-arc basins; narrow and wide rifts (East Africa: branching rift arms with volcanoes along them, the Red Sea and
  Gulf of Aden opening into a triple junction); large magmatic provinces; ophiolites; rifts of different ages forming
  linked chains along future ocean basins.
- 🟢 **Geology correctness references** (`rock-strata-diagram-PXGW2J.jpg`, `sp2022-261f11.jpg`): the classic stratigraphic
  column (granite and gneiss at the base, then schists, thick Cambrian/Silurian slates and sandstones, Devonian red
  beds, Carboniferous limestones and coal measures, younger clays and chalk) and real geological maps (Idaho: a large
  batholith in the centre, volcanic plains following a hotspot track, older sediments folded in belts), to check
  proportions, order and map patterns.

### Rivers and coasts (plants, wildlife and volcanoes aside)
References: `image030.jpg`, `Yukon_Delta.jpg`, `Continentalmargin.jpg`, `cco7y9v8lz.jpg`, `ganges-river-delta.jpg`,
`small.png`, `Formation-Of-A-Waterfall.png`, `floodplain1-660x189.jpeg`, `43017_2021_249_Fig4_HTML.png`,
`river-courses-and-typical-features.png`, `image12.jpg`, `ocean_floor_diagram1.jpg`, `diagram-of-the-sea-floor-n.jpeg`,
`Main-features-of-the-ocean-floor...jpg`, `f-d_9e8debbc...jpg` (E:\temp6).
- 🟡 **River courses**: steep upper courses with rapids and waterfalls (a hard cap rock over soft rock, the soft rock
  undercut into an overhang above a plunge pool, the fall retreating upstream into a gorge); middle courses with
  confluences and meanders; lower courses across wide floodplains to deltas or estuaries.
- 🟡 **Meanders that behave like meanders**: fast flow and a deep pool and steep cut bank on the outside of each bend,
  point bars of sand and gravel on the inside (with older bar ridges behind them as the bend migrates), oxbow lakes
  where a bend is cut off, riffles between bends, the valley widened between bluff lines; scroll bars visible from
  above; levees and crevasse splays along the banks; floodplains that flood at high water.
- 🟡 **Deltas**: branching distributary channels (from a few to hundreds), with tidal-creek networks between them
  (Ganges/Sundarbans), sediment plumes into the sea, and the delta front built out onto the shelf (Yukon).
- 🟡 **Ocean floor**: continental shelf, shelf break, slope cut by submarine canyons that end in submarine fans on the
  rise, abyssal plains and abyssal hills, mid-ocean ridges, seamounts and flat-topped guyots, trenches with
  accretionary prisms, volcanic island arcs; and the sediment on it (coarse land-derived sediment on the shelf,
  turbidites down canyons, fine abyssal clay, siliceous ooze under cold productive water, calcareous ooze above the
  carbonate compensation depth on ridges, manganese nodules).

### Water
- 🟡 **Water physics**: water that flows and finds its level rather than vanilla's static sources, but cheap; the
  expensive simulation and visuals are kept for where the game detects large bodies of water. *Look at mods with
  finite or flowing water (Flowing Fluids, and others) for what's affordable at scale.*
- 🟡 **Waves**: a mix; large waves act as temporary "blocks" (so players, entities and builds interact with them
  properly), smaller ones visual. *Look at existing wave and ocean mods for the visual side.*
- 🟡 **Sea level mechanic**: changing the level of whole oceans; the big test for large bodies of water and large events.
  Once it works, tides and waves are easier.

### Super events
- 🔴 **Distant large-scale changes ("crater" as the debug event)**: test and optimise world-changing events: reload the
  affected chunks at low resolution, possibly encode the change so chunk generation takes it into account when the
  chunks are generated later, and show it at a distance only through the distant-terrain tiles. The precursor of the
  sea level mechanic. Do this last; it's the hardest, and needed later for climate change, explosions and weapons,
  and players reshaping the world.

### Plants
- 🟢 **Reusable plant, grass and fern models** in the style of Conquest Reforged: two overlapping cross models plus
  another set of planes, with different techniques for different plants, so several templates. *Study Conquest
  Reforged's models.*

### Debug and tooling
- 🟡 **Temperature test**: a debug block that makes heat, one that removes it, and one that changes colour with its
  temperature (a soft red-to-blue gradient) and passes heat to neighbouring blocks of the same type; all three
  interact. Nothing else reacts to temperature yet: the point is to test heat simulation and its optimisation
  (grouping, regions, GPU-based simulation). *Look at temperature mods (Tough As Nails, Cold Sweat, Thermoo) for
  their models.*
- 🟢 **Debug minimap** shown by a command. *Look at Xaero's and JourneyMap for cheap map rendering.*
- 🟢 **Remove vanilla clouds** (to be replaced by the future cloud mechanic).

---

## Known issues / tech debt

- 🟢 `ItemEventHandler.onBlockClicked` is an empty event handler.
- 🟢 **Remaining hand-written JSON** (~100 files): limestone (the reference rock whose loose-rock and boulder shapes
  every rock reuses), one-off plants and items (driftwood, firn, pebble, twig, switchgrass, flint), worldgen, tags,
  and vanilla overrides (stone/cobblestone loot, cobblestone slab, stick). These are one of a kind, so templating them
  in `AssetGen` gains little.
- 🟡 **More tests.** Unit tests cover terrain consistency, the seam, strata and wrap maths (`./gradlew test`); game tests
  cover rock drops, cobblestone recipes and loose blocks (`./gradlew runGameTestServer`). Still to add: knapping,
  wrapping on a real planet level (game tests run in a void world), the client mixins, and a perf regression check.
- 🟢 **Prairie grass art.** Bluestem, grama, fescue and prairie grass have generated placeholder sprites (`GrassArt`).

---

## Done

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
