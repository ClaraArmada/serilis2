# Life, barren worlds and geological periods (generator revision 9)

29 November 2026. New Terran worlds use generator revision 9 (deep preset 10): revision 7/8 plus the organisms
below. Revisions 0–8 are unchanged (revisions 1 and 2 checksum identically to the original commit). The world setting
`biosphere` ("alive", the default, or "barren") is new in the generator settings, so no existing world changes either.
Since 3 December 2026 it is the `period` setting (see [Periods](#periods)).

## Organisms (`geology/Organism`, blocks `life/<organism>`)

| Organism | Kind | Lives (all must hold) | Spread odds |
|---|---|---|---|
| Microbial crust | microbe | dry ground in the open (sky light 10+), sand, gravel or mud, -12–42 °C, humidity under 0.75; grows only when wet ([crusts follow moisture](#crusts-follow-moisture-generator-revision-13-4-december-2026)) | 1/80 |
| Sea lettuce | alga | sea, 1–8 deep, light 7+, 3–31 °C, any floor | 1/40 |
| Kelp | alga | sea, 2+ deep, light 2+, cool (−1–20 °C), rock or gravel, or kelp below; grows upward | 1/50 |
| Red seaweed | alga | sea, 1–26 deep, −1–29 °C, rock or gravel | 1/50 |
| Seagrass | plant | sea, 1–10 deep, light 6+, 5–33 °C, sand or mud | 1/60 |
| Sea sponge | animal | sea, 4+ deep, −1–31 °C, rock or gravel | 1/400 |
| Moss | plant | under fresh water 1–6 deep, light 5+, cold (−1–16 °C), on rock or gravel; or on damp land (humidity 0.55+, −6–24 °C, shade, or very wet country) | 1/70 |
| Sargassum | alga | floating on the sea over 4+ blocks of water, 18–31 °C | 1/30 |
| Green algal bloom | microbe | floating, 16–36 °C, fresh water or coastal sea (20 or less deep) | 1/30 |
| Red tide | alga | floating on coastal sea 2–40 deep, 20–33 °C | 1/30 |

- **Retired (3 December 2026)**: sea lettuce, kelp, red seaweed, seagrass, sea sponges and sargassum are no longer
  generated (from generator revision 11: `TectonicTerrain.staticMacroLife()` holds only for revisions 9 and 10, so their
  worlds generate exactly as before) and no longer spread; ones already in a world rot on their random ticks (1 in 8:
  about ten minutes): a rooted one becomes a layer of detritus where it stood (falling to the floor, so a kelp column
  comes down as a pile), a floating mat sinks as nutrients into the water. The blocks stay registered for old saves.
  Macroalgae and sponges are evolving organisms now, arising where they suit and producing the seas' oxygen and food
  ([kinds of life](organisms.md#kinds-of-life-beyond-animals-3-december-2026)). Microbial crusts, moss, green blooms
  and red tides stay as blocks: mats and blooms are slow colonies, not organisms. `/serilis find` reports no kelp
  forests, seagrass meadows, sponges, seaweed or sargassum in revision 11+ worlds.
- **In the running world** (`BiotaActivity`): every random tick an organism checks where it is, judged as generation
  judges it (salt or fresh from the terrain's natural water there, depth, sky light, the climate's temperature and
  humidity, what it stands on).
  - Wrong conditions: it dies within a few ticks (back to water or air).
  - Right conditions: once in its spread odds (about an hour or more for most, much longer for sponges) it spreads to
    a neighbouring spot where it would also live. Kelp also grows a block taller now and then, staying under the
    surface.
  - It works in any world, including barren ones and non-Serilis worlds (which use biome temperature and ocean tags).
- **Generation** (`tectonic/Biota`), on the finished surface, each kind in its own patches:
  - kelp forests (columns up towards the light), seagrass meadows, sponge grounds, seaweed beds, moss under cold
    fresh water and on very wet ground;
  - sargassum in long thin windrows, blooms and red tides in blotches;
  - microbial crusts on dry ground (patchy drylands when alive, almost everywhere on barren regolith).
  - It places an organism only where `thrives` holds, with sky light estimated one darker than the running world
    sees it, so what generates survives.
- **Fed by nutrients**: rotting detritus, organisms' waste and lost gametes feed the water's dissolved organic matter
  ([water chemistry](water-chemistry.md)); plants take it up and get extra chances to spread, so seaweeds, seagrass
  and moss thicken around piles and grazing grounds and downstream of them. On land it is pooled per 4-block cell.
- **Oxygen**: submerged, lit producers (seaweeds, kelp, seagrass, moss, floating mats, living stromatolites and algal
  mats) oxygenate the water they grow in; rotting detritus draws it down (see [water chemistry](water-chemistry.md)).
- **Blocks**: fronds are crossed planes with no collision, sponges small boxes, moss and crusts thin carpets, and
  floating mats lie on the water like lily pads (their items are placed on water). Rooted ones can stand in water or
  out of it (waterlogged).

## Periods
3 December 2026. The generator's `period` setting replaces `biosphere` (`common/world/tectonic/Period`). Old saves keep
reading `biosphere`: "alive" is the Cenozoic, "barren" the Tonian, and both generate exactly as before (heights, water,
near-surface materials and temperatures checksum identically to the previous commit for revisions 9 and 10, alive and
barren: `PeriodChecksumProbe`). Saves now hold both fields, so an older version still sees a barren world as barren.
Cycle it with the "Period" button in the world preview (Customize); the tooltip explains each.

| Period | Life | Climate |
|---|---|---|
| Cenozoic (default) | today's world: plants, animals, fungi and all they make | modern |
| Early Ediacaran (~600 Ma) | as barren (no land plants, animals or fungi, nor soil, coal, shell limestone, chalk), but microbial mats everywhere; multicellular organisms may arise by themselves (`Period.nucleation()`) | 2.5 °C colder everywhere |
| Tonian (~800 Ma) | barren: microbes and algae only; nothing multicellular arises by itself | modern |

- **Early Ediacaran mats**: microbial crusts cover most open dry ground that suits them (patch threshold -0.45 against
  the Tonian's -0.1), and living stromatolites grow on ordinary shallow sea floors (at or a block below sea level,
  over 12 °C, wide patches), not only in hypersaline lagoons and crater lakes: with nothing yet grazing or burrowing,
  Proterozoic shallow seas were a "matground" (Seilacher 1999; Bottjer et al. 2000). `/serilis find stromatolites`
  reports these as "shallow sea matground". From generator revision 13 (4 December 2026) the reefs follow the fossil
  record instead: patch reefs on warm carbonate platforms in the Early Ediacaran, widespread ones in the Tonian, rare
  relicts in the Cenozoic, and heads only in standing water (see
  [surface geology](surface-geology.md#stromatolites)). The microbial crusts are unchanged.
- **Cooler climate**: `Period.temperatureOffset()` (-2.5 °C), added in `ClimateModel.temperature` only for this
  period; the Ediacaran sits between the Marinoan and Gaskiers glaciations and was cooler than today. Humidity and wind
  are unchanged.
- **Nucleation**: `Period.nucleation()` is true only for the Early Ediacaran. Since 3 December 2026 colonial clusters
  of a few cells with random cell profiles arise on dense microbial mats (living stromatolites, algal and ochre mats)
  in oxygenated water with food in it (`organismNucleation`, `organismNucleationRate`); which survive is up to the
  organisms' rules (see [organisms](organisms.md#nucleation)). Mats are grazed bare and grow back.
- Tests: `PeriodTest` (helpers, colder by exactly the offset, no plants/animals/soil, more crusts than the Tonian,
  sea matgrounds found); the GameTest saves each period and checks the old-setting mapping.

## Crusts follow moisture (generator revision 13, 4 December 2026)
New Terran worlds use generator revision 13 (deep preset 14). Revisions 0-12 generate exactly as before
(`BiotaCrustTest.olderRevisionsUnchanged`; the only generation change is gated on `TectonicTerrain.moistureCrusts()`).

- **The problem**: in an Early Ediacaran world, crusts covered 85% of all open dry ground that suited them, deserts
  included, and the distant terrain didn't draw them (a thin carpet isn't a solid top), so the chunks a player had
  seen stood out as dark squares on bare red sand. The climate's humidity is also constant over 128-block cells, so
  any edge set by humidity ran along the cell grid.
- **Cover from moisture** (`Organism.crustCover`): none under humidity 0.15 (hyperarid), rising smoothly (about a
  quarter of the ground at 0.35, a desert; most of it at 0.6) and tapering off again just before the crust's wet limit
  (0.75). At most 80% in the Early Ediacaran (no plants, nothing grazing), 65% in the Tonian, 35% in a living world
  (plants take the damp ground). Real biological soil crusts cover up to ~70% of the ground between plants in
  semi-arid drylands and much less in hyperarid ones (Belnap and Lange 2003).
- **Where** (`Biota.crustPatch`): a patch field at two scales (blotches a few dozen blocks across, ragged at a few
  blocks) cut at the level that leaves that share covered (a logistic fit to the field's spread), so dry country has
  scattered patches in bare ground and damp country continuous crust with holes; 85% of a patch's columns are crust.
  Humidity is interpolated between the climate's cell centres (`ClimateModel.smoothHumidity`), so cover changes
  across a landscape, not at cell edges. Measured over a whole 32,768-block planet: generated cover within 0.07 of
  the target in every humidity band; crust edges fall on climate cell edges no more often than anywhere else.
- **Distant terrain** draws a dry carpet (crust, moss) on top of the ground it lies on, for every revision, so seen
  and unseen chunks look alike (`TerrainLodSampler`).
- **In the running world** (`BiotaActivity`, any revision):
  - organisms judge the humidity interpolated between cells (where they live and die no longer steps at cell edges);
  - a crust spreads only onto floors inside its generation patches (`TerrainSections.lifePatch`), so it fills gaps
    in its patches but doesn't carpet a desert, nor creep outwards from the loaded chunks;
  - and only while wet (`crustActive`): desert cyanobacteria are dormant when dry and grow for the hours after rain
    or a heavy dew (Lange 2003; Belnap 2006). In a Serilis world a crust grows while the planetary weather rains on
    it, otherwise with a chance of 0.25 × humidity² (dew, fog: 3% of its chances in a desert at 0.35, 12% at 0.7).
    Where a crust used to colonise a neighbouring block in about an hour and a half of random ticks, it now takes a
    day or more of play in a desert. Other worlds (and the GameTests' superflat) grow as before.

## Decay, mats on walls and stromatolite forms
3 December 2026. Not tied to a generator revision: it runs in any world (shaped stromatolites generate only in newly
generated chunks).

### Corpses and decay (`geology/Decomposition`, `Population`)
- **Microbes** (bacteria and archaea: passive, everywhere) decay dead matter at a rate set by temperature (a Q10 of 2
  about 20 °C: a quarter as fast at 0 °C, twice at 30 °C; Davidson and Janssens 2006) and oxygen (fully aerobic from
  20% of saturation, a third as fast with none: anaerobic decay is slow, which is how organic-rich muds survive).
  **Fungi** (the mould on detritus) make it five times faster.
- **Corpses last** for scavengers: a corpse lies (sinking, then on the floor) for 3,600 + 22,000 x its size ticks at
  20 °C with oxygen (3 minutes for the smallest, about 5 for a founder, a game day for the biggest), longer in cold or
  airless water. Its timer runs at the microbes' rate (asked every 20 ticks). Over its lifetime they use up half its
  food: half of what they take is respired (using the water's oxygen, `Habitat.breathe`), half leaks out as dissolved
  organic matter (`Habitat.release`). When its time is up, what is left settles as detritus (a smaller body for a
  part-eaten corpse; nothing if under 2% is left).
- **Corpses are food**: a dead body keeps its food (reserve, stomach, fat and half its tissue). An organism touching a
  corpse eats from it when it digests carrion better than the food its mouths reach: carrion counts as prey (fresh
  tissue) or as detritus at half the efficiency, whichever is better, so founders scavenge, poorly, and predators
  well. A corpse eaten to nothing is gone. The `food` sensor sees it.
- **Cap**: `organismMaxCorpses` (2,000 by default); beyond it the first corpses in the list settle at once.

### Detritus
- **Rotting**: a layer goes with chance 1/40 per random tick at 20 °C, scaled by the microbes' rate (temperature,
  and in water oxygen), five times with mould; three times in the shallows, four times drying on land. Buried, only
  anaerobic decay (a third). Mould doesn't arrive on buried piles or in anoxic water.
- **Fertilising**: rotting layers feed the water's DOM (as before). Plants and mats with detritus under them or
  around them (one of the eight blocks around looked at per tick, on their level and the one below) spread at twice
  their odds; `BiotaActivity.fertilise` now looks at 12 spots for something to fertilise (was 6, so most chances were
  lost). In the GameTest, a crust with detritus at its four corners spread 1.6 times as often as one without.
- **Compaction** (`age` 0-3 in the block state; old saves load as 0): a pile of 6+ layers that is buried (a full pile
  or a block with a sturdy face over it) or lies in water under 20% oxygen compacts a stage with chance 1/12 a random
  tick, so in about 48 random ticks (under three game days, about an hour of play). Then it becomes rock:
  - limestone among carbonate (a stromatolite, limestone, chalk, dolomite or travertine beside it; dolomite in a
    barren world: microbial carbonate);
  - black shale (shale) in water without oxygen;
  - mudstone (claystone) buried under oxygenated water;
  - peat buried on land (claystone in a barren world: no plants, no peat).
  Real organic-rich shales are what anoxic basins preserve; buried peat and shale are the start of coal and oil.
  `detritusLithification` turns it off.

### Mats on walls (`MatBlock`)
- Microbial crusts and moss (the carpet organisms) cover any of five faces of their block: the floor and the four
  walls, like glow lichen, stored as `down`, `north`, `east`, `south`, `west`. Old carpets load as floor mats.
- Each random tick judges one face: what it grows on is the block on that face; on a wall it also needs to be wet
  (submerged, or humidity 0.55 or more in the open: spray, seepage, dew), and light as on the floor. A crust counts a
  rock face as gravel (epilithic cyanobacteria: the dark streaks on wet cliffs). Faces that don't thrive die back.
- **Spreading** (`BiotaActivity.spreadMat`): from the floor to the floor beside it or a step down, or onto the wall of
  a block beside it; from a wall up, along or down it, or over its top edge onto the floor on top of the wall block.
  Never from a floor straight onto the top of the next block up: a mat climbs the side first.
- Drawn as a thin sheet against each wall it covers (multipart blockstate); placing one against a wall attaches it
  there.

### Stromatolite forms (`StromatoliteBlock`, `geology/StromatoliteForm`)
- A living stromatolite's shape comes from its growth form and what it connects to (another stromatolite above,
  below, and on each side), like walls and fences: a head (open top, the living mat) or a shaft (another above), with
  a base where nothing is below, and a joining piece toward each neighbour.
  - **Columnar** (like *Kussiella*): straight round columns 10 pixels across with a domed head (sometimes a little
    bulbous), a low ridge of trapped sediment to neighbours.
  - **Conical** (*Conophyton*): steep, slightly convex cones with a rounded tip, wide skirts.
  - **Branching** (*Baicalia*): a trunk dividing into two branches, each with its own rounded knob.
  - **Domal** (*Collenia*, Shark Bay's domes): low broad domes, steep at the rim and flat on top, that merge with
    their neighbours into laminated mounds through saddles lower than their tops.
  - **Stemmed** (3 December 2026; an homage to Hamelin Pool's intertidal heads, Logan 1961, Playford et al. 2013):
    clubs and mushrooms, a narrow stem (6 pixels, with a flared foot) widening upwards (8) into a broad rounded cap
    (12 to 14) with a curved underside; neighbours share only a low ridge at their feet (until 3 December 2026's
    second pass the caps merged across the gap, an impossible lintel). Waves and tides scour the base of real
    intertidal heads while the mat keeps growing on top.
  - **Massive**: the full block of old saves (they load as it and stay full; the inside of old reefs).
- **Joining** (3 December 2026, second pass): stromatolites grow upwards, layer on layer, from what is under them,
  so neighbours can merge at their feet or grow together sideways, but can't build a lintel or arch across open
  water. Each block draws its half of a join, and two side-by-side blocks join only if both stand on a full floor
  (`StromatoliteForm.joins`): the ground (a block with a full top), an old full (massive) stromatolite, or a dome's
  block below (a domal block under another fills its cell). A column, cone, branch or stem below doesn't fill its
  cell, so two columns side by side join only at their feet and stay apart above; a block put over the gap between
  two columns joins neither; two-high domes merge at the top too. The block, placement and the chunk generator use
  the same rule; joins in chunks generated earlier are re-derived when a neighbour or the block below changes.
- **Heads** (3 December 2026, second pass): soft and convex, not stepped tiers. Each is a stack of thin rounded
  layers (two crossed boxes, an octagon from above) narrowing in half-pixel steps along a superellipse: steep at the
  rim and flat on top for domes, columns and caps (a quarter circle or a little squarer), nearly straight for cones
  with a rounded tip. The living mat covers the whole cap (the top faces, and the sides of thin layers in the top 5
  pixels, 9 on cones), so the head doesn't read as striped steps. Three head variants per form, leaning a pixel or
  differing a pixel or two in height, are picked by position (the blockstate's model lists), so neighbouring heads
  differ; collisions use the first. Heads have up to 25 model elements.
- One form per reef: generation picks one per 24-block cell of the world (and seed); a placed stromatolite takes the
  form of a stromatolite it touches, else its cell's. Stemmed is never drawn for a cell: in a columnar or domal reef,
  heads that reach the water's surface (intertidal) grow stemmed where it is warm (above 21 °C at the water's level)
  and arid (climate humidity below 0.5), as in hypersaline lagoons and saline crater lakes; their subtidal neighbours
  keep the reef's form, as at Hamelin Pool (clubs and mushrooms intertidal, columns and domes below). Ediacaran
  matgrounds in cooler or humid seas don't.
- Textures: the head's top is the living mat (olive-green cyanobacteria over brown, bunched into cauliflower lobes
  with dark crevices and a few oxygen bubbles); sides are laminated: about seven fine convex-up laminae to a block, each
  a pale carbonate layer shading into a slightly darker, warmer organic film (low contrast since 3 December 2026: the
  dark lines read too strongly; real heads show faint banding), with a few trapped grains. Models come from the same boxes as the collision shapes (assetgen).
- **Generation**: where the terrain puts living stromatolites (unchanged materials, so heights, maps and checksums are
  the same), the chunk generator writes the shaped state: the region's form, joined to the stromatolites in the column
  and the neighbouring columns (the next chunk's at the edges, from the cached footprints), and waterlogged at or
  under the water's surface. Chunks generated before keep their full blocks; new chunks of an old world get shaped
  heads (no generator revision bump: the terrain itself is unchanged). The stemmed form follows the same rule: chosen
  from the column's head and the climate when the block state is written, so terrain, maps and checksums of every
  revision are unchanged; chunks generated before keep their forms.
- **Oxygen and bubbles**: a shaped head in water is a producer for the water chemistry (5 g a day at full light, as
  before; a covered shaft makes none). On the client, a living, submerged, lit head sheds rising bubbles with a chance
  per display tick in proportion to its production (at most 0.2 at full light; `StromatoliteForm.bubbleChance`), at
  most 24 bubbles a tick from all of them together.

### Tests and costs
- `BenthicTest` (rates, lifetimes, lithification, shapes, turned side pieces, one form per reef, bubbles only from
  living submerged lit heads; stemmed heads narrower at the stem than the cap and widening upwards, sharing only a
  foot ridge; joins only where both stand on a full floor (base merging and domes grown together, no arches, nothing
  over open water); heads narrowing a pixel at most a side per step, variants differing, at most 30 elements,
  never drawn for a region, chosen only for intertidal heads of columnar and domal reefs in warm, arid places); `CorpseTest` (lifetimes by size, temperature and oxygen; microbes breathe and release
  equally; a founder scavenges a corpse; the cap).
- GameTests (`BenthicGameTests`): detritus compacts into mudstone, limestone and peat (and not in open oxygenated
  water); a crust climbs a wall face before it reaches the wall's top; stromatolites join up, a massive one stays
  full, only the living head makes oxygen, two columns join only at their feet, nothing joins over open water,
  two-high domes merge at the top; detritus makes crusts spread more often.
- Costs (GameTest, warm, on a busy machine): a detritus random tick 4.4 us (with its block update), a mat's random
  tick 2.6 us, a mat spread attempt about 10 us: random ticks reach a block every 68 s or so, so nothing to see. Corpses
  (`CorpseTest.costOfManyCorpses`): 1,000 living organisms with 2,000 corpses 1.6 ms a tick against 0.94 without
  (about 0.3 us a corpse a tick, scavenging included); the cap bounds it. In the GameTest, compaction took 25-73
  random ticks, a crust reached a wall's face after 26 spreads and its top after 58, and detritus made a crust spread
  172 times against 110.

## Barren worlds
Earth just before the first multicellular animals: no plants or animals have ever lived, and fungi are only simple
moulds. The Tonian and Early Ediacaran periods (above) are barren; choose them with the "Period" button in the world
preview (the Customize screen of the Terran presets).
- **Rocks**: shell and reef limestone becomes dolomite (microbial and chemical carbonate); chalk and siliceous ooze
  become pelagic claystone. Chert stays only in the ancient banded-iron packages. Coal becomes shale (anthracite slate,
  graphite phyllite). Banded iron formations, stromatolites (ancient and living) and microbial mats stay.
- **Ground**: no soil and no peat. Land is bare rock, regolith of the rock's own sand or gravel, beaches, desert sand and
  scree, with patchy microbial crusts. Clastic sediments (beach sand, river and sea-floor mud and gravel) generate as
  usual.
- **Life**: microbes and algae only (crusts, seaweeds, floating mats, blooms, red tides). Seagrass, sponges and moss
  never generate, no animals spawn naturally. Mould (simple fungi) still turns up on detritus
  by itself, as it does in living worlds. All of them can still be brought in later and will live and spread
  by the same rules, without regenerating anything.
- `/serilis find` reports nothing for seagrass meadows, sponges or moss in a barren world. None of the removed rocks
  are finder features.

## Finding and checking
- `/serilis find` and `Scenes find`: `kelp_forest`, `seagrass_meadow`, `sea_sponges`, `seaweed`, `moss`,
  `floating_algae`, `microbial_crust` (sampled within 4,000 blocks, confirmed on exact columns).
- `BiotaTest`: only revisions 9/10 have life; kelp, seagrass, seaweed and floating mats are found and whole chunks match
  single columns there; a barren world has none of the removed rocks, no soil on land, no plants or animals, and the
  finder finds no seagrass, sponges or moss but does find crusts; the same world alive keeps its limestone.
- GameTests: sea lettuce and a sponge on dry stone die; a floating mat can't stand without water; the biosphere setting
  survives saving and resizing, and a save without it is alive.
- Cost (`perfTest`): revision 9 chunk footprint median 18.0 ms against revision 1's 12.0 in the same run (revision 7
  was about the same ratio).

## Not done
- Not seen in game: textures, models, the bucket-free placement of floating mats, spread and death in play.
- Spread uses fixed odds and conditions only (no seasons, nutrients, grazing or competition); moss can't yet tell shade
  from generation's side (it generates on land only in very wet country).
- Oil is not modelled, so there is nothing to remove there.
