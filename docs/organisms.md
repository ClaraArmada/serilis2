# Organisms (blobs)

29 November 2026. Tiny, simple animals in the water: blobs that drift with the current, beat their cilia, feed on
organic blocks, grow, split in two when their genes say so, and die into detritus. Called *organisms* in the code and
data, since evolution blurs the usual categories. Not tied to a generator revision: they live in any world. For now
they start only from `/serilis organisms spawn`.

## No entities
All organisms of a dimension live in one `Population` (`common/organisms`, pure Java), in flat arrays: positions,
heading, current, energy, size, age, state, genome reference, and gene-network activities (a fixed stride of 64
floats). Per organism there is no object, entity, AI goal, collision box or renderer.
- **World access** (`Habitat`) is rare:
  - the block medium only when an organism crosses into another block;
  - food and the current only on its thinking steps (every 4 ticks by default, staggered by id).
- **Persistence**: one saved-data record per dimension (`OrganismWorld`): flat arrays, and each distinct genome once
  (clones share their parent's genome until a mutation strikes).
- **Sync**: every 4 ticks each player gets one packet of the organisms within 96 blocks, 16 bytes each (id, position in
  1/16 block relative to the player, size, hue, flags (dead, and what [sounds](#sounds-3-december-2026) need),
  translucency, recent diet, part count), plus 15 bytes per
  part of a jointed body (offset, size, orientation, colour offsets).
- **Drawing**: one instanced draw call. A small rounded cube mesh, and per part a 48-byte instance (camera-relative
  position, size along its own axes, orientation, colour with alpha), rebuilt each frame from the two latest snapshots,
  interpolated (part offsets and orientations too, when the body is unchanged). A one-part organism is one instance.
  Blended (see-through bodies), depth-tested without writing depth, in the frame's pass split after opaque terrain
  (where distant terrain draws), so water and fog lie over it.

## Looks
Early soft-bodied animals were pale and see-through, so organisms are too (`OrganismPalette`).
- **Colour**: the genetic hue is unchanged; only its display is. The whole hue circle maps onto a ring of muted
  colours (whitish, beige, brown, reddish brown, a narrow orange-red, salmon, pale pink, cream, a narrow olive, greyish
  beige, and back), with nothing clamped. Lineages stay as distinguishable as their hues, only quieter. No saturated
  blues or magentas.
- **Translucency**: a heritable trait (0.05-0.95, mutating like the others), shown as transparency. Founders get a
  moderate one varied a little by hue (0.43-0.67). Genomes saved before the trait existed get the same default when
  they load (the save format now records its trait count, so no migration is needed).
- **Diet**: what they eat tints them a little on top of their genetic colour: greener on green algae, seagrass and
  moss (chlorophyll), more orange on red and brown seaweeds and red tides (carotenoids). It fades without food. It is
  not saved, so it starts neutral after a restart.
- **Lineage view** (key N, in the Debug category of the controls): the old vivid hues, opaque, for telling related
  lineages apart. The F3 line says when it is on.

## The organism
- **Moving**: each tick it drifts with the water and swims along its heading. Swimming speed is cilia beat (a network
  output) × cilia power (a trait), slower for bigger bodies (see Cilia and their limits below). There's no steering yet: the turn output only sets how
  often the heading is randomised. It bounces off solid ground and the water surface; out of water for 5 seconds, it
  dies.
- **Energy**: capacity is proportional to volume.
  - Staying alive costs the metabolism trait × body surface.
  - Crowding drains the reserve (see population control below).
  - Swimming costs beat² × surface ÷ cilia efficiency.
  - Reaching for food costs a little.
- **Feeding**: a bite on a thinking step, sized by the feed output, the feeding trait and the body surface, from
  organic food within reach: its own block, the blocks under and above it, and the four beside it. The bite goes
  into the stomach (see organs).
  - Food blocks: seaweeds, kelp, seagrass, moss, floating mats, detritus layers, and hot-spring microbial mats (which
    regrow).
  - Each block holds a store of food; eaten out it disappears, and a detritus pile loses layers.
  - Detritus is poor food: a layer holds 4 units (seaweed 40), and only 35% of what is taken becomes energy. Most of
    its energy goes elsewhere: lost as it rots, or feeding plants (see detritus below).
  - Passive feeding: `Habitat.dissolved` reports the labile dissolved organic matter in the water's chemistry times a
    small uptake rate, and `Habitat.absorb` takes it out of the water ([water chemistry](water-chemistry.md)), in
    proportion to the skin's area (since 3 December 2026).
  - Since 3 December 2026 organisms also breathe the water's oxygen, filter its plankton, hold on to surfaces and feed
    through their surface: see [Attachment, filtering, surface feeding, oxygen, the shore, temperature and cell
    profiles](#attachment-filtering-surface-feeding-oxygen-the-shore-temperature-and-cell-profiles-3-december-2026).
- **Growth**: with the grow output on and energy to spare, it turns energy into body, up to its maximum size.
- **Splitting**: when the split output is on, it is at least its split size, and it has its split energy fraction, it
  splits into two of half its volume. Each half gets 45% of the energy and its own mutations. Not in a crowded cell,
  nor above the hard cap when that is on.
- **Walls and floors**: an organism bouncing off a block ends up a small random distance back from its face (0.02-0.3
  blocks), so those that currents or sinking press against a wall or floor spread out instead of lining up on one
  plane. Its heading is turned back only if it points into the face (until 3 December 2026 it was flipped whichever
  way it pointed, so every other bounce turned a blob swimming away back into the wall), and a jointed body's velocity
  likewise only if it is approaching.
- **The surface**: buoyancy, cilia and currents don't carry a living organism up out through the water's surface: it
  stops just under it (floaters rest there instead of bobbing out, drying a little and falling back in, as they did
  before 3 December 2026). Leaving the water is sideways, over a shore.
- **Out of the water**: only solid ground stops an organism; it can leave the water over a shore, or be thrown up on
  one by the waves. In air it can't swim, feed, engulf, spawn or split, and it falls; it dries out, its moist skin
  stops breathing and the sun heats it (since 3 December 2026 by the physics in [The shore](#the-shore-stranding-drying-and-suffocating);
  before, every tissue, muscle and organ simply wore 1/1200 a tick). Falling or being washed back into the water saves
  it. `stats` counts the deaths out of the water.
- **Death**: starved (crowding included), damage to something vital (there is no age limit: see Damage and repair),
  stranded, or engulfed. The corpse sinks and lies on the floor for minutes to a game day by its size (since 3
  December 2026; it was a minute), decayed by microbes at their rate (temperature and oxygen) and eaten by
  scavengers, then what is left becomes organic detritus (see [decay](life.md#decay-mats-on-walls-and-stromatolite-forms)).
  A corpse stranded on land leaves nothing.

## Cilia and their limits
Real cilia work at low Reynolds number: their thrust follows the ciliated surface while a body's drag and mass grow
faster, so they suit small bodies (ciliates, larvae, comb jellies at most a few centimetres) and fail for big ones,
which swim with muscles. Since 3 December 2026 swimming speed is also multiplied by:
- **Size**: `1 / (1 + (size / 0.3)³)` (scaled to the game's sizes): 0.96 at 0.1 blocks, 0.89 at 0.15 (blob founders),
  0.5 at 0.3, 0.3 at 0.4, 0.05 at 0.8. The cost per beat is unchanged, so big ciliated bodies pay as much for very
  little; at 0.8 blocks the paddler's pre-neural rowing gets about 3.7 times as far per unit of energy as cilia, at
  0.12 blocks cilia get about 75 times as far (`EarlyAnimalsTest.musclesBeatCiliaForBigBodies`).
- **Ciliated surface**: the square root of the body's ciliated surface against a cube of its volume, against a
  founder's ciliated share (flat and branched bodies more; since format -12 the cilia's share of the skin is a gene:
  see [Skin, skeletons, mouths and joints](#skin-skeletons-mouths-and-joints-3-december-2026)).
- **Temperature**: cold water is more viscous (1.8 mPa·s at 0 °C, 1.1 at 15 °C, 0.8 at 30 °C): `exp(0.0245 (T − 15))`,
  0.3-1.3. `Habitat.temperature` gives the water's temperature (the air's out of water): in the world the
  [temperature model](temperature.md) (season, time of day, the water's lag and thermocline, vents), 15 °C where no
  better source exists.
- **Currents**: shear strips the thin layer cilia work in: `1 / (1 + (|current| / 0.08)²)` (0.88 at the strongest
  gyres, 0.03 blocks a tick).
- **Rough floors**: gliding on the floor, `1 − 0.5 × roughness` (`Habitat.floorRoughness`: 0 for mud and sand, up to 1
  for rubble and bare rock).

Cilia still cost energy (beat² × surface ÷ efficiency) and wear as the core's muscle.

## Food and digestion: trade-offs
One genome could do everything well enough, so one genome won everywhere. Digestion is now specialised:
- **Five kinds of food** (`Habitat.Food`):
  - microbial mats (hot-spring algal and ochre mats);
  - plants and seaweeds (sea lettuce, kelp, red seaweed, seagrass, moss);
  - floating algae (sargassum, blooms, red tides);
  - detritus;
  - prey (other organisms, engulfed).
- **Diet traits**: each organism invests in each food (five traits). What counts is each one's share of the total:
  efficiency on a food is `0.95 × sqrt(2 × share)`, at most 0.95.
  - a specialist (half or more of its investment in one or two foods) digests them fully, and the rest poorly;
  - a generalist spreading over four foods gets 67% from each;
  - founders spread evenly over the four plant-like foods (67%) and can't digest prey.
- **Breadth costs**: each set of enzymes needs upkeep: 0.08 × basal metabolism per unit of breadth beyond a single
  food (breadth: the sum of sqrt(share) over foods; a four-food generalist has 2, a specialist 1).
- **Choosing**: an organism eats the food within reach of a mouth that it digests best. The `food` sensor reads how good that is for
  it (its efficiency as a share of the best possible), so networks can tell good food from poor.
- **The stomach** keeps track of the quality of what it holds: what is digested becomes energy at that efficiency,
  and the rest is waste for the nutrients.
- A specialist on its own food outgains a generalist (tested: by well over a fifth). In a patchy world, specialists
  should win each patch and the generalist should lose to both.

## Predation (pre-neural)
Engulfing, as single cells and the simplest animals do (phagocytosis): triggered by contact, with no hunting.
- **Sensing**: the `prey` sensor reads 1 when a living organism at most half its size touches the body (centres
  closer than the two radii plus a quarter block).
- **Deciding**: the `engulf` output decides whether to try. Keeping ready costs a little energy (more the higher the
  output). The network can make it depend on hunger, size, crowding, sex or a morph.
- **Engulfing**: an attempt succeeds 60% of the time. The prey disappears into the predator's stomach (its reserve,
  fat, stomach contents and half its body tissue) as prey food, digested by the predator's prey efficiency. What doesn't
  fit is spilt as waste; there is no corpse.
- **Evolution**: founders don't engulf (no link to the output) and can't digest prey; both have to evolve. The
  `predator` spawn option (`/serilis organisms spawn <n> <r> <body> predator|sexual-predator`) seeds predators that
  engulf on contact, lean their diet to prey and grow bigger.
- `stats` counts the engulfed.

## Digestive openings
Openings are features on body parts (`Openings`), their position genetic: a body node (its first part), a face, a
point on it. Each is a mouth, an anus, or both.
- **Blind gut** (founders: one combined opening underneath): feeding comes in batches. The organism feeds until the
  stomach is nine-tenths full (or food runs out with something in it), digests without eating until it is nearly
  empty, then spends 2 s expelling the waste through the same opening, then feeds again.
- **Through-gut** (a separate mouth and anus, joined by an intestine: see Organs in the body's space): feeds all the
  time, and its waste leaves as it is made. Without an intestine connecting the last stomach chamber to the anus, the
  anus leads nowhere and the gut works as a blind one.
- **Positions**: food comes in only through a mouth touching food (the cells around the mouth). Waste leaves at the
  waste opening (an anus, else a combined opening, else a mouth). Engulfing needs a mouth too.
- **Mutation** moves openings (face, point, body node) and, rarely, adds a mouth or an anus, removes one (never the
  last), splits a combined opening into a mouth and an anus on the opposite face, or merges a mouth and an anus.
  Openings have innovation IDs and recombine like other genes.

## The stomach
- **An organ** (`Organs`): its size (a share of its parts' volume, so of the body's) sets its capacity and digestion
  speed and costs upkeep (0.1 × basal × its volume). It is internal and not drawn. How far it stretches past
  capacity is a trait (up to twice as full; founders half as much again).
- **Chambers**: further stomach chambers (a mutation copies the last) each touch the one before. What a chamber
  misses passes on to the next, which digests it again at half the efficiency the food went in with (as ruminants
  do): more out of poor food, for each chamber's upkeep (its volume, and 0.05 × basal more per extra chamber).
- **Peristalsis** (a trait): muscles round the stomach speed digestion up to twice, at an energy cost.
- **Eversion** (sea stars; placozoans digesting the mat beneath them): a lineage with the eversible trait can push its
  stomach out through its first mouth when the `evert` output is on. It takes 5 s to come out (and as long to go
  back), and it can't be pushed into solid ground.
  - Out, it digests the food it touches directly, 2.5 times as fast as a bite and straight into energy, but less
    efficiently: its muscles mix poorly (70% of the eater's efficiency), and enzymes and nutrients leak into the water.
    Pressed against something solid (a mat, the floor) it loses 15% of what it digests; in open water 45%. What leaks
    feeds the water's nutrients; secreting the lost enzymes costs energy too. Nothing goes in through the mouth
    meanwhile.
  - It costs half the basal metabolism again while out, and it is exposed: predators engulf an organism with its
    stomach out more easily (+30%).
  - Everted stomachs are drawn (a pink sac out of the mouth).

## Autotomy and regrowth
- **Autotomy** (a trait, jointed bodies): caught by a predator, an organism may drop an outer part (one with nothing
  attached beyond it) instead, with the chance its genes give. Half the time the predator takes the part (a decoy:
  its tissue as prey food), else it falls as detritus. The organism escapes; the part is left as a stub in poor
  condition.
- **Regrowth** (a trait): lost parts grow back at a speed set by it (up to four times the development speed; never
  at 0), paying for the new tissue as growth does.

## Cancer
- **Burden**: each organism carries a cancer burden that grows with cell divisions: turnover in proportion to body
  volume, new tissue from growth and regrowth (counted as 2000 ticks of turnover of its volume), times the mutation
  rate. At 1 the organism dies (and becomes detritus, as usual).
  - Big bodies and long lives accumulate it faster; a higher mutation rate raises the risk, so selection balances
    adaptability against cancer.
  - The halves of a split keep the burden (the same cells); a zygote starts at 0.
- **Tumour suppression** (a trait) slows its growth by up to 90%, at an upkeep. Large or long-lived lineages should
  evolve stronger suppression, so Peto's paradox can emerge.
- **Immunity** (a trait): each thinking step a chance (5% × strength) to clear a fifth of the burden. It costs upkeep
  in proportion, and brings a small chance (0.2% × strength) of autoimmune damage: 5% of the energy capacity, and
  one time in twenty death.
- The burden is a gene-network input (`cancer`) and shows in the inspector. `stats` counts deaths from cancer and
  autoimmunity, and parts dropped by autotomy.

## Damage and repair (no age limit)
Disposable soma: there is no age limit (age is kept only to be shown). Each organism carries damage, 0..1, in each
part's tissue, each part's muscle (the core's is its cilia), each organ and its gene network.
- **Sources** (per tick): metabolism wears everything; muscles wear as they work; a heart wears with its rate
  squared; fat packed past a quarter of its part wears that part; parts short of nutrients wear in proportion to the
  shortfall; starving (energy under a tenth) wears everything; cancer adds wear in proportion to its burden.
- **Repair** spends energy (undoing all the damage of the whole body would cost 15% of the energy capacity). How much
  goes to it is the repair trait (genetic) times half plus the network's `repair` output; a body short of energy lets
  its soma go (less repair below 80% of capacity, none below 30%). Repair is slower where there is little damage to
  find, and needs nutrients: it is in proportion to what reaches the part.
- **Effects**: a damaged muscle pulls weaker (as does one in damaged tissue), damaged cilia beat weaker, a damaged
  stomach chamber digests slower, a damaged intestine absorbs less, a damaged heart pumps less. A damaged network
  misfires: its outputs weaken and turn noisy, little at first and badly near the end.
- **Failure**: a muscle at full damage stops until it is repaired; a part whose tissue fails is lost (left as a stub
  in poor condition that can grow back); losing a vital one kills: the core, the parts holding the first stomach
  chamber, the first chamber itself, or the network.
- **The clock that isn't**: the network's damage (somatic drift) can only be slowed by repair (by up to three
  quarters), so it is what ends a life nothing else ends: about 20-30 minutes for a founder. New tissue dilutes damage
  (growth replaces it in proportion; the network's half as fast), so lineages that grow and split stay young while
  large, slow ones age. The halves of a split keep the damage; a zygote starts clean.
- **Development without a clock**: maturity, reproduction and the like come from size, energy, fat, growth and the
  surroundings, not age. The network reads `damage` (overall: tissue by volume, or the network's if higher) and `fat`
  (stores held over what the parts can hold).
- **Migrating old genomes**: genomes saved with an age sensor (before format -9) have their age links moved, not
  dropped: to `size` where they drove a maturity output (split, spawn, sex, grow), to `damage` (which grows over a
  life, as age did) otherwise. The age limit becomes the repair trait (a long limit a high investment: 0.5 at the old
  default, ±0.5 per factor of four). How many genomes and links were moved is logged on loading and shown by `stats`.

## Organs in the body's space
Organs are genes too (`Organs`: an organ type, a body node, how many joined parts it spans, the share of their volume
it fills, and for hearts a rate), with innovation IDs; mutation resizes, moves, spreads, narrows and (rarely) adds or
removes them, never the last stomach.
- **Room**: organs take volume inside their parts, which the parts' muscles lose (at most 85% of a part is organs;
  overfull parts squeeze them). A part's muscle strength scales with the room left to it (full strength at 70%, the
  founder's share beside its stomach); so does a one-part organism's cilia.
- **Spanning**: an organ can spread from its part into a child joined across a wide enough joint (the child at least
  40% as thick). Founders' stomachs spread so they hold 30% of the body (one part for blobs, several for jointed
  bodies).
- **The tract**: the first stomach chamber must touch the mouth's part (the same part or one joined to it); each
  further chamber the one before; the intestine the last chamber and the anus. A mouth with no stomach behind it
  takes nothing in.
- **Intestine**: absorbs: a connected one adds up to 15% to what digestion yields (as much as its absorbing room
  matches the first chamber), and its room counts by how horizontal its parts are (a long gut absorbs; a tall one
  half as well). Upkeep 1.0 × basal × its volume.
- **Heart** (any number): pumps nutrients to parts beyond diffusion's reach. It beats on its own rhythm (pacemaker
  cells: no neurons), at the rate its gene sets: faster delivers more, costs more (0.5 + 3 × rate² × basal × its
  volume) and wears it faster. Founders: jointed ones and predators have a small heart.
- **Nutrient delivery**: nutrients reach each part by diffusion from the digestive organs, over 0.14 blocks: the
  distance along the joints to the part plus its own half-thickness. A thin or flat body needs nothing more; a thick
  or long one needs hearts (rate × volume share × 30 added everywhere) and moving muscles help (30% of a muscle's or
  the cilia's activity). Parts that get too little take damage.

## Organs
- **Stomach**: food goes into the stomach (see The stomach), and becomes energy only as it is digested:
  - its capacity is its volume's share of the energy capacity (founders 30%);
  - digestion rate is a trait (default 0.4% of a full stomach per tick);
  - what is digested becomes energy at the eater's efficiency for that food (more with a connected intestine), the
    rest passes to the next chamber or is waste;
  - it stretches as far as its stretch gene allows, but while overfull it burns more and swims slower;
  - fullness is a gene-network sensor (`gut`).
- **Fat**: stored per part, not as one buffer:
  - each body node has its own fat capacity (a share of its part's volume), storage rate and release rate;
  - above 80% of energy capacity, the surplus goes into fat; below 40%, fat comes back;
  - fat holds 4 times a body's working reserve per volume;
  - each conversion loses a tenth, so moving energy from one part's fat to another's costs about a fifth.
- **What fat does**:
  - **Buoyancy**: living tissue is 0.4% denser than water and fat is 10% lighter. On top of both, an organism
    regulates its own density (the buoyancy trait, -1..1, up to ±0.8% of density: ions, gas, oils), and holding it
    costs up to half the basal metabolism again. Founders lean slightly heavy and sink slowly; a lineage can evolve to
    hover at the surface (where the floating algae are) or hug the floor. The net buoyancy sets a rising or sinking
    speed (terminal speed against quadratic drag, `sqrt(2 g |b| size)`), the same in every model.
  - **Posture**: in a jointed body each part's buoyancy acts where the part is. With the centre of buoyancy off the
    centre of mass, the body turns.
  - **Mass and drag**: fat adds mass and inertia to its part and enlarges its faces (drag).
  - **Muscles**: a muscle moving a fat part follows its command more slowly and pays more.
  - **Looks**: fat swells what clients see.
- **Waste**: undigested food, 30% of what living and swimming burn, and lost gametes go into the water's dissolved
  organic matter (`Nutrients` into the [water chemistry](water-chemistry.md)), as rotting detritus does. Bacteria
  respire it (using oxygen), plankton feed on it, and plants take it up: every 4 units give one a chance to spread.

## Switch genes: sex and morphs
Developmental switches pick a discrete phenotype at the start of life (`Switches`). An organism can carry several,
independent of each other and of sex. Each switch:
- draws a value uniformly between two evolvable bounds (either way round);
- adds a bias from one gene-network node, if it has one: `gain × (activity − 0.5)`. A switch can therefore be:
  - random (no bias);
  - condition-dependent (biased by energy, crowding, food and so on);
  - sex-limited (biased by the `female` input; the sex switch is drawn first, so the bias reads the organism's own
    sex);
- compares the value with 1-3 evolvable thresholds; how many it reaches is its category, giving 2-4 morphs;
- feeds its category to the gene network as an input, through a network node of its own (same innovation ID),
  reading `category / thresholds`. The step never overwrites it, so anything the network controls can depend on it.

More about them:
- **Timing**: a newborn's switches are drawn at its first thinking step, so a bias reads its real condition; until
  then they read 0.
- **Sex** uses the same mechanism: one switch has the sex role, with two categories (female at or above its
  threshold) read by the `female` input. It can't be lost or copied.
- **Evolution**: morph switches arise, are duplicated and are lost by mutation. A copy keeps the original's
  outgoing links (new IDs) and then diverges. Their bounds, thresholds and bias drift, and they gain or lose
  thresholds. They have innovation IDs, so they recombine and count in genome distance like other genes.
- **Odds**: the share of the draw range in each category is that morph's chance (before any bias). `inspect` lists
  each switch's odds and bias.
- **Founders**: a sex switch with even odds and no morph switches.
- **The `morph` input** reads the first morph switch (the old single-morph input); every switch also has its own node.
- **Old saves**: genomes saved with sex and morph as six traits load as a sex switch plus one morph switch with its
  own node.

## Temperature: the shared heat field
`HeatSolver` (pure, unit-tested) under `HeatField` (the world). Members carry their own heat: the temperature test's
conductors and molten rock. Everything else is a reservoir at the temperature the world gives it. Debug blocks: a
heater (holds +100 °C), a cooler (holds -100 °C), an insulator (passes nothing) and a heat conductor (shows its
temperature as a colour, 16 steps from blue through grey to red).
- **No decay**: heat changes only by exchange across faces: with neighbouring members, heaters, coolers, and the
  surroundings. Each face passes 0.15 × the harmonic mean of the two materials' conductivities per tick and degree of
  difference.
- **Materials** (conductor 1): molten rock 0.067, lava 0.067, magma 0.01, water 0.0175, air 0.0002, rock 0.0000067,
  insulator 0. So melt loses heat about 90 times faster to water than to air, and to rock some 30 times more slowly
  than to air.
- **The surroundings' temperatures**: air and water from the [temperature model](temperature.md) (seasons, the day,
  altitude, the thermocline, vents; the biome outside Serilis worlds), read when a cell is met;
  rock from the surface temperature warming 30 °C a kilometre (block) down; crystal mush at its solidus; vanilla lava
  1150 °C, magma blocks 900 °C; rock round world-generated magma warmed by it (see Magma's heat).
- **Conservation**: each face's flow is computed once and given to both sides (a sleeping neighbour too), in double
  precision. Tested: a closed, insulated 6×6×6 group of conductors, hot and cold spots in an even block, keeps its
  total heat to 1e-9 over 30,000 ticks, with cells sleeping and waking, with the budget smaller than the group, and
  after being woken and re-read.
- **Stability**: a step is a weighted average of the neighbours as long as a member's summed conductance stays under
  its heat capacity (0.9); when it wouldn't, the tick is cut into sub-steps. The members touching an awake one are
  updated with it. Tested: a 20-conductor rod against lava (1150 °C), at the normal exchange and at four times it
  (sub-stepped), never overshoots, and never cools by more than a thousandth of a degree (a cell asleep with a residual
  flow below the sleep threshold lags by a hair and gives it back when woken); one conductor among six heaters at the
  strong exchange lands between, not past them, in one tick. The physics is per tick, so the tick rate doesn't matter.
- **Sparse**: a member whose temperature changes less than a millionth of a degree a tick sleeps until a neighbour
  wakes it; at most 50,000 members a tick. What surrounds members is cached (and looked at again when a neighbour
  changes).
- **Probe** (heat probe item, debug tab): use it on a block for its kind, exact temperature, net heat flow per tick
  and each face's share, whether it is asleep, and for melt how much is still molten and how fast it is cooling; sneak
  to probe the cell in front of the face (the air or water beside it).
- **Magma's heat**: rock round magma world generation placed (melt or crystal mush, more than 6 blocks below the
  floor) takes the heat flowing out of it: the magma's temperature at the contact, falling off over a few blocks (2.5)
  towards the geothermal gradient. A chamber or conduit is held hot by its surroundings this way (no melt is pinned to
  a temperature), while melt that reaches the surface cools.
- **Measured** (GameTest `heat_field_cost`; a 14×3×14 slab between a wall of heaters and a wall of coolers, 180
  ticks): 592 members updated per tick, 11.5 block-state changes per tick, 1.15 ms/tick mean (2.5 before the
  optimisations below), 18 ms worst (the first tick, which reads the surroundings and their climate). The solver alone
  on the same slab (`HeatSolverTest.slabCost`) costs 0.55 ms/tick (0.71 before dropping a redundant wake); the rest is
  block-state updates and reading the world. Optimised: each awake member's faces (neighbour, conductance, a
  reservoir's temperature) are looked up once a tick into flat arrays, rather than in hash maps every pass and
  sub-step. Next: flat arrays per region kept between ticks, coarse regions for uniform blocks, the GPU.

## Inspector
Debug, for players allowed to use cheats: key **I** (Debug category) toggles it. Look at an organism within 24
blocks and a panel beside the crosshair shows:
- its id and species, and its gametes as an icon (♀ eggs, ♂ sperm, ⚥ both, ○ none);
- its sex (with the chance of being female; "-" for an asexual organism, whose sex switch matters only through its
  network) and each morph switch's category as a letter (A, B, ...; "?" before
  the first thinking step);
- energy, stomach, fat, damage (overall), network damage and cancer burden as bars (red mark: stomach stretched past
  capacity);
- its gut (blind with its phase, through, or no stomach at the mouth), an everted stomach, and its suppression and
  immunity;
- its organs (stomach chambers, intestine, hearts with their rate), its repair investment and its age (shown only);
- each part's tissue damage and the nutrients reaching it, and each organ's damage;
- size, buoyancy (▲ rising or ▼ sinking speed) and crowding;
- the gene network's outputs as columns (including engulf);
- its digestive efficiency on each food (mats, plants, floating, detritus, prey) and "prey in reach";
- for jointed bodies, each muscle's activation and each part's developed size and condition;
- network and body size;
- its species: number and name, the species it split from, its split depth, its genome's ID and generation (mutations
  from its founder) and how many of the species live (in detail, and abstractly). Key **H** (Debug category) then
  highlights every member of that species nearby: members drawn bright yellow and opaque, everything else grey and
  faint; H again turns it off.

The client picks the organism from its own snapshot and asks the server for details twice a second.

## Reproduction
Splitting stays; broadcast spawning is added beside it. Neither is favoured by rule.
- **Genetic sex**: two traits decide whether an organism can make eggs and sperm (each at 0.5 or more): neither
  (asexual only), eggs, sperm, or both (hermaphrodite). Founders make neither, so sex has to evolve. The
  demonstration option `sexual` seeds hermaphrodite spawners.
- **Gamete traits**: egg size and count, sperm size and count, and an overhead per gamete.
  - A gamete carries the energy of its size (at body density); the overhead is spent on top of that.
  - Bigger and better-wrapped gametes last longer: 200 ticks + 60,000 × content + 100,000 × overhead.
- **When and what (plasticity)**: two gene-network outputs decide.
  - `spawn`: release, given the spawn-energy trait and at most every 10 s; the organism keeps 30% of its energy.
  - `sex`: for a hermaphrodite, high means eggs, low means sperm, in between both.

  Wired to age, energy, gut fullness or crowding (two new sensors: `gut` and `crowd`), these let sequential
  hermaphroditism or condition-dependent sex evolve.
- **Gametes** (`Gametes`, flat arrays): cheap particles drifting with the current field. Eggs sink a little; sperm
  swim weakly in random directions. There is no mate search: an egg and a sperm in the same block fuse if they come
  from different parents (no selfing) whose genomes are compatible. Mating range emerges from drift and lifetime.
  A gamete that times out or hits the ground is lost to the water's nutrients.
- **The zygote**: the egg and sperm's energy, a small body to match, and a recombined genome, then mutation as usual.
- **Recombination with historical markings** (NEAT):
  - every network node and link and every body node and connection has an innovation ID (`Innovations`, one registry
    per dimension, saved), given when that structure first appears; the same structural mutation appearing again gets
    the same ID, so lineages align;
  - traits come from either parent, one by one;
  - matching genes (the same ID) come from either parent;
  - genes only the egg's parent has are kept; those only the sperm's parent has are kept half the time, with the
    hidden nodes they need, within the caps;
  - muscle drives follow their network node across the recombination.
- **Compatibility and species**: gametes fuse only if their parents' genome distance is under the threshold
  (`organismCompatibility`, 4). The distance (`Genome.distance`) is:
  - genes only one has (raw up to 20 genes, then per 20 genes);
  - plus 0.4 × the mean difference of matching genes' parameters;
  - plus 2 × the mean trait difference.

  At the founders' mutation rate, one split apart is about 0.5, lineages about 15 splits apart on each side reach 4,
  and unrelated ones settle near 30. Species are kept incrementally, with stable IDs and a phylogeny (`SpeciesBook`,
  every census, 10 s): see [Species, ancestry and analysis](#species-ancestry-and-analysis-3-december-2026).
- **Report**: `/serilis organisms reproduction` shows the last censuses: living by mode, species, births by
  splitting and by fertilisation, the largest species' share, and gamete counts. `stats` includes gametes, species
  and births by mode.

## Population control
Numbers are held by deaths, not a cap, unless chosen otherwise (`Population.Control`):
- **Density** (crowding): living organisms are counted per 8×8×8-block cell each tick. Above the density limit (24 by
  default), nobody in the cell splits, and each pays a drain of crowding cost × 0.05% of its capacity per tick per unit
  of overcrowding (stress: oxygen, waste). An organism feeding flat out takes in about 0.25% a tick, so crowds starve
  back down; with unlimited food a cell settles at about twice the limit, with thin food lower.
- **Hard**: no splitting at or above the cap of living organisms in the dimension.
- **Both** (default): crowding, with the hard cap (20,000) as a fallback.
- Set them in the server config or live: `/serilis organisms control [density|hard|both]` (alone, it shows the current
  settings), `density <per cell>`, `crowding <cost>`, `limit <count>`. Commands save to the server config.

## Detritus
A layered block (1-8 layers, like snow) that piles up, so the dead cost nothing (`DetritusBlock`).
- **Settling**: only under water. The layer lands on the floor, then slides to a lower neighbour while that one is
  more than two layers lower (up to 8 steps), so piles spread across the floor instead of heaping against the shore.
- **Falling**: unsupported piles drop straight down (no entity), top up the pile they land on and stack what does
  not fit. Lava burns them.
- **Rotting**: each random tick (about 68 s per block), a layer goes with a chance of 1 in 40 at 20 °C, scaled by the
  microbes' rate (a Q10 of 2; in water a third as fast without oxygen), five times as often when mouldy; three times as
  often in the shallows (no water above) and four times out of the water; buried, only anaerobic decay. A lost layer puts 4 units of dissolved organic matter into the water, which plants
  take up and spread from. Under water a pile also uses oxygen as it rots (see
  [water chemistry](water-chemistry.md)).
- **Mould** (simple fungi, `mouldy=true`): rots its pile fast and creeps to neighbouring piles. It turns up by itself
  on a pile in any world (1 in 30 random ticks), barren ones included: simple fungi predate the first animals. Mouldy
  detritus from the creative tab starts it on purpose. No mushrooms yet.
- **Compaction**: buried or anoxic full piles turn to mudstone, black shale, limestone or peat over a few game days
  (see [life](life.md#detritus)).

## Bodies and muscles
Organisms can evolve bodies of several cuboid parts joined by muscles, after Karl Sims, "Evolving Virtual Creatures"
(SIGGRAPH 1994). Founders are still the original one-part blob, which keeps its original, cheaper model.
- **Body genome** (`Body`): a directed graph, not a list of parts. Nodes are parts:
  - half extents (relative; one can be very thin, down to 3% of the others, for fins, paddles and flaps: thin boxes,
    never planes);
  - a recursion limit (1-5);
  - hue and translucency offsets, so parts can differ in colour;
  - since format -10 (3 December 2026): tissue (water content, mineral skeleton), repeated units and a hydrostatic
    muscle (see Tissue and skeletons, Repeated units, Hydrostatic muscles below).

  Connections join a node to a node, possibly itself:
  - the face and point of the parent where the child attaches, the child's orientation and scale (chains taper or
    swell);
  - symmetry: none, mirrored (a bilateral pair, the whole subtree reflected), glide (mirrored and the copy shifted
    along the parent: alternating left and right) or radial (2-8 copies round the parent: triradial, tetraradial,
    pentaradial, octoradial forms all reachable);
  - the hinge axis and the muscle genes.
- **Growing the body** (`Phenotype`): expanded from node 0. A node connected to itself repeats up to its recursion
  limit, so a segmented body is one node and one connection. Parts are capped (`organismMaxParts`, 12). The parts'
  volumes are scaled to add up to the organism's size cubed, so energy, growth and splitting work as before whatever
  the shape.
- **Mutation**: each body gene drifts at the genome's mutation rate. Now and then a node or connection is added or
  removed, and nodes no longer reachable are dropped (at most 12 nodes and 16 connections, raised from 8 and 10 on 3
  December 2026 so distinct life stages and richer plans fit; the expanded parts stay capped at 12). One-part founders
  evolve jointed bodies this way. A mineral skeleton appears rarely where there is none, inside or outside and joined
  or free flip rarely, and repeated units now and then double or halve (segments duplicated or lost).
- **Muscles**: each joint is a hinge with a spring whose rest angle the muscle sets, between its relaxed and
  contracted angles. Activation follows the excitation the control gives it, no faster than the control allows.
  Holding a contraction costs energy: activation × strength × body surface × metabolism. The spring's stiffness is the
  stiffness gene × the strength gene (until 3 December 2026 strength only cost energy and did nothing: a bug) × the
  part's cross-section, fat, condition and damage, capped at 0.5 per tick² for stability.
- **Control** (`MuscleControl`): the single interface between control and body, the same with or without neurons. The
  only kind yet is `PreNeuralControl`, limited to what biology allows before nervous systems:
  - **slow**: ramping up takes at least 3 s and relaxing at least 8 s (time constants); genes can only slow them;
  - **local**: a muscle reacts to touch, flow past or chemicals (food) at its own part, or to a gene-network node's
    activity (a slow rhythm, if the network makes one);
  - **conducted**: the gene network runs in the core part, and its signal reaches a joint through the tissue, lagging
    about 1 s per joint from the core. A contracting muscle excites the muscles sharing a part with it the same way
    (epithelial conduction, decremental). Distant parts can't contract in step.

  Cilia stay the main way to move. A neuron controller will replace the control later, without touching bodies or
  muscles.
- **Water** (`BodyPhysics`), with no fluid simulation:
  - Each part's three face pairs meet the water with their area and their velocity along the face normal: the part's
    own motion, the body's, minus the current.
  - Drag is `area × (0.00001 v + 0.5 v|v|)`. The quadratic term carries it, as real water does at these sizes (tens
    of centimetres, Reynolds numbers in the thousands). Drag linear in velocity alone would make any back-and-forth
    stroke go nowhere however it is timed (the scallop theorem); the quadratic term is what turns a fast power stroke
    and slow recovery into net thrust. The linear term is a small damper, about three times real viscous drag.
  - Internal motion keeps the centre of mass still. The summed drag moves the body, solved semi-implicitly so thin
    fins (large faces, little mass) stay stable, and the drag torques turn it.
  - The current carries every part alike, and cilia and buoyancy give the body a slip speed through the water; both
    move it directly, as for one-part organisms, and the physics adds only what the muscles do. With still muscles a
    jointed body moves exactly as a one-part organism would.
- **Contact** (full physics only):
  - Every part collides with solid blocks. Each part is tested as a box (its centre, 8 corners and 6 face centres)
    against a small grid of the blocks around the body; the grid is re-read when the body moves on, and every 10
    ticks for placed or broken blocks. In open water a body skips the test entirely.
  - A point moving into a block gets an impulse on the whole body, its mass and its inertia about the centre of mass.
    All contacts are worked out from the same incoming motion and averaged, so a resting body's supports share the
    load and their torques cancel. A contact on a fin therefore moves and turns the whole body, and the contacting
    part's joint is braked.
  - Approach is stopped, with a small bounce (restitution 0.2) only above 0.01 blocks/tick; resting contact doesn't
    bounce. Sliding is resisted by friction (0.6 × the normal impulse).
  - Contact makes no motion of its own: a still body on the floor stays put (tested). Pushing off the floor works
    only through muscle motion, which pays its usual cost.
  - A part inside a block (say, one placed on it) is pushed out the shortest way to open space, searching up to 3
    blocks if it is buried.
  - `organismPartCollisions` (on) turns it off; simplified bodies always use the centre-only bounce.
  - Parts more than a block across are tested at a lattice of points over their surface, at most half a block apart
    (a long frond or rod no longer sinks through a block that falls between its corners and face centres).
  - A thick (shortened) hydrostatic part grips harder (friction × 1/stretch, 0.4-2.5×): the anchoring a peristaltic
    wave needs.
  - What touches: each part records whether anything solid touched its box (touch-driven muscles read it; before, touch
    was read at the part's centre, which collisions keep out of blocks, so it hardly ever fired) and the area resting on
    the floor (points within 0.03 blocks above it).
  - While a body touches something (and for 40 ticks after), the simplified model's averages aren't measured: the
    velocity then holds the contacts' answer to the current and sinking pressing it against a wall or the floor, which
    the simplified model would otherwise have carried on as swimming, in the body's frame, wherever it went.
- **Development**: a body node can tie its part's size to a gene-network node. The part goes from its minimum size
  (a gene, down to nothing since 3 December 2026: a part absent at birth, a speck of 1% in the physics, which grows
  when its node turns on) when the node is off to full size when it is fully on. Parts can therefore appear, grow or
  shrink later in life, with age, energy, sex or any morph through the network. Children attached to a growing part
  move out with it, and size changes the part's mass, drag and contacts.
  - **Growing** costs energy for the new tissue, as growing the whole body does (half its energy capacity per
    volume). A full change takes a few minutes.
  - **Resorbing** (shrinking) is four times slower and gives back only a fifth of the tissue's energy.
  - **Condition**: each part has one, from 0 (fine) to 1 (weakened). It rises while the part is resorbed (losing a
    quarter of its size: fully weakened) and recovers over about 100 s once shrinking stops. A weakened part's
    muscle is weaker (down to 40%) and costs more; health and defences will read it once they exist.
  - A smaller part also has a thinner, weaker muscle (strength follows its cross-section).
  - The inspector shows each part's size and condition.
- **Saved state**: everything that moves is saved and restored, so an organism resumes exactly as it was:
  - joint angles and speeds, muscle activations and excitations;
  - conducted signals and the rhythm as it had reached each joint, and what each part sensed;
  - last tick's pose, part sizes, orientation, spin and the muscles' velocity;
  - the simplified model's averages;
  - diet tint, pending waste, spawn timer, sampled current, and the sex and morph values.
- **Two levels of detail**:
  - **Full physics**: within `organismFullPhysicsRange` (64) blocks of a player.
  - **Simplified**: farther away, one body moving with its average muscle-driven swimming and spin (measured,
    body-relative, over the last ~20 s of full physics), at the average muscle cost; the pose freezes. Halves of a
    split inherit the averages. Bodies never seen in full use a calibration per body plan: 1600 ticks of full physics
    in still water with a slow square-wave rhythm, so their estimate is rough (within a factor of a few in tests).
- **Demonstration bodies**: `/serilis organisms spawn <count> <radius> <plan>`. Each comes with a slow sawtooth rhythm
  in its gene network, about 45 s: a hidden node that climbs and resets. The plans:
  - `worm`: five tapering segments, swimming by a wave that crawls down the body;
  - `paddler`: a body and a mirrored pair of thin rowing paddles;
  - `radial`: a flat disc with five thin flapping arms;
  - early animals (3 December 2026; see below): `crawler`, `frond`, `dickinsonia`, `tribrachidium`, `cloudina`,
    `namacalathus`, `medusa`, `medusa4`.
- **How fast muscles move them** (cilia off, still water, 5 minutes): from about 0.2 blocks (paddler, radial) to 0.7
  (worm), against 0.06-0.4 with symmetric strokes. Cilia move an organism about 0.02 blocks a tick, roughly 100 times
  faster. That is the point before neurons: muscles bend, flap and row slowly.

## Hydrostatic muscles (3 December 2026)
Worms, anemones and early bilaterians move with a hydrostatic skeleton: fluid in a closed body, circular and
longitudinal muscles round it.
- **Gene**: per body node, `hydro` (-1..1; + circular, - longitudinal, 0 none) and its range (how far the part stretches,
  0.05-1 as a ratio). Excited by the same excitation its joint's muscle gets (`MuscleControl`; the core's from its
  children's contractions, conducted), a circular muscle makes the part longer and thinner, a longitudinal one shorter
  and thicker: length × (1 + range)^(hydro × activation), the other two extents × 1/√ of that, so the volume stays the
  same. The shape follows over a few ticks (the fluid moving).
- **Costs and wear** as joints' muscles do (activation × |hydro|, weaker and costlier in poor condition); the core's
  wears with its cilia's.
- **Crawling**: a contraction wave along a chain of hydrostatic segments moves a worm along the floor: a stretched,
  thin segment slides, a short, thick one grips (friction × 1/stretch), the anchoring soft-bodied worms rely on.
  `EarlyAnimalsTest.aPeristalticWaveCrawlsAWormAlongTheFloor`: the `crawler` under a wave goes 6.6 blocks in 4000 ticks
  on the floor, 0.9 in open water (stretching at constant volume pushes little water), a plain worm under the same
  wave 0.001.
- **Stiffness**: a pressurised part is stiffer against bending (× 1 + 2 |hydro|).
- An outer skeleton holds a part's shape (its range × 1 − mineral).
- **Drawn** as it is: the parts' sizes along their three axes are sent as they are now.

## Tissue and skeletons (3 December 2026)
Per body node, so a lineage can make one part jelly and another shell:
- **Water content** (0-0.95: jelly, mesoglea). Cheap volume: energy capacity and basal upkeep scale with
  `0.25 + 0.75 × the living (non-water) share` of the body, so a mostly-water medusa holds and burns about a third of
  what a solid body of its size does, and grows as cheaply. Nearly neutral: its excess density over water falls with
  the water in it (tissue 0.4% × (1 − water)). Weak muscles (× 1 − 0.7 water), but elastic recoil: a watery joint
  springs back towards rest faster than its muscle relaxes, and 40% × water of its muscle's cost comes back (bell
  rowing is cheaper). Poor prey (its tissue holds little).
- **Mineral skeleton** (0-1; at 1, a fifth of the part's volume is mineral, calcite at 2.7 times water's density):
  - *inside or outside*: rods and spicules, or a tube or shell (since format -12 an outer skeleton is the shell cover
    of the skin, and the inner one has a kind: see [Skin, skeletons, mouths and joints](#skin-skeletons-mouths-and-joints-3-december-2026));
  - *joined or free*: a free element (a floating bone, like whales' and dolphins' pelvic bones) supports its part
    without articulating with its neighbours'.
  - **Costs**: growing tissue costs × (1 + 5 × the mineral's share of the body), its upkeep 2 × that share × basal.
  - **Weight**: mineral sinks (excess density 1.7 × its share): a shelled body sinks whatever its regulation.
  - **Protection**: armour per part (outer skeleton 1 × mineral, inner 0.3 ×), `Phenotype.armour`; since format -12
    bites read it (see below). An outer skeleton covers its part's cilia.
  - **Proportion**: a joint gives under its load (`BodyState.sag`): the weight of a body resting on something solid
    and the water's push on a body held against a current, as a moment about the hinge (taken as the part would stand
    unbent: small deflections, as beam theory has it, so a bend never feeds itself) over the part's bending stiffness,
    rigidity × width × thickness³ / length. Soft tissue's rigidity is 0.015, a full skeleton's 3 (× 0.7 outside), a
    hydrostatic part's × 1 + 2 |hydro|, so slender soft parts sag and bend over in currents while supported ones stand:
    a stalk 1.5 blocks tall and 0.1 thick in a current of 0.03 bends 1.3 rad soft, 0.11 mineralised
    (`EarlyAnimalsTest.skeletonsHoldTallPartsUpInACurrent`). A free body isn't bent (it sinks and drifts as a whole).
  - **Joints**: where mineralised parts meet across a joint and both articulate, the joint is stiffer (× 1 + 3 ×
    the lesser mineral: a lever, faster and stronger strokes) and stops 0.2 rad past its muscle's range (joint limits).
    Free bones give support without either.
- **Exposed for the next wave** (skin breathing, feeding through the underside, attachment): per part
  `BodyState.surfaceArea`, `volume`, `extent` (now: developed, units grown, stretched) and `floorContact` (area resting
  on the floor, blocks², from the last contact check; full physics only), `Phenotype.surface` and `volume` at full
  growth. One-part organisms have no `BodyState` (their contact is their underside when on the floor).

## Repeated units and growth (3 December 2026)
- **Units**: a body node can be a repeated module of 1-128 units along its own x (segments, isomers, branches): one
  physical part (the 12-part cap holds) whose length is the unit's length × the units, drawn as the units (grouped past
  24 to a part). Units are cheaper than parts: no joint, no extra physics.
- **Glide**: units can be drawn in left and right rows shifted by a share of a unit (Dickinsonia's offset isomers,
  rangeomorph branches); a mirrored connection can shift its copy along the parent (glide symmetry of whole subtrees).
- **Growth by adding units**: a node's unit growth gene (0-1) has that share of its units added as the organism grows
  (the rest from birth), in step with its size against its maximum: indeterminate growth along a chain, as segmented
  worms and fronds grow. New units cost what new tissue costs and are not taken back.
- **Parts appearing after birth**: see Development above (a part can start from nothing).
- Very long parts are capped at 3 × the organism's size along any axis.

## Early animals: body plans (3 December 2026)
Nothing is specific to one form; demonstration presets show the range is reachable (`EarlyAnimalsTest`: each built and
run for 400 ticks of full physics on a floor at sizes 0.15, 0.4 and 0.8, staying finite, attached, on the floor):
- `frond` (rangeomorph, Charnia): a holdfast, a stalk of three pressurised segments, a gliding pair of branched blades
  (repeated units, alternating) on each: ten parts, sessile-ready (nothing moves it).
- `dickinsonia`: one flat oval part of 32 glide units, 60% of them added as it grows.
- `tribrachidium`: a low disc with three arms round it.
- `cloudina`: six nested funnels with a mineral wall outside.
- `namacalathus`: a mineralised cup on a mineralised stalk from a holdfast.
- `medusa`, `medusa4`: a jelly bell (95% water) with eight or four watery flaps rowing on the rhythm.
- `crawler`: five hydrostatic segments with circular muscle, crawling by peristalsis.

## Sounds (3 December 2026)
The organisms are heard, quietly, from what they are actually doing (`client/organisms/OrganismSounds`, rules in
`OrganismSoundRules`). There are no entities to hang sounds on, so the client listens to the snapshots it already
gets, once per snapshot (5 a second).
- **What makes a sound**:
  - *cilia beating* (cilia beat level 1-3 in the snapshot): a soft fluttering hiss, repeated with gaps while they
    beat (real cilia beat 10-40 times a second in metachronal waves);
  - *a stroke*: the first snapshot of a contraction (the muscles' summed activation rising), after at least a second
    without one, so one sound per stroke and one for a wave of joints contracting down a body. It plays as that
    snapshot's motion starts to be drawn. Bodies with a 45 s rhythm (medusa, paddler, radial) stroke about every 48 s
    (`OrganismSoundCalibrationTest`);
  - *crawling or stretching* on the floor: a faint scrape while the muscles of a body lying on something solid work;
  - *feeding*: a squelch when food went into the stomach in the last two snapshots, or as a stomach is everted;
  - *engulfing*: a gulp when an organism vanishes alive from the snapshot right beside a bigger one;
  - *bubbles*: a blind gut starting to expel, and now and then from an active body (more while feeding);
  - *the surface*: a plop crossing it, and a softer one rising to it and stopping just under it.
- **Size**: loudness about size^1.2 (`gain`: 0.2 for a 0.15-block founder, at most 0.8), pitch about size^-0.35 (1 at
  0.3 blocks, 1.3 for a founder, 0.7 at 0.8 blocks, within Minecraft's 0.5-2), and range 2 + 12 × size blocks (about 4
  blocks for a founder, 12 for a big body), fading as 1 − (distance / range)² on top of Minecraft's own fall-off.
- **Characteristics change the timbre**: a jelly body (less than half living tissue) pulses softly and lower instead of
  stroking; a mineral skeleton clicks with each stroke and scrapes brighter; a part of six or more repeated units
  ripples (a quickening run of tiny strokes).
- **Water**: the clips are muffled (low-passed) as heard underwater. Between a listener in air and a sound in water
  (or the other way) 90% is lost: the impedance mismatch reflects nearly all sound at the surface (about 30 dB; kept
  to 20 dB so life is still noticed from a boat). Plops are at the surface and heard both sides.
- **Budget**: only the nearest `organismSounds.nearest` (24) organisms within 14 blocks are listened to (a heap, no
  allocation), each kind of sound has a cooldown per organism, at most `organismSounds.maxPlaying` (8) play at once and
  three start per snapshot. Client config (`serilis-client.toml`): `organismSounds.enabled`, `organismSounds.volume`
  (0-2, 1 is the subtle default), and the Friendly Creatures volume slider applies. F3 has a line: organisms listened
  to, sounds playing and started, and the time per snapshot. Costs measured (`OrganismSoundCalibrationTest.costsAreSmall`):
  picking the nearest 24 of 5000 organisms 0.024 ms; on the server, the flags for 1000 organisms 0.21 ms a snapshot
  per player (two small hash lookups each).
- **Synced for it** (network protocol 10; the record's size is unchanged): the flags byte (`OrganismFlags`), until
  then only the dead flag, now also the cilia's beat (2 bits), food just swallowed, a blind gut expelling, jelly,
  skeleton and muscles contracting. Contraction is sent because the client can't see it: part offsets and orientations
  are quantised (1/256 block, 1/127), and a 3-second contraction moves a part less in one snapshot than the rounding
  does as the body drifts and turns. Swallowing and contraction are tracked per organism on the server (last value and
  when it last rose), the same answer for every player in a tick.
- **The clips** (`assets/serilis/sounds/organism`, 48 of them, 4-15 KB each) are synthesised by
  `src/assetgen/.../SoundGen.java` (`gradlew generateSounds`, needs ffmpeg with libvorbis; the clips are committed,
  so building doesn't): cilia are band-limited noise modulated by two slightly detuned beat waves; strokes a low-passed
  noise burst with a falling cutoff over a damped low thump (jelly: slower, duller); clicks impulses ringing a stiff
  high resonance; scrapes stick-slip pulses with grit; squelch and gulp noise through a resonance swept upwards (liquid
  drawn through an opening) ending in a pop; bubbles and plops van den Doel's bubble model (a sine at the Minnaert
  frequency, 3.26 kHz·mm / radius, damped and rising in pitch as the bubble nears the surface). Several variants each,
  and pitch varies ±7% each time.

## Attachment, filtering, surface feeding, oxygen, the shore, temperature and cell profiles (3 December 2026)
Genome format -11 (older genomes load unchanged: their networks are remapped to the new nodes, the new traits take
defaults that change nothing, and every lineage before is an animal). New network nodes: the `oxygen` sensor (the share
of its oxygen demand it meets), the `touch` sensor (resting on something solid) and the `attach` output. New traits:
plankton digestion (`DIET_SUSPENDED`), `HOLDFAST`, `FILTER`, `SOLE`, `CUTICLE`, `THERMAL_OPTIMUM` and
`THERMAL_BREADTH`; founders have none of the first five (0) and a 10 °C window round 15 °C (or the water they are seeded
in). Saves keep each organism's attachment, body water and oxygen (`life`), and the network layout their activities
were saved in.

### Attachment
- **Settling**: with the `attach` output on and something under it (the floor contact a jointed body measures, or a
  one-part body's underside when it rests on the floor), it holds on. Cement costs 1% of its energy capacity; a holdfast
  costs upkeep (0.05 × basal × the gene). Settling of drifting young is therefore the network's call: link `touch` to
  `attach` and it settles where it lands.
- **Held**: it doesn't drift, sink or swim. Its cilia keep beating and pump water past it instead (see filtering);
  a jointed body's parts still move about it (fronds sway, a polyp flexes).
- **Holding against the current**: the holdfast holds 0.004 × (0.1 for mucus + the holdfast gene) per block² of contact
  (× 1.5 for a rigid wall: cemented); the water pushes 0.5 v|v| × its frontal area (a quarter of its surface, as the
  body physics has drag). A tall frond on a small holdfast catches much and holds little. Past its hold it is torn
  off (its core's tissue damaged by 0.1 × the holdfast gene: a strong holdfast ripped out tears tissue, mucus lets go
  cleanly) and can't settle again for 100 ticks (the holdfast grows back). A founder blob with mucus alone holds to
  about 0.027 blocks a tick of current, with a full holdfast past 0.08 (`LifeTest.aHoldfastHoldsAgainstTheCurrentUntilItIsTornOff`).
- **Letting go**: when the output falls (say the network wires hunger against it), out of the water, or with nothing
  under it. The halves of a split: the parent stays held, the other half drifts off (buds, fragments, young).

### Food in the water and on the floor
- **Suspended food** (plankton and marine snow) is a sixth kind of food (`Habitat.Food.SUSPENDED`, with its own diet
  trait), not floating algae or detritus: catching and digesting fine particles is its own apparatus and enzymes, so a
  filter feeder and a grazer trade off as other specialists do.
- **Filtering** (flexible phagotrophs with a mouth and room in the stomach, that can digest plankton at all): cilia at
  full beat pump 0.017 blocks³ of water per tick per block² of surface (sponges pump their own volume every few
  seconds), times the cilia's beat, power and how well they work here; a held body also gets the current through its
  frontal area. It catches 5% (mucus) plus 75% × the `FILTER` gene of the food in that water (`Habitat.filter`, which
  takes it out of the water's chemistry); the filter costs upkeep (0.2 × basal × the gene) and takes room from the
  cilia (swimming × 1 − 0.3 × the gene). Into the stomach as suspended food; what doesn't fit goes back as waste.
  Founders can't digest plankton, so they don't keep it.
- **Microbial mats** (hot springs' algal and ochre mats, and living stromatolites: the Early Ediacaran's shallow-sea
  matgrounds) are now finite: 8 units of food a block when grown (half of what is grazed is food, the rest sediment
  and slime), grazed bare under 0.2 (no food there), growing back in about a game day. Kept in memory with the other
  eaten food (it resets on a restart); a grazed-bare block looks the same.

### Feeding through the surface
- **Dissolved organic matter** through the skin, in proportion to its area (an osmotroph's whole surface absorbs; other
  skin a sixth as well, which is what one-part founders took in before).
- **The sole**: enzymes secreted from the underside into the mat or detritus it lies on, what dissolves absorbed
  (placozoans do this; Dickinsonia probably did: its "footprints" are feeding traces). 0.02 energy units per tick per
  block² of floor contact at full feed output, keeping 0.85 × 0.85 of the eater's efficiency (the rest leaks into the
  water as dissolved matter), enzymes costing a little. Osmotrophs always (with their own broad efficiencies: detritus
  0.8, mats 0.7, the rest 0.6, no plankton); flexible phagotrophs by the `SOLE` gene (with its upkeep). No stomach is
  involved: the everted stomach is a different thing (a mouth's stomach pushed out).
- **Light** (phototrophs): 0.008 units per tick per block² of upper surface at full light (0.003 until the nucleation
  fixes of the same day) (`Habitat.light`, the daily
  mean: water dims it), and the oxygen it makes (a gram per unit) covers its own breathing first; the rest goes into the
  water (`Habitat.photosynthesise`). Ashore, only while moist.
- **Chemicals** (chemotrophs): 0.004 units per tick per block² of surface where reduced chemicals are strongest
  (`Habitat.chemicals`: massive sulfide and sulfur at vents, sinter and travertine at hot springs, ochre mats at iron
  seeps, polymetallic nodules; per 4-block cell, counted every 6000 ticks), as long as there is oxygen to burn them.
- **Each part feeds itself**: what a body takes in through its own surface needs no delivery, so the share of its
  upkeep fed that way (`selfFed`) adds to every part's nutrient supply: a flat body living on its skin and sole needs no
  heart.

### Oxygen
- **Demand**: what it burns aerobically each tick (upkeep, swimming, muscles), a gram of oxygen per energy unit (the
  water chemistry's unit). A phototroph's own production covers it first.
- **Supply through the skin**, part by part: at most 1.7e-4 × the water's oxygen (share of saturation) × the part's
  surface ÷ its diffusion distance (half its thickness) grams a tick, the distance shortened by circulation (× 1 + 2 ×
  what hearts and moving muscles or cilia deliver). This is Harvey's limit for skin breathers: the thickest body that
  can live on diffusion grows with the square root of the oxygen and shrinks with the square root of the metabolism,
  so thin, flat and small bodies manage and thick ones need circulation (real flatworms and placozoans are thin for
  this reason). A founder blob breathes freely to about 0.6 blocks at full metabolism in saturated water (`LifeTest`: a
  0.8-block cube meets 86% of its demand, a flat sheet of the same volume all of it). A cuticle slows uptake (× 1 − 0.6 ×
  the gene); the skin's covers decide how much of it passes gas (shell none: see below). Gills are for later.
- **The water gives what it has** (`Habitat.breathe` draws on the water chemistry: dense crowds and rotting pits run it
  down).
- **Short of oxygen**: the share not met is burnt anaerobically at five times the cost (fermentation yields a small
  share of what respiration does), repair slows with it (it runs on aerobic energy), and each part short of it wears
  (4e-4 × the shortfall² a tick). Hypoxic water kills over time or keeps organisms out (`LifeTest.hypoxicWaterKills`:
  40 founders on mats, living after 5 minutes at 100% / 30% / 3% of saturation: 151 / 160 / 1, with 39 deaths short
  of oxygen at 3%; a small founder still breathes all it needs at 30%, as thin animals tolerate mild hypoxia).
- The network reads it (`oxygen`), so lineages can evolve to leave hypoxic water.

### The shore: stranding, drying and suffocating
What kills a soft animal on a beach? For skin (and gill) breathers it is a mix, as the question guessed, but not of
"oxygen running out" in the usual sense: air holds about thirty times more oxygen than water. The body loses water
through its surface; as it dries, the moist surface it breathes through collapses and dries too (gills stick together,
skin stops passing gas), so its uptake fails although the air is full of oxygen; and in the sun it overheats. Water
loss decides how long it has; the failing exchange surface and heat finish it. Here:
- **Water loss**: 1e-5 × its surface per volume (per block) × the air's drying power × (1 + the sun) of its body water
  per tick (`Habitat.drying`: about doubling every 11 °C from 15 °C, faster in wind, 0 or less in rain or spray, which
  re-wet it). A rigid wall keeps 30% of the loss, a cuticle cuts it by up to 90%; a big body has less surface for its
  volume. Jelly has no barrier at all, so watery bodies dry as fast as any (and their bells collapse).
- **Desiccation**: below 75% of its water every tissue, muscle and organ wears (1/1200 a tick at 40%, the old constant
  wear, in proportion below 75%).
- **Breathing ashore**: a moist skin takes up three times what it would from saturated water, but only while moist (full
  at 80% of its water, none at 45%), and a soft body's exchange surfaces collapse out of the water (half); a rigid wall
  keeps its shape. As it dries its oxygen falls, and the anaerobic cost and hypoxic wear follow.
- **Heat**: its body is the air's temperature, plus 12 °C in full sun (`Habitat.sun`), less up to 6 °C cooling by
  evaporation while moist; past its thermal window it takes damage (see temperature).
- **Thrown ashore**: waves (`Habitat.waves`: storms 1, rain 0.6, else 0.25, more in wind) throw a drifting organism
  (not held fast) within two blocks of the surface up on a beach beside it (open air on solid ground at the water's
  top or a block above, up to two blocks away), with a chance of 0.0002 × the waves per tick (0.001 until the shore fix below). Stranded at the water's
  edge, spray re-wets it and the swash carries it back with 0.0005 × the waves per tick.
- **Not by climbing over the edge** (fixed 3 December 2026): the medium was checked only for the cell a body moved
  into, so a floater rising through the surface while drifting sideways went straight from its water cell into the
  air above the beach beside it (diagonally past the bank's corner); buoyancy and a current towards the shore did this
  to nearly every floater pressed against a beach (28 of 30 in the beach GameTest, 2 thrown by waves). Now the surface
  stops the rise first, as it stops a rise straight up, and the sideways move is judged at the water's level (into the
  bank: a bounce). A body lying on the floor whose top reaches over the bank's edge may still get out (crawling up a
  slope, the real way), but with a block for a step that is rare: none of 10 big worms or blobs in shallows a block
  deep did in 2.5 minutes (`ShoreAndFloorTest`). 30 floaters pushed against a beach for 5 minutes: none out in calm
  water; with waves 0.25, 27 thrown up (16 still out at the end), none climbed out.
- **Measured** (`LifeTest.strandedOrganismsDryOutAndSuffocate`, ticks to death of a stranded founder blob, 0.15
  blocks): mild shade at 15 °C 1902 (about a minute and a half), hot sun (25 °C, twice the drying) 718, rain (kept wet)
  still alive at 20,000, a full cuticle 11,310, a 0.6-block blob 4694, a jelly medusa (0.4 blocks) 2574. At death its
  body water is under 75% and its moist skin has stopped breathing.
- **A reason to adapt**: a lineage with a cuticle (or a wall, or a bigger body) survives longer on the shore, at the
  cost of upkeep and poorer breathing in the water.

### Temperature
- **Traits**: a thermal optimum and a breadth (founders: 15 °C, or the water they are seeded in by
  `/serilis organisms spawn`; 10 °C wide). A wider window costs upkeep (0.05 × basal per 10 °C).
- **Metabolism** × 2.5^((T − optimum)/10) (Q10 of 2.5, within 0.25-4): upkeep, muscles and wear all scale with it;
  colder is slower and cheaper, warmer faster and dearer.
- **Performance** (cilia, bites, the sole, light): full from 0.5 × the breadth below the optimum to 0.3 × above,
  nothing at the breadth above (heat is the sharper edge, as in real thermal performance curves) and twice it below.
- **Damage** past the breadth above (3e-4 a tick per breadth of excess) and past twice it below (half that).
- The temperature is `Habitat.temperature` (the water's; ashore the air's, with sun and evaporation). The temperature
  work of this wave makes it real in the world; organisms only respond to it.

### Cell profiles
Each lineage has a cell profile (`CellProfile`, in the genome, inherited from the egg's parent, never mutated): trophic
mode, wall and growth. Every lineage before format -11 is a phagotroph with a flexible membrane and determinate
growth (animal-like). What each changes:
- **Phagotroph** (animals): a mouth, the stomach, filtering, engulfing, everting, the sole gene; only with a flexible
  membrane (a walled cell can't take in particles: a walled phagotroph can't feed at all).
- **Osmotroph** (fungus-like, perhaps the vendobionts): no mouth, engulfing or filtering; digests the mat or detritus
  under it through its sole and absorbs dissolved matter through its whole skin.
- **Phototroph** (plant-like): lives on light on its upper surface; nothing through a mouth.
- **Chemotroph**: lives on reduced chemicals seeping out; nothing through a mouth.
- **Rigid wall**: no cilia, no muscle contraction (joints stay at rest), no engulfing; every joint 20 times stiffer
  against its load (it stands up in currents and bears its weight), holdfast cemented harder (× 1.5), water loss on
  land 30%.
- **Modular growth**: grows whenever it has energy to spare (above half its capacity, faster the more), whatever its
  network says, to twice its genetic size (at most 0.8 blocks), and fragments at its split size of that; units are
  added as for growing bodies. Determinate growth is the network's `grow` output, as before.

### Nucleation
In worlds whose period allows it (`Period.nucleation()`: the Early Ediacaran) multicellular organisms arise from the
world (`MatNucleation`): every second a few sea floor columns within 48 blocks of each player are sampled; where the
floor is a microbial mat with at least five mats among its eight neighbours, under water with at least 60% oxygen and
0.2 units of food (suspended plus dissolved) a block, the sample starts a colonial cluster with the configured chance
(`organismNucleationRate`, 0.1; `organismNucleation` turns it off). A cluster (`Nucleation`) is 2-4 identical units
(one body node of repeated units, about 5 cm each), a random cell profile, founder traits jittered a little, its
thermal optimum the water's, and a simple network: feed where there is food, grow when fed, split when full, beat its
cilia a little, turn now and then, and attach on touch as strongly as a random link says. Nothing decides which
survive but the rules above. `/serilis organisms spawn <n> <r> cluster` seeds clusters anywhere (any period); founders
seeded by commands work as before (acclimated to the water).

`LifeTest.nucleatedProfilesSortThemselvesOut` (made realistic 3 December 2026; the first version used a still pool
with unlimited detritus and no predators, where 10 of 16 profiles lived): a tidal flat, a lit channel 3 blocks deep
and 16 wide with a 16-block patch of detritus floor at its head (finite: 3 units a block, grazed down, settling back
as marine snow at 0.0004 a tick), then 144 blocks of bare channel in dim water (light 5%), and a tidal current along it
(60 cm/s at the peak of a 10-minute tide, over a residual drift of 0.004 blocks a tick downstream). Plankton (0.3 a
block) and dissolved matter come with the water. Founder grazers and predators are kept on the patch (those carried
off are replaced every 20 seconds: 15 grazers, 3 predators; their young stay). 8 clusters of every profile together, as
nucleation makes them side by side, and 8 settling filter feeders; twice (two seeds), living after 1 / 10 / 20 minutes:

| Profile (kind) | 1 min | 10 min | 20 min |
|---|---|---|---|
| phagotroph, flexible, determinate (animal-like) | 14 | 1 | 1 |
| phagotroph, flexible, modular (animal-like) | 15 | 0 | 0 |
| phagotroph, rigid, determinate (walled phagotroph) | 1 | 0 | 0 |
| phagotroph, rigid, modular (walled phagotroph) | 1 | 0 | 0 |
| osmotroph, flexible, determinate (fungus-like) | 13 | 6 | 0 |
| osmotroph, flexible, modular (fungus-like) | 15 | 5 | 0 |
| osmotroph, rigid, determinate (fungus-like) | 16 | 7 | 3 |
| osmotroph, rigid, modular (fungus-like) | 13 | 5 | 4 |
| phototroph, flexible, determinate (plant-like) | 15 | 3 | 0 |
| phototroph, flexible, modular (plant-like) | 14 | 0 | 0 |
| phototroph, rigid, determinate (plant-like) | 12 | 2 | 4 |
| phototroph, rigid, modular (plant-like) | 16 | 3 | 0 |
| chemotroph (all four) | 2-6 | 0 | 0 |
| filter feeder (founder animal, settling) | 16 | 11 | 27 |

12 of 16 profiles are gone by 20 minutes. Walled phagotrophs and chemotrophs starve within a minute; the soft ones
are torn off by the tide (mucus holds to about 0.027 blocks a tick, a wall's cement half as much again) and carried
into the dark channel, or eaten; the walled osmotrophs (fungus-like) on the detritus and a walled phototroph in the
light hold on, as do the filter feeders, which breed on the plankton. In calm water the soft osmotrophs do well too
(the first, still-pool version). Two costs were made physical for this (both 3 December 2026): new walled tissue costs
40% more to grow (`WALL_GROWTH`: cellulose and other wall polymers are a third to half of a walled cell's dry mass),
and light at full strength gives a phototroph's upper surface 0.008 units a tick per block² (`PHOTO`, from 0.003:
about four times the basal upkeep of the tissue under it, as macroalgae and mats photosynthesise 3 to 10 times what
they respire in saturating light; at 0.003 a phototroph only just paid its upkeep and couldn't make up any loss).

### Reports
- `/serilis organisms stats` adds: living per kind (animal-like, plant-like, fungus-like, chemotroph, walled
  phagotroph) and per profile, how many are held fast (settled, torn off), ashore (thrown up by waves, carried back),
  deaths short of oxygen and of heat ashore, clusters nucleated, food filtered and digested through the sole.
- The census report (`/serilis organisms reproduction`) gives the living per kind at each census.
- The inspector (and `inspect`) shows the cell profile and kind, whether it is held fast, the oxygen met, body water,
  temperature against its optimum with its performance, and the share of its upkeep fed through its surface; the
  network's `att` output and the `sus` (plankton) digestion bar.

### Cost
Core (`TickProfileTest`, 1000 founders in the 64³ tank with food, 3000 ticks after 400; the code before and after run
on the same machine an hour apart while other agents built, so ±15% noise): blobs 0.48 → 0.45 ms/tick, five-part worms
(full physics, part collisions) 3.13 → 3.65, crawlers 3.56 → 3.95, medusas 4.72 → 4.76. Per thinking step every
organism now reads the water's oxygen and breathes (two cell lookups in the world), the waves (cheap), and works out
its parts' oxygen (a loop over its parts); jointed bodies pay most of the rise. A tank habitat has no dissolved matter,
so the skin's area is worked out only where something needs it. In the world (GameTest `organism_tick_cost`, the
commit before and after run one after the other, three runs after; very noisy with other builds on the machine):
1000 blobs 1.00 → 1.04-1.27 ms/tick, 1000 worms with full physics and part collisions 7.1 → 5.1-8.2, centre-only 4.2 →
2.7-4.6, simplified 1.47 → 1.71. Nucleation samples cost a handful of block reads a second per player.

The worms' rise, measured again (3 December 2026, fixes): the organism code of the commit before this work and after
it, compiled side by side and run alternately in fresh JVMs on the same load (worms only, 3000 ticks, four rounds
each): 3.29 → 3.42 ms/tick (about 4%, inside the run-to-run spread of ±0.2); most of the 3.13 → 3.65 above was noise
between sessions. The JFR profile has the jointed physics (full model, contacts, pose, muscles) at about two thirds
of the tick and the new per-step work (breathing, temperature, contact, surface feeding) at 2-3%. Recovered without
changing behaviour (same positions and energies to the last digit): the fat swelling worked out once per part instead
of per face in the full model, each part's volume once in breathing, and the metabolic rate's power only when the
temperature differs from the last one worked out; worms then 3.32 → 3.29 (A/B, no measurable gain beyond noise; the
crawl measured for the simplified model costs about what was saved). One-part bodies lying on the floor cost blobs
0.58 → 0.63 ms/tick in the tank (a few comparisons a tick, and they behave differently: they lie on their food).

GameTests (`LifeGameTests`, all passing): a filter feeder in a sunlit pool (0.82 units of plankton a block) went from
5.4 to 8.7 units of energy in 3 minutes (9.9 units filtered) while founders with nothing on the floor fell to 2.4; a
stromatolite was grazed bare in 16 bites and had grown back 1000 ticks later; on a beach by 43 °C water (a hot biome
in the test world) a stranded founder died after 498 ticks and one with a full cuticle after 1178, and waves threw 2
of 30 floaters up the beach in 5 minutes (all 30 ended out of the water; see the next paragraph); a covered pit with mouldy detritus went anoxic (0%) and killed all 10
founders in it (11 deaths short of oxygen) while 9 of 10 lived in the open pool beside it (102%); with nucleation
forced on, a stromatolite matground started a cluster (a fungus-like osmotroph that run) and bare stone didn't.

## Species, ancestry and analysis (3 December 2026)
Debugging tools to see which species there are, where they came from, how many there are over time and where they
live (`SpeciesBook`, updated by the census every 200 ticks; saved with the dimension's organisms).

### Species
- **Genome lineage**: every genome gets a record when it first appears (a birth whose genome mutated, or the first
  census that sees it): an ID, its parent genome's ID (the egg's parent for a zygote) and its generation (mutations
  from its founder). Records of genomes no longer alive are dropped after 6 censuses.
- **Clustering** (NEAT's species, made incremental and stable): a genome keeps the species it was put in for as long
  as it lives (genomes never change). A new genome joins its parent's species if it is within the compatibility
  threshold (`organismCompatibility`, 4) of that species' representative; else the nearest living species (or
  incipient variety) of the same cell profile within the threshold; else it founds an incipient variety inside its
  parent's species, which becomes a species of its own only once it has lasted (see Incipient varieties below; until
  3 December 2026 it was a new species at once, so a single distant mutant counted as a species). Each census a
  species' representative becomes the commonest genome of its main body (members outside varieties), so a species
  follows its lineage as it drifts (a chronospecies) and only branches that move away from it split off. The abstract regional populations are folded in
  by their representatives (a regional species whose representative came from detailed organisms keeps their species;
  one that arose in the regional model is classified like a new genome, its parent the species of its regional
  parent), so a species counts its members in detail and abstractly.
- **Names**: a binomial from the genus and the species' own ID, made of syllables by a hash (`Velora muris`-like):
  deterministic and stable. A species founds a new genus every 5 splits down its line; otherwise it takes its parent's
  genus, so sister species share the first word.
- **Per species**: representative genome, kind and cell profile, living in detail and abstractly, peak, distinct
  genomes, mean size, mean of every trait, births and deaths, first and last seen, extinction time, its four most
  populous regions, and its history.
- **Phylogeny and pruning**: each species records its parent species and split depth. Extinct species that have no
  descendants left in the book are dropped an hour (72,000 ticks) after they died out, or sooner past 1,000 of them
  (oldest first); ancestors of living species (the backbone) are kept, and drop out only when their whole line is gone.
  The last 64 extinctions are listed.
- **History**: per species, living (detail and abstract), births and deaths each census, the last 180 censuses (half
  an hour); per kind the same over the last 512 censuses; deaths by cause (starved, suffocated, stranded, cancer,
  damage or other, eaten), inferred from the organism's state as it dies.

### Incipient varieties and the species line (3 December 2026)
"One mutation can start a new species" inflated the counts in young worlds: any genome past the threshold of its
species' representative founded a species at the next census, though it might be one organism that never bred. Now
a diverging group is an **incipient variety** inside its parent species (its members count in the parent) until it
has shown it is a lasting, separate population:
- **Distance**: its representative (its commonest genome) is still at least the compatibility threshold from the
  parent species' representative at the census that decides it.
- **Persistence**: it has lasted 3 censuses (`organismSpeciesCensuses`), 3 generations (`organismSpeciesGenerations`:
  births over its numbers, summed census by census, so a generation is a turnover of its members; abstract members
  count a generation a minute, as no births are known for them) and reached 5 members at its peak
  (`organismSpeciesMembers`).

Then, at the next census, it becomes a species: a new ID, its parent species recorded, its history from when it began
to diverge (its first seen time is the variety's), and the time it was confirmed. A variety whose representative drifts
back within three quarters of the threshold is absorbed again; one that dies out is never counted. A genome born
before its parent was counted (a world's first census) now takes its parent's species instead of founding one.

**The line is the reproductive line.** The threshold is the distance at which eggs and sperm no longer fuse, and
hybrids now lose fertility and viability on the way there (`Hybrids`), so the species line and the line where
reproduction fails are the same (the biological species concept). Real hybrids fail through Dobzhansky-Muller
incompatibilities: gene pairs that work within each lineage clash when combined, and they accumulate faster than
linearly with divergence (Orr 1995, "the snowball effect"); hybrid sterility comes before inviability (Coyne and Orr
1989). For parents `d` apart against the threshold `T`:
- the zygote develops with chance `1 - (d/T)^8` (1.0 at half the threshold, 0.90 at three quarters), else it dies at
  once and its energy goes to the water;
- the hybrid's fertility is `1 - (d/T)^4` (0.94 at half, 0.68 at three quarters, 0 at the threshold): its gametes
  fuse successfully only with that chance (both partners' fertilities multiply). Asexual descendants keep it; it is
  saved with the species book's genome records.

`/serilis organisms reproduction` counts the fusions that failed as hybrids. Asexual lineages (most microbes and
clusters) never meet the reproductive test: for them the line is distance and persistence only, like the
genetic-cluster species concept used for asexual organisms.

**Old saves** (species book layout 1): at the first census, species that never reached the members threshold at their
peak, or whose representative is within the threshold of their parent's, merge back into their parents (deepest first:
genome records, daughters, history, births and deaths move to the parent); the rest keep their IDs and names.

In a simulated history (`DivergenceRenderTest`: four island populations of two lineages, mutation-heavy, 175
censuses, threshold 2.5), the old rule counted 159 species (157 splits); with these criteria, 23 (21 splits), while
128 varieties died out uncounted and 78 were absorbed again. `SpeciesBookTest.censusCostWithFiveThousandOrganisms`:
7 species instead of 19-24 from the same kind of genomes (most of the old ones were single mutants), incremental
censuses about 7.7 ms as before.

### The divergence view (3 December 2026)
V on the debug map, or `/serilis organisms tree view`, opens a spindle ("Muller"-like) diagram of the species
(`DivergenceScreen`, `DivergenceView`):
- x is time, the last half hour of censuses (lines every 5 minutes back from now); each species is a band whose width
  is its numbers (detailed + abstract; S switches linear and square-root widths), tapering where it began and died out.
- Bands are stacked in the order of the tree, each daughter beside its parent (alternately below and above), and the
  gap between neighbouring bands grows with their genome distance along the tree (each species' distance from its
  parent, capped at twice the threshold; unrelated lineages twice the threshold). Colours drift with the same
  distance from the founding lineage's hue, so close relatives look alike.
- A thin line joins a daughter to its parent where it began to diverge; until it was confirmed it is drawn faint and
  half as wide, and a dashed line marks where it crossed the species line (the compatibility threshold, where hybrids
  are sterile).
- Incipient varieties are faint light wisps inside their species' band, off its middle by their distance from it.
- Hovering shows the name, kind, numbers at that time, distance from the parent against the line, when it began and
  was confirmed (or, for a variety, its generations).

The server sends a bounded summary (`Divergence`, `DivergencePayload`, network protocol 14): the census times in at
most 90 buckets, the 64 most populous living species with their ancestors, recent extinct ones up to 96 species, and
the 48 largest varieties, as rounded counts per bucket: about 2 KB for 26 bands, well under 64 KB at the caps. It is
built on request (once when opened, then every 10 seconds while open). Drawn offline from the simulated history:
`build/reports/species-2026-12-03/divergence.png`.

### Commands
Under `/serilis organisms`:
- `species`: living species by population (living + abstract, kind, split depth, first seen, parent), the diversity,
  and the last census's cost, then the incipient varieties apart (not counted: their numbers, distance from their
  species, generations, censuses and peak against the criteria, and the counts confirmed, absorbed and died out); `species <id>`: one species in detail: parent and daughters, first/last seen, peak,
  births and deaths, its body plan (profile, parts, openings, organs, network size, gametes), mean traits, the regions
  it lives in (clickable teleports) and a sparkline of its numbers; its distance from its parent and when it was
  confirmed, and the varieties within it. Species names are clickable.
- `tree`: the phylogeny as text, every lineage from its founding species, sorted by population, with living counts
  and a dagger for the extinct (60 lines at most), and under each species its incipient varieties (┄, grey, not
  counted); `tree <id>`: that species' ancestors, then its descendants; `tree view`: the divergence view.
- `history`: living per kind as sparklines (newest right) with births and deaths, deaths by cause, and recent
  extinctions; `history <species>`: its living, abstract, births and deaths.
- `where <species>`: where it lives, nearest first: individuals grouped by 16-block cells and abstract regions, with
  clickable teleports (`/tp @s x y z`, `~` for the height of an abstract region).
- `diversity`: species richness, Shannon index H (natural log) and evenness (H / ln richness), overall and for the
  busiest regions (detail and abstract), and how many incipient varieties (and members) are left out; `stats` ends
  with the same summary.
- `export`: CSV files in the world folder, `serilis/organisms/<dimension>-t<time>/`: `species.csv` (every species in
  the book with its mean traits), `phylogeny.csv` (parent, child edges), `history.csv` (per species per census),
  `kinds.csv` and `deaths.csv`.

### The debug map's organism overlay
On the debug map (M), **O** cycles the overlay: off, density (organisms per cell on a log scale, dark blue to red),
dominant species (a colour per species, stronger where there are more) and dominant kind; a legend in the bottom-left
corner names the dominant species with their colours, and the readout adds the cell under the cursor (organisms,
species, the dominant one and its kind). Cells are at least 8 pixels (a power of two blocks); the map asks the server
for the grid of what it shows when the view moves and every 2 seconds (`CoveragePayload`, network protocol 11).
Counts are the detailed individuals plus the regional model's abstract counts, shared out over the cells each 64-block
region covers. Observation stations are always marked: cyan (active) or grey (idle), with their radius when it is big
enough to see.

### Cost
`SpeciesBookTest.censusCostWithFiveThousandOrganisms` (5,000 organisms of about 2,900 distinct genomes from 8
founders, 24 species): the first census, classifying every genome from scratch (an old world's first census, or after
a large spawn), about 100 ms; after that a census with 100 new genomes about 7 ms (every 200 ticks: about 0.035 ms a
tick on average). Most of it is genome distances for new genomes that fail their parent's species. The hooks on births
and deaths are a map lookup each. A coverage grid (on request, at most 128 x 128 cells) walks the population and the
regions once.

The beach GameTest's floaters, looked into (3 December 2026): the 28 of 30 "climbing out" were not climbing. The beach
and the pool's floor were sand over the test world's air: the sand fell, the pool drained over its edge, and the
floaters rode the flowing water off it (the corner rule above fixed a real artefact, which the unit tests show, but
not this). With a stone base under it all, a rim round it and the lowered surf rate: 0 of 30 climbed out, waves threw
8 up the beach in 5 minutes (1 carried back, 6 died there), 1 was out of the water at the end. The stranded founders
on that beach die after 442 and 850 ticks (with a full cuticle), which fails the test's "a cuticle doubles it" (also
at the commit before these fixes: in 43 °C sun both die of heat).

## Fixes to bodies on the floor and the regional model (3 December 2026)
- **One-part bodies lie on the floor.** A one-part body (blobs, `dickinsonia`, clusters) sinking onto the floor came
  to rest a random 0.02-0.3 blocks above it (the bounce off a face), so its contact with the floor came and went and a
  flat body never touched it. Now it lies on the floor at its own half height (its underside on it; the floor holds it
  there between bounces), and it touches the floor when within 0.03 blocks of that. Its contact (the underside), the
  `touch` sensor, attachment and feeding through the sole follow (`ShoreAndFloorTest`: a blob lies at 0.086 against a
  half height of 0.065 after settling, a Dickinsonia at 0.009, both touching and held when touch drives attach). A
  side effect: founders on an endless mat floor now graze all the time, which lets them outbreed hypoxic wear for a
  while (`LifeTest.hypoxicWaterKills`: 259 / 252 / 153 living at 100% / 30% / 3% oxygen with 37 deaths short of
  oxygen; before, bouncing off their food, 151 / 160 / 1).
- **Crawling under the simplified model.** A jointed body's crawl over the floor is measured under full physics
  (`BodyPhysics.measureCrawl`: its horizontal motion in its own frame while any part touches the floor, the floor's
  friction against its cilia included, averaged over about 100 ticks), and the simplified model uses it while the
  body lies on the floor (`contact` from its height, the parts as if lying level) instead of the swimming average.
  Until measured (or after a restart: not saved) the plan's own crawl stands in, measured once on a flat floor in still
  water, with the share of a cilia glide its friction takes away. Mean speed over the floor (`ShoreAndFloorTest`):
  worm 0.0078 blocks a tick under full physics, 0.0073 simplified from the start, 0.0100 simplified after full
  physics; crawler 0.0078 / 0.0076 / 0.0080 (before, simplified: 0.016 / 0.022, the cilia's glide unopposed).
- **The regional model reads cell profiles and feeding modes** (`RegionFitness`): only a flexible phagotroph eats
  through a mouth; osmotrophs (and phagotrophs with the sole gene) digest the floor food under them through the sole,
  at its rate and broad efficiencies; phototrophs live on the light where they are (the floor's, or the surface's for
  floaters), sharing the floor's area (self-shading); chemotrophs on the region's vent floor, sharing it; filter
  feeders on the plankton in its water, and every skin on the dissolved matter (an osmotroph's whole surface), both
  shared out by what the water renews (a day's turnover); the life genes' upkeep counts; a wall has no cilia; modular
  bodies grow whenever fed; a species whose network holds on when it touches the floor keeps its adults in place
  (only the young drift and swim to other regions). Regions now carry the water's chemistry: plankton and labile
  dissolved matter from the water field's background profile at half their depth, and the share of their floor where
  lake vents, black smokers and hot springs seep chemicals (from the terrain's vent sites; nodule fields not yet).
  Saved after each region's counts; older saves load with a little plankton and none of the rest. Oxygen, attachment
  against currents, stranding and temperature windows are still not read.

## Skin, skeletons, mouths and joints (3 December 2026)
Genome format -12 (older genomes load with founders' skin, an outer skeleton turned into a shell, inner mineral as solid
bone, a ciliated mouth of the old gape and ligaments at their default: they behave nearly as before). The code is in
`Integument` (covers, skeleton kinds, the toolkit), `Mouth`, `Phenotype.skin` (everything derived, once per body plan)
and `Population`'s skin and skeleton block.

### Skin: covers competing for the surface
Each body node's outer surface (top and sides) and its sole (the underside) are shared among six covers. The genes are
weights; normalised, they are fractions that sum to 1 on each surface, so more of one is less of the others. A new part
grows its parent's skin (mostly); weights drift, and shell or spines appear on a surface only rarely (an innovation).
Founders: outer 60% bare, 35% cilia, 5% mucus; sole 60% bare, 30% cilia, 10% mucus.

| Cover | What it does | What it costs |
|---|---|---|
| bare skin | gas exchange and dissolved food at full rate; digestion through the sole | nothing (a cuticle, the old trait, slows it) |
| cilia | swimming thrust and the filter's pumping go with their share of the surface (the size, cold, current and floor limits stay); exchange at 0.8 | the beat's energy, as before |
| shell (mineral plates: an exoskeleton) | armour, support (stiff parts, joint limits, levers: arthropods' joints), a shell keeps a stranded body's shape and cuts its water loss (by 85% at full cover); blocks exchange and covers cilia | mineral: its area × its thickness (a gene, 0.01-0.1 of the body's size: a cube under a full shell of the reference thickness is a fifth mineral, as the old outer skeleton was), growing ×(1 + 5 × the mineral share), upkeep 2 × that share, weight |
| spines | a body harder to swallow (the chance × 1 − 0.8 × their share) and wounding whoever tries (0.05 × the share to its core); bites turned away with the same chance; exchange at 0.6 | sparse mineral (0.3 of a shell's), drag (cilia × 1 / (1 + 0.6 × the share)), a little upkeep |
| mucus | catches particles (the filter's base capture scales with it), and on the sole the holdfast's grip without a holdfast (the old mucus term scales with it); exchange at 0.6 | 0.15 × basal per share (gastropods spend a fifth of their energy on mucus) |
| symbionts | photosynthetic partners in the upper skin (zooxanthellae in corals, giant clams): half a phototroph's yield per area of the upper surface in the light, with its oxygen; exchange at 0.5 | 0.05 × basal per share |

Exchange: each part's skin passes gas (`respire`) and dissolved matter in proportion to its covers' permeability,
against a founder's (1); the sole digests the floor by its bare, mucus and half its ciliated share. Upkeep counts only
what differs from the founders' skin (their basal metabolism already pays for theirs), so bare skin is a little cheaper
than a founder's and a mucus-clad body dearer.

### Endoskeletons
A node's mineral gene is the amount of its inner skeleton (0-1; at 1 a fifth of the part), its skeleton gene the kind.
Per unit (solid bone 1):

| Kind | Mass in water | Stiffness | Joint strength | Cost | Mineral store | Articulates |
|---|---|---|---|---|---|---|
| hydrostatic (fluid in a closed cavity) | 0 | 0.08 | 0.15 | 0.1 | 0 | no |
| cartilage | 0.1 | 0.3 | 0.5 | 0.4 | 0 | yes |
| bone (solid mineral) | 1 | 1 | 1 | 1 | 0.2 | yes |
| hollow bone | 0.5 | 0.85 | 0.85 | 0.9 | 0.1 | yes |
| marrow bone | 0.65 | 0.85 | 0.9 | 1.1 | 0.2 | yes |
| spongy (trabecular) bone | 0.6 | 0.6 | 0.65 | 0.8 | 1 | yes |

Hollow bone keeps most of solid bone's stiffness at half its weight (a tube's second moment of area: birds' and
pterosaurs' bones). Marrow bone carries fat (yellow marrow: energy capacity + 2 × the marrow's volume share) and makes
blood (red marrow: circulation + 2 × that share, for oxygen). Spongy bone is the body's mineral reserve: below a tenth
of its energy capacity a body resorbs its store (all of it in two minutes), getting back 120 energy units per block³ of
store (the organic matrix, about a third of bone, is protein) and weakening its joints (half as strong when emptied);
over 60% it refills ten times slower at half as much again in cost. The inspector shows how full it is; it is saved
with the organism.

### Evolutionary prerequisites (the toolkit)
Every body carries a toolkit: bits for what its lineage has expressed (a hydrostatic skeleton or muscle, mineral in the
skin, teeth, cartilage, bone). A bit is gained by expressing the structure and lost only slowly when nothing expresses it
(the genes for a structure decay without selection), and both parents' bits pass to a hybrid. Mutation can make only
what the toolkit allows, so nothing is a preset:
- a hydrostatic skeleton always;
- cartilage only after a hydrostatic one (a stiffened fluid-filled rod: the notochord route);
- mineral bone only after cartilage *and* mineral in the skin or teeth (in vertebrates the skin and teeth mineralised
  first: odontodes, conodont elements and dermal armour come before an ossified inner skeleton in the fossil record);
- hollow, marrow and spongy bone only by remodelling solid bone;
- teeth only after mineral in the skin (teeth are odontodes, skin denticles moved into the mouth);
- a jaw gene only with cartilage or bone in the lineage.

A skeleton appearing takes the simplest kind the lineage has; kinds change one step at a time along hydrostatic,
cartilage, bone, then bone to its three remodelled forms and back. In `SkinAndSkeletonTest` 30 lineages mutating at a
high rate from a founder blob all reached bone in 4000 generations, each through a hydrostatic skeleton, cartilage and
skin mineral or teeth first.

### Mouths, teeth and jaws
The body carries mouth genes (the first mouth's): a kind, the gape, teeth (0-32) and their size, and a jaw (0-1).
- **Kinds**: ciliated (founders: cilia drive particles in), suction (a muscular pharynx), rasping (a toothed ribbon,
  the molluscs' radula), toothed (mineralised teeth). A new kind is a rare mutation; a toothed mouth needs teeth.
- **Handling** (how fast each food goes in: the bite × this, and the food chosen by digestion × handling): ciliated 1
  for every food; suction detritus 1.3, floating 1.1, plants 0.7, mats 0.8, plankton 0.8; rasping mats 1.8, plants 1.5,
  plankton 0.5; toothed plants 1 + 0.6 × the teeth (a full set: 8 or more, at their size), mats 0.7, detritus 0.8,
  plankton 0.3; a working jaw takes half as much again of plants and prey. The filter's capture × the plankton
  handling. Carrion: suction 1.2, rasping 1.5, toothed 1.5 + teeth + jaw.
- **Gape** sets the largest prey engulfed whole: half its size at 0.5 (the old rule), up to 0.8; suction +0.1 and a
  quarter more likely to succeed, rasping and toothed mouths less (0.7, 0.8).
- **Biting** (rasping and toothed): an organism touching it and too big to swallow (up to 3 times its size for a
  radula, 2 + 2 × the jaw for teeth) loses a chunk: 0.01 × the biter's size³ × the bite force (rasping 0.7, toothed
  0.2 + teeth, × 1 + 2 × the jaw), less the armour it doesn't get through (teeth and a jaw penetrate up to half and a
  third), off a random part; the part's tissue takes the share of it taken (at most half), the chunk is prey food, the
  bitten one bleeds as much energy again, and the part's joint takes 0.001 × force × the biter's size³ (it can break).
  Spines turn bites away. Bitten to death, it leaves a corpse for scavengers.
- **The jaw** works only where the mouth's part has a skeleton that can carry a hinge (cartilage, bone or shell: a
  support of 0.3 is enough); without, its gene does nothing but cost.
- **Upkeep** beyond the founders' mouth: 0.02 × (gape − 0.5), 0.002 per tooth × size, 0.05 × the jaw (× basal).

### Joints that break
Joints keep their muscles and limits; since format -12 each has a strength: (0.04 for soft tissue + 0.5 × the weaker
side's skeleton: inner skeleton × its kind's strength, or 0.8 × a shell) × (0.5 + the ligament gene, 0.3 by default)
× width × thickness² of the part at the joint (a beam's fracture moment goes with its section modulus), × 5 for a
turgor wall, less while the mineral store is drawn on. Loads on it, as moments:
- **currents and weight** on a held body (what bends it: `sag`), taken × cos² of the bend (flexible bodies reconfigure
  in a flow and take less load, Vogel 1984). Soft tissue gives way instead of snapping: only parts a skeleton, a shell or
  a wall holds up break this way. Held bodies now meet the water at the current's speed (until now their velocity was
  set to 0, so a held body's parts felt no current at all);
- **impacts**: a part's own momentum stopped by a knock against a block, over its length and four ticks (articulated
  joints only: a soft one bends);
- **overextension**: an articulated joint driven past its limit takes the part's angular momentum;
- **bites** (above).

A tall stalk 0.9 blocks long held in a current: soft or mineralised, nothing breaks at 0.03 blocks a tick (the
strongest gyres); at 0.15 the mineralised one snaps and the soft one bends flat (`SkinAndSkeletonTest`). A broken joint
goes limp: its muscle moves nothing, its limits are gone, the part sags under any load (its stiffness a tenth) and
hangs round where its load leaves it. It wounds the part (0.25 to its tissue, 0.5 to its muscle, half that to its
parent's tissue), so a break in a vital part can kill; it bleeds (2e-6 × the part's share of capacity a tick) and heals
with repair (1e-3 a tick at full effort, costing 0.05 × the part's share of capacity per unit, half that with a full
mineral store): a worm at full repair healed one in 4417 ticks (under four minutes), its split halves keeping the
break. Saved with the body (`BodyState` version 5). The inspector shows broken joints and how far they have healed;
`stats` counts bites, bites turned away and joints broken.

### Weight
Mass per volume counts tissue, shell, spines and skeleton (`Phenotype.heaviness`: a full shell 1.28, solid bone 1.34,
hollow 1.17, spongy 1.20, hydrostatic 1). It feeds:
- **sinking**: each part's excess density (buoyancy, posture, and every model);
- **cilia**: swimming × 1 / √heaviness (cilia hold a heavy body up as well as pushing it), and their cost × heaviness;
- **muscles**: a heavy part is a heavier load (its cost and its swing, as fat already did).

### The inspector
A third block of lines: the skin by area on each surface, the skeleton (kinds and amounts, shell and spines, mass,
mineral store), the mouth (kind, gape, teeth, jaw, bite force) with the lineage's toolkit, and broken joints. `inspect`
describes each node's skin and skeleton kind and the mouth genes.

### Cost
Everything per body plan is worked out once (`Phenotype`, the mouth per genome) and read as a few fields; per tick a
broken joint is one comparison, the load checks a few multiplications per joint where a load is already worked out.
`TickProfileTest` (1000 organisms, 3000 ticks), the commit before and after run alternately twice on the same machine
while other agents built (ms/tick, before → after): blobs 0.75 / 0.83 → 0.79 / 0.90, worms 4.05 / 3.85 → 4.13 / 3.63,
crawlers 4.18 / 4.10 → 4.33 / 4.33, medusas 5.83 / 5.69 → 5.51 / 6.30: a few per cent at most, within the noise for
jointed bodies.

## Acid water: shells and skeletons (3 December 2026)
The water's carbonate chemistry ([water chemistry](water-chemistry.md#carbonate-chemistry-ph-and-saturation-3-december-2026):
pH and the saturation, Ω, of calcite and aragonite) decides whether shells survive. `Population`'s acidity block, once
per thinking step per organism in water (one cell look-up: `Habitat.carbonate`).
- **What is carbonate**: shell and spines (`Phenotype.carbonateVolume`: their volume share), calcite or aragonite by a
  new trait, `ARAGONITE` (0..1, the aragonite share; founders and older genomes half and half; added at the end of the
  traits, so no genome format change). Aragonite (most molluscs, corals, the first skeletons such as Cloudina) is about
  1.5 times as soluble as calcite (brachiopods, echinoderms, oysters), so in water between the two horizons an
  aragonite shell dissolves and a calcite one holds. The shell sees Ω mixed by the trait.
- **Exceptions, as in real animals**: organic covers (bare skin, cilia, mucus, a chitin-like cuticle, the `CUTICLE`
  trait) have no mineral and don't care; sponges' spicules and choanoflagellates' loricae are silica, untouched by
  carbonate saturation (`Population.silica`); bone and teeth are apatite (calcium phosphate), which sea water's Ω
  doesn't touch (below).
- **Dissolving**: below Ω = 1 a shell loses 1e-4 × (1 − Ω) of itself a tick (half gone in about eight minutes at Ω =
  0.5; real pteropod shells pit within days at Ω ≈ 0.7), less what covers it: a cuticle (an organic periostracum, × 1 −
  0.7 × the trait) and mucus (× 1 − 3 × its share of the surface), at most 90% together. What dissolves goes into the
  water as carbonate (it buffers the water). The shell left is per organism (`shellIntegrity`, saved with it: a fifth
  life value; older saves load with whole shells), and it takes away in proportion: armour against bites on shelled
  parts, the shell's deterrence to engulfing, its keeping a stranded body's shape and water, and joints (a shell eaten
  away weakens them as an emptied mineral store does).
- **Rebuilding**: back in saturated water, a fed body (over 30% of its capacity) rebuilds 2e-4 of its shell a tick at
  its growing cost, taking the carbonate from the water.
- **Calcifying costs more where the water is barely saturated** (calcifiers pump protons out of their calcifying
  fluid; corals and molluscs grow more slowly in acidified water): carbonate's growing and upkeep cost × 1 + 0.5 ×
  (3 / Ω − 1), between 1 and 3 (none at Ω of 3 or more, today's tropical surface water). Growing, a shell takes its
  carbonate from the water.
- **Bone and teeth**: below pH 7 bone costs up to twice as much to lay down (by pH 6), and below 6.5 an acidotic body
  buffers its blood from its bone's mineral store (1e-4 × the pH below 6.5 a tick), weakening its joints as starving
  does: internal bone, under tissue, is drawn on slowly rather than eaten away. Enamel's critical pH is about 5.5.
  Teeth don't dissolve (the world's water rarely gets that acid outside hot springs).
- **Soft bodies**: water below pH 7 or above 9.5 costs ion regulation, 0.5 × basal metabolism per pH unit beyond (at
  most two units): below about pH 7, as at CO2 seeps, most animals but the hardiest are gone.
- **Corpses**: a dead shell dissolves twice as fast in corrosive water (nothing living defends it; every 20 ticks with
  its decay), and what is left of it is laid on the floor as loose carbonate when the corpse settles, where it is kept
  in saturated water (and makes the detritus there turn to limestone) or dissolves.
- **The exchange with the water is scaled down**: a block³ of shell is 27,100 mol of calcium carbonate, but organisms
  live hundreds of times faster than the water's chemistry runs (minutes against days), so they exchange a hundredth
  of it (271 mol a block³), or a bed of shells growing would strip a cell's alkalinity in minutes.
- **Inspector**: the shell line shows its aragonite share and how much of it is left; `waterAcidity` (server config)
  turns it all off (organisms then see today's surface sea water). Tests and habitats without the field see today's
  surface sea (pH 8.1, Ω 5 and 3.3), where nothing changes.

`AcidityTest`: a shell dissolves at Ω 0.4 (22% gone in 4,000 ticks, its carbonate into the water) and not in
saturated water; between the horizons (Ω calcite 1.3, aragonite 0.85) an aragonite shell dissolves and a calcite one
holds; a soft body with a cuticle lives exactly as in saturated water, and a sponge's "shell" (silica) doesn't
dissolve; a periostracum slows dissolution (7% lost against 28%); a soft body at pH 6.2 ends with less energy than at
8.1; a shell growing in barely saturated water costs more than in easily saturated water.

## Genetics: a gene regulatory network
- **Nodes**: 16 sensors (energy, size, damage, food here (how good, for this eater), flow, noise, constant 1, gut
  fullness, crowding, female, morph, prey touching, cancer burden, fat, and since format -11 oxygen and touch), 11
  outputs (attach since format -11; cilia beat, turn, split, feed,
  grow, spawn, sex, engulf, evert, repair); the morph switches' nodes are sensors too. Formerly 7 outputs
  (cilia beat, turn, split, feed, grow, spawn, sex), and hidden regulators, each with an activity 0..1. Genomes saved
  before the gut, crowding, spawn and sex nodes existed load remapped, with innovation IDs given then.
- **Links**: a link from a to b fires when a's activity passes the link's threshold, adding
  `weight × (a − threshold) / (1 − threshold)`. A node takes `clamp(bias + sum, 0, 1)`. Updates are synchronous and
  links may loop, so activity is state (gene expression).
- **Traits** (bounded): maximum size, split size and energy thresholds, metabolism, repair investment, cilia power and
  efficiency, feeding, mutation rate, hue (a lineage colour), buoyancy (founders sink slowly towards the floor,
  where seaweed and detritus lie), translucency, egg and sperm making, egg and sperm size and count, gamete overhead,
  spawn energy, stomach stretch and digestion rate. Fat genes are per body node; organs are genes of their own.
- **Mutation** at each split, at the genome's own rate (itself a trait), never below `organismMinMutationRate`
  (default 1% per gene). Without a floor, selection breeds clones that stop mutating: most mutations are harmful, so
  the rate drifts to zero and evolution stalls. `/serilis organisms mutation <min> <max>` sets both bounds live.
  - traits, biases, link weights and thresholds drift;
  - links are added or lost;
  - hidden regulators are inserted into a link or dropped.
- **Founders**: swim weakly, turn now and then, sink slowly, feed where there is food, grow only while on food,
  split when well fed. They start nearly full and last more than ten minutes without food.
- **User controls** (server config): `organismNucleation` (on) and `organismNucleationRate` (0.1), `organismMaxParts` (12, 1-32), `organismFullPhysicsRange` (64),
  `organismPartCollisions` (on),
  `organismPopulationControl` (both), `organismDensityLimit` (24),
  `organismCrowdingCost` (2.0), `organismMaxPopulation` (20000, the hard cap), `organismThinkInterval` (4),
  `organismHiddenNodes` (4 beyond the 24 fixed nodes, 0-40; it replaced `organismMaxNodes`, which counted the fixed
  ones too), `organismMaxLinks` (64), `organismMinMutationRate` / `organismMaxMutationRate`
  (0-0.25), `organismMaxGametes` (20000), `organismCompatibility` (4), `organismSyncRange` (96), `organismRegions`
  (on), `organismDetailRange` (128), `organismMaxStations` (4) and `organismStationMaxRadius` (48). A lowered cap
  trims saved genomes when they load.

## Currents (placeholder)
`Currents`: slow gyres from a smooth stream function (divergence-free), strongest at the surface and fading over ~24
blocks of depth (up to ~0.03 blocks/tick), plus weak tidal sloshing on a 10-minute period.
- **Coasts** (3 December 2026): the stream function is damped to nothing towards the shore (× a smooth step from 0 on
  land to 1 at 12 blocks of water, from the heightmaps), so the flow stays divergence-free but runs along coasts
  instead of into them, at most 0.06 blocks a tick where steep coasts squeeze it into a jet; the tide sloshes less in
  the shallows. Before, the gyres ran straight into land and pressed whatever drifted against the shore: this, not the
  organisms, was why cubes hugged coasts and corners (a bug, not an adaptation). Passive tracers in a round lake: 76%
  ended within 6 blocks of the shore before, 18% after (the band is 20% of the lake; `BodyAuditTest`).
- **Vertical drift** now fades to nothing at the surface and the floor (a mid-water profile, 4 f (1 − f) over the
  water column), so it no longer pins drifters to either. Flowing water (rivers,
falls) adds its own flow. The real ocean model is on the roadmap.

## Commands
`/serilis organisms spawn <count> [radius] [blob|cluster|worm|paddler|radial|...] [asexual|sexual]` (founders, in water only,
acclimated to the water's temperature; `cluster`: colonial clusters with random cell profiles, as nucleation makes them; far inland, `/serilis find ocean` or `/serilis find water` gives clickable coordinates of the nearest sea, or any river or lake), `kill [radius]`, `stats` (living, corpses,
distinct genomes, largest network, mean size and energy, births, deaths, detritus, and the last 100 ticks' cost), and
`reproduction` (the census report), `inspect` (the nearest organism, its body plan, muscle activations, sex and
genome, link by link, with innovation IDs), `control` / `density` / `crowding` / `limit`
(population control), `regions` (the abstract model: totals, and the most populous regions with their depth, light,
salinity, species and food) and `stations` (observation stations, their radius, organisms and cost). Species and
analysis: `species [id]`, `tree [id]`, `history [species]`, `where <species>`, `diversity` and `export` (see
[Species, ancestry and analysis](#species-ancestry-and-analysis-3-december-2026)). `stats` also
gives damage deaths by cause, the genomes migrated from the age sensor, and the regional model's size and cost. The F3 screen shows how many are drawn and the frame time to prepare them. Keys (Debug
category): N for lineage colours, I for the inspector.

## Tick cost (deliverable)
**3 December 2026, early-animal bodies** (core, 1000 founders in the 64³ tank with food, 2000 ticks after 400, the
code before and after run back to back on the same machine while other builds ran, so ±15% noise): blobs 0.45 / 0.39
→ 0.48 / 0.35 ms/tick (two runs: unchanged); five-part worms, simplified 0.67 → 0.57, full physics with part
collisions 2.95 → 3.29 (+12%: the sag pass for bodies resting on something, contact areas, lattice sampling for big
parts). `TickProfileTest` also profiles 1000 `crawler`s (3.5 ms/tick, about a worm) and 1000 nine-part `medusa`s (4.6).
The new genes cost nothing per tick where unused (stretching only with a hydrostatic muscle, sag only for bodies
touching something). In the world (GameTest `organism_tick_cost`, after): 1000 blobs 0.97 ms/tick, 1000 worms full
physics with part collisions 5.3, centre-only 3.3, simplified 1.1 (not re-measured before in the same session; the
figures below were 0.74-0.98 and 6.1).

**30 November 2026, after profiling** (`TickProfileTest`, `./gradlew perfTest -Pjfr=<file>` records a Java Flight
Recording): the prey search ran for every organism on every thinking step (now only for genomes that read the prey
sensor or can engulf); the body physics fetched its work arrays from a thread-local several times per body per tick
(now kept at hand for the ticking thread); fat swelling took a power per face per tick and the collision reach a cube
root per part per tick (now cached until fat or size changes, the reach every 8 ticks); buoyancy summed every part
every tick (now worked out on thinking steps); the openings' positions allocated arrays. In the world (GameTest
`organism_tick_cost`): 1000 blobs 1.54 → 0.74-0.98 ms/tick (two runs); 1000 worms with full physics and part collisions 9.1 → 6.1
ms/tick; an observation station's share over 200 blobs 0.33 → 0.27-0.31 ms/tick. The rest of the worms' cost is the
physics itself (contacts about a fifth, the rigid-body step and posing about a fifth each).

Measured 29 November 2026 on the development laptop (i7-13620H). In-world figures are after widening food reach to
seven cells (they were 0.018 / 0.10 / 0.41 ms with one cell); the core-alone figures predate that change. With
crowding control and the poorer detritus, the GameTest measured 0.022 / 0.095 / 0.33 ms per tick (snapshots 0.019 /
0.042 / 0.12 ms).

| Organisms | Core alone (`OrganismsTest.tickCost`, perfTest) | In a real world (GameTest `organism_tick_cost`) | One player's snapshot (every 4 ticks) |
|---|---|---|---|
| 10 | 0.0022 ms/tick | 0.021 ms/tick | 0.014 ms |
| 100 | 0.0091 ms/tick | 0.16 ms/tick | 0.028 ms |
| 1000 | 0.057 ms/tick | 0.63 ms/tick | 0.11 ms |
| 10000 | 0.62 ms/tick | — | — |

- **Core alone**: a 64³ tank with food in a third of its cells, 2000 measured ticks after 400 warm-up.
- **Real world**: a 9×7×9 pool with sea lettuce on its floor, 400 ticks after 100 warm-up, against real blocks.
- **Budget**: a server tick is 50 ms, so 1000 organisms cost under 1% of it. The worst single ticks were about 1 ms
  (JIT and GC).
- **Not measured**: client draw cost (no client run); it is one draw call plus a 48-byte-per-part upload.

### Jointed bodies
Measured 29 November 2026, same laptop. Core: `BodyTest.tickCost` (perfTest; a 64³ tank, a third of cells with
food). World: GameTest `organism_tick_cost` (the pool above, five-part worms, physics forced full or simplified).

| Organisms | Worm (5 parts), full: core / world | Worm, simplified: core / world | Radial (6 parts), full / simplified: core |
|---|---|---|---|
| 10 | 0.032 / 0.038 ms | 0.003 / 0.005 ms | 0.017 / 0.001 ms |
| 100 | 0.26 / 0.26 ms | 0.015 / 0.046 ms | 0.14 / 0.011 ms |
| 1000 | 1.2 / 1.8 ms | 0.16 / 0.47 ms | 1.6 / 0.18 ms |

- A player's snapshot of 1000 five-part worms takes 0.8 ms to encode, every 4 ticks, and is about 91 KB.
- Full physics is about 0.25 µs per part per tick. Within 64 blocks of a player, 1000 jointed organisms cost about
  3.5% of a 50 ms tick; elsewhere the simplified model costs about the same as one-part organisms.

### Part collisions
Measured 29 November 2026, same laptop.
- **Core** (`BodyTest.tickCost`, 64³ tank, bodies sinking to the floor and walls), 1000 organisms per tick:
  - worm, full physics: 2.44 ms with part collisions, 1.72 ms with the centre-only bounce;
  - radial, full physics: 2.67 ms with part collisions, 1.78 ms centre-only;
  - simplified (no part collisions): worm 0.35 ms, radial 0.32 ms.

  10 and 100 organisms scale the same way (worm, with collisions: 0.060 and 0.28 ms). Before the open-water
  shortcut, part collisions cost 4.1 / 5.1 ms per 1000.
- **In the world** (the 9×7×9 pool, 1000 worms crammed in, all touching walls; the worst case): 5.3 ms/tick with part
  collisions, 3.0 ms with the centre-only bounce, 0.66 ms simplified.

### Sex and gametes
Measured 29 November 2026, same laptop.
- **Core** (`ReproductionTest.tickCostWithGametes`, hermaphrodite blobs, a 64³ tank, cap at 4× the founders):
  - 10 founders, ~13 gametes in the water: 0.0033 ms/tick;
  - 100 founders, ~160 gametes: 0.023 ms/tick;
  - 1000 founders, ~1550 gametes: 0.28 ms/tick (against 0.08 ms for asexual blobs).
- **In the world** (GameTest `organism_tick_cost`, the pool above, crowded on purpose):
  - 10 founders, about 50 gametes: 0.023 ms/tick;
  - 100 founders, about 1000 gametes: 0.31 ms/tick;
  - 1000 founders (3081 living by the end, about 9100 gametes): 2.3 ms/tick.

  Each gamete costs about 0.1 µs a tick in the core; in the world, sampling the current and crossing blocks costs
  more.

## Reproduction report (`ReproductionTest.reproductionModesAndSpeciesOverTime`)
80 founders, half asexual and half hermaphrodite spawners, in a 40³ tank with food in 30% of the cells. Crowding
control only (density 24 per cell, no hard cap), the default compatibility threshold (4). One hour of game time:

| Minutes | Asexual only / eggs / sperm / hermaphrodite | Gametes in water | Species | Births: splitting / fertilisation | Largest species | Tick |
|---|---|---|---|---|---|---|
| 5 | 100 / 0 / 0 / 151 | 97 | 7 | 174 / 14 | 96% | 0.06 ms |
| 10 | 262 / 0 / 0 / 574 | 675 | 17 | 825 / 164 | 93% | 0.18 ms |
| 15 | 395 / 0 / 1 / 1255 | 1139 | 35 | 1975 / 548 | 48% | 0.54 ms |
| 20 | 385 / 3 / 6 / 3436 | 3477 | 76 | 5561 / 805 | 44% | 1.4 ms |
| 30 | 227 / 8 / 20 / 5103 | 1400 | 167 | 12348 / 856 | 44% | 2.8 ms |
| 45 | 342 / 41 / 14 / 5306 | 514 | 226 | 19075 / 869 | 50% | 3.0 ms |
| 60 | 376 / 81 / 20 / 5467 | 810 | 261 | 23787 / 895 | 35% | 3.3 ms |

Fusions 1472, incompatible encounters 300,539, gametes lost 210,662.
- **Who wins**: the hermaphrodite lineages took over (92% of the living), but mostly by splitting. They breed both
  ways; after the first 20 minutes almost every birth was a split. Single-sex lineages (eggs or sperm only) appear
  and persist in small numbers.
- **Why sex fades**: every split mutates, so lineages drift apart fast and the population breaks into many species
  (261 by the hour). Most encounters are then between incompatible strangers (300,000 refused, 1472 fused), and
  most gametes are wasted.
- **Tuning**: a higher `organismCompatibility`, or a lower mutation rate, keeps more of the population interbreeding.
- **Census cost**: the census compares each distinct genome with each species' representative every 10 s. It is
  part of the tick cost shown (about 6,000 organisms by the end).
- **Hard cap, for comparison**: with the hard cap (1000, both controls), sexual births stopped at 222 after 15
  minutes. Whenever a place came free, a splitter took it at its next thinking step, long before gametes could
  meet. Both ways now obey the same control: no spawning at the cap or in a crowded cell, and a zygote doesn't make
  it there. Earlier, fertilisation slipped past both, and that run grew to 4000+ before the fix.

## Regions: the abstract population model
Beyond the detailed areas (within `organismDetailRange`, 128 blocks, of a player, or inside an observation station),
organisms are not simulated one by one (`RegionModel`, after Thrive's auto-evo). The world is divided into 64-block
square regions, full depth.
- **A region** holds its environment (mean depth, water columns and volume, light at the floor, salinity;
  temperature later), a food budget per kind (mats, plants, floating algae, detritus: production per tick and the most
  that stands at once) and a count per species. Environments come from the terrain generator (water depth on a 4x4
  grid of columns), so unloaded regions need no chunks; production is estimated from depth and light.
- **A species** is a representative genome plus its variation: up to six variant genomes with their shares.
- **Fitness** (`RegionFitness`) is read off the genome with the detailed model's own rules: the network is stepped
  on typical inputs to see whether it feeds, splits or spawns, grows, repairs, engulfs; then intake (bite against
  digestion, a blind gut's pauses), what each food yields through the tract (chambers, intestine), costs (metabolism,
  organs, enzymes, regulation, swimming, muscles, repair), lifespan (network wear, which growth after splitting can
  outrun), cancer, nutrient delivery at adult size, buoyancy (floor or surface food, reached by sinking or swimming),
  and the time the young take to reach breeding size.
- **Each step** (5 s): food is produced and shared out among the species by demand (what each can reach and digest,
  and how easily it finds it); predators catch smaller species by encounters in the water's volume; births come from
  adults' surplus, deaths from wear, cancer, starvation and crowding (in the layers they live in); a species below half
  an individual is gone from the region.
- **Evolution**: births mutate variants (each birth mutates, as in detail); variants gain or lose share by their
  fitness where the species is most numerous; the fittest becomes the representative; one that has drifted past the
  compatibility threshold with a real share founds a new species.
- **Migration** follows the current between neighbouring regions (floaters ride the surface current, rafting with
  floating algae; bottom dwellers the slower deep one), plus what swimming spreads. A share of each region's detritus
  sinks into deeper neighbours as marine snow.
- **Handoff**: a region becoming detailed owes its counts to the detailed simulation, which spawns them (24 a second
  per region, as chunks allow) at random water positions, with genomes drawn from the species' variants and sizes
  around the species' adult size. Organisms in regions no longer detailed (or that wander out) are gathered back:
  counts by species (classified by the compatibility threshold), the species' variants refreshed from the most common
  member genomes, corpses added to the region's detritus. Species with members in detail are never dropped as extinct.
- Saved with the dimension's organisms. Off with `organismRegions`: every organism is then simulated individually
  everywhere, as before.

## Observation stations
A block (in the debug tab). It keeps the detailed simulation (organisms, plants, detritus, currents) running within its
radius with no player near: the region model treats its radius as detailed, jointed bodies inside get full physics,
and its chunks are held loaded and ticking by chunk tickets. Using it cycles the radius (8 to the configured largest,
`organismStationMaxRadius`, 48); sneaking shows its status. Only the first `organismMaxStations` (4) placed are active.
- **Debug info**: the F3 screen (on the integrated server) lists active stations with their radius, organisms inside
  and tick cost; `/serilis organisms stations` lists all of them.
- **Cost**: each station's share of the organism simulation, by the organisms inside it (measured: a 32-block station
  over 200 blobs, 0.33 ms/tick in the GameTest). Plants and detritus ticking in its loaded chunks cost what any loaded
  chunk costs, and are not counted.

## Calibration (deliverable)
`RegionCalibrationTest` (`./gradlew perfTest`): the same starting species in the same sample region (a 24-block tank,
mats on the floor eaten and regrowing at a known rate), 20 minutes in detail and abstractly. The free parameters
(how much of its intake an adult realises, what a birth costs, starvation, maturation, predator encounters) are fitted
by grid search; mismatches past 1.5x, or an extinction in one model only, are flagged. Run 30 November 2026, after
fixing two structural errors the first run exposed (crowding counted over the whole tank, when floor dwellers fill only
its bottom layers; newborns breeding at once):

| Scenario | Minute | Detailed (prey / predators) | Abstract, unfitted | Abstract, fitted | |
|---|---|---|---|---|---|
| blob, rich mats | 5 / 10 / 20 | 243 / 453 / 484 | 435 / 450 / 450 | 229 / 445 / 436 | ok |
| blob, poor mats | 5 / 10 / 20 | 243 / 405 / 481 | 435 / 450 / 449 | 228 / 437 / 432 | ok |
| sexual blob | 5 / 10 / 20 | 223 / 400 / 470 | 498 / 434 / 478 | 278 / 441 / 435 | ok (one evolved predator at 20 min in detail) |
| worm | 5 / 10 / 20 | 269 / 510 / 505 | 436 / 431 / 431 | 230 / 435 / 438 | ok |
| blob + 8 predators | 5 / 10 / 20 | 241+6 / 380+5 / 458+0 | 415+16 / 424+12 / 429+6 | 243+12 / 428+12 / 430+6 | **predators off x2; extinct in detail by 20 min, 6 left abstractly** |

Error (summed squared log difference) 7.48 unfitted, 5.43 fitted; the fitted values are the defaults.

Re-run 3 December 2026 with three lineages that don't feed through a mouth (an osmotroph cluster on the mats, a
walled phototroph cluster in the tank's light of 0.5, a settling filter feeder in plankton of 0.1 a block) and the
detailed model as it now is. Before the regional model read cell profiles: 19 large mismatches, error 40.7 with the
old defaults and 29.8 fitted (the abstract model fed the osmotroph and the phototroph on the mats through mouths they
don't have: 431 against 110 and 59 at 20 minutes). After: 10, error 23.3 and 13.8 fitted; the fitted values (found
food 0.6, birth cost 2.2, starvation 0.1, maturation × 0.1, encounters 10) are the new defaults.

| Scenario | Minute | Detailed (prey / predators) | Abstract, fitted before | Abstract, fitted after | |
|---|---|---|---|---|---|
| blob, rich mats | 5 / 10 / 20 | 187+7 / 265+4 / 528 | 88 / 143 / 413 | 210 / 442 / 440 | prey x1.7 at 10 min; the evolved predators missed |
| blob, poor mats | 5 / 10 / 20 | 195 / 273 / 466 | 88 / 143 / 413 | 210 / 439 / 434 | x1.6 at 10 min |
| sexual blob | 5 / 10 / 20 | 200 / 319 / 537 | 88 / 140 / 436 | 212 / 431 / 431 | ok |
| worm | 5 / 10 / 20 | 247 / 472 / 478 | 102 / 225 / 438 | 157 / 454 / 436 | x0.64 at 5 min |
| blob + 8 predators | 5 / 10 / 20 | 229+8 / 374+7 / 442+0 | 104+8 / 233+9 / 403+9 | 326+13 / 438+10 / 445+6 | predators extinct in detail only |
| osmotroph cluster | 5 / 10 / 20 | 57 / 56 / 110 | 120 / 241 / 431 | 73 / 93 / 208 | x1.6-1.9 from 10 min |
| phototroph cluster | 5 / 10 / 20 | 60 / 60 / 59 | 120 / 241 / 431 | 65 / 71 / 88 | ok |
| filter feeder | 5 / 10 / 20 | 186 / 187 / 237 | 81 / 185 / 434 | 166 / 433 / 432 | x1.8-2.3 from 10 min |

The filter feeders in the tank also graze its mats with their mouths, held fast where they settled; the abstract
model lets a settled animal reach the floor food as a roaming one would, so it overfeeds them. Sessile grazing limited
to the floor under the body is the next fix there. Prey populations
agree within 1.5x at every mark; the predators (a handful of individuals) don't. The fit also leans on the grid's
edges, and the found-food share and birth cost trade off against each other (only their ratio is pinned down by
food-limited runs): more varied scenarios (floating food, deep water, several species competing) should constrain them
better.

## Founder survival (deliverable)
`FounderSurvivalTest` (`./gradlew perfTest`): 60 fresh founders of each kind in a 24-block tank of regrowing mats, 20
minutes. Founders still alive / 60, then all living, at 1, 5, 10 and 20 minutes:

| Founders | Before (age limit) | After (damage and repair, organs) |
|---|---|---|
| blob | 60 60, 42 232, 23 440, 4 488 | 60 60, 53 279, 22 425, 0 524 |
| sexual blob | 60 148, 58 253, 37 415, 5 511 | 60 143, 59 269, 28 376, 9 436 |
| predator blob | 60 60, 60 60, 60 60, 0 0 | 60 60, 60 60, 59 59, 31 31 |
| worm | 60 60, 51 258, 38 505, 18 505 | 60 60, 56 233, 26 434, 3 538 |
| paddler | 60 60, 60 253, 48 339, 27 384 | 60 60, 58 257, 51 477, 20 483 |
| radial | 60 60, 54 249, 45 418, 15 437 | 60 60, 54 277, 36 488, 9 466 |

Every kind founds a lasting population, about as large as before. Fewer founders themselves reach 20 minutes (the
network's wear ends them a little sooner than the old limit for most); the predators, which can't feed on mats, now
starve slowly instead of all dying at the age limit. Damage deaths are few (at most 4 per run); worms still lose
distal segments to damage (270 parts in 20 minutes, 603 before repair capacity was raised), which regrow.

Re-run 3 December 2026 after the early-animal bodies (cilia limited by size, current and temperature; currents
following coasts; sag; the bounce and surface fixes). Founders alive / 60, then all living:

| Founders | Before (2 December) | After (3 December) |
|---|---|---|
| blob | 60 60, 53 279, 24 421, 1 449 | 60 60, 49 211, 20 387, 0 531 |
| sexual blob | 60 143, 59 269, 28 379, 2 489 | 60 142, 43 219, 13 345, 1 467 |
| predator blob | 60 60, 60 60, 59 59, 31 31 | 60 60, 60 60, 54 54, 26 26 |
| worm | 60 60, 55 224, 33 425, 5 501 | 60 60, 54 260, 37 500, 7 396 |
| paddler | 60 60, 58 257, 52 455, 21 484 | 60 60, 60 297, 38 480, 14 450 |
| radial | 60 60, 55 267, 40 534, 11 443 | 60 60, 54 273, 42 443, 16 409 |

Every kind still founds a lasting population of about the same size (400-530 at 20 minutes); blobs, which swim only
by cilia, spread a little more slowly early on (211 against 279 at 5 minutes) and the sexual blobs' founders die
sooner, but their populations catch up. (The "before" column is this test re-run on 3 December before the changes;
it differs a little from the table above, run earlier.)

Re-run 3 December 2026 after attachment, oxygen, the shore, temperature and cell profiles (founders breathe freely in
the tank's saturated water; the new upkeep is the thermal window's 0.05 × basal). Founders alive / 60, then all
living:

| Founders | Before (3 December, early-animal bodies) | After (life wave) |
|---|---|---|
| blob | 60 60, 49 211, 23 411, 1 449 | 60 60, 50 222, 17 347, 1 436 |
| sexual blob | 60 142, 42 225, 11 308, 0 460 | 60 145, 56 217, 22 281, 1 376 |
| predator blob | 60 60, 60 60, 54 54, 26 26 | 60 60, 59 59, 59 59, 32 32 |
| worm | 60 60, 54 266, 37 392, 5 464 | 60 60, 51 249, 25 399, 4 427 |
| paddler | 60 60, 60 290, 46 440, 10 450 | 60 60, 59 319, 41 512, 7 490 |
| radial | 60 60, 56 296, 42 503, 14 435 | 60 60, 52 270, 41 473, 17 416 |

Every kind stays viable: the populations at 20 minutes are within a tenth of before except the sexual blobs (460 →
376; their runs have ranged from 345 to 511 between sessions). Worms lose fewer parts (402 against 561).

## Kinds of life beyond animals (3 December 2026)
Macroalgae, sponges, choanoflagellate colonies, slime moulds and lichens are evolving organisms now, each a kind of
life (`Lineage`) with its own way of living, arising by itself where and when it plausibly would, and evolving
capabilities of its own. They replace the static seaweed, seagrass and sponge blocks (see [life](life.md#organisms-geologyorganism-blocks-lifeorganism)).
Genome format -13: the cell profile carries the lineage (a fourth value; genomes of format -11 and older load as
"unspecified": animals and nucleated clusters, as before). Network protocol 12 (a look byte per organism).

### The kinds
| Kind | Profile | Body (founder) | Lives |
|---|---|---|---|
| green alga (Ulva, sea lettuce) | phototroph, rigid, modular | a holdfast and one broad thin blade (2 parts) | bright shallows, salt or fresh |
| brown alga (kelp) | phototroph, rigid, modular | a holdfast, a stipe of two segments, a strap-like blade on each (5 parts); gas bladders | cool rocky seas |
| red alga | phototroph, rigid, modular | a holdfast and a feathery frond of 8 alternating branches (2 parts, units) | rocky seas, deepest of the three |
| sponge | phagotroph, flexible, modular | a vase with spicules (one part, mineral inside) | hard floors with plankton and oxygen |
| choanoflagellate colony | phagotroph, flexible, modular | a rosette of 8 cells (one part of units) | open water with food |
| slime mould | phagotroph, flexible, modular | a flat plasmodium (one part) | damp, shaded ground |
| lichen | phototroph, rigid, modular | a thin crust (one part) | bare rock in the open |

Each founder starts with its kind's traits (below) and a simple network: hold on to what it touches, feed, and split
(fragment or release spores) once well grown and over 60% full (all grow modularly, spending what is over half their
capacity on growth). Kinds are separate species (a different profile is 30 genome-distance units apart) and counted
apart in every report.

### Where and when they arise (`Lineage.spawnsIn`, `NaturalSpawning`)
- **By period** (`Lineage.evolvedBy`): none in the Tonian (its multicellular life has only just begun; the real
  record has red algae such as Bangiomorpha by then, but the period's rule is that nothing multicellular arises by
  itself); in the Early Ediacaran green and red algae, sponges and choanoflagellate colonies, and only beside dense
  microbial mats (three or more mats in the 3 × 3 floor round the spot: life arising where the mats are); everything
  in the Cenozoic. Brown algae are Mesozoic at the earliest, and Ediacaran land had no slime moulds or lichens.
- **By place**, as the real groups live (temperature from the temperature model, oxygen and food from the water
  chemistry):
  - green algae: 1-10 deep, sky light 8+, 2-32 °C, salt or fresh, any floor but loose sand;
  - kelp: the sea, 2-30 deep, light 4+, -1.5-20 °C, rock or gravel;
  - red algae: the sea, 1-40 deep, light 2+, -1.5-30 °C, rock or gravel;
  - sponges: 3+ deep, -1.5-30 °C, rock or gravel, oxygen 30%+, plankton and dissolved food 0.05+ a block;
  - choanoflagellate colonies: open water, 0-32 °C, oxygen 40%+, food 0.1+ (placed in the water above the floor);
  - slime moulds: land, humidity 0.6+, 5-30 °C, shade (light 13 or less), on soil or mud or by detritus or moss;
  - lichens: land, bare rock or gravel, light 9+, -25-35 °C, humidity 0.2+.
- **Colonisation**: every second three columns within 64 blocks of each player are sampled; the top of the column
  (the floor under its water, or its dry ground) is judged, a kind that suits it is picked by weight, and with
  `organismNaturalSpawnRate` (0.02) a founder starts there: spores and larvae arriving from elsewhere.
- **First visit**: the first time a player comes near a 64-block cell, up to `organismNaturalSeed` (6) founders are
  seeded in it from 32 sampled columns, so seas aren't barren where the static seaweeds no longer generate. The
  seeded cells are saved (`seededCells`).
- **Caps**: no more of a kind once `organismNaturalCap` (200) of it live in the dimension, nor once 6 of it live
  within 16 blocks; the population cap as always. `organismNaturalSpawning` turns it all off. Serilis worlds only.
- `/serilis organisms spawn <n> <r> green_alga|brown_alga|red_alga|sponge|choanoflagellate|slime_mould|lichen` seeds
  founders of a kind on the floor (or dry ground) of random columns within the radius, whatever the conditions.

### Their own capabilities (kind-gated traits)
Eight traits, appended to the genome (older genomes get the defaults, which change nothing). They evolve only where
they apply (`Lineage.allows`: an animal's never mutate, and mutation draws nothing for them):

| Trait | Evolves in | Effect |
|---|---|---|
| `PIGMENT` | phototrophs | accessory pigments (phycoerythrin, fucoxanthin) catch the blue-green light of deep water: light^(1 − 0.5 p) × (1 − 0.2 p × light), upkeep 0.1 × basal × p; drawn as the colour, green to brown to red. In lichens a sunscreen (parietin, usnic acid): sun heats it up to 50% less, for 30% of its light |
| `GAS_BLADDER` | phototrophs in the water | pneumatocysts: lift up to 1.5 × the buoyancy gene's (growing in from 0.1 to 0.2 blocks: spores have none); a tall thallus reaches 60% of its height towards the light without, all of it with; upkeep 0.05 × basal |
| `SPORES` | modular lineages but slime moulds | the chance that reproducing releases 3 spores (each a fifth of the parent's size, at least 0.03 blocks, a tenth of its energy) that drift and settle on touch, the parent keeping its body, instead of splitting in half (fragmentation) |
| `DROUGHT` | land lineages | drying out, it falls dormant instead of wearing: metabolism × 1 − 0.98 × d × dryness, desiccation wear × 1 − d, no breathing needed while dormant; feeding × 1 − 0.4 × d (protective compounds) |
| `AGGREGATION` | slime moulds | the starvation level (energy under 0.5 × a × capacity) at which it stops, fruits and scatters 2-5 spores, the fruiting body spent (Physarum's sporangia, Dictyostelium's aggregation on starving) |
| `DISPERSAL` | land lineages | how far spores land over the ground (1-8 blocks); farther means fewer spores from a fruiting |
| `HYPHAE` | osmotrophs | threads through the food under it: the sole digests over up to 4 × its footprint; upkeep 0.15 × basal |
| `ENZYMES` | osmotrophs | decomposing enzymes: the sole digests up to 3 × as fast (enzymes lost as for the sole); upkeep 0.1 × basal |

What the existing machinery already gives them, with no new rules: the thallus's shape (blade area for light against
frontal area for drag: a broad blade catches light and current alike) and height evolve through the body graph;
holdfast strength against storms is the `HOLDFAST` gene against the current's push (cemented harder by a rigid wall);
a sponge's pumping is the filter apparatus driven by its cilia while held; walls are rigid cells (no contraction,
stiff joints).

### How they live
- **Light at the top**: a phototroph of a kind samples light at its highest part (a kelp's blades reach up towards the
  surface; `Population.lightFor`), through its pigments.
- **Exudation**: macroalgae release 10% of what they fix as dissolved organic matter (real kelps and rockweeds exude
  roughly 10-40% of their carbon), feeding the water's microbes, absorbers and filter feeders; the oxygen they make
  beyond their own breathing goes into the water chemistry as before (`Habitat.photosynthesise`): they are the seas'
  producers now.
- **Grazed alive**: a macroalga or lichen touching a phagotroph is plant food for it (when it digests plants better
  than what its mouths reach): the bite comes out of the producer's reserve and damages its tissue (0.5 × the bite's
  share of its capacity), which it repairs. Only looked for while producers live.
- **On land** (slime moulds, lichens): they hold on, feed, grow and reproduce out of the water while moist (over 20%
  moist; splitting over 50%), creep over the ground while moist (slime moulds, at their cilia's pace × 0.3), aren't
  carried back by the swash, and don't count as stranded when they die. A slime mould's underside digests detritus,
  moss and mats under it and grazes the microbes of damp soil (`Habitat.soil`: dirt, mud, clay or moss, not under
  water; 0.004 units a tick per block² of contact). Rain re-wets them; dry and sunny, the drought-tolerant fall dormant.
- **Spores ashore** land on the ground within the dispersal reach (a spot of open air over something solid, found at
  the first try or lost).

### Looks
Drawn by the existing organism renderer (no new geometry): a thallus's parts are its holdfast (darker), stipe and
blades as boxes. The look byte of the snapshot (network protocol 12) carries the kind and the pigment gene, and the
client colours them as what they are: macroalgae along the pigment series (chlorophyll green, fucoxanthin olive
brown, phycoerythrin red), pulled towards their group's colour; sponges in the yellows, oranges, tans and purples
real sponges come in (by lineage hue); choanoflagellate colonies pale; slime moulds Physarum yellow to cream; lichens
grey-green turning orange with sunscreen pigment. Founders are fairly opaque (translucency 0.15). Animals and
clusters are coloured as before.

### Reports
`/serilis organisms stats` adds a line: living per kind of life, spores released, slime mould fruitings, bites grazed
off living producers. The census, `history`, `export` (`kinds.csv`), the map's dominant-kind overlay and the
inspector list the kinds (12 now: the five profile kinds, then the seven kinds of life). Species books saved before
keep their five kind histories (the header now says how many).

### Tests and costs
- `KindsTest`: nothing in the Tonian; the Early Ediacaran's four kinds and not brown algae, slime moulds or lichens;
  each kind's place (kelp not in warm water, on sand, in fresh water or the dark; red algae at 30 deep where green
  algae can't; sponges need oxygen and food; lichens on rock not soil; slime moulds need damp shade); kind-gated
  traits after 300 mutations (an animal's never move; kelp's pigment and bladders do, not its drought tolerance; a
  slime mould's aggregation and dispersal; an osmotroph's hyphae and enzymes); the lineage saved and a format -11
  genome loading as unspecified; the retired blocks.
  - Populations: 24 macroalgae (8 of each) on a 6-deep floor (a quarter of the surface light) for 20 minutes: green,
    brown and red 8/8/8 → 38/21/113, 170 of 172 held fast, 123 spore releases, 672 g of oxygen made into the water in
    the last 15 minutes and 81 units of DOM exuded (on a 10-deep floor, a twelfth of the light, only the red algae
    spread: 8/8/68; the others hold on without reaching their size to reproduce). A red alga 8
    deep makes 0.12 g of oxygen in 100 s without pigment and 0.47-0.50 with it; at the surface 1.6-1.7 without, 1.4-1.5
    with. Founders graze living sea lettuce (hundreds of bites in 150 s). Lichens through a 10-minute drought in the
    sun then rain: 0 of 10 without drought tolerance, 9 (and their offspring: 25) with. Slime moulds on damp soil all
    live, and fruit (5-6 of 6) once the food runs out.
- GameTests (`KindsGameTests`): kelp, sea lettuce and sargassum rot on their random ticks (kelp columns into
  detritus, sargassum into the water's nutrients) and none spread; with the Cenozoic forced, an aquatic kind arises on
  a stone pool's floor and a lichen on a bare stone platform; nothing in the Tonian.
- Cost (`KindsTest.costOfKinds`, a 48-block sunlit sea, full physics, on a busy machine): 300 macroalgae (100 of
  each: 2- and 5-part thalli) and 100 sponges 1.47 ms/tick against 0.27 for 400 founder blobs in the same water: about
  3.7 us an organism, the jointed thalli's physics most of it. With the default caps (200 of each kind, 6 of a kind
  within 16 blocks) a busy dimension holds a few hundred near players. Natural spawning reads a column's top and a few
  blocks around it, three times a second per player (plus 32 columns once for each new 64-block cell visited).

## Not done / next
- Kinds of life (3 December 2026), not done: real aggregation of separate amoebae (a slime mould fruits alone when
  starved; Dictyostelium's cells streaming together is not modelled), alternation of generations (gametophytes and
  sporophytes), wind dispersal of spores beyond the dispersal gene's few blocks, dew and fog wetting lichens (only
  rain does), leaf litter and rotting wood as slime mould food (soil, detritus and moss only), sessile (thecate)
  choanoflagellates beyond the random attach link, sponges' gemmules and larvae, mushrooms and fungal mats on land.
  The regional (abstract) model doesn't know land: a lichen or slime mould lineage folded into a region and brought
  back is placed as aquatic ones are. Not seen in a client: the kinds' colours and thalli.
- Not yet seen in a client: the muted colours, translucency, the lineage view, and jointed bodies (part poses,
  per-part colours, interpolation).
- The simplified model's crawl (3 December 2026) is one average per body: it doesn't follow the floor's slope or
  roughness, and isn't saved (the plan's stands in after a restart).
- One-part organisms (blobs, `dickinsonia`) keep the simple model: no hydrostatic stretching, no unit growth, no
  per-part contact areas (their contact is their underside lying on the floor); their units and tissue still count
  (drawn units, buoyancy, costs, cilia).
- The angle a joint gives under its load is quasi-static (small-deflection beam), and only a hinge's own axis bends.
- One-part organisms don't use the developing-size genes (their body grows as a whole).
- No neurons yet: fast, long-range, synchronised muscle control waits for the neuron controller.
- In the Early Ediacaran, fronds, Dickinsonia and Tribrachidium can settle near dense mats in oxygenated
  salt water at least three blocks deep, at 1–32 °C. Only fronds settle below 20 blocks. The game uses this
  one period to represent the wider Ediacaran fauna. Founders share local density limits with other settlers.
- The regional (abstract) model reads cell profiles and feeding modes (3 December 2026, above) but not oxygen,
  holding against currents, stranding or temperature windows; a settled animal grazes there as a roaming one would.
- Attachment is to the floor only (not walls or other organisms); one-part bodies' contact is their underside when
  they lie on the floor (within 0.03 blocks of their resting height).
- Not seen in a client: held bodies, clusters (drawn as their units), stranding by waves, the inspector's new lines.
- Saved node activities of organisms from before format -11 are remapped to the new layout; the water's temperature
  is whatever `Habitat.temperature` gives (made real by the temperature work in parallel).
- No steering, senses of neighbours, predation, or interaction with players (pushing).
- Species highlight and the map's organism overlay not yet seen in a client. The overlay ignores the planet's wrap
  (it draws organisms at their own x, which the map's view keeps near).
- Species are clustered by genome distance only: one structural mutation of a small genome can be past the threshold
  and found a species of one (as in NEAT); the book records it faithfully, so young worlds have many small species.
- Gametes are not drawn on clients and not saved (those in the water are lost on a restart).
- Network-node drive indices in the body shift when mutation drops a hidden node (the muscle then follows another
  node); recombination keeps them right.
- Food bookkeeping (partly eaten blocks) is kept in memory only; it resets on restart.
- A chunk unloading under organisms inside the detailed area freezes them in place until it loads again (beyond
  it they are gathered into their region's counts).
- The world's food budget per region is estimated from depth and light with fixed rates per water column; it is not
  yet measured from the real producers, nor calibrated against them (the fitness rules are calibrated, below).
- Regions record salinity (and will record temperature), but no organism trait reads them yet; there is no armour
  either, so size is the only defence the abstract model weighs against predators.
