# Wind

The wind has two parts: the **free wind**, the regional wind over open country, and the **exposure** of a block,
how much of the free wind actually reaches it. The free wind comes from the climate model (`ClimateModel.wind`,
constant over 128-block cells: circulation bands, swirls, deflection around high ground, faster over water and
with altitude). Everything that feels the wind reads it through `WindExposure.freeWind`, so a moving atmosphere
(gusts, fronts) can be put there later; shelter is a multiplier applied on top of whatever comes out of it.

## Shelter and exposure (3 December 2026)

`WindShelter` (pure Java, `common/world/wind`) gives the exposure of a block for a wind direction: **shelter**
(0..1) times a **height factor**. The server and the client run the same code on their own copy of the blocks, so
they agree.

**Shelter.** Three parallel rays (through the block and one block to either side) are marched upwind over the
column heights (the motion-blocking heightmap): every block for 40 blocks, then every 3 blocks to 64. A column that
stands above the block and rises *abruptly* over the last three columns sampled (a wall two or more blocks high, a
cliff, a lee slope steeper than about 1 in 2) is an obstacle of height `He` (above the block, and no more than the
abrupt rise itself) at distance `d`. It shelters by the windbreak rule of thumb: the wind is cut most within 2–5
obstacle heights downwind, partly to 10, and is back by about 15 (shelterbelt measurements: a dense barrier cuts the
wind by 60–80% at 2–5 H and by ~30% at 10 H). Measured on a 3-high wall, at ground level:

| distance downwind | 1 | 3 (1 H) | 6 (2 H) | 9 (3 H) | 15 (5 H) | 21 (7 H) | 30 (10 H) | 45 (15 H) |
|---|---|---|---|---|---|---|---|---|
| shelter | 0.05 | 0.05 | 0.06 | 0.10 | 0.24 | 0.42 | 0.72 | 1.00 |

- Gentle slopes don't shelter: the flow stays attached to them. One-block steps and kerbs don't count.
- Close by (8 blocks) a column only counts if it is solid at the block's own level, so a roof or a canopy overhead is
  not taken for a wall. A **roofed** block walled in on all three rays (a room, a cave) gets **no wind at all**.
- Above a wall's top the wind is back. Upwind of a wall there is no shelter (the small slow-down in front of a
  barrier is ignored).
- Leaves shelter about half as much as solid blocks (a shelterbelt's porosity), fences, walls and slabs a little more.
- Liquids: no wind under water.
- Unloaded chunks count as open.

**Height.** Over open ground the wind grows with the logarithm of the height (the log wind profile,
`u(z) ∝ ln(z / z0)`, roughness `z0` = 3 cm, short grass), relative to 1.5 m where the climate's wind is meant: ×0.72
in the first block (0.5 m), ×1 in the second, ×1.33 at 6 m, at most ×1.6. The height is measured to the first solid
block below.

**Cost and caching.** One exposure costs about 5–7 µs in the world (2.3 µs on the unit-test grid; up to ~150 block
and heightmap reads, fewer once a ray is as sheltered as it gets); a cached lookup about 0.2 µs. Each level keeps a
16,384-entry table of exposures per block and wind direction (16 sectors), forgetting on collision. Entries last 5 s
on the server and 2 s on the client (chunks arriving on the client change shelter without a block change); a block
change that alters shelter (a solid or porous block, or a liquid, appearing or going) invalidates its 32×32-column
region and the eight around it at once.

## Where the wind acts

- **Players** get the Wind effect (strength by the wind at their body: free wind × exposure) and are pushed on their
  own client by the same rule, sheltered per block. A boat the player steers is pushed half as much.
- **Entities** (server, `WindEntities`): items in the air (twice a player's push: light), projectiles in flight (a
  60-block shot drifts about a block in a 10 m/s crosswind), unridden boats, and mobs, more the smaller they are
  (force grows with area, mass with volume), a third as much on the ground, not at all in water.
- **Organisms** ashore dry faster in the wind they feel (sheltered).
- **Particles** (client): every particle's horizontal velocity relaxes towards the local wind (free wind × the
  exposure of its block) each tick, by 8% for weightless ones (smoke, ash, dust, spores: the wind speed in about a
  second) down to ~0.5% for block fragments, by `0.08 / (1 + 15 × gravity)`. Under water and in sheltered rooms,
  none. Exposure is looked up when a particle enters a new block and every 16 ticks (a table probe).
- **Probes**: the atmosphere probe and the wind debug block show the felt wind, the free wind, shelter and the height
  factor; `/serilis wind` shows the same where you stand, what the wind would lift from the ground there, and the
  measured costs.

## Blown sand and dust

On the client (`BlownSand`), each tick a few random columns within 28 blocks are tried (8 on low, 24 on high). Where
the top is dry, uncovered loose ground and the wind felt about a metre up passes the threshold, it lifts:

- **Sand** (every sand colour, loamy sand) hops from about **5.5 m/s** (real fine dry sand starts to saltate at
  roughly 5–6 m/s a metre up): grains in low, short hops a few tenths of a block high, bouncing on landing, more of
  them as the wind grows (saltation flux ~ `u(u² − u_t²)`, after Owen 1964).
- **Dust** (silt, silty loam, sandy loam, loam, volcanic soil) lifts from about **7.5 m/s** as a faint, slow,
  translucent haze that drifts off with the wind; sand gives a little dust from 10.5 m/s.
- Not from wet ground (rain falling on it, or water beside or below it; dust not at all while it rains), from
  anything covered (plants, snow layers, blocks on top), or where it is sheltered (the threshold is on the felt wind).
- Coloured by the ground's material colour (`MaterialColours`), dust a little paler.
- Budget: the client setting `wind.blownSand` (OFF, LOW ~150, HIGH ~600 grains and puffs alive at once; default
  HIGH); `wind.particles` turns the particle drift off.

**Aeolian transport** (server config `aeolianTransport`, off by default): once a second near each player six random
columns are tried; where the top is exposed dry sand and the felt wind is over 9 m/s, the top block may move one
block downwind if that column is no higher. Sand piles up against walls and in their lee, and loose sand slides off
at 45°, so drifts and small dunes with slip faces form over days. It reshapes beaches and deserts, hence off.

## Not done yet

- No deflected direction: shelter scales the wind but doesn't turn it (wind funnelling between buildings, eddies in
  the lee, the speed-up over hill crests).
- The client uses the free wind of the player's 128-block cell for all its particles.
- One-block walls don't shelter; the bubble right in front of a barrier is ignored.
