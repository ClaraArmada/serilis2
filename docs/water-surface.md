# The water surface

Water's texture is drawn by the mod every tick instead of vanilla's looping animation (client config
`waterFx.enabled`, on by default; off gives vanilla water back). The aim is the look of shader-pack water such as
Complementary with Euphoria Patches (sharp bright wave lines, crests and calm sheltered water) within the vanilla
renderer, and to show the wind: which way it blows, how hard and how gusty the water is.

Model: `client/water/WaterWaves` (pure Java, unit-tested in `WaterWavesTest`). In game: `client/water/WaterSurfaceFx`
writes three sprites into the block atlas each tick, and `FluidRendererWaterMixin` points water's faces at them.

## What it shows
- **Direction**: wave trains spread about the wind's direction (cos^s, narrower in stronger wind), so crests lie across
  the wind and move downwind. In a calm the ripples have no direction and the bright lines form a faint, slowly
  shifting network.
- **Strength**: the roughness follows the mean square slope of the sea measured from sun glitter, σ² = 0.003 +
  0.00512·U (Cox and Munk 1954): glassy in a calm, high contrast in a gale. Longer waves gain on short ripples as the
  wind rises.
- **Whitecaps**: foam on the highest crests covering W = 3.84·10⁻⁶·U^3.41 of the surface (Monahan and
  O'Muircheartaigh 1980), drawn twice as much since foam is the clearest sign of wind at a glance: none below about
  4 m/s, flecks at 8, about 2% at 10, patches at 15 and more (capped at 15%).
- **Speed**: every train moves at its real speed, deep-water gravity-capillary waves (ω² = gk + (σ/ρ)k³, about 0.7 to
  1.8 m/s for these wavelengths), plus the surface drift, about 3% of the wind.
- The wind is the wind at the camera as the server reports it (`ClientWind`), followed with a lag of a few seconds
  (waves take time to build and die down). Under a roof the server reports no wind, which says nothing about the lake
  outside, so the water keeps the last open-air wind. `-Dserilis.waterFxWind=x,z` (m/s east, south) forces a wind for
  checks.

## Drawing
- **Still water** (`serilis:block/water_fx_still`, 128 px): a tile four blocks across, each block taking its quarter
  by world position, so the pattern repeats every four blocks rather than every block. 32 pixels per block, or 16
  (`waterFx.resolution`, a quarter of the cost, drawn at the same sprite size).
- **Sheltered water** (`water_fx_still_sheltered`): the same surface in a quarter of the wind, for water that
  `WaterSurfaceFx.windExposure(level, pos)` calls sheltered (below 0.5). That method is the hook for a wind-shelter
  model; for now it calls all water open.
- **Flowing water and waterfalls** (`water_fx_flow`, 64 px over two blocks like vanilla's): the surface runs along the
  flow at 1 m/s with streaks along it, rougher in wind. Its sprite is turned to each block's flow, so it shows no
  compass direction of the wind.
- Pixels are grey with alpha, averaging about vanilla water's (grey 160 to 180, alpha 180), so biome water colours
  tint them as before. `waterFx.strength` scales the contrast.
- Writing: each sprite is generated, scaled to the sprite, box-filtered down the atlas's mip levels and written with
  its stitching margin filled from the wrapped tile (the tile repeats), straight into the atlas texture.
- Turning it on or off rebuilds the chunk meshes (the UVs live in them).

## Cost
Each frame sums the 14 to 20 strongest wave trains (integer wave numbers across the tile, so every sine comes from
one table; the shading is a lookup on height). Measured offline on the dev laptop while other builds ran: about
0.6 ms for the 128-pixel still tile, 0.2 ms at 64 pixels, 0.1 ms for the flowing tile. In game the still tile is
redrawn every tick and the sheltered and flowing ones alternate ticks (ten times a second, vanilla water's own rate),
so roughly 0.6 to 1.2 ms per client tick at 32 pixels per block and a quarter of that at 16. The average is logged at
debug level every minute.

## Not done / next
- Wind shelter: fill in `windExposure` (the wind workstream's exposure factor).
- Distant terrain (LoD) water is drawn separately and keeps its flat colour.
- The pattern still repeats every four blocks; shader-like variation (per-region offsets or two tiles blended) would
  hide it on open sea.
- Shallow-water tint from depth and reflections need a shader (Euphoria does them in its water shader).
