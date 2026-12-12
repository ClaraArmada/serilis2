# Water chemistry

## Circulation and dissolved nutrients • 12 December 2026

Serilis terrain supplies a shared current field to animals and chemistry. A lazy 64-block grid caches up to 8,192 depth, climate wind, temperature and estimated salinity samples. Surface drift turns with latitude. Density shear reverses at depth. Offshore winds bring water up against a coast and constricted passages amplify a reversing tide. Loaded flowing water adds its own velocity. Weather uses the corresponding wind drift to move temperature across its coarser sea surface gradient.

These are game-scale approximations. The ocean uses the climate wind and a surface freshwater proxy. It has no prognostic basin momentum or evolving salt budget. The seeded gyres remain for generators without Serilis terrain. The weather heat term is one-way.

Water format 3 appends nitrate, phosphate and iron stocks to each cell. Old formats 1 and 2 load with background stocks. Amounts are model units per block. A crop consumes 16, 1 and 0.002 units respectively per unit of growth. The scarcest stock limits growth. Mixing and six-face transport move them, flowing fresh water and upwelling replenish them, and decay recycles them. Inspect stocks with the water chemistry probe. A newer save should be backed up before opening it with an older build.


3 December 2026. The water now carries dissolved oxygen, suspended food (plankton and marine snow) and dissolved
organic matter (DOM), in a sparse field of 4x4x4-block cells (`common/world/WaterSolver`, pure Java, and
`common/world/WaterChemistry`, the world side). Producers oxygenate the water they grow in, rotting detritus draws it
down, plankton grows in the light and sinks, and organisms can breathe, filter and absorb from it through `Habitat`.
Since the same day it also carries the carbonate system (DIC and alkalinity: pH and the saturation of calcite and
aragonite, which decides whether shells survive; see [below](#carbonate-chemistry-ph-and-saturation-3-december-2026)).
Not tied to a generator revision: it runs in any world.

## Cells
- **4x4x4 blocks**, the same cells the old nutrient pool used. Fine enough to tell a sunlit bed from the dark floor of
  a pit 8 blocks down and the surface layer from the water under it (stratification is what makes deep water go
  hypoxic), coarse enough that a whole loaded sea is a few tens of thousands of cells at most. Columns with a few layers
  were the other option; they can't follow caves, overhangs, pits and the tall worlds' deep basins.
- **Units**: oxygen in mg/L, which is grams per block of water (a block is a cubic metre); food and DOM in the
  organisms' energy units per block of water. Respiring one energy unit uses 1 g of oxygen; producing one releases
  1 g. Rates are real daily rates applied per game day (24,000 ticks), times `waterChemistrySpeed`.
- **Sparse**: a cell exists (is *materialised*) only where something happens: a producer, rotting detritus or an
  organism acts in it, a block asks about it, or a neighbour differs from open water by more than a threshold (5% of
  saturation for oxygen; 0.05 plus 100% for food and DOM). Everything else is *background* water: saturated with
  oxygen, with food and DOM from a depth profile worked out at start-up by running the same plankton and bacteria
  processes on a column of isolated cells under the open sky (lit water carries about half a unit of plankton per
  block; below the light, about 13 blocks down, it is marine snow from above, thinning to a tenth of a unit by 30
  blocks and almost nothing by 60). A materialised cell exchanges with background neighbours as with an
  endless reservoir, so a disturbance spreads as far as it matters and stops there. Background is treated as
  ventilated by circulation that isn't modelled: open deep water doesn't go hypoxic, enclosed water does.
- **Census**: each cell counts its blocks (water, open surface, sky light, producers, consumers, floor, the water faces
  it shares with each neighbour) when it is made, every 6,000 ticks after that (8 cells a tick at most, round robin),
  and at once when a corpse settles in it. Temperature, salinity and wind come per cell column (cached).
- **Sleeping**: a cell whose oxygen, food and DOM stop changing (under 0.12 mg/L and 0.012 units a day) for three
  updates sleeps and costs nothing; its sources and sinks are then in balance with its surroundings. A neighbour's
  exchange, an organism's take or a block change wakes it once the changes add up (0.02 mg/L or 0.002 units). A
  sleeping cell back at the background with nothing in it is dropped. Cells in unloaded chunks sleep.
- **Saved** with the dimension (`serilis:water_chemistry`, format 2 since the carbonate chemistry; format 1 still
  loads): each cell's key, oxygen, food, DOM and floor sediment (and DIC, alkalinity, loose carbonate) as floats. After loading, cells sleep until their blocks are counted again (within a few minutes),
  then carry on. An unknown format starts the field afresh.
- **Cap**: `waterChemistryMaxCells` (32,768 by default) per dimension. Beyond it new cells are refused (counted in
  `/serilis water`), and organisms in background water then see it as endless.
- Updates are staggered: an awake cell is updated about every 40 ticks with the time since its last update (at most
  200; 2,000 updates a tick at most, beyond which they come less often).

## Oxygen saturation
`WaterSolver.saturation(temperatureC, salinity)` is the one place it is worked out: Weiss (1970) for water in
equilibrium with air at sea level (fresh water 14.6 mg/L at 0 °C, 9.1 at 20 °C; sea water 7.4 at 20 °C, 6.2 at 30 °C).
The temperature is the world's water temperature ([temperature](temperature.md)): the surface water following the
season and the day with its lag, a thermocline towards 4 °C in lakes and 2 °C in the deep sea, never below freezing
(-1.9 °C in sea water), warmed over hot springs and vents; read at each cell's centre when it is counted.
Salinity is 35 ‰ for the sea and 0 for fresh water, as organisms judge it. Pressure and altitude aren't modelled.

## Transport
Transport moves and never creates: every exchange is applied to both cells (asleep or awake), in double precision,
so a closed body of materialised water keeps its totals exactly (tested).
- **Mixing** across faces, by the area of water they share: sideways 6 times the smaller cell a day (eddies); up and
  down 6 a day within the wind-mixed surface layer (faces less than 10 blocks deep) and 0.05 a day below it
  (stratified water). Slow vertical mixing is what lets deep, enclosed water go hypoxic.
- **Advection** by the current field (`Currents`: gyres and tides), sideways and upwind: a cell sends its water
  downstream in proportion to the current through each open face; water carried out of the field goes to the
  background, water carried in from upstream background brings the profile. The placeholder current knows nothing of
  coasts, so water carried into a wall would heap up there; instead each cell keeps count of the water it gained or
  lost and sends the difference on to (or draws it from) its open neighbours, at the true concentrations. A uniform
  field stays uniform and nothing is created. Each update a cell gives at most a quarter of the water it holds across each face, and a
  neighbour gives at most half of what it holds to make up a shortfall (the rest waits for the next update), so a
  sliver of a cell beside a whole one is never overfilled or drained many times over. (Before 2026-12-03 it could be:
  a pool not lined up with the cells, in a current, blew up to NaN oxygen within minutes, which suffocated every
  organism in it.)
- **Marine snow**: suspended food sinks 2 blocks a day: onto the floor in the cell (the floor's sediment) or into the
  cell below; background snow falls in from above.

## Sources and sinks
- **The air**: open surface blocks exchange oxygen towards saturation (and degas supersaturated water) with a transfer
  velocity from the climate's wind (Wanninkhof 1992: 0.31 u² cm/h, plus 0.5 m a day in calm air; about 2.4 m a day at
  5 m/s). A floating mat counts a fifth of a surface block; ice or a lid blocks it.
- **Producers** (net oxygen at full light, g a day per block): kelp 12, sea lettuce 10, seagrass 8, red seaweed 6
  (shade-tolerant), moss 3, a waterlogged microbial crust 2; floating mats (blooms 8, sargassum and red tides 6) into
  the water under them; a living stromatolite 5 (a shaped one standing in the water counts if its top is open; a covered shaft makes none) and an algal mat 4 under water. Light is the block's sky light (water
  dims it a level a block), nothing at 2 or less, full from 12. Daily means: no day and night swing yet. Real kelp
  beds and seagrass meadows make roughly 5-15 g per square metre a day, enough to supersaturate a dense bed.
- **Dark oxygen**: polymetallic nodules release 0.1 g a day even without light (Sweetman et al. 2024, Nature
  Geoscience 17, 737: oxygen produced at the abyssal sea floor in nodule fields, perhaps by seawater electrolysis on
  the nodules' surfaces). The finding is contested, so it is kept small.
- **Consumers**: rotting detritus uses oxygen as it rots (sediment oxygen demand): 1.5 g a day for a thin pile, up to
  2.25 for a full block, three times as much when mouldy; sponges 1; iron-oxidising ochre mats 1. Respiration slows
  below 0.5 mg/L (half-saturation) and stops with no oxygen.
- **Rotting releases DOM**: each detritus layer that rots away puts 4 units into the water's DOM. In water short of
  oxygen (under 20% of saturation) detritus rots a third as fast: anaerobic decay is slow, which is how organic-rich
  muds are preserved.
- **Bacteria** respire labile DOM, half of it a day at 20 °C (Q10 of 2), using oxygen; without oxygen a tenth as fast.
  0.05 units per block of DOM is refractory (old and unreactive, as most of the ocean's DOM is) and nobody eats it.
- **Plankton** (the suspended food) grows in the light, up to 0.5 units per block in bright, nutrient-poor water and
  up to 5 times that where labile DOM is plentiful (a bloom), doubling in about 8 hours of game time at full light;
  growing, it releases oxygen and takes a fifth of its growth from labile DOM (nutrients). A fifth of it dies a day,
  into DOM. It sinks as marine snow, so the lit surface makes a little more oxygen than it uses and the floor below
  gets organic matter, which rots there (a tenth a day, half respired with oxygen, half to DOM): the biological pump,
  which is how stagnant deep water goes hypoxic on its own.
- **Plants take up DOM** (4 times their share of the cell a day): every 4 units give one of them a chance to spread
  (`BiotaActivity.fertilise`), as the old nutrient pool did. DOM carried by the current fertilises plants downstream.
- `Nutrients.add` (rotting detritus, organisms' waste and lost gametes) now puts what lands in water into the field's
  DOM; on land it still goes to the old in-memory pool.

## API
For organisms (`Habitat`; defaults for tests and worlds without the field: saturated water, 0.1 units of food per
block, no DOM). In the world (`WorldHabitat`) every call is a cell lookup and allocation-free; background water is
answered from the depth profile and what is taken from it is applied once the cell is materialised (next tick).
- `oxygen(x, y, z)`: oxygen as a share of saturation, 0..1 (above 1 in supersaturated water); 1 outside water.
- `breathe(x, y, z, demand)`: takes up to `demand` grams of oxygen; returns what it got (all of it, unless the water
  has less). How uptake falls in poor water is the caller's physiology.
- `suspended(x, y, z)`: suspended food, energy units per block.
- `filter(x, y, z, waterVolume, efficiency)`: removes and returns the food in that many blocks of water times the
  efficiency (0..1).
- `dissolved(x, y, z)`: the passive DOM uptake rate per tick and unit of body surface (labile DOM times
  `WaterSolver.DOM_UPTAKE`, 0.001); `absorb(x, y, z, demand)` takes up to that much labile DOM. `Population` now takes
  its passive feeding through `absorb`, so it comes out of the water.
- `release(x, y, z, dom)` and `excrete(x, y, z, amount)`: DOM into the water.

For blocks (`WaterChemistry`, server thread):
- `oxygen(level, pos)`: share of saturation.
- `produce(level, pos, grams)`: adds oxygen to the cell (counted into its production rate).
- `production(level, pos)`: the net oxygen production of the producers in the cell, g a tick (asking materialises it).
- `blockProduction(level, pos)`: one block's own net oxygen production, g a tick, if it is a producer in water (a
  living stromatolite: 5 g a day at full light, 0.0002 g a tick); for bubbles from stromatolites.
- `release(level, pos, dom)`, `changed(level, pos)` (a block in the water changed: count again and wake),
  `touch(level, pos)` (make sure the cell is part of the field).

## Debugging
- **Heat probe**: used on or beside water it also shows the water's chemistry: the cell, awake or asleep, oxygen
  (% of saturation, mg/L, saturation and temperature), suspended food, DOM (and its labile part), floor sediment, the
  net oxygen budget per day (producers and plankton, respiration and decay, the air, transport) and the census.
  Background water is reported as such (and materialised).
- **`/serilis water`**: cells (awake, asleep, cap), waiting requests, last tick's updates and censuses, tick cost (mean
  and worst over 100 ticks), totals (oxygen, food, DOM, sediment, water), and counters since start (materialised,
  dropped, refused, oxygen carried to and mixed in from background water, plants' spreading chances).
- No F3 line: the field is server-side only and would need its own packet.

## Tests
- `WaterSolverTest`: saturation against Weiss's tables; a closed basin with mixing, a swirling current and sinking
  keeps oxygen, DOM and food plus sediment to 1e-9 and evens out; sleeping and waking conserve; four mouldy detritus
  piles at the bottom of a walled pit 26 blocks deep make it hypoxic (under 30%) in 60 days while the same piles 8
  blocks down in the wind-mixed layer leave it over 80%; a stromatolite bed supersaturates its pool (but the air pulls
  it back), detritus draws one down against a bare pool, and a covered, dark rotting pool goes anoxic; an open-water
  cell among background water asks for no neighbours and goes to sleep; plankton grows back after being filtered out
  and its snow settles; the API never takes more than there is; plants spread from DOM; the saved state comes back.
- GameTest `water_chemistry_producers_and_detritus`: three walled pools of one cell each, run 8 days forward (only
  their own cells: `advance(ticks, cellsWithin(...))`, so other tests' water isn't run ahead with them): living
  stromatolites in the open supersaturate theirs, mouldy detritus draws its pool down, the same under a stone lid
  goes anoxic; a stromatolite reports its production; the field survives saving.

## Cost
- **Solver** (`WaterSolverTest.costOfARealisticField`, no block reads): a sea 160 x 160 blocks and 32 deep, all of it
  materialised (12,800 cells, the worst case: in play only water where something lives or rots is), producers on a
  tenth of the floor cells and detritus on another tenth, a swirling current: every cell stays awake (floors keep
  changing as sediment builds up), 0.24-0.27 ms a tick; 1,250 organisms a tick each breathing and filtering (5,000
  organisms every 4 ticks) add 0.04-0.05 ms.
- **Census** (GameTest, real blocks, on a machine busy with other builds): 37 us a cell warm (a few hundred cold, the
  first time a column's climate and salinity are looked up). One per cell every 6,000 ticks, at most 8 a tick: for
  the 12,800-cell sea about 2 a tick, 0.08 ms; at most 0.3 ms.
- So a fully materialised 160-block sea costs about 0.35 ms a tick; a few thousand cells around kelp beds, piles and
  organisms well under 0.1 ms, and a settled field (everything asleep) only its census. The budget (2,000 updates a
  tick) caps the worst case at about 1 ms. `/serilis water` shows the live cost.
- The GameTest pools after 8 days: stromatolites 132% of saturation (8.4 mg/L), mouldy detritus 54-67% (it varies
  with how much rots in the first ticks), the same under a lid 0-1%.

## Carbonate chemistry: pH and saturation (3 December 2026)
Each cell also carries dissolved inorganic carbon (DIC) and carbonate alkalinity, in µmol/kg (taken as mmol per block
of water), moved by every transport the other quantities use (mixing, the current, the return flow), and calcium
carbonate lying loose on its floor (mol). From them come the water's pH, its CO2 and its saturation state with calcite
and aragonite (Ω: above 1 the mineral is stable, below 1 the water dissolves it). `common/world/Carbonate` is the pure
chemistry, `WaterSolver` the field.
- **Speciation**: alkalinity is carbonate alkalinity only ([HCO3-] + 2 [CO3--]; borate and the rest are left out), so
  [H+] is the root of one quadratic: a square root an update. Constants: K1, K2 from Lueker, Dickson and Keeling (2000)
  in sea water and Millero (1979) in fresh water, CO2 solubility from Weiss (1974), calcite and aragonite solubility
  products from Mucci (1983) with Millero's (1995) pressure correction (a block of depth is a metre at vertical scale
  4: `metresPerBlock`). They depend only on temperature, salinity and depth, so they are worked out at the census.
  Calcium: 10.28 mmol/kg in sea water; in fresh water half the alkalinity (river water's alkalinity mostly comes from
  weathered limestone).
- **Background water** is in equilibrium with the air at its own temperature (cold water holds more CO2: deep water
  formed at the poles), with respired CO2 added with depth: `REGEN_DIC` 120 µmol/kg over `REGEN_SCALE` 500 m, and 0.4
  of that as alkalinity (dissolved shells). Today's deep sea holds 100-300 µmol/kg more DIC than the surface.
- **The period** sets the air and the sea (`Period.co2`, `Period.seaAlkalinity`): Cenozoic 280 µatm and 2,200
  µmol/kg; Early Ediacaran 3,000 µatm (about ten times, estimates run from a few to tens of times) and 7,000; Tonian
  4,000 and 7,500. With no skeletons to take carbonate out of the sea in bulk, Neoproterozoic seas were far more
  supersaturated than today's in spite of their CO2 (abundant marine cements, ooids, microbial carbonate, cap
  carbonates: Grotzinger and Kasting 1993; Ridgwell et al. 2003). Fresh water: 1,000 µmol/kg (the world rivers' mean)
  in any period.

What results (2 °C deep water; 25 °C surface water):

| Water | pH | Ω calcite | Ω aragonite |
|---|---|---|---|
| Cenozoic, surface, 25 °C | 8.17 | 6.4 | 4.2 |
| Cenozoic, surface, 2 °C | 8.17 | 3.0 | 1.9 |
| Cenozoic, 1,000 m, 2 °C | 7.93 | 1.5 | 0.97 (the aragonite saturation horizon) |
| Cenozoic, 2,700 m, 2 °C | 7.89 | 1.0 (the calcite saturation horizon) | 0.63 |
| Early Ediacaran, surface, 25 °C | 7.72 | 8.5 | 5.6 |
| Early Ediacaran, 3,000 m, 2 °C | 7.58 | 1.5 | 0.98 |
| Fresh water, 20 °C | 8.33 | 1.3 | 0.84 |
| Fresh water, 4 °C | 8.25 | 0.6 | 0.38 |

Today's real aragonite horizon lies at 500-1,000 m in the North Pacific and 2-3 km in the Atlantic, the calcite one at
3-4.5 km: the model sits between. Most of the world's seas are less than a kilometre deep, so the calcite
compensation depth itself shows only in the deepest basins; the aragonite horizon shows in ordinary deep water. Soft
fresh water in the cold dissolves shells, as real soft-water lakes do (few molluscs live in them); over limestone it
hardens.

Sources and sinks, each update:
- **Life**: every gram of oxygen made fixes `C_PER_O2` (24) mmol of carbon, every gram used respires as much (a
  quotient of 1.3, Redfield-like): producers, plankton, rotting detritus and sediment, bacteria, and organisms through
  the API (`breathe` adds the CO2 breathed out, `photosynthesise` takes it through the oxygen it adds). Organic matter
  rotting without oxygen releases its carbon too, and in sea water as much alkalinity (sulfate reduction: why anoxic
  muds are alkaline).
- **The air**: CO2 exchanges at the open surface towards the air's at the same transfer velocity as oxygen, but only
  dissolved CO2 itself moves, about 1% of the DIC, so DIC takes ten times longer or more to settle than oxygen (the
  Revelle buffer): weeks for a 4-block surface cell.
- **Vents and lava**: water heated from below (a vent or hot spring, or a hot block beside it, as the temperature model
  has them: `WorldTemperature.hydrothermal`, at the cell's centre) carries 50 µmol/kg of CO2 a day per degree its
  source is over 20 °C (up to 3,000), with a fifth of that as acid; each block of lava or magma under or over the
  water degasses 30 mol of CO2 and 10 mol of acid a day. Hot springs come out acid (pH 4-6), as real CO2-rich springs
  do. (Warm water alone isn't a vent: a first try that took any water over 40 °C for one turned a GameTest pool in a
  hot vanilla biome into a hot spring.)
- **Carbonate dissolving**: where calcite is undersaturated, a carbonate floor (limestone, chalk, dolomite, travertine,
  stromatolite, counted at the census) dissolves at 30 mmol a block a day × (1 − Ω), plus acid's attack (about 1e-4
  mol/m² a second at pH 4, Plummer, Wigley and Parkhurst 1978), at most 100 µmol/kg an update; loose carbonate (shells
  of the dead) at half of itself a day × (1 − Ω). A mole of calcium carbonate is a mole of DIC and two of alkalinity:
  the buffer. A vented cell over limestone settles about a pH unit higher than one over bare rock (tested).
- **Carbonate precipitating**: lit living stromatolites (a lit block each) and algal mats (half) precipitate 10 mmol a
  day where aragonite is supersaturated, from nothing at Ω = 1 to full at Ω = 5 (microbial carbonate needs strong
  supersaturation), onto the floor as loose carbonate.
- **Organisms' shells** dissolving or growing exchange their carbonate with the water (see
  [organisms](organisms.md#acid-water-shells-and-skeletons-3-december-2026)), and corpses lay what is left of their
  shells on the floor.

Materialising, sleeping and saving go with the rest: a neighbour is materialised where DIC or alkalinity differ from
the background by 20 µmol/kg, a cell counts as settled under 2e-5 µmol/kg a tick (about 0.5 a day, so the slow CO2
exchange is left at most a few tens of µmol/kg from equilibrium when it sleeps), and a cell is dropped only near the
background and without vents, calcifiers or loose carbonate. Saved: water format 2 (seven values a cell); format 1
saves load with their carbon set to the background at each cell's first census.

In the world:
- **Stromatolites grow** (`StromatoliteBlock` random ticks): a living, lit, submerged head of a shaped form grows a
  block upwards with 1 in 200 of its random ticks (about once in three game days) where aragonite's Ω is 3 or more,
  up to 4 blocks tall. Massive (old-reef) blocks don't.
- **Detritus** compacts into limestone among carbonate (or with a mole or more of shells in its cell); a pile open to
  the water does so only where that water is saturated with calcite, else the carbonate dissolves and it becomes
  mudstone or shale. A buried pile keeps its carbonate (its pore water is buffered by the carbonate itself: carbonate
  that escapes dissolution at the sea floor is preserved once buried).
- `waterAcidity` (server config, on) turns the effects on organisms and blocks off (organisms then see today's surface
  sea water); the chemistry itself runs with the field.

API: `WaterSolver.carbonate(key, out)` (pH, Ω calcite, Ω aragonite, pCO2), `dic`, `alkalinity`, `looseCarbonate`,
`addCarbonate(key, mol)`, `addLooseCarbonate`; `WaterChemistry.carbonate(level, pos, out)` (background water worked out
on the spot), `dissolveCarbonate`, `depositCarbonate`, `looseCarbonate`; `Habitat.carbonate`, `calcify`,
`depositShell`.

Debugging: the heat probe adds two lines (pH, Ω of calcite and aragonite with a warning when corrosive, DIC,
alkalinity, pCO2, loose carbonate; the DIC budget a day: the air, life, carbonate, vents; depth, carbonate floor, lit
calcifiers, vent CO2), and for background water one line (period, pH, Ω). `/serilis water` adds the mean DIC and
alkalinity, the loose carbonate and the period's air. No map overlay (the field is server-side; it would need its own
packet).

Tests (`WaterSolverTest`): the constants give today's surface sea (pH 8.17, Ω aragonite 4.2, calcite 6.4 at 25 °C) and
an undersaturated deep sea (aragonite below 1 at 2 km, calcite at 4 km), the Ediacaran's lower pH but higher
saturation; a 1.5 km, 2 °C cell is corrosive to aragonite and a warm surface one is not; respiration in a closed cell
lowers the pH (8.17 to 7.85 in 5 days) and photosynthesis raises it (to 8.60), and breathing adds its CO2; a vent
acidifies a cell and a limestone floor buffers it; shells on the floor dissolve in vented water and are kept in
saturated water; CO2-rich surface water degasses over weeks; transport conserves DIC and alkalinity to 1e-9; saves of
format 1 load with background carbon. GameTest `water_chemistry_producers_and_detritus` also checks that the
stromatolite pool's pH stands well above the covered rotting pool's, that the census counts the stromatolite floor,
and that carbon survives saving.

Cost: two more transported quantities and one or two square roots an update. `costOfARealisticField` (the fully
materialised 12,800-cell sea), run alternately before and after on a machine busy with other builds: fresh 0.36 /
0.48 / 0.33 ms a tick before, 0.55 / 0.54 / 0.42 after; after 3 days 0.47 / 0.41 / 0.34 before, 0.51 / 0.48 / 0.42
after: about a quarter more. Organisms' API calls are unchanged (0.05-0.07 ms). An organism's acidity check is one
cell look-up and a square root per thinking step; background water is worked out on the spot (a few microseconds) once
and its cell asked for.

## Not done
- Organisms breathe (`breathe`), filter (`filter`) and absorb through their skin since 3 December 2026, and
  phototrophs among them add oxygen (see [organisms](organisms.md#oxygen)); detritus rotting doesn't take its oxygen
  from the field layer by layer (its demand is a steady rate from the census, and each rotted layer adds DOM).
- No day and night (producers use daily mean light, so lit cells can sleep); no nitrate, phosphate or iron; no
  hydrogen sulfide in anoxic water; rivers don't carry or bring anything; the current is the placeholder.
- Background water is assumed ventilated: a big open sea far from anything never goes hypoxic.
- Living stromatolites, algal mats and nodules don't tick, so their cells join the field only when something nearby
  (or a `production` call) materialises them.
- Not seen in game.
