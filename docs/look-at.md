# Look-at panel

A compact panel at the top centre of the screen names what the crosshair targets and what matters about it, like the
WAILA and Jade mods (added 4 December 2026, for identifying things without middle-click). Client:
`client/lookat/LookAtPanel`; server: `common/world/LookAtReport`; text: `common/world/LookAtText` (unit-tested);
payload: `common/network/LookAtPayload` (protocol 15).

## Keys and settings
- **K** (Miscellaneous) cycles the panel: off, on, debug detail. The choice is saved as `lookAt.mode` in
  `serilis-client.toml` (`OFF`, `ON`, `DEBUG`; default `ON`).
- **G** (Inventory) picks what you look at into the hotbar. In creative: the block's item, a bucket of the fluid (a
  molten rock bucket keeps the melt's composition and heat), the entity's pick item (spawn egg); it goes to the best
  hotbar slot, the slot's old item moving to a free slot, as vanilla's creative pick does. In survival it is vanilla's
  pick (blocks and entities within reach, taken from the inventory). Organisms have no item.
- `lookAt.range` (default 24 blocks; 0 = the player's block reach) bounds the ray.

## What it targets
One ray from the eye, the nearest hit winning:
- **Blocks** (their outline shapes) and **fluids**. Fluids are seen from outside only: with the eye in water the ray
  looks through it, so an underwater stromatolite or mat is what you see, not the water round you.
- **Organisms** (not vanilla entities): the bounding sphere of each part in the client's snapshot, as the organism
  inspector picks them. An organism in water is preferred over the water's surface in front of it.
- **Entities**: their hit boxes.

## What it shows
The title (with the item as an icon), the mod's name, then lines. The client knows:
- blocks: the block state's properties worth showing (stromatolite form and the sides it joins, a mat's faces,
  detritus layers and age, waterlogged), the temperature of hot blocks, hardness and whether it needs the right tool;
  fossil and living stromatolites are different blocks, so the title tells them apart;
- fluids: molten rock's composition and temperature (heat step), lava's (about 1150 °C), a flowing fluid's level;
- organisms: the number of parts and the size from the snapshot;
- entities: health.

The server adds (asked for only while the panel is on, when the target changes, at most five times a second, and
twice a second while it stays; answered at most once every 150 ms per player and only for targets within 64 blocks):
- **rock**: the lithology of a rock block (name, category, layered, the soil and sand it weathers to); for a producer
  in water, the oxygen it makes a day;
- **water**: temperature (the temperature model's, with vents and hot blocks), sea or fresh, dissolved oxygen (share of
  saturation and mg/L), carbonate chemistry (pH, calcite and aragonite saturation, marked when corrosive), plankton
  (suspended food) and dissolved organic matter a block, and depth (to the surface and to the floor). Water that isn't
  in the chemistry field yet shows the background values and is asked to join it, so the next answer is its own;
- **organisms**: species (number and name), kind of life and cell profile, size and life stage (juvenile while
  smaller than the size it may split or spawn at, adult past it, dead), energy, damage, body temperature and oxygen,
  and the inspector's skin and skeleton lines;
- **entities**: the temperature where they are.

**Debug detail** adds the target's coordinates and distance and your position and facing (client), and from the
server (operators only; others see "needs cheats"): the air at the target (temperature, humidity, dew point,
pressure), the wind (felt there, the free wind above, the share the shelter lets through and the height factor), the
local weather (precipitation in mm/h or dry, cloud cover, whether it rains there), sky and block light, the period,
generator revision and biome, and for blocks and fluids the column as generated (ground and water level, surface
material).

## Costs
Client: two block rays, the organism snapshot's spheres and one entity search a tick while the panel is on (or the pick
key is pressed). Server: a handful of cell lookups and short scans; the generated column (a few hundred microseconds)
and the air's shelter rays only in debug detail, at most twice a second per player.
