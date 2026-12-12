# Batch 3 checks, 12 December 2026

## Recovery boundary

Starting from `cb34ede`, the following commit sequence restores the recorded edits in dependency order.
The baseline already contained the organism, weather and water systems. No post-baseline crafting
recipe changes were found. The recovered edit records included the asset generation code.

| Commit | Change missing at baseline |
|---|---|
| `5bf0e92` | Close the render pass before cloud texture uploads. |
| `3d4b3fb` | Bound storms on large planets and cache distant seawater queries. |
| `c78459f` | Apply humidity to crusts in generator revisions 13/14, update presets and show distant mats. |
| `ac41219` | Crosshair panel, K/G controls, creative pick, client settings, language entries, protocol 15 and tests. |
| `6187f7b` | Use the debug map pipeline and cache for world creation previews. |
| `62e6d34` | Force rain and increase sampling in the detritus spread test. |
| `3af9fcd` | Period-dependent reefs, submerged living heads, fossil head block and item, generated textures and models. |
| `67f1849` | Sample fractional shores, preserve dry flats and distinguish reef colours from ice. |
| `24c904e` | Regional coast styles, relief, rock and wind forms, revision tests and EarthGeo diagnostics. |
| `1a51acf` | Client smoke tools and roadmap notes. |

At this boundary an uncached build matched all 608 production and 119 test class files in the surviving
Gradle cache byte for byte. The 424 unit tests and 45 required GameTests passed. The detritus spread
test also failed once during the sequence and passed unchanged on repeat. Class comparisons do not verify
documentation or resources. Original save data and original run screenshots were unavailable.
All checks below are new runs. Subsequent implementation commits extend this baseline.

## Earth-scale relief

The same EarthGeo relief scan on revisions 12 and 14 returned elevations −533 to **931** on both,
13% land and 2.2% of land below sea level. The reported drop to 884 did not reproduce. These are sample
extrema. A higher peak between samples or outside the region remains possible.

```
EarthGeo relief -3229385190920398495 12 early_ediacaran 40000000 0 0 100000 400
EarthGeo relief -3229385190920398495 14 early_ediacaran 40000000 0 0 100000 400
```

## Organisms near the player

Run the following separately in a development checkout. The harness creates a disposable Terran world
under the build directory. It fills an enclosed tank and seeds paddlers within a few blocks of the player.

```
gradlew.bat -I tools/batch3-smoke.gradle runClient -Pqualification=organisms
gradlew.bat -I tools/batch3-smoke.gradle runClient -Pqualification=stress
```

Observed in the integrated client, revision 13, world seed 777, 854 × 480, RTX 4060 Laptop GPU,
before the subsequent circulation and founder changes. Allow 60 server ticks for warm-up and sample
through tick 180. Simulation costs cover the trailing 100 ticks. Server cost is the smoothed whole tick.
The client samples its displayed FPS counter during the interval. Its 30/60 plateaus limit comparisons.
Draw preparation excludes GPU work. Client and server snapshots can differ by a few organisms.

With normal crowding, 2,048 three-part paddlers remained and drew. Larger releases shrank rapidly.
Individual tinted bodies were visible at low density. At high density they obscured one another.
With the hard cap alone, 4,096 stayed below 50 ms even for the worst observed simulation tick.
At 8,191, the average whole tick stayed under budget but the simulation peaked at 68.49 ms.
At 16,383 and 19,999 the server fell behind. These short trials do not establish a general population
limit for other hardware, complex body plans, open water, multiplayer or prolonged play.

Tank screenshots show [64 released](references/batch3/population-64.png),
[2,048 released](references/batch3/population-2048.png) and the [20,000 stress release](references/batch3/population-20000.png).

### Normal density control

```text
population-0 live count 0, server 3.00 ms/tick, simulation mean/worst 0.14/3.29 ms, fps p10/median 29/30, Organisms: 0 drawn (0 parts), 0.000 ms to prepare
population-64 live count 65, server 3.27 ms/tick, simulation mean/worst 0.89/3.72 ms, fps p10/median 29/30, Organisms: 65 drawn (193 parts), 0.117 ms to prepare
population-256 live count 256, server 3.61 ms/tick, simulation mean/worst 1.52/4.48 ms, fps p10/median 30/30, Organisms: 256 drawn (768 parts), 0.191 ms to prepare
population-512 live count 512, server 4.72 ms/tick, simulation mean/worst 2.73/8.97 ms, fps p10/median 30/30, Organisms: 512 drawn (1536 parts), 0.312 ms to prepare
population-1024 live count 1024, server 3.70 ms/tick, simulation mean/worst 1.86/8.45 ms, fps p10/median 29/30, Organisms: 1024 drawn (3072 parts), 0.498 ms to prepare
population-2048 live count 2048, server 3.76 ms/tick, simulation mean/worst 1.70/3.71 ms, fps p10/median 29/30, Organisms: 2048 drawn (6144 parts), 0.956 ms to prepare
population-4096 live count 2398, server 5.29 ms/tick, simulation mean/worst 2.88/8.52 ms, fps p10/median 30/30, Organisms: 2398 drawn (7194 parts), 1.183 ms to prepare
population-8192 live count 2305, server 5.80 ms/tick, simulation mean/worst 3.27/11.40 ms, fps p10/median 59/60, Organisms: 2316 drawn (6948 parts), 1.212 ms to prepare
population-16384 live count 2197, server 4.34 ms/tick, simulation mean/worst 2.13/6.95 ms, fps p10/median 59/60, Organisms: 2197 drawn (6591 parts), 1.477 ms to prepare
population-20000 live count 2177, server 3.84 ms/tick, simulation mean/worst 1.84/7.20 ms, fps p10/median 59/60, Organisms: 2177 drawn (6531 parts), 1.094 ms to prepare
```

### Hard cap only

```text
population-0 live count 0, server 3.07 ms/tick, simulation mean/worst 0.14/3.47 ms, fps p10/median 29/30, Organisms: 0 drawn (0 parts), 0.000 ms to prepare
population-2048 live count 2049, server 14.81 ms/tick, simulation mean/worst 11.77/36.99 ms, fps p10/median 29/30, Organisms: 2048 drawn (6144 parts), 1.296 ms to prepare
population-4096 live count 4096, server 20.90 ms/tick, simulation mean/worst 17.81/37.97 ms, fps p10/median 29/30, Organisms: 4096 drawn (12288 parts), 1.828 ms to prepare
population-8192 live count 8191, server 40.74 ms/tick, simulation mean/worst 36.30/68.49 ms, fps p10/median 29/30, Organisms: 8191 drawn (24573 parts), 5.060 ms to prepare
population-16384 live count 16383, server 90.20 ms/tick, simulation mean/worst 81.85/170.69 ms, fps p10/median 29/30, Organisms: 16383 drawn (49149 parts), 11.957 ms to prepare
population-20000 live count 19999, server 116.01 ms/tick, simulation mean/worst 105.67/192.81 ms, fps p10/median 29/30, Organisms: 19999 drawn (59997 parts), 16.100 ms to prepare
```

## Coast styles in play

```
gradlew.bat -I tools/batch3-smoke.gradle runClient -Pqualification=coasts -Pbatch3Settle=650
```

Terran preset, revision 15, seed 777 (terrain seed 6349830439679693665). The harness scanned
17,356 land samples, took the strongest sample for each style and searched nearby for a wet/dry
crossing. Weights below belong to the search samples. Coordinates are the offshore cameras.
The two earlier passes at higher altitude gave very smooth silhouettes. Closing in revealed
more structure but did **not** make all five types recognisable.

| View | X, Y, Z | Weight | What is visible |
|---|---|---:|---|
| [Strand](references/batch3/shore-strand.png) | −8316, 111, 3064 | 1.000 | Low, gently curved beach with a narrow strip at the waterline. |
| [Archipelago](references/batch3/shore-archipelago.png) | 14940, 116, −7036 | 0.999 | Steep snow-covered slope. No clear group of islands. |
| [Cliffed](references/batch3/shore-cliffed.png) | 10508, 158, −5032 | 0.975 | Steep rocky coast and a small outcrop, partially obscured by snow. |
| [Barrier](references/batch3/shore-barrier.png) | 7216, 111, 2264 | 1.000 | Thin curved strip beside a high bank. No clear enclosed lagoon. |
| [Deltaic](references/batch3/shore-deltaic.png) | −3272, 111, 260 | 0.990 | Stepped promontory in rain. No visible branching channels. |

One site per style tests recognition at those points. It cannot establish the frequency of each form.
Abrupt boundaries between detailed chunks and distant tiles are visible in these shots, especially
at the delta. The distant colour and isolated-height filters target the coarse land mesh. They leave
the transition between loaded and distant terrain as an open issue.

The [overhead storm view](references/batch3/coastal-storm.png) shows a cloud edge in front of the sea
at camera height 1,043. The cloud pass now follows water transparency. This view does not reproduce
the original lake scene in both graphics modes. Checking that scene and comparing cliff silhouettes
against the original screenshots would require the missing save or equivalent locations.

## Earth-size weather

```
gradlew.bat -I tools/batch3-smoke.gradle runClient -Pqualification=earth -Pbatch3Settle=360
```

Revision 15, seed 777, 40,000,000-block circumference. The 256 × 128 planetary grid used 156,250-block
cells. The client received 33 × 33 cells at 256 blocks each. The initial storm command changed a coarse
cell but all local rain values remained zero. After adding local command seeding, the repeat run showed
the following sequence.

- [Natural sky](references/batch3/earth-sky.png) at 1518609, 102, 1518615 had 0–40% cover and no rain.
- [After seeding a 20 hPa storm](references/batch3/earth-storm.png) the same position showed rain and
  dark clouds. The surrounding window had 0–62% cover and 0–8.86 mm/h of precipitation.
- [From above](references/batch3/earth-front.png), 768 blocks east, the window had 0–48% cover
  and 0–5.47 mm/h of precipitation.

Weather startup took 187 seconds initially and 174 seconds on repeat. These runs verified a seeded
shower and spatial variation. They do not measure naturally developing storm frequency, long-term
front dynamics or multiplayer performance.

## Build checks

The full regression run passed 432 unit tests before the regional command correction. The final build
after that correction passed 57 focused unit tests and all 45 required GameTests. Asset validation
checked 236 blockstates, 251 item definitions and 1,080 models with zero reported problems. The standard
jar contains the circulation and regional weather code and thrombolite assets. It excludes the smoke harness.
