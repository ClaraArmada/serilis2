# Volcanism, magma, aquifers and hydrothermal features (generator revision 5)

23 November 2026; reworked 29 November (one molten rock fluid, vents as places, plumbing at the volcano's scale, the
finder and the 3D view). Revision 5 had not been played yet, so it was changed in place rather than given a new number. This applies to generator revision 5 (deep preset: 6) and later; new Terran worlds now use revision 9, which adds [surface geology](surface-geology.md) and [life](life.md). Revisions 0–4 are
unchanged: revisions 1 and 2 checksum identically to the original commit (`RevisionChecksum`, seed 19, including the deep
basement), and every new path is gated on `TectonicTerrain.hasVolcanism()`. No eruptions, events or time evolution:
everything is a present-day state generated from the seed.

## Molten rock

A Serilis fluid separate from vanilla lava (`common/fluids`): **one** fluid, `serilis:molten_rock`, for every composition.
Each fluid and block state carries its `composition` and a `heat` step (0–3); nothing is registered per composition, so a
new composition only needs adding to `MagmaComposition` and its state-property mirror `MoltenComposition`. The bucket
(`serilis:molten_rock_bucket`) carries what it scooped as the `serilis:molten_rock` data component
(`{composition, heat}`), places exactly that, is named after it ("Bucket of Rhyolitic Molten Rock") with its temperature
in the tooltip, and is tinted by it. The creative tab offers one bucket per composition at full heat; a bucket without the
component holds hot basaltic melt. Temperature, density and viscosity of the fluid type follow the state (or the fluid
stack's component). Vanilla asks a fluid for its flow step, slope distance and drop-off without saying which state, so
those are read from the composition of the melt being ticked.

| Composition | Freezes into | Crystallises into | °C (solidus–liquidus) | Flow step (ticks) | Spread |
|---|---|---|---|---|---|
| basaltic | basalt | gabbro | 1000–1250 | 12 | runny: looks 4 blocks for a way down, loses 1 level per block |
| andesitic | andesite | diorite | 900–1150 | 30 | 2, 2 |
| dacitic | dacite | diorite | 820–1050 | 50 | 2, 2 |
| rhyolitic | rhyolite | granite | 700–950 | 80 | stiff: 1, 3 |

- **Colour and light** follow heat: an incandescence ramp (dull red ~650 °C to yellow-white ~1300 °C), dimmer as a
  crust covers more of a cooler or silica-rich melt; light 8–15. Textures are procedural (asset generator,
  `VolcanicArt`): animated grey crust plates with glowing cracks and upwellings, tinted in the world by heat, with
  more crust for silica-rich melt. The textures are one grey set shared by every composition (the tint carries the
  difference); the fog inside is the colour of the melt the camera is in.
- **Heat**: molten rock lives in the shared heat field (see `docs/organisms.md`, Temperature). It heats what it
  touches (blocks, water, air) and loses heat by its surroundings: in moments to water, over minutes to air, over
  hours to rock. Its heat step shows its temperature (four even steps from solidus to liquidus); melt from before the
  shared field, and melt after a reload, starts from its heat step's temperature. Flowing melt carries its feeder's
  exact temperature. Melt deep in a volcano's plumbing is held hot by the rock round it, which world generation's magma heats (the heat
  flowing out of it, falling off over a few blocks).
  Cooler melt advances more slowly; it ignites and burns entities, harder when hotter. Nothing displaces it from above.
- **Latent heat**: crystallising releases 300 degrees' worth of the melt's heat capacity between liquidus and solidus,
  so cooling melt lingers there (cooling about half as fast as above the liquidus).
- **What it freezes into** (below its solidus), by composition and its cooling rate as it froze (averaged):
  - quenched (0.5 °C a tick or faster: water, or a cold metal block against it): volcanic glass: obsidian from dacitic
    and rhyolitic melt; from basaltic and andesitic melt, glassy basalt (tachylite) in air, and in water what the
    contact makes of it (pillows, a glassy rind or hyaloclastite: [below](#molten-rock-meeting-water));
  - moderate: its fine-grained volcanic rock (stone from a source, rubble from thin flowing melt);
  - slow (under 0.02 °C a tick) and buried (no air or water against it): its coarse-grained plutonic rock (gabbro,
    diorite, granite).
- **Crystal mush** (`crystal_mush/<composition>`): mostly crystallised magma with glowing melt between the crystals;
  hot to stand on, drawn glowing but emitting no block light (reservoirs hold millions of these blocks, sealed in rock),
  breaks into its intrusive rock's gravel.

## Molten rock meeting water

3 December 2026. Runtime behaviour only (world generation and checksums untouched). `MeltWater` (the rules, pure),
`MeltWaterEffects` (server), `HotWaterFx` (client), `temperature/WaterHeating` (heating and boiling).

- **What quenched melt becomes** (the heat field decides that it was quenched; how it met the water decides what):
  - dacitic and rhyolitic melt: obsidian, in water or air;
  - basaltic or andesitic melt in air: glassy basalt (a glassy rind, tachylite);
  - **gentle entry under water** (a standing source, at least a block down: water over the melt's level beside or
    over it): basaltic melt makes **pillow basalt** (as on mid-ocean ridges and off Hawaii, where lava arrives slowly
    and the water's weight holds the steam film down); andesitic melt, too viscous to bud pillows, cracks into
    hyaloclastite;
  - gentle melt at the surface (water beside it, none over it): a glassy rind (glassy basalt);
  - **fast entry** (flowing, advancing melt, such as melt pouring down into a pool): **hyaloclastite**
    (`volcanic/hyaloclastite`), the glass shards and granules of quench fragmentation, as Hawaiian lava deltas are
    built of. It is loose: it slides and falls like gravel (fragments sink to the floor), black angular shards in a
    grey gritty matrix with flecks of palagonite;
  - **littoral explosions**: fast melt quenched in shallow water (2 blocks or less over the contact) bursts with a
    chance of 0.2 per block (basaltic; andesitic 0.1; silicic melt never flows fast enough here): steam, glowing
    spatter and a splash from the surface, a bang, and one to three hyaloclastite fragments thrown a few blocks that
    land as loose blocks (a littoral cone; nothing is destroyed). Deeper water suppresses it, as at real ocean entries
    (Mattox and Mangan 1997). At most 3 a second per dimension; off with `littoralExplosions = false`.
  - Each quench in water puffs steam at the surface (bubbles if deeper), crackles (the chilled glass breaking) and
    hisses if shallow, heard duller from under water.
- **Water heating and boiling** (see [temperature](temperature.md), Heat): water beside lava, molten rock, magma blocks
  and bared crystal mush is at the boil at the contact and warmer up a plume above it; within 4 blocks of the surface
  its top boils off at the rate film boiling delivers heat (a puddle on a magma block in about two random-tick
  intervals). Magma blocks now random-tick for this.
- **What you see and hear** (client, from the hot blocks' display ticks: only blocks near the player, at most 40
  effects a tick):
  - under water: streams of steam bubbles off the hot face, a shimmer of fine motes in the convecting water, a rolling
    boil now and then;
  - at the surface over a hot block (up to 4 blocks deep): steam rising off the water, more the shallower and hotter,
    and taller plumes, both drifting with the wind (the wind the server sends; still air otherwise);
  - molten rock or lava against water: hiss bursts of steam (bubbles under water), the crackle of quenching, glowing
    spatter and pops at a surface contact, and over a surface entry a low white haze drifting downwind (laze: at real
    ocean entries, steam laden with hydrochloric acid from boiled sea water).
  - Sounds (`lava.hiss`, `lava.boil`, `lava.quench`, `lava.pop`), synthesised by `assetgen/SoundGen` (`gradlew
    generateSounds`): a hiss is a turbulent steam jet (noise peaking a few kHz up, fluttering, with spits); a boil is
    many collapsing steam bubbles (van den Doel's model at Minnaert frequencies of 2-9 mm bubbles) in surges over a low
    rumble; a quench is a crackle of sharp ticks ringing stiff 2-8 kHz resonances, thinning as the rind cools; a pop is
    a low thump, a large bubble's ring and a hissing spray. Sounds from points under water are quieter (0.45) and
    lower (0.75).

## Volcanoes (`Volcanism`)

At most one per ~1,700-block cell (planet-scaled), with odds and kind from the plate setting: volcanic arcs mostly
stratovolcanoes (andesitic/dacitic), some calderas and cinder fields; oceanic hotspots basaltic shields;
continental hotspots rhyolitic calderas or shields; rifts shields, cinder fields and calderas; mid-ocean ridges vent
fields; rare intraplate cinder fields on land. About 45% are active. Seeds 42, 19, 6349830439679693665 and 7 have
19–30 each.

- **Edifices** bury the ground they are built on up to their own surface (older peaks standing higher stay), and
  fade out past their foot: concave stratovolcanoes with summit craters; broad shields with summit pits; calderas
  (rim radius up to ~970 blocks) with an ignimbrite apron, a steep ring wall, a sunken floor and a resurgent dome when
  active, often holding a crater lake; fields of small cinder cones. Outlines are lobed; the erosion filter cuts radial
  gullies. The cone is built of its own lavas with thin interbeds (`Geology`), and caldera floors of tuff fill.
- **Plumbing**, on the scale of the volcano above it and mostly crystal mush, with melt where real systems hold it:
  - **calderas**: an upper chamber as wide as the caldera or wider (elongated along a trend, 110–170 blocks under the
    floor), with a melt-rich cap under its roof when active; a neck of mush down to a larger lower reservoir; and, for
    hotspot calderas, a tilted, crooked plume stem from the world's floor wider than the caldera, with hot pockets
    beside it (Yellowstone);
  - **hotspot shields**: a small molten summit reservoir a few blocks of crust under the crater; two or three rift zones
    of dikes running out along the flanks (melt near the top of their inner part); a deep complex of 6–10 stacked sills
    off to one side, fed by the plume and joined to the summit by a steep pipe (Hawaii's Pāhala sill complex);
  - **stratovolcanoes**: a column of stacked mush lenses up through the crust, the top one the chamber (molten core when
    active, melt lenses in the lower ones), on a wandering mush pipe from a deep reservoir;
  - **cinder fields**: a small chamber with a frozen dike up to each cone; **ridge vents**: a thin melt lens along the
    ridge axis over a wider mush zone;
  - everywhere: sills spread along the nearest layer contact (so they follow folds and step between contacts) with
    fingered edges; shallow chamber roofs flatten under the first contact above and send tongues along contacts; lobed,
    ragged outlines; pipes and conduits that wander, pinch and swell; lava lakes in some active craters.
  - Plume calderas are rare: the terrain's hotspots are all oceanic, so revision 5 adds a few continental plumes per
    world (`CONTINENTAL_PLUME`), mostly great rhyolitic calderas. The world floor (y −1024) is near the base of the
    crust at this scale, so plumes are the top of what would continue far deeper.
- **Hydrothermal vents are places, not blocks.** Generation leaves each vent a throat down to where its heat comes in:
  a rubble pipe (gravel of the host rock) under a fumarole, a hot pool's floor or a lake vent; a water-filled tube in a
  geyser's sinter cone; an open water flue in a black smoker's sulfide chimney. Around it are the deposits (sulfur crust,
  altered clay, sinter aprons, orange and green microbial mats, sulfide mounds), which are ordinary blocks. The running
  world (`HydrothermalActivity`) recomputes each vent's foot from the seed (nothing is saved) and, every few ticks near
  players, lets the steam or hot water climb from there through the blocks actually in the world: straight up through
  anything in `#serilis:hydrothermal_permeable` (soil, sand, gravel, cobblestone, sinter, travertine) and through water,
  sideways through a permeable neighbour when something tight blocks the way (always the same neighbour, so the path is
  predictable), out at the first open space. Dig out a fumarole's rubble and the steam comes out at the bottom of your
  hole; cap it with stone and it finds its way out sideways through the soil, or not at all; a pipe of gravel leads it
  elsewhere. What comes out: steam and scalding gas (fumaroles); a steaming, bubbling pool (hot springs, shallow lake
  vents); a geyser that boils up for about a minute and then erupts a column of water and steam that throws up and
  scalds what stands in it, on a rhythm fixed by its position (one to three minutes), but only while its tube holds
  water; bubbles from deep lake vents; black smoke from black smokers. No temperature is simulated.
  Where: fumaroles in active craters; hot springs and geysers on caldera floors, in geyser basins on stratovolcano
  flanks and along active shields' rift flanks; lake vents in flooded calderas; black smokers along ridges.

## Aquifers (`Underground`)

Groundwater reservoirs in permeable rock (sandstone, conglomerate, limestone, dolomite, chalk, fractured basalt),
25–195 blocks down, on a 560-block grid, more common in wet climates: water below a water table and air above it,
filling only the permeable beds of the lens (so the reservoir takes the shape of its host layers), with ragged roofs
and floors and a rock roof kept over it. Their effect on the terrain:

- **cenotes** where one lies shallow under carbonate rock: a sheer shaft open to the sky down to the water;
- **springs** where the water table reaches the lowest ground around the lens: a level pool with a peat margin;
- **oases** in dry country: larger pools with a silt margin.

Seed 42: 54 aquifers, 6 cenotes, 2 springs and 1 oasis.

## Finding things

- In game (operators): `/serilis find <feature> [count] [radius]` lists the nearest examples with clickable coordinates
  (they fill in a teleport): `volcano`, `stratovolcano`, `shield`, `caldera`, `cinder_field`, `ridge_vents`,
  `active_volcano`, `plume`, `lava_lake`, `rift_zone`, `magma_chamber` (its centre, deep down), `fumarole`, `hot_spring`,
  `geyser`, `lake_vent`, `black_smoker`, `cenote`, `spring`, `oasis`, `aquifer`. `/serilis vents` says where each vent
  within four chunks currently comes out, or that it is blocked.
- Offline: `Scenes find seed revision feature x z [count [radius]]` (same search), `Scenes volcanoes` (every volcano,
  `plume` marks plume-fed ones), and `Plumbing3D seed revision x z size out.png [yaw pitch [yBottom yTop [exaggeration]]]`:
  a 3D block diagram in the manner of the published Yellowstone and Hawaii figures (melt, mush and aquifer water drawn
  solid inside the block's outline, the terrain as a translucent skin, footprints on the floor, 2× vertical exaggeration
  by default).

## Checks

- `VolcanismTest`: revisions 0–4 have none of this; several kinds of volcano; edifices add no steps except caldera ring
  walls (compared line by line with revision 3); molten chambers under active volcanoes, mush present, no melt under
  dormant stratovolcanoes; whole chunks and single columns agree near a volcano and uniform sections really are
  uniform; aquifer water under a rock roof or in a cenote; colour/temperature ordering; plumbing on the scale of the
  volcano (a caldera's widest body at least 0.7 of its radius, shields with rifts and a deep sill complex, plumes with a
  stem); every vent site's column is its throat, fed from below the surface through rubble or water; the finder returns
  examples nearest first.
- `MeltWaterTest`: pillows from gentle basaltic melt a block or more down, a glassy rind at the surface and in air,
  hyaloclastite from fast melt with bursts only in shallow water (andesitic half as often), andesite breaking up
  instead of making pillows, silicic melt always obsidian, slow cooling unchanged.
- GameTests: basaltic melt poured from above into a 2-deep pool becomes hyaloclastite (no pillows), while a source set
  under water a block down becomes pillow basalt (`molten_rock_pours_into_shallow_water`); magma blocks heat and boil
  water (`temperature_magma_heats_and_boils_water`, see [temperature](temperature.md)).
- GameTests: a vent's steam leaves through its open throat, goes sideways through soil when the throat is capped with
  stone, and is shut in when that soil is stone too; a bucket keeps the composition and heat of the melt it scoops and
  places the same melt.
- 117 unit tests, 15 GameTests, asset validation (0 problems). Revisions 1 and 2 checksum-identical to the original
  commit (seed 19).
- Cost (`perfTest`): runs on 29 November varied a lot (revision 1's own figures moved by 15–35% between runs). Revision 5
  chunk footprint median 17–18 ms against revision 1's 12–13 ms in the same runs (before this change: 16.4 vs 17.9);
  the first chunk in a new area 0.5 s (was 0.32). The plumbing itself costs about 6 µs per column under a large caldera.
  The baseline file is unchanged.

## Not done / pending

- **Not seen in game yet**: the molten rock rendering (models, tint, fog), buckets, heat/cooling/quench behaviour,
  the glassy and pillow basalt and hyaloclastite textures, the melt-water particles and sounds, littoral bursts, the
  heat probe,
  light from large chambers, and the look of volcanoes, vents and cenotes in play.
- Melt caps under large active chambers are still many light-emitting fluid blocks underground (mush no longer emits
  light); light and random-tick cost in play are unmeasured. Vent activity runs only within three chunks of players.
- The 3D tool samples every size/200 blocks, so thin dikes appear as scattered posts.
- Lava lakes are not shown in distant terrain (it draws the crater floor); hot springs on steep ground are skipped.
- Melt meeting water: pillow basalt is a full block (no lobed shapes); hyaloclastite doesn't palagonitise or
  lithify; no lava deltas or bench collapses; laze is only a look (no acid). Vanilla lava meeting water still makes
  vanilla's stone and obsidian (only its heating, boiling and effects are Serilis's). The heat a quench releases into
  the water isn't added to the water's temperature (only hot blocks' random ticks heat it).
- No eruptions, lava flows, ash, gas hazards, geyser eruptions or changing heat; no submarine cinder fields; mid-ocean
  ridge magma lenses only under vent fields.
