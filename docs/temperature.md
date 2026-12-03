# Temperature

One model of the environment's temperature, used by everything that needs one: organisms (`Habitat.temperature`),
the water's chemistry (oxygen saturation), the heat field's surroundings, plants' growth, freezing, melting and snow,
the probes, the F3 screen and `/serilis temperature [pos]`. Pure model: `common/world/temperature/TemperatureModel`
(unit-tested, `TemperatureModelTest`); in the world: `WorldTemperature` (per dimension, server thread), block changes:
`TemperatureEffects`, plants: `OrganismTemperature`.

On Serilis worlds it builds on the climate model's annual mean for a column (`ClimateModel.temperature`: latitude, the
sea's moderation, altitude, the period's offset) and the real sky's year and day (`docs/sky.md`: day 0 is the
northern spring equinox, `skyYearDays` days a year, `skyAxialTilt`, each longitude its own local time). Outside
Serilis worlds there are no seasons or days: the biome's temperature, as before, and vanilla's freezing and snow.

## Air
Air temperature = annual mean + season + day + altitude.
- **Season**: the sun's declination drives a seasonal forcing, signed by hemisphere and growing towards the poles
  (25 °C × |sin latitude|^1.5 at the pole, scaled by the tilt; none at tilt 0). The surface answers it as a first-order
  system with a time constant τ (heat capacity over the rate of exchange with the air): its swing is the forcing's
  divided by √(1 + (ωτ)²), its delay atan(ωτ)/ω.
  - Land (with the air over it): τ = 28 days, so the warmest time is about 26 days after midsummer. Continentality
    from the climate's humidity, 0.4 (wet coasts) to 1 (dry interiors): at 50° a wet coast swings ±7 °C, a dry interior
    ±15.
  - Open sea: a 75 m mixed layer, τ ≈ 145 days (1.94 days per metre of water, for ρc over 25 W/m²/K): a third of the
    forcing, peaking about 69 days after midsummer. Mid-latitude seas swing ±5-6 °C, as the North Atlantic does.
- **Day**: a swing peaking three hours after local solar noon; half its range is 2.5 °C on humid land plus 6 °C more
  in dry places (a desert's 15-16 °C from night to afternoon, a humid place's 5), 0.5 °C over the sea; scaled by how
  high the noon sun stands (none in the polar night); cloud takes up to 70% of it (the [planetary weather](weather.md)'s
  local cloud cover on Serilis worlds). The weather's warm and cold spells (fronts) add to the air, not the water.
- **Altitude**: above the ground the climate's lapse rate (0.035 °C a block), so the air over a valley is as cold at a
  height as a summit at that height.
- **Underground** (below the surface, leaves ignored): the ground damps the waves and delays them, e-folding over
  √(κP/π) with κ = 1e-6 m²/s (3.2 m for the year, 17 cm for the day), then warms 30 °C a kilometre. Caves are at about
  the annual mean; a cellar ten blocks down barely feels the seasons.

## Water
- **Surface water** answers the forcing the same way with its own mixed depth: the sea its 75 m (less where shallower:
  coastal shallows swing more), lakes and ponds their depth up to 8 m (lakes stratify), answering the air over the land
  (a second stage after the land's month): a pond follows the air within days, a deep lake a fortnight behind it, the
  sea two months. The day's swing shrinks with depth, ÷ (1 + mixed depth / 0.5 m): a puddle swings, the sea doesn't.
- **Freezing point**: fresh 0 °C, sea water -1.9 °C. Liquid water is never colder; the surface temperature before that
  cap (shown as "surface") below the freezing point is what freezes it over.
- **Thermocline**: below the mixed layer the water tends to the deep water's temperature over a scale (lakes 6 m, the
  sea 250 m): fresh water towards 3.98 °C (its densest; a warm lake's bottom is its coldest winter surface instead),
  the deep sea to 2 °C (down to -1.5 °C under polar seas). In winter a frozen lake is 0 °C under the ice and 4 °C at
  the bottom. Depths in metres are blocks at vertical scale 4 and scale with the world's vertical scale.
- **Hot water**: hydrothermal vents warm the water over their throats, mixing away sideways: hot springs 80 °C,
  geysers 95, lake vents 35, black smokers 350 at the chimney (within a block or two); fumaroles' steam warms the air
  (95 °C at the mouth). Molten rock and lava boil water beside them (below).
- **Water in the ground** (cave pools, aquifers, below the column's sea floor): the ground's temperature.

## What changes with it
Only on Serilis worlds (or inside a test's override), with `temperatureWeathering` on (default). Vanilla's
precipitation pass is replaced there (a mixin on `ServerLevel.tickPrecipitation`), so its biome temperatures no longer
decide; the ticks are vanilla's own (the precipitation pass visits each column every ~4,100 ticks; a block's random
tick comes every ~1,370 ticks at the default speed), and rates are per day of game time, from real physics:
- **Freezing**: surface water (a water source with nothing above, under block light 10) freezes when its own
  temperature is below its freezing point, at Stefan's law's pace (h² = a·FDD, a = 6 cm²/°C/day, about 17 degree-days
  for 10 cm of ice: a few days at -5 °C). Within 3 °C of the freezing point ice grows from the shores and the edges of
  ice; in harder frost anywhere. Lakes freeze weeks after the first frosts and the sea later still, because the water
  lags the air: frozen lakes in winter at high latitudes, thawing in spring.
- **Thickening**: in frost the water under an ice cover freezes downward at dh/dt = a·ΔT / 2h (a second block in about
  80 days at -10 °C), up to 6 blocks and never to the bottom.
- **Melting**: ice melts above the freezing point of the water it floats on at 1.5 cm a degree-day (a block in about a
  week at 10 °C), driven by the air above it, the water over it, or the ground if buried: the top of a stack first.
  Vanilla's melting by block light stays.
- **Snow**: where the [planetary weather](weather.md) has rain or snow falling (as often as it is heavy: every visit
  at 2 mm/h or more; vanilla's global rain where there is no planetary weather), the air at or below 1 °C brings snow
  instead: layers settle one per visit up to
  `temperatureSnowLayers` (4; or the `max_snow_accumulation_height` rule if higher). Below -15 °C, snow falling on old
  snow (snow blocks, a full layer) lies as powder snow; powder snow slumps into four layers above 0 °C. Snow layers melt
  at 2.5 cm of snow a degree-day (a layer a day at 5 °C). Without the planetary weather, dry places (climate humidity
  below 0.2) get neither snow nor rain. Cauldrons fill by the same choice of rain or snow.
- **Heat** (`WaterHeating`, 3 December 2026): on a random tick of lava (1150 °C), molten rock (its own temperature),
  a magma block (900 °C) or bared crystal mush (its solidus), the water beside it and over it heats: at the boil
  where it touches, and up a plume above it whose excess falls off over 3 blocks (entrainment of cold water). That
  is the water's temperature in the model for a random-tick interval after each heating, relaxing back over another:
  organisms, the water's chemistry, the heat field and the probe feel it (a sparse map, at most 16384 blocks per
  dimension). Where the water's surface is within 4 blocks over the contact (a puddle, a trickle, a shallow pool; not
  the body of a deep lake or the sea), its top block boils off in steam with a hiss, with the chance the heat delivered
  over a random-tick interval bears to the energy it takes: film boiling across a steam film (h ≈ 250 W/m²K plus
  radiation: 470 kW/m² from lava, 300 from a magma block) against 2.6 GJ to heat and vaporise a cubic metre from
  15 °C, less by e^(-depth/3) through deeper water. A puddle on a magma block lasts about two random-tick intervals,
  beside lava about one. One random neighbour feels the rest: mud dries to dirt, a wet sponge dries, ice melts, snow
  and powder snow vanish. Molten rock still cools through the heat field. Magma blocks random-tick for this (vanilla's
  don't; their bubble columns stay); crystal mush sealed in rock looks at one neighbour and stops.
- Generation still places snow caps and lake and sea ice from the annual mean ([terrain](terrain-systems.md)); the
  running world then melts and grows them by the season.

## Plants and other organism blocks
Where they live is still the climate's annual mean (`Organism.thrives`); the temperature of the moment (the water's,
under a floating mat the water's below it, on land the air's) sets how fast they grow and spread and when heat kills
them (`OrganismTemperature`). Growth follows the cardinal temperature model with inflection (Rosso et al. 1993,
J. Theor. Biol. 162, 447): 0 at a minimum and maximum, 1 at the optimum. Below the minimum they are dormant (neither
grow nor die: seagrass in winter water, moss under snow); past their lethal limits they die (a quarter of their random
ticks there). Each random tick's spreading and kelp's growing upward are scaled by the growth.

| Organism | Min | Best | Max | Dies |
|---|---|---|---|---|
| Microbial crust | -5 | 28 | 50 | above 70 (hot-spring mats grow to ~73) |
| Sea lettuce | 2 | 20 | 30 | above 33 |
| Kelp | -1.5 | 12 | 20 | above 23 (marine heatwave die-offs) |
| Red seaweed | -1.5 | 15 | 28 | above 31 |
| Seagrass | 4 | 20 | 32 | above 35 |
| Sea sponge | -1.9 | 15 | 30 | above 33 |
| Moss | -3 | 15 | 30 | above 45 |
| Sargassum | 18 | 26 | 32 | below 10, above 35 |
| Green bloom | 12 | 28 | 37 | above 45 |
| Red tide | 15 | 24 | 32 | below 6, above 35 |

Animals (organisms) read `Habitat.temperature`, now this model; their own temperature traits are the life model's.

## Reading it
- **Heat probe** (debug tab): besides the heat field, the air at the block with its parts (annual mean, season, day,
  altitude or depth, day of the year, latitude, continentality, cloud) and, in or by water, the water's temperature
  there, its surface temperature with its parts, the deep water's, the freezing point, sea or fresh, and whether it is
  freezing over. The geology probe's atmosphere reading and the debug block's temperature use the model too.
- `/serilis temperature [pos]` (operators): the same lines.
- **F3** (single player): `Temperature: air ... (annual mean, season, day, altitude)` where the player stands.

## Cost
- Model alone (`TemperatureModelTest.perCallCost`): about 0.3-0.5 µs for the air, 0.4-0.7 µs for the water per call.
- A column's climate is read once and cached (64k columns): about 1 µs for the temperature; the first read in a new
  128-block climate cell also walks the humidity upwind (0.5-2.5 ms, cached by the climate model; the same walk plants
  already trigger).
- In the world (GameTest `temperature_tick_cost`, 2026-12-03, inside a test override, on the test server's non-Serilis
  world): a precipitation pass at a column 1.2-1.7 µs, an ice random tick 1.1-2.2 µs, a snow layer's 0.2-0.4 µs, a hot
  block's 0.3-0.5 µs, a temperature lookup 0.75-2 µs. The precipitation pass visits about one column per chunk every
  16 ticks, so a thousand loaded chunks cost about 0.1 ms a tick; ice and snow add a microsecond or two to random ticks
  they already had. Each organism block's random tick adds one lookup. On a Serilis world a lookup adds the model
  (0.3-0.7 µs) to the cached column; not yet measured in a running Serilis world.

## Checks
- `TemperatureModelTest`: seasons opposite in the two hemispheres, tiny at the equator, larger towards the poles and
  inland; land peaking about a month after midsummer; the sea lagging the land by over 30 days and swinging less than
  half as much; a pond following the air and a lake lagging; the day's range in deserts and humid places, peaking at
  15:00, damped by cloud, none in the polar night; the lapse rate; the ground damping the seasons; the thermocline (a
  40 m lake warm on top and ~4 °C at the bottom in summer, frozen over and 4 °C at the bottom in winter, the deep sea
  at 2 °C); sea water at -1 °C staying liquid where fresh water freezes; no seasons without tilt; every organism's growth
  curve; a real planet's 60 °N with winter frost and summer warmth.
- GameTests (`TemperatureGameTests`, each fixing the temperature over its own area): a pond freezes from the shore at
  -1 °C, anywhere at -10 °C, only at its surface, thaws at 15 °C and doesn't freeze at 10 °C; snow settles four layers
  at -5 °C, holds in the cold, melts at 8 °C; beside a hot block a puddle boils off but a pool's body doesn't, mud dries
  to dirt, a wet sponge dries and ice melts; magma blocks random-tick, bring the water on them to the boil, boil a
  puddle off and the top of a 3-deep pool, warm the pool less with height, and leave water under a lid; the hooks'
  costs (with a magma block's and sealed crystal mush's random ticks).
- `WaterHeatingTest`: film-boiling fluxes, the energy to boil a block, a magma block boiling a puddle in about two
  random ticks and lava faster, less through deeper water and none past 4 blocks, the plume's temperatures.

## Limits
- Weather is vanilla's (one rain state for the dimension); the planned meteorology would give local cloud and rain.
- The client still draws rain or snow by the biome's temperature, so it can rain visibly where snow settles.
- The heat field reads its surroundings when it meets a cell and keeps them, so a long-lived heat-field member sees the
  season it was met in.
