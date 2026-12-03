<p align="center"><img src="https://i.imgur.com/d5VRpXR.png" alt="Serilis logo" width="700"></p>

# Serilis

Serilis is a Minecraft tech and progression mod with ambitions stretching from the stone age to the space age:
a world to fight and adapt to, with flint tools, engineering, machines, vehicles, clockwork, steam technology,
dieselpunk, and more.

The current beta focuses on the world those systems will inhabit: terrain, geology, climate, and the engine work
needed to explore tall, wrapping worlds. The full technology progression remains a long-term ambition.
See the [roadmap](ROADMAP.md) for planned mechanics, known issues, and completed work.

## Current features

- Plate-tectonic terrain with continents, mountain ranges, island arcs, rifts, ocean ridges, and hotspot islands.
- Hydrology on bounded worlds: oceans, inland basins, lakes, rivers, and carved valleys.
- Geological provinces, folded rock layers, faults, intrusions, and climate-dependent soils and surface materials.
- Tall terrain generated in 16³ sections, with a configurable vertical rendering distance. The Terran preset spans
  y = -1024 through 2031. A separate experimental deeper preset spans -2032 through 2031. Deferred cube residency,
  disk reads and vertical streaming are opt-in; native unbounded cubic chunks remain unfinished.
- Flat, equirectangular, and Mercator world shapes; planet maps wrap east–west.
- A world creation preview with terrain, temperature, humidity, and wind views, editable seeds, and a numeric planet
  circumference input. Earth-size extents are experimental; circumference changes preserve the chosen vertical bounds.
- Structural mountain belts on new worlds (generator revision 3): continuous range crests, fold-and-thrust belts whose
  rock layers fold with the ridges, foreland basins and tilted fault-block ranges along rifts; and headwater streams
  between the routed rivers. Existing worlds keep the revision they were created with.
- Volcanoes on new worlds (generator revision 5): stratovolcanoes, shields, calderas and cinder fields where plates
  make magma, with magma reservoirs, chambers, sills and conduits beneath them; molten rock as a separate fluid whose
  composition and heat set its colour and flow; fumaroles, hot springs, geysers and black smokers; aquifers with
  cenotes and springs. No eruptions yet. `/serilis find <feature>` locates examples. See [volcanism](docs/volcanism.md).
- Boulders and mineral geology on new worlds (generator revision 7): glacial erratics, granite tors with stacked and
  balancing boulders, kimberlite pipes, pegmatite dikes, skarn and massive sulfide with gossans over them, polymetallic
  nodules on the abyssal floor, and stromatolites (living in hypersaline lagoons and crater lakes, fossil in ancient
  dolomite). See [surface geology](docs/surface-geology.md).
- Life on new worlds (generator revision 9 and later): seaweeds, seagrass, sponges, moss and floating algae that spread very slowly
  where they can live and die where they can't; and a choice of geological period: the modern Cenozoic, the Early
  Ediacaran (mat-covered, before animals, a little colder) or the Tonian (microbes only; no soil, plants, animals or what
  they make). See [life](docs/life.md#periods).
- Temperature: air and water temperatures with seasons, days, altitude and a thermocline, from a real sun; lakes
  freeze in winter and thaw in spring, snow settles and melts, lava boils water off, plants grow by the temperature.
  See [temperature](docs/temperature.md).
- Weather: no vanilla weather on Serilis worlds; one moving atmosphere over the whole planet (humidity, cloud, pressure,
  wind, fronts and lows, rain shadows, afternoon showers and thunderstorms) decides local rain, snow and lightning,
  drawn with its own raymarched clouds. See [weather](docs/weather.md).
- Organisms: tiny evolving blobs with gene regulatory networks and evolvable jointed bodies (Sims-style body graphs, slow pre-neural muscles), feeding, splitting and dying into detritus, simulated
  in flat arrays and drawn in one call (thousands cost well under a millisecond a tick). See [organisms](docs/organisms.md).
- Sparse former-glacier valley systems, differential rock weathering, and terrain-shaped snow retention. See the
  [realism checks](docs/terrain-realism-checks.md) for implemented behavior versus pending in-game validation.
- Distant terrain rendering from terrain functions and remembered chunks, including observed trees and builds.
- Rock, gravel, soil, and sand families; falling and sliding loose blocks; basic flint and bone knapping.
- Geology and atmosphere probes for inspecting the generated world.

## Versions and installation

The current checkout targets **Minecraft 26.3**, **NeoForge 26.3.0.95**, and mod version **26.3-0.6.0-beta**.
The Java toolchain is **Java 25**. Version settings live in [gradle.properties](gradle.properties) and
[build.gradle](build.gradle).

Use a matching NeoForge installation and place the built mod JAR in its `mods` directory. For multiplayer, install
the matching mod on both the server and clients. Build instructions are below; the JAR is written to `build/libs/`.

## Creating a world

1. Open the create world screen and select **[SL] Terran** (selected by default for new worlds).
2. Press **Customize** to preview the map. Choose a seed and inspect the terrain and climate views.
3. Return to world creation and create the world.

The default Terran planet has a circumference of 32,768 blocks. **World Size** in the preview accepts a circumference
up to 40,000,000 blocks, with default and Earth-size shortcuts. It uses a complete 2:1 planet; there is no aspect-ratio
control. Circumferences must be multiples of 32 so both sides join at chunk boundaries. Sizes above 65,536 remain
experimental. Mountain ridges and massifs broaden progressively on larger new planets; height and block detail stay fixed.

Natural mob spawning is **off by default** (`naturalMobSpawning`); spawn eggs, spawners, commands, and breeding
still work. Wind can push exposed players (`windEffect`). These settings are owned by the server and synced to clients.

Distant terrain and vertical view distance are configured in `config/serilis-client.toml`; distant terrain also has
controls in Video Settings. Servers share the terrain seed and settings with clients by default for distant terrain
generation (`shareTerrainWithClients`); disabling this restricts clients to terrain from chunks they have seen.
Distant water stays untextured by default. Native-depth handover, retained seabed, water clarity/opacity and
experimental fluid texturing have separate client controls; see [coverage and underwater checks](docs/lod-water-checks.md).

The creation preview first shows a coarse map, then refines it. Its longest side defaults to 256 pixels;
`preview.resolution = 512` restores the previous detail. The same client config exposes preview workers, painting
time and bounded climate/cave caches. View changes reuse samples. See the
[visibility and preview checks](docs/terrain-visibility-preview-checks.md) for measurements and remaining validation.

LoD queues, remembered chunks and GPU vertex pools have configurable count/byte budgets and F3 telemetry. Terran
simulation also has a vertical distance (`verticalSimulationDistance`, 16 sections above/below players; 0 restores
whole-column ticking). Optional `experimentalCubeLoading` bounds evictable decoded palettes and defers mixed-cube
generation; `experimentalCubicDiskStorage` adds independent block reads and saves, including procedural records for
untouched terrain. `experimentalCubeStreaming` sends a nearby vertical window to compatible clients. These flags are
disabled by default. Metadata, horizontal tickets, entities and lighting still use bounded column systems; saved cubic
manifests require this mod. Compaction/export, multiplayer qualification and native unbounded lighting remain unfinished.
See the [cube and height checks](docs/cube-height-checks.md) before using these experimental paths.

Known limitations include unfinished wrapping interactions, no routed rivers in unbounded worlds, and distant-terrain
join/appearance tuning. See [ROADMAP.md](ROADMAP.md) for details.

## Development

Use the checked-in Gradle wrapper. CI launches Gradle with JDK 21; the build requests a Java 25 toolchain through
the Foojay resolver in [settings.gradle](settings.gradle). Initial setup may download Gradle, the toolchain, and dependencies.

From PowerShell on Windows:

```powershell
.\gradlew.bat build
.\gradlew.bat runClient
.\gradlew.bat runServer
```

On Linux/macOS, use `./gradlew` instead of `.\gradlew.bat`. The development server runs without a GUI.

Tests can be run separately:

```powershell
.\gradlew.bat test
.\gradlew.bat runGameTestServer
```

`.\gradlew.bat perfTest` measures terrain generation costs against a recorded baseline (machine-dependent, so it
is separate from `test`). Pinned reference scenes for before/after terrain comparisons are described in
[docs/reference-scenes.md](docs/reference-scenes.md).

Unit tests cover the pure Java terrain, strata, world wrapping maths, and distant terrain selection/meshing.
Game tests run a headless game server and cover rock drops, cobblestone recipes, and loose-block behaviour.
The [CI workflow](.github/workflows/build.yml) runs the build and both test layers; coverage gaps remain in the roadmap.

### Working with limited RAM

For a build with one Gradle worker, no parallel project execution, and no persistent daemon:

```powershell
.\gradlew.bat build --max-workers=1 --no-parallel --no-daemon
```

The configured Gradle heap limit is 1 GB; the test JVM has a separate 1 GB heap limit. These are not total process
memory limits, and worker processes, native allocations, or a running game require additional RAM. Avoid launching
the game or game tests while reserving memory for other work. A build is not guaranteed to fit in 1 GB.

### Source layout and generated assets

- `src/main/java/.../common/world/tectonic`: pure Java terrain, geology, climate, hydrology, and section generation.
- `src/main/java/.../common/world/wrap` and `.../mixin`: world wrapping and Minecraft engine integration.
- `src/main/java/.../client`: preview screens, probes, and distant terrain rendering.
- `src/assetgen`: procedural textures and generated models, blockstates, recipes, loot, translations, and tags.
- `src/main/resources`: hand-written resources; `src/test`: unit tests.

The build generates assets under `build/generated/serilis-assets`. Edit the generator or hand-written inputs rather
than that output. Hand-written resources take precedence, with selected translations and tags merged by `AssetGen`.

## License

Serilis is licensed under the [European Union Public Licence v1.2](LICENSE.txt).
