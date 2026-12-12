# Weather

## Regional weather • 12 December 2026

When a forecast cell exceeds 2,048 blocks, nearby players share a 256-block grid. Each receives 33 × 33 cells on the existing weather channel. Wind transports local moisture, cloud and temperature fronts. Local condensation and showers affect server rain checks, cooling and the client view. The renderer adds moving gaps within coarse cells. The global map, wind and storm centres still come from the planet model. Initial planet sampling still takes time. Regional state follows players in memory and restarts from the coarse forecast on reload.

Rain, snow, storm and clear commands also seed the regional cells near the caller. Rain and thunder
travel with the wind and decay between forecast steps. Changing the coarse weather reinitialises the
regional window. The near-field seed is bounded by the active weather area.


Serilis worlds (every Serilis preset and planet size) have no vanilla weather: no global rain/snow/thunder cycle, no
rain or snow drawn by biome, no vanilla cloud layer, no sky darkening from a world-wide rain level. Instead one moving
atmosphere covers the whole planet and decides, place by place, the clouds, rain, snow and thunderstorms. This is the
first step of the roadmap's [planetary clouds and meteorology](../ROADMAP.md#planetary-clouds-and-meteorology-planned):
the shared atmospheric state and moving ordinary cloud and precipitation fields. Other dimensions keep vanilla's weather.

Pure model: `common/world/weather/Atmosphere` (unit-tested, `AtmosphereTest`; `AtmosphereBenchmark` on real planets).
In the world: `PlanetWeather` (per dimension, saved with the level), `WeatherHooks` and the mixins in
`mixin/weather` (vanilla's questions), `WeatherCommands`. Client: `client/weather/ClientWeather` (the cells round the
player), `SerilisClouds` (shaders `serilis:core/clouds`), the debug map's `WeatherOverlay`.

## The atmosphere
- **Grid**: cells of about 256 blocks over the whole map, at least 32 around the planet (a 4,096-block planet has
  128-block cells) and at most 256 around (bigger planets get bigger cells: an Earth-sized one has 156 km cells), so
  the grid never has more than 256 × 128 cells and costs under a megabyte or two. It wraps east-west with the planet;
  the poles are walls (nothing crosses them; air reaching a pole turns along it). Unbounded flat maps repeat the
  weather every 32,768 blocks both ways, as their climate bands repeat north-south.
- **State per cell**: water vapour and cloud water (column millimetres, as precipitable water), a temperature anomaly
  (°C over the [temperature model](temperature.md)'s) and a pressure anomaly (hPa). A step every 100 ticks (5 seconds).
- **Surface**: per cell the mean ground height and the share of water (3 × 3 samples of the base terrain), the
  climate's annual mean temperature, humidity and wind (`ClimateModel`). The surface air temperature is the
  temperature model's at the cell's mean surface (latitude, altitude, sea, season, day and night, cloud damping the
  day's swing) plus the anomaly.
- **Wind**: the climate's (circulation bands, swirls, terrain) plus a pressure-driven part: air flows from high to low
  pressure, turned by the planet's rotation (to the right in the north, by up to about 63° at the poles, less towards
  the equator) against surface friction, so it circles lows anticlockwise in the north and clockwise in the south.
  Weather moves at `weatherWindScale` blocks a second per m/s (0.15: an 8 m/s breeze carries clouds 1.2 blocks a
  second, 1,400 blocks a game day).
- **Transport**: vapour, cloud water, the anomalies and pressure move with the wind (a conservative finite-volume
  scheme, MUSCL with a minmod limiter, split by direction, in substeps under a Courant number of 0.45), so water is
  only gained by evaporation and lost by precipitation reaching the ground (checked to 1e-4 in `AtmosphereTest`).
- **Saturation**: Clausius-Clapeyron, 45 mm of column water at 15 °C, about 6.5% more per degree.
- **Evaporation** towards saturation, 35% of the deficit a day over open water, less over land (10-60% of that by the
  climate's humidity), a third over frozen sea.
- **Lifting**: air pushed up a slope along the wind, converging into a low, or overturning in convection cools (as
  extra degrees off the saturation temperature); air sinking down a lee slope warms. Air carried onto high ground is
  colder anyway (the lapse rate), so mountains wring rain out of the air crossing them and leave rain shadows (the
  test ridge: 0.77 mm/h on the windward slope, none in the lee, relative humidity 0.76 against 0.33).
- **Clouds**: condensation above 80% of the lifted saturation (cloud forms in part of a cell before all of it is
  saturated), cloud evaporating below it; latent heat warms the anomaly 0.12 °C per mm condensed. Cover: the cloud
  water's (√(water / 0.8 mm)), or short of that scattered fair-weather cloud from the humidity (Sundqvist 1989:
  1 − √((1 − RH) / (1 − 0.45))). Convective cloud covers less of the sky but towers.
- **Cloud base** is the lifting condensation level, 125 m per degree of dew-point depression (the depression about
  20 °C × (1 − RH), plus 1.5 except in near-saturated air, so fog sits on the ground), converted to blocks with the
  climate's lapse rate (a block of altitude is about 5.4 m of air). The top adds 400 m plus 1,800 m × (cloud water)^0.8,
  and up to 8 km more in convection, at most 12 km: cloud heights come from the air, not the world's build height.
- **Precipitation**: autoconversion (Kessler 1969): cloud water beyond 0.3 mm rains out at 24 a day (four times faster
  in strong convection); part of it evaporates falling through dry air (virga: up to 80% under dry air) and goes back
  to vapour, cooling the air. The rest reaches the ground (mm/h).
- **Fronts**: the pressure-driven wind carries the climate's temperature gradient (reduced to sea level), so a low
  pulls warm air poleward ahead of it and cold air behind it; anomalies fade over 2 days.
- **Pressure** relaxes over 3 days towards a thermal balance (0.8 hPa lower per °C warmer; land heated in the
  afternoon is a thermal low). New lows form at random, one per 3,000 × 3,000 blocks every 3 days in the storm tracks
  (around 50° latitude, ±14°) and weaker ones in the tropics (around 10°), 4-12 hPa deep (tropics 3-7) and 800-1,500
  blocks across (tropics 500-900): physical sizes, whatever the planet's size. They deepen over half a day, then move
  and fill with the air round them. (`weatherStormRate` scales how often.) This is seeded, not grown from baroclinic
  instability: a first approximation. A low is never drawn narrower than 1.2 cells, so on planets with cells over
  about 960 blocks (over ~250,000 blocks round) lows are drawn bigger and as many fewer form (one per 3,000 × 3,000
  blocks scaled by the square of the drawn size): an Earth-sized planet has a few hundred at a time. (Before
  4 December 2026 it seeded one per 3,000 × 3,000 blocks there too, ~10^8 every three days, each a whole cell wide:
  over a gigabyte of them, minutes a step, and the garbage collector stalling the server for seconds.)
- **Convection**: warm (above 10 °C), humid (relative humidity over 0.55) air is unstable, most over land heated in
  the afternoon: extra lifting, taller cloud, heavier showers. **Thunderstorms** where showers over 2 mm/h come out of
  strongly unstable air.
- **Snow line**: the height where the air is 1 °C (the temperature model's snow threshold), from the cell's surface
  temperature and the lapse rate.

## In the world
- **Running**: the server samples the planet's surface on a worker thread when the dimension first ticks (about 10 s
  for a 32,768-block planet, about 2.5 minutes for an Earth-sized one, 6-9 minutes while the server is also generating chunks; the sky is clear meanwhile; with its own climate
  model, so it doesn't evict what chunk generation keeps in the shared one's caches), then restores the saved state or spins up a fresh one for 72
  steps. Each step runs on the worker; the server thread only swaps the finished state in (0.001-0.01 ms a tick). The
  whole planet steps, loaded or not, so weather moves through unloaded regions. It stands still with `weather` off
  (config) or the `advance_weather` game rule off. Saved in the level's data (`serilis:planet_weather`, format 1:
  vapour, cloud, anomalies, pressure, forming lows); a planet whose grid changed starts afresh.
- **Local precipitation**: rain or snow falls where the cells' rain at the ground (interpolated between cell centres)
  is at least 0.1 mm/h; snow where the air there is at or below 1 °C (the temperature model's, at that block), rain
  above. Vanilla's `isRainingAt`/`precipitationAt` answer this (a mixin on `Level`), so farmland, fire (put out and
  kept from spreading by rain nearby), entities getting wet (and fire on them put out, endermen hurt), fishing bites,
  dripping leaves and lightning's targets follow the local weather. The precipitation pass (snow settling, cauldrons,
  freezing) visits a column as vanilla's does and lets it snow or rain there as often as it is heavy (every visit at
  2 mm/h or more). Vanilla's global `isRaining()` stays false on Serilis worlds.
- **The temperature model** uses the local cloud cover (it damps the day's swing) and adds the weather's warm and cold
  spells to the air (shown as "day/weather" and "weather" in `/serilis temperature`). Water doesn't feel the anomaly.
- **Wind**: the Wind effect and its push (`WindHandler`, `WindPayload`, `ClientWind`) use the weather's wind: the
  climate's plus storms' winds.
- **Lightning**: every half second, for each player a random point within 320 blocks is tried: under a thunderstorm
  of strength s it strikes with chance 0.1 × s, at vanilla's target near there (lightning rods, then living things in
  the open, then the ground), where rain is falling. Vanilla's thunder (a bolt in any loaded chunk while it
  thunders) is off. `weatherLightning` turns strikes off.
- **`/weather`**: on Serilis worlds `clear`, `rain` and `thunder` change the air round you (dry air, rain cloud over
  1,200 blocks, a storm) instead of a global cycle, and say so; the change then drifts with the wind. Elsewhere it is
  vanilla's.

## On the client
- **Snapshots**: after each step, and when a player moves into another cell, the server sends the cells within about
  4,096 blocks (at most 25 × 25): cover, rain, storm, instability, cloud base and top, the snow line and the wind,
  ~14 bytes a cell (protocol 13). The snow line is corrected by the temperature model at the player's own column, so
  the client's rain and snow agree with what settles. The client blends from one snapshot to the next over the step.
- **Rain and snow**: vanilla's weather renderer, splashes and rain sounds, fed per column from the cells (`ClientLevel.
  getPrecipitationAt`): rain at least 0.1 mm/h; snow above the snow line, sleet (a mixture of rain and snow columns)
  in the 57 blocks (1-3 °C) below it, rain lower down. The rain strength where the camera is (√(rain / 12 mm/h), at
  least 0.15 when anything falls), eased over about five seconds, drives vanilla's sky darkening, fog, star fading
  and how many splashes and sounds there are; thunder strength follows the storm. No sky darkening without rain.
- **Clouds** (`SerilisClouds`, a first prototype): after the opaque world and distant terrain, one screen pass
  marches each pixel's ray through the layer from the lowest cloud base to the highest top round the camera,
  stopping at the scene's depth (a copy of the depth buffer, so mountains hide clouds behind them and poke into low
  ones). Each sample reads the cells (cover, base, top, darkness; convection, storm, rain; two small textures) and
  shapes them with value noise drifting with the wind where the camera is: broad flat layers in stable air, billowing
  towers in convective air. Light: brighter towards the tops, darker in thick rain and storm cloud, a silver lining
  towards the sun (Henyey-Greenstein, g = 0.6), the fog colour as ambient and haze with distance; at night the moon
  lights them faintly. Client config: `clouds.enabled`, `clouds.distance` (3,000 blocks), `clouds.steps` (24);
  `-Dserilis.cloudDebug` draws flat colours (red cover, green convection, blue storm). Vanilla's cloud layer is never
  drawn while the planetary weather is active.
- **F3** shows a "Weather:" line: what falls here and how hard, cover, base and top, snow line, storm, wind.

## Debugging
- `/serilis weather [here]`: the cell you stand in (vapour, saturation, cloud water, cover, base and top, rain here
  and what falls at the ground, snow line, surface air, anomaly, pressure, wind, lifting, instability, storm), the
  planet's total water and forming lows, and the costs.
- `/serilis weather rain|snow|clear [radius]`, `humidity <0..1.5> [radius]`, `anomaly <°C> [radius]`, `storm [hPa]`:
  change the air round you (default 1,200 blocks; the change takes effect within a step, five seconds, then drifts).
- `/serilis weather fastforward <steps>`: runs the whole planet ahead (240 steps is a game day) and reports ms a step.
- The debug map (M): key C cycles a weather overlay over the whole planet: cloud cover (yellow to red where there are
  thunderstorms), rain at the ground (0.1 to 20 mm/h, blue), pressure (blue lows, red highs). The readout gives the
  cell under the cursor.

## Costs
Measured (`AtmosphereBenchmark`, this machine): a 32,768-block planet (128 × 64 cells) samples its surface in about
10 s and steps in 9 ms on the weather thread (every 5 s); an 8,192-block planet (32 × 16) in 0.7 s and 0.7 ms; the
largest grids (256 × 128, an Earth-sized planet) sample their surface in about 145 s and step in 33 ms (4 December
2026; before, an Earth-sized planet's lows took minutes a step and ran the server out of memory). The server thread's share is the swap,
snapshots and lightning checks (`/serilis weather` shows the running mean). Snapshots: about 9 kB a player every 5 s.

## Not yet
Everything else in the roadmap's section: vertical structure (one column per cell: no wind shear, no layered
cloud), extended regional coverage and storm-resolving volumes, lows grown from the dynamics instead of seeded, coastal
breezes at block scale, organised storms (squall lines, supercells, cyclones), hail, the precipitation's water
reaching the world's water (it neither fills ponds nor dries them), volumetric clouds with self-shadowing and cloud
shadows, further checks of the cloud composite after translucent water in both graphics modes,
lightning flashes in the sky and distant thunder without
a bolt, and multiplayer agreement of the cloud detail (each client's detail noise drifts on its own; the cells
agree).

Vanilla checks that still read the global weather (always clear on Serilis worlds): `isRaining()`/`isThundering()` in
bees going home, foxes and pandas reacting to thunder, monsters' spawn light during thunder, sleeping through a
thunderstorm by day, the `weather_check` loot condition, and other spawn rules that ask about thunder. (Riptide, entities getting wet and
the rest that ask `isInRain` or `isRainingAt` are local.)
