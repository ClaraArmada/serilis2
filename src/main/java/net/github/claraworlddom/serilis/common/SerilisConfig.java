package net.github.claraworlddom.serilis.common;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Gameplay settings, owned by the server and synced to clients. */
public final class SerilisConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue NATURAL_MOB_SPAWNING = BUILDER
            .comment("Whether mobs spawn on their own: natural and world generation spawns, phantoms, patrols,",
                    "wandering traders, cats. Spawn eggs, spawners, commands and breeding always work.")
            .define("naturalMobSpawning", false);

    public static final ModConfigSpec.BooleanValue WIND_EFFECT = BUILDER
            .comment("Whether players exposed to the sky get the Wind effect, which pushes them along the local wind.")
            .define("windEffect", true);

    public static final ModConfigSpec.BooleanValue BATCHED_CHUNK_SYNC = BUILDER
            .comment("Whether region files skip forcing every single chunk write to disk when vanilla's \"Sync Chunk Writes\"",
                    "(server: sync-chunk-writes) is on, which it is by default on Windows. Chunks still reach the operating",
                    "system straight away and the files are forced to disk whenever the world is flushed and closed, as on",
                    "Linux and macOS; only a power cut between saves could lose recent chunks. Forcing each write costs",
                    "~20 ms per chunk, which made saving and travelling in tall worlds slow.")
            .define("batchedChunkSync", true);

    public static final ModConfigSpec.BooleanValue SHARE_TERRAIN_WITH_CLIENTS = BUILDER
            .comment("Whether clients are told the terrain seed and settings, so they can draw distant terrain from the",
                    "terrain functions (far beyond the chunks they're sent). Turn off to keep the seed private; clients",
                    "then only show distant terrain from chunks they have seen.")
            .define("shareTerrainWithClients", true);

    public static final ModConfigSpec.IntValue VERTICAL_SIMULATION_DISTANCE = BUILDER
            .comment("Terran worlds: sections above/below a nearby player that simulate entities, random ticks and block entities.",
                    "0 keeps vanilla's whole-column simulation. Forced chunks and player vehicles remain active.")
            .defineInRange("verticalSimulationDistance", 16, 0, 128);

    public static final ModConfigSpec.BooleanValue CUBIC_DISK_STORAGE = BUILDER
            .comment("Experimental Terran disk backend: store section data in 3D cube region files and column metadata in",
                    "vanilla region files. Disabled by default. Requires this mod to read the saved manifests; disabling",
                    "rewrites subsequently saved columns to vanilla format. Append-only cube files need future compaction.",
                    "Enable experimentalCubeLoading separately for deferred block reads; bounded column metadata and lighting remain.")
            .define("experimentalCubicDiskStorage", false);

    public static final ModConfigSpec.BooleanValue CUBE_LOADING = BUILDER
            .comment("Experimental Terran section residency: defer mixed-cube generation until accessed and compress cold",
                    "decoded palettes. Real blocks are restored on demand; column tickets, entities and lighting remain vanilla.",
                    "Disabled by default while save/reload, travel and mod compatibility are qualified.")
            .define("experimentalCubeLoading", false);

    public static final ModConfigSpec.IntValue RESIDENT_CUBES = BUILDER
            .comment("Maximum evictable decoded cube palettes per Terran generator. Compressed snapshots, section headers,",
                    "lighting, temporary saves and palettes pinned by external mutable access are additional memory.")
            .defineInRange("residentCubeSections", 4096, 16, 262144);

    public static final ModConfigSpec.BooleanValue CUBE_STREAMING = BUILDER
            .comment("Experimental per-player vertical cube streaming, requires experimentalCubeLoading and a compatible client.",
                    "Column/light metadata still uses vanilla bounded-height formats. Keep off on existing servers during qualification.")
            .define("experimentalCubeStreaming", false);
    public static final ModConfigSpec.IntValue CUBE_STREAM_RADIUS = BUILDER
            .comment("Sections above/below each player to stream, including a movement margin. Restart after changing.")
            .defineInRange("cubeStreamRadius", 34, 4, 128);

    // organisms (blobs): see common/organisms
    public static final ModConfigSpec.IntValue ORGANISM_MAX_POPULATION = BUILDER
            .comment("Organisms: the hard cap. No splitting at or above this many living organisms in one dimension",
                    "(used when organismPopulationControl is hard or both).")
            .defineInRange("organismMaxPopulation", 20000, 0, 200000);
    public static final ModConfigSpec.EnumValue<net.github.claraworlddom.serilis.common.organisms.Population.Control> ORGANISM_POPULATION_CONTROL = BUILDER
            .comment("Organisms: how numbers are kept in check. density: crowding (dearer living and no splitting in crowded",
                    "8-block cells), so food and space set the population; hard: only the hard cap; both: crowding, with the hard cap as a fallback.")
            .defineEnum("organismPopulationControl", net.github.claraworlddom.serilis.common.organisms.Population.Control.BOTH);
    public static final ModConfigSpec.IntValue ORGANISM_DENSITY_LIMIT = BUILDER
            .comment("Organisms: living organisms an 8x8x8-block cell holds before it counts as crowded.")
            .defineInRange("organismDensityLimit", 24, 1, 4096);
    public static final ModConfigSpec.DoubleValue ORGANISM_CROWDING_COST = BUILDER
            .comment("Organisms: how hard crowding drains a body's reserve: per tick, this x 0.05% of its capacity per unit of overcrowding",
                    "(at twice the density limit and 2.0, 0.1% a tick: about what an organism eating flat out takes in, so crowds starve back down).")
            .defineInRange("organismCrowdingCost", 2.0, 0.0, 100.0);
    public static final ModConfigSpec.IntValue ORGANISM_THINK_INTERVAL = BUILDER
            .comment("Organisms: ticks between an organism's sensing, gene-network, feeding and splitting steps (higher is cheaper).")
            .defineInRange("organismThinkInterval", 4, 1, 40);
    public static final ModConfigSpec.IntValue ORGANISM_HIDDEN_NODES = BUILDER
            .comment("Organisms: most hidden nodes (regulators, rhythms, morph switches) a gene regulatory network may have, beyond its fixed sensors and outputs.")
            .defineInRange("organismHiddenNodes", 4, 0, 40);
    public static final ModConfigSpec.IntValue ORGANISM_MAX_LINKS = BUILDER
            .comment("Organisms: most links a gene regulatory network may have.")
            .defineInRange("organismMaxLinks", 64, 1, 512);
    public static final ModConfigSpec.DoubleValue ORGANISM_MIN_MUTATION_RATE = BUILDER
            .comment("Organisms: lower bound on the (itself heritable) mutation rate, per gene per split.")
            .defineInRange("organismMinMutationRate", 0.01, 0.0, 0.5);
    public static final ModConfigSpec.DoubleValue ORGANISM_MAX_MUTATION_RATE = BUILDER
            .comment("Organisms: upper bound on the mutation rate, per gene per split.")
            .defineInRange("organismMaxMutationRate", 0.25, 0.0, 0.5);
    public static final ModConfigSpec.IntValue ORGANISM_MAX_PARTS = BUILDER
            .comment("Organisms: most parts (cuboids) a body may grow into from its body genome; one-part organisms are the original blobs.")
            .defineInRange("organismMaxParts", 12, 1, 32);
    public static final ModConfigSpec.IntValue ORGANISM_FULL_PHYSICS_RANGE = BUILDER
            .comment("Organisms: jointed bodies within this many blocks of a player get full physics (every part, joint and face);",
                    "farther ones use a simplified single-body model with their average thrust and drag.")
            .defineInRange("organismFullPhysicsRange", 64, 0, 512);
    public static final ModConfigSpec.BooleanValue ORGANISM_PART_COLLISIONS = BUILDER
            .comment("Organisms: every part of a jointed body collides with blocks under full physics (off: only the body's centre does).")
            .define("organismPartCollisions", true);
    public static final ModConfigSpec.IntValue ORGANISM_MAX_GAMETES = BUILDER
            .comment("Organisms: most eggs and sperm in the water of one dimension at once (no spawning beyond).")
            .defineInRange("organismMaxGametes", 20000, 0, 1000000);
    public static final ModConfigSpec.DoubleValue ORGANISM_COMPATIBILITY = BUILDER
            .comment("Organisms: genome distance below which gametes can fuse, and by which species are counted (NEAT's",
                    "compatibility threshold). Lower: lineages become separate species sooner.")
            .defineInRange("organismCompatibility", 4.0, 0.01, 100.0);
    // (3 December 2026) a diverging group counts as a species only once it has lasted (until then, an incipient variety)
    public static final ModConfigSpec.DoubleValue ORGANISM_SPECIES_GENERATIONS = BUILDER
            .comment("Organisms: generations (births over its numbers, summed per census) a group beyond the compatibility threshold",
                    "must last before it counts as a species of its own.")
            .defineInRange("organismSpeciesGenerations", 3.0, 0.0, 1000.0);
    public static final ModConfigSpec.IntValue ORGANISM_SPECIES_MEMBERS = BUILDER
            .comment("Organisms: members (detailed + abstract) such a group must have reached at its peak to count as a species.")
            .defineInRange("organismSpeciesMembers", 5, 1, 100000);
    public static final ModConfigSpec.IntValue ORGANISM_SPECIES_CENSUSES = BUILDER
            .comment("Organisms: censuses (every 10 s) such a group must have lasted to count as a species.")
            .defineInRange("organismSpeciesCensuses", 3, 0, 100000);
    public static final ModConfigSpec.BooleanValue ORGANISM_NUCLEATION = BUILDER
            .comment("Organisms: in worlds whose period allows it (Early Ediacaran), colonial clusters of a few cells arise by themselves",
                    "on dense microbial mats in oxygenated water with food in it (nucleation).")
            .define("organismNucleation", true);
    public static final ModConfigSpec.DoubleValue ORGANISM_NUCLEATION_RATE = BUILDER
            .comment("Organisms: the chance a sampled mat that qualifies starts a cluster (about 12 mats are sampled a minute per player).")
            .defineInRange("organismNucleationRate", 0.1, 0.0, 1.0);
    // (3 December 2026) kinds of life arising in the world: macroalgae, sponges, choanoflagellate colonies, slime moulds, lichens
    public static final ModConfigSpec.BooleanValue ORGANISM_NATURAL_SPAWNING = BUILDER
            .comment("Organisms: in Serilis worlds, kinds of life (macroalgae, sponges, choanoflagellate colonies, slime moulds, lichens)",
                    "arise by themselves where and when they plausibly would (by period: none in the Tonian; some in the Early Ediacaran).")
            .define("organismNaturalSpawning", true);
    public static final ModConfigSpec.DoubleValue ORGANISM_NATURAL_SPAWN_RATE = BUILDER
            .comment("Organisms: the chance a sampled place that suits a kind of life starts a founder there (about 3 places a second",
                    "are sampled per player).")
            .defineInRange("organismNaturalSpawnRate", 0.02, 0.0, 1.0);
    public static final ModConfigSpec.IntValue ORGANISM_NATURAL_CAP = BUILDER
            .comment("Organisms: no more founders of a kind of life arise once this many of that kind live in the dimension.")
            .defineInRange("organismNaturalCap", 200, 0, 100000);
    public static final ModConfigSpec.IntValue ORGANISM_NATURAL_SEED = BUILDER
            .comment("Organisms: founders seeded at once in each 64-block cell the first time a player comes near it (so seas aren't",
                    "barren at first); 0: none.")
            .defineInRange("organismNaturalSeed", 6, 0, 64);
    public static final ModConfigSpec.IntValue ORGANISM_SYNC_RANGE = BUILDER
            .comment("Organisms: how far (blocks) from a player organisms are sent to be drawn.")
            .defineInRange("organismSyncRange", 96, 16, 512);
    public static final ModConfigSpec.BooleanValue SKY_REALISTIC = BUILDER
            .comment("Sky: on planets with Serilis terrain, a real sun, moon and stars (orbits, phases, eclipses, the stars and the Milky",
                    "Way as from Earth), each place with its own local time; off: vanilla's sky.")
            .define("skyRealistic", true);
    public static final ModConfigSpec.DoubleValue SKY_YEAR_DAYS = BUILDER
            .comment("Sky: game days in a year (the seasons' length). Earth's is 365.2422.")
            .defineInRange("skyYearDays", 365.2422, 4.0, 100000.0);
    public static final ModConfigSpec.DoubleValue SKY_EPOCH_YEARS = BUILDER
            .comment("Sky: how many years before the present the sky is (the moon was nearer in the past, the equinoxes precess; beyond",
                    "200,000 years today's constellations are gone). 0: today's sky.")
            .defineInRange("skyEpochYears", 0.0, 0.0, 4.0e9);
    public static final ModConfigSpec.DoubleValue SKY_AXIAL_TILT = BUILDER
            .comment("Sky: the planet's axial tilt (degrees): the seasons and how far the sun swings north and south.")
            .defineInRange("skyAxialTilt", 23.44, 0.0, 90.0);
    public static final ModConfigSpec.DoubleValue SKY_BODY_SCALE = BUILDER
            .comment("Sky: how much larger the sun and moon are drawn than their true size (1: true; eclipses follow what is drawn).")
            .defineInRange("skyBodyScale", 1.0, 0.25, 20.0);
    public static final ModConfigSpec.BooleanValue SKY_LOCAL_TIME = BUILDER
            .comment("Sky: each place's sky colour and light follow its own sun (local time, latitude, season, eclipses) on the client.",
                    "The server's time (and so gameplay) is the shared clock, which is local time at longitude 0.")
            .define("skyLocalTime", true);
    public static final ModConfigSpec.BooleanValue ORGANISM_REGIONS = BUILDER
            .comment("Organisms: beyond the detailed areas (near players and observation stations), populations are kept as counts",
                    "per species in 64-block regions and simulated abstractly (off: every organism is simulated individually everywhere).")
            .define("organismRegions", true);
    public static final ModConfigSpec.IntValue ORGANISM_DETAIL_RANGE = BUILDER
            .comment("Organisms: regions within this many blocks of a player are simulated in detail (individual organisms).")
            .defineInRange("organismDetailRange", 128, 32, 1024);
    public static final ModConfigSpec.IntValue ORGANISM_MAX_STATIONS = BUILDER
            .comment("Organisms: most active observation stations per dimension (further ones stay idle).")
            .defineInRange("organismMaxStations", 4, 0, 64);
    public static final ModConfigSpec.IntValue ORGANISM_STATION_MAX_RADIUS = BUILDER
            .comment("Organisms: largest radius (blocks) an observation station keeps simulated in detail and loaded.")
            .defineInRange("organismStationMaxRadius", 48, 8, 256);
    // water chemistry: see common/world/WaterChemistry
    public static final ModConfigSpec.BooleanValue WATER_CHEMISTRY = BUILDER
            .comment("Water chemistry: dissolved oxygen, suspended food (plankton) and dissolved organic matter in 4-block cells of water",
                    "where something lives, rots or breathes (off: organisms see saturated water and no field is kept).")
            .define("waterChemistry", true);
    public static final ModConfigSpec.IntValue WATER_CHEMISTRY_MAX_CELLS = BUILDER
            .comment("Water chemistry: the most 4x4x4-block cells a dimension keeps (a hard cap; beyond it new cells are refused).")
            .defineInRange("waterChemistryMaxCells", 32768, 256, 1048576);
    public static final ModConfigSpec.DoubleValue WATER_CHEMISTRY_SPEED = BUILDER
            .comment("Water chemistry: how fast it runs; 1 is a day's worth of real rates (re-aeration, growth, decay) per game day.")
            .defineInRange("waterChemistrySpeed", 1.0, 0.0, 100.0);
    public static final ModConfigSpec.BooleanValue WATER_ACIDITY = BUILDER
            .comment("Water chemistry: acidity's effects (carbonate chemistry: pH and carbonate saturation): shells dissolve in corrosive water",
                    "and cost more to grow where it is barely saturated, stromatolites grow only in strongly supersaturated water and",
                    "carbonate detritus turns to limestone only where calcite is saturated (off: organisms see today's surface sea water).")
            .define("waterAcidity", true);
    public static final ModConfigSpec.BooleanValue TEMPERATURE_WEATHERING = BUILDER
            .comment("Temperature: on Serilis worlds, water freezes, ice and snow melt, snow settles and water boils off next to lava by the",
                    "temperature model (seasons, time of day, weather) instead of vanilla's biome temperatures.")
            .define("temperatureWeathering", true);
    public static final ModConfigSpec.IntValue TEMPERATURE_SNOW_LAYERS = BUILDER
            .comment("Temperature: how many snow layers settle in cold weather on Serilis worlds (the max_snow_accumulation_height game rule",
                    "raises it further; 8 is a full block).")
            .defineInRange("temperatureSnowLayers", 4, 1, 8);
    // decay, detritus and mats (benthic): see geology/Decomposition, DetritusBlock, MatBlock
    public static final ModConfigSpec.IntValue ORGANISM_MAX_CORPSES = BUILDER
            .comment("Organisms: most corpses kept at once per dimension (they last minutes to a game day for scavengers; beyond this the",
                    "oldest become detritus at once).")
            .defineInRange("organismMaxCorpses", 2000, 0, 100000);
    public static final ModConfigSpec.BooleanValue DETRITUS_LITHIFICATION = BUILDER
            .comment("Detritus: buried or long-drowned full piles compact over a few game days into black shale, mudstone, limestone or peat.")
            .define("detritusLithification", true);
    // planetary weather: see world/weather/PlanetWeather, docs/weather.md
    public static final ModConfigSpec.BooleanValue WEATHER = BUILDER
            .comment("Weather: on Serilis worlds, the planetary atmosphere moves (clouds, rain, snow, storms). Off: it stands still. Vanilla's",
                    "global rain cycle is replaced either way.")
            .define("weather", true);
    public static final ModConfigSpec.DoubleValue WEATHER_WIND_SCALE = BUILDER
            .comment("Weather: how fast weather moves, in blocks a second per m/s of wind (0.15: an 8 m/s breeze carries clouds 1.2 blocks a second).")
            .defineInRange("weatherWindScale", 0.15, 0.01, 5.0);
    public static final ModConfigSpec.DoubleValue WEATHER_STORM_RATE = BUILDER
            .comment("Weather: how often new lows (rainy weather systems) form; 1 is about one per 3000x3000 blocks in the storm tracks every 3 days.")
            .defineInRange("weatherStormRate", 1.0, 0.0, 10.0);
    public static final ModConfigSpec.BooleanValue WEATHER_LIGHTNING = BUILDER
            .comment("Weather: whether thunderstorms strike lightning near players (it can start fires, as vanilla's).")
            .define("weatherLightning", true);
    // molten rock meeting water: see MeltWater, MeltWaterEffects
    public static final ModConfigSpec.BooleanValue LITTORAL_EXPLOSIONS = BUILDER
            .comment("Molten rock: fast melt pouring into shallow water now and then bursts in a steam (littoral) explosion that throws a few",
                    "hyaloclastite fragments a few blocks (they land as loose blocks; nothing is destroyed).")
            .define("littoralExplosions", true);
    // wind: see world/wind and docs/wind.md
    public static final ModConfigSpec.BooleanValue AEOLIAN_TRANSPORT = BUILDER
            .comment("Wind: strong wind (over ~9 m/s felt a metre up) slowly carries exposed dry loose sand downwind near players, a block",
                    "at a time (drifts against walls, small dunes). Off by default: it reshapes beaches and deserts over time.")
            .define("aeolianTransport", false);

    public static final ModConfigSpec SPEC = BUILDER.build();
    public static boolean aeolianTransport() { return SPEC.isLoaded() && AEOLIAN_TRANSPORT.getAsBoolean(); }

    /** The organism rules from the config. */
    public static net.github.claraworlddom.serilis.common.organisms.Population.Rules organismRules() {
        if (!SPEC.isLoaded()) return net.github.claraworlddom.serilis.common.organisms.Population.Rules.DEFAULT;
        return new net.github.claraworlddom.serilis.common.organisms.Population.Rules(ORGANISM_THINK_INTERVAL.getAsInt(), ORGANISM_MAX_POPULATION.getAsInt(),
                new net.github.claraworlddom.serilis.common.organisms.Genome.Limits(net.github.claraworlddom.serilis.common.organisms.Genome.FIXED + ORGANISM_HIDDEN_NODES.getAsInt(), ORGANISM_MAX_LINKS.getAsInt(),
                        ORGANISM_MIN_MUTATION_RATE.getAsDouble(), ORGANISM_MAX_MUTATION_RATE.getAsDouble(), ORGANISM_MAX_PARTS.getAsInt()),
                ORGANISM_POPULATION_CONTROL.get(), ORGANISM_DENSITY_LIMIT.getAsInt(), ORGANISM_CROWDING_COST.getAsDouble(),
                ORGANISM_MAX_GAMETES.getAsInt(), (float) ORGANISM_COMPATIBILITY.getAsDouble());
    }

    /** When a diverging group counts as a species (incipient varieties until then). */
    public static net.github.claraworlddom.serilis.common.organisms.SpeciesBook.Criteria speciesCriteria() {
        if (!SPEC.isLoaded()) return net.github.claraworlddom.serilis.common.organisms.SpeciesBook.Criteria.DEFAULT;
        return new net.github.claraworlddom.serilis.common.organisms.SpeciesBook.Criteria((float) ORGANISM_SPECIES_GENERATIONS.getAsDouble(),
                ORGANISM_SPECIES_MEMBERS.getAsInt(), ORGANISM_SPECIES_CENSUSES.getAsInt());
    }

    public static boolean organismNucleation() {
        return !SPEC.isLoaded() || ORGANISM_NUCLEATION.getAsBoolean();
    }

    public static boolean organismNaturalSpawning() {
        return !SPEC.isLoaded() || ORGANISM_NATURAL_SPAWNING.getAsBoolean();
    }

    public static double organismNaturalSpawnRate() {
        return SPEC.isLoaded() ? ORGANISM_NATURAL_SPAWN_RATE.getAsDouble() : 0.02;
    }

    public static int organismNaturalCap() {
        return SPEC.isLoaded() ? ORGANISM_NATURAL_CAP.getAsInt() : 200;
    }

    public static int organismNaturalSeed() {
        return SPEC.isLoaded() ? ORGANISM_NATURAL_SEED.getAsInt() : 6;
    }

    public static double organismNucleationRate() {
        return SPEC.isLoaded() ? ORGANISM_NUCLEATION_RATE.getAsDouble() : 0.1;
    }

    public static boolean organismPartCollisions() {
        return !SPEC.isLoaded() || ORGANISM_PART_COLLISIONS.getAsBoolean();
    }

    public static boolean organismRegions() {
        return !SPEC.isLoaded() || ORGANISM_REGIONS.getAsBoolean();
    }

    public static int organismDetailRange() {
        return SPEC.isLoaded() ? ORGANISM_DETAIL_RANGE.getAsInt() : 128;
    }

    public static int organismMaxStations() {
        return SPEC.isLoaded() ? ORGANISM_MAX_STATIONS.getAsInt() : 4;
    }

    public static int organismStationMaxRadius() {
        return SPEC.isLoaded() ? ORGANISM_STATION_MAX_RADIUS.getAsInt() : 48;
    }

    public static int organismFullPhysicsRange() {
        return SPEC.isLoaded() ? ORGANISM_FULL_PHYSICS_RANGE.getAsInt() : 64;
    }

    public static boolean waterChemistry() {
        return !SPEC.isLoaded() || WATER_CHEMISTRY.getAsBoolean();
    }

    public static boolean waterAcidity() {
        return !SPEC.isLoaded() || WATER_ACIDITY.getAsBoolean();
    }

    public static int waterChemistryMaxCells() {
        return SPEC.isLoaded() ? WATER_CHEMISTRY_MAX_CELLS.getAsInt() : 32768;
    }

    public static double waterChemistrySpeed() {
        return SPEC.isLoaded() ? WATER_CHEMISTRY_SPEED.getAsDouble() : 1.0;
    }

    public static int organismMaxCorpses() {
        return SPEC.isLoaded() ? ORGANISM_MAX_CORPSES.getAsInt() : 2000;
    }

    public static boolean detritusLithification() {
        return !SPEC.isLoaded() || DETRITUS_LITHIFICATION.getAsBoolean();
    }

    public static int organismSyncRange() {
        return SPEC.isLoaded() ? ORGANISM_SYNC_RANGE.getAsInt() : 96;
    }

    private SerilisConfig() {
    }

    public static boolean naturalMobSpawning() {
        return SPEC.isLoaded() ? NATURAL_MOB_SPAWNING.getAsBoolean() : NATURAL_MOB_SPAWNING.getDefault();
    }

    public static boolean batchedChunkSync() {
        return SPEC.isLoaded() ? BATCHED_CHUNK_SYNC.getAsBoolean() : BATCHED_CHUNK_SYNC.getDefault();
    }

    public static boolean shareTerrainWithClients() {
        return SPEC.isLoaded() ? SHARE_TERRAIN_WITH_CLIENTS.getAsBoolean() : SHARE_TERRAIN_WITH_CLIENTS.getDefault();
    }

    public static boolean windEffect() {
        return SPEC.isLoaded() ? WIND_EFFECT.getAsBoolean() : WIND_EFFECT.getDefault();
    }

    public static int verticalSimulationDistance() {
        return SPEC.isLoaded() ? VERTICAL_SIMULATION_DISTANCE.getAsInt() : 16;
    }

    public static boolean cubicDiskStorage() { return SPEC.isLoaded() && CUBIC_DISK_STORAGE.getAsBoolean(); }
    public static boolean cubeLoading() { return SPEC.isLoaded() && CUBE_LOADING.getAsBoolean(); }
    public static int residentCubes() { return SPEC.isLoaded() ? RESIDENT_CUBES.getAsInt() : 4096; }
    public static boolean cubeStreaming() { return SPEC.isLoaded() && CUBE_STREAMING.getAsBoolean(); }
    public static int cubeStreamRadius() { return SPEC.isLoaded() ? CUBE_STREAM_RADIUS.getAsInt() : 34; }
    public static boolean temperatureWeathering() { return !SPEC.isLoaded() || TEMPERATURE_WEATHERING.getAsBoolean(); }
    public static int temperatureSnowLayers() { return SPEC.isLoaded() ? TEMPERATURE_SNOW_LAYERS.getAsInt() : 4; }
    public static boolean weather() { return !SPEC.isLoaded() || WEATHER.getAsBoolean(); }
    public static double weatherWindScale() { return SPEC.isLoaded() ? WEATHER_WIND_SCALE.getAsDouble() : 0.15; }
    public static double weatherStormRate() { return SPEC.isLoaded() ? WEATHER_STORM_RATE.getAsDouble() : 1.0; }
    public static boolean weatherLightning() { return !SPEC.isLoaded() || WEATHER_LIGHTNING.getAsBoolean(); }
    public static boolean littoralExplosions() { return !SPEC.isLoaded() || LITTORAL_EXPLOSIONS.getAsBoolean(); }
}
