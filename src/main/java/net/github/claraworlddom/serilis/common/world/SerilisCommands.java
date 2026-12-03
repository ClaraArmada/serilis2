package net.github.claraworlddom.serilis.common.world;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.tectonic.FeatureFinder;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;
import java.util.List;

/**
 * Debugging commands for Serilis worlds (operators only):
 * <ul>
 *     <li>{@code /serilis find <feature> [count] [radius]}: the nearest examples of a volcanic or underground feature
 *     (volcano kinds, plumes, lava lakes, magma chambers, rift zones, fumaroles, hot springs, geysers, lake vents, black
 *     smokers, cenotes, springs, oases, aquifers), with clickable coordinates that fill in a teleport;</li>
 *     <li>{@code /serilis vents}: where each hydrothermal vent near you currently comes out, or that it is blocked;</li>
 *     <li>{@code /serilis water}: the water chemistry field's cells, cost and totals.</li>
 * </ul>
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class SerilisCommands {
    private SerilisCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("serilis")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("find")
                        .then(Commands.argument("feature", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(FeatureFinder.Feature.values()).map(FeatureFinder.Feature::id), b))
                                .executes(c -> find(c, 3, 0))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 20))
                                        .executes(c -> find(c, IntegerArgumentType.getInteger(c, "count"), 0))
                                        .then(Commands.argument("radius", IntegerArgumentType.integer(100, 40000))
                                                .executes(c -> find(c, IntegerArgumentType.getInteger(c, "count"), IntegerArgumentType.getInteger(c, "radius")))))))
                .then(Commands.literal("vents").executes(SerilisCommands::vents))
                .then(Commands.literal("wind").executes(net.github.claraworlddom.serilis.common.world.wind.WindReport::here))
                .then(Commands.literal("water").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal(WaterChemistry.stats(c.getSource().getLevel())), false);
                    return WaterChemistry.of(c.getSource().getLevel()).solver().size();
                }))
                .then(Commands.literal("organisms")
                        .then(Commands.literal("spawn").then(Commands.argument("count", IntegerArgumentType.integer(1, 100000))
                                .executes(c -> spawnOrganisms(c, IntegerArgumentType.getInteger(c, "count"), 8, "blob", "asexual"))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 256))
                                        .executes(c -> spawnOrganisms(c, IntegerArgumentType.getInteger(c, "count"), IntegerArgumentType.getInteger(c, "radius"), "blob", "asexual"))
                                        .then(Commands.argument("body", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.concat(java.util.stream.Stream.of("blob", "cluster"),
                                                        net.github.claraworlddom.serilis.common.organisms.Body.PRESETS.stream()),
                                                        java.util.Arrays.stream(net.github.claraworlddom.serilis.common.organisms.Lineage.NATURAL).map(net.github.claraworlddom.serilis.common.organisms.Lineage::id)).toList(), b))
                                                .executes(c -> spawnOrganisms(c, IntegerArgumentType.getInteger(c, "count"), IntegerArgumentType.getInteger(c, "radius"),
                                                        StringArgumentType.getString(c, "body"), "asexual"))
                                                .then(Commands.argument("breeding", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("asexual", "sexual", "predator", "sexual-predator"), b))
                                                        .executes(c -> spawnOrganisms(c, IntegerArgumentType.getInteger(c, "count"), IntegerArgumentType.getInteger(c, "radius"),
                                                                StringArgumentType.getString(c, "body"), StringArgumentType.getString(c, "breeding"))))))))
                        .then(Commands.literal("reproduction").executes(SerilisCommands::reproductionReport))
                        .then(Commands.literal("kill").executes(c -> killOrganisms(c, -1))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 100000))
                                        .executes(c -> killOrganisms(c, IntegerArgumentType.getInteger(c, "radius")))))
                        .then(Commands.literal("stats").executes(SerilisCommands::organismStats))
                        .then(Commands.literal("regions").executes(SerilisCommands::regionReport))
                        .then(Commands.literal("stations").executes(SerilisCommands::stationReport))
                        .then(Commands.literal("inspect").executes(SerilisCommands::inspectOrganism))
                        .then(Commands.literal("control").executes(SerilisCommands::showControl)
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("density", "hard", "both"), b))
                                        .executes(c -> setControl(c, "mode", StringArgumentType.getString(c, "mode")))))
                        .then(Commands.literal("limit").then(Commands.argument("count", IntegerArgumentType.integer(0, 200000))
                                .executes(c -> setControl(c, "limit", IntegerArgumentType.getInteger(c, "count")))))
                        .then(Commands.literal("density").then(Commands.argument("perCell", IntegerArgumentType.integer(1, 4096))
                                .executes(c -> setControl(c, "density", IntegerArgumentType.getInteger(c, "perCell")))))
                        .then(Commands.literal("mutation").then(Commands.argument("min", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 0.5))
                                .then(Commands.argument("max", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 0.5))
                                        .executes(c -> setMutation(c, com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "min"),
                                                com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "max"))))))
                        .then(Commands.literal("crowding").then(Commands.argument("cost", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 100))
                                .executes(c -> setControl(c, "crowding", com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "cost")))))));
    }

    private static TerrainSections sections(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return null;
        TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
        return sections.terrain().hasVolcanism() ? sections : null;
    }

    /** Any Terran world's sections, whatever its revision. */
    private static TerrainSections anySections(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        return level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator ? generator.terrainSections(level.getChunkSource().randomState()) : null;
    }

    private static int find(CommandContext<CommandSourceStack> c, int count, int radius) {
        CommandSourceStack source = c.getSource();
        FeatureFinder.Feature feature = FeatureFinder.Feature.byId(StringArgumentType.getString(c, "feature"));
        if (feature == null) {
            source.sendFailure(Component.literal("Unknown feature. One of: " + String.join(", ", Arrays.stream(FeatureFinder.Feature.values()).map(FeatureFinder.Feature::id).toList())));
            return 0;
        }
        boolean water = feature == FeatureFinder.Feature.OCEAN || feature == FeatureFinder.Feature.WATER;
        TerrainSections sections = water ? anySections(source) : sections(source);
        if (sections == null) {
            source.sendFailure(Component.literal(water ? "This isn't a Terran world." : "This world has no volcanic or underground features (a Terran world of generator revision 5 or later)."));
            return 0;
        }
        BlockPos at = BlockPos.containing(source.getPosition());
        // water: as far as the planet goes (the search is coarse to fine); the rest keep their usual reach
        int halfWidth = sections.terrain().shape().bounded() ? sections.terrain().shape().width() / 2 : 1_000_000;
        int searchRadius = radius > 0 ? radius : switch (feature) {
            case OCEAN, WATER -> halfWidth;
            case CENOTE, SPRING, OASIS, AQUIFER -> 8000;
            default -> 24000;
        };
        int fromX = sections.terrain().shape().canonicalX(at.getX()), fromZ = at.getZ();
        source.sendSuccess(() -> Component.literal("Searching for " + feature.id().replace('_', ' ') + "...").withStyle(ChatFormatting.GRAY), false);
        // off the server thread (the terrain functions are thread-safe; chunk generation uses them in parallel), with a
        // time limit: a slow search reports what it has found rather than hanging
        long start = System.nanoTime();
        var server = source.getServer();
        java.util.concurrent.CompletableFuture.supplyAsync(
                () -> sections.finder().within(FIND_LIMIT_MS).find(feature, fromX, fromZ, searchRadius, count), net.minecraft.util.Util.backgroundExecutor())
                .whenComplete((found, error) -> server.execute(() -> report(source, feature, searchRadius, found, error, (System.nanoTime() - start) / 1e9)));
        return 1;
    }

    /** Longest a find runs before reporting what it has (ms). */
    private static final long FIND_LIMIT_MS = 15_000;

    private static void report(CommandSourceStack source, FeatureFinder.Feature feature, int searchRadius, List<FeatureFinder.Found> found,
                               Throwable error, double seconds) {
        if (error != null) {
            source.sendFailure(Component.literal("The search failed: " + error));
            return;
        }
        boolean cut = seconds * 1000 >= FIND_LIMIT_MS - 50;
        if (found.isEmpty()) {
            source.sendFailure(Component.literal("No " + feature.id().replace('_', ' ') + (cut ? " found in " + FIND_LIMIT_MS / 1000 + " s of searching." : " within " + searchRadius + " blocks.")));
            return;
        }
        source.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT, "Nearest %s (%.1f s%s):", feature.id().replace('_', ' '), seconds,
                cut ? ", search cut short" : "")), false);
        for (FeatureFinder.Found f : found) {
            // aim the teleport above the spot (or into the body, for things underground)
            int y = feature == FeatureFinder.Feature.MAGMA_CHAMBER || feature == FeatureFinder.Feature.AQUIFER ? f.y() : f.y() + 2;
            MutableComponent coords = ComponentUtils.wrapInSquareBrackets(Component.literal(f.x() + " " + y + " " + f.z()))
                    .withStyle(s -> s.withColor(ChatFormatting.GREEN)
                            .withClickEvent(new ClickEvent.SuggestCommand("/tp @s " + f.x() + " " + y + " " + f.z()))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to fill in a teleport"))));
            MutableComponent line = Component.literal(" ").append(coords)
                    .append(Component.literal(String.format(java.util.Locale.ROOT, " %.0f blocks", f.distance())))
                    .append(Component.literal(f.note().isEmpty() ? "" : " - " + f.note()).withStyle(ChatFormatting.GRAY));
            source.sendSuccess(() -> line, false);
        }
    }

    /** Founders in the water around the caller: only where there is water; each lineage gets its own colour. */
    private static int spawnOrganisms(CommandContext<CommandSourceStack> c, int count, int radius, String bodyPlan, String breeding) {
        if (!List.of("asexual", "sexual", "predator", "sexual-predator").contains(breeding)) {
            c.getSource().sendFailure(Component.literal("Unknown kind " + breeding + ": asexual, sexual, predator or sexual-predator."));
            return 0;
        }
        boolean sexual = breeding.startsWith("sexual"), predator = breeding.endsWith("predator");
        var lineage = net.github.claraworlddom.serilis.common.organisms.Lineage.byId(bodyPlan);
        if (lineage != null && lineage != net.github.claraworlddom.serilis.common.organisms.Lineage.UNSPECIFIED) return spawnKind(c, count, radius, lineage);
        if (!bodyPlan.equals("blob") && !bodyPlan.equals("cluster") && !net.github.claraworlddom.serilis.common.organisms.Body.PRESETS.contains(bodyPlan)) {
            c.getSource().sendFailure(Component.literal("Unknown body " + bodyPlan + ": blob, cluster, " + String.join(", ", net.github.claraworlddom.serilis.common.organisms.Body.PRESETS) + "."));
            return 0;
        }
        CommandSourceStack source = c.getSource();
        ServerLevel level = source.getLevel();
        var organisms = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(level);
        var population = organisms.population();
        var at = source.getPosition();
        var random = level.getRandom();
        int placed = 0;
        for (int tries = 0; tries < count * 20 && placed < count; tries++) {
            double x = at.x + (random.nextDouble() * 2 - 1) * radius, y = at.y + (random.nextDouble() * 2 - 1) * radius, z = at.z + (random.nextDouble() * 2 - 1) * radius;
            BlockPos pos = BlockPos.containing(x, y, z);
            if (!level.hasChunkAt(pos) || !level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) continue;
            // founders work best at the water they are seeded in; "cluster": colonial clusters with random cell profiles, as
            // nucleation makes them
            float celsius = organisms.temperature(x, y, z);
            if (bodyPlan.equals("cluster")) population.nucleate(x, y, z, celsius);
            else population.acclimate(population.spawn(x, y, z, random.nextDouble(), bodyPlan, sexual, predator), celsius);
            placed++;
        }
        int done = placed;
        if (done == 0) {
            source.sendFailure(Component.literal("No water within " + radius + " blocks: organisms live in water. Try /serilis find ocean (or water)."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Spawned " + done + " organisms (" + population.count() + " in this dimension)."), true);
        return done;
    }

    /**
     * Founders of a kind of life (3 December 2026: {@code green_alga}, {@code brown_alga}, {@code red_alga}, {@code sponge},
     * {@code choanoflagellate}, {@code slime_mould}, {@code lichen}) on the floor under the water (or on dry ground, for
     * the land kinds) of random columns within the radius, whatever the conditions there: brought in, they live or die
     * by the rules.
     */
    private static int spawnKind(CommandContext<CommandSourceStack> c, int count, int radius, net.github.claraworlddom.serilis.common.organisms.Lineage lineage) {
        CommandSourceStack source = c.getSource();
        ServerLevel level = source.getLevel();
        var organisms = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(level);
        var population = organisms.population();
        var at = source.getPosition();
        var random = level.getRandom();
        int placed = 0;
        for (int tries = 0; tries < count * 20 && placed < count; tries++) {
            int x = (int) Math.floor(at.x + (random.nextDouble() * 2 - 1) * radius), z = (int) Math.floor(at.z + (random.nextDouble() * 2 - 1) * radius);
            var place = net.github.claraworlddom.serilis.common.organisms.world.NaturalSpawning.place(level, x, z);
            if (place == null || place.site().water() == lineage.terrestrial()) continue;
            BlockPos spot = place.spot();
            double py = spot.getY() + 0.05;
            if (lineage == net.github.claraworlddom.serilis.common.organisms.Lineage.CHOANOFLAGELLATE && place.site().depth() > 2) py += random.nextDouble() * (place.site().depth() - 2);
            population.seed(lineage, spot.getX() + 0.3 + random.nextDouble() * 0.4, py, spot.getZ() + 0.3 + random.nextDouble() * 0.4,
                    (float) place.site().temperature(), !place.site().water());
            placed++;
        }
        int done = placed;
        if (done == 0) {
            source.sendFailure(Component.literal("No " + (lineage.terrestrial() ? "dry ground" : "water") + " within " + radius + " blocks for " + lineage.label + "."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Seeded " + done + " " + lineage.label + " founders (" + population.count() + " organisms in this dimension)."), true);
        return done;
    }

    private static int killOrganisms(CommandContext<CommandSourceStack> c, int radius) {
        var at = c.getSource().getPosition();
        int killed = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(c.getSource().getLevel()).population().kill(at.x, at.y, at.z, radius);
        c.getSource().sendSuccess(() -> Component.literal("Killed " + killed + " organisms (their corpses sink and settle as detritus)."), true);
        return killed;
    }

    private static int showControl(CommandContext<CommandSourceStack> c) {
        var r = net.github.claraworlddom.serilis.common.SerilisConfig.organismRules();
        String line = String.format(java.util.Locale.ROOT,
                "Population control: %s; density limit %d living per 8-block cell, crowding cost %.2f; hard cap %d living%s. "
                        + "Change with /serilis organisms control|density|crowding|limit (saved to the server config).",
                r.control().name().toLowerCase(java.util.Locale.ROOT), r.densityLimit(), r.crowdingCost(), r.maxPopulation(),
                r.control() == net.github.claraworlddom.serilis.common.organisms.Population.Control.DENSITY ? " (off)" : "");
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    /** Sets the mutation-rate bounds (per gene per split; the heritable rate is kept within them). */
    private static int setMutation(CommandContext<CommandSourceStack> c, double min, double max) {
        if (!net.github.claraworlddom.serilis.common.SerilisConfig.SPEC.isLoaded()) {
            c.getSource().sendFailure(Component.literal("The server config is not loaded."));
            return 0;
        }
        net.github.claraworlddom.serilis.common.SerilisConfig.ORGANISM_MIN_MUTATION_RATE.set(Math.min(min, max));
        net.github.claraworlddom.serilis.common.SerilisConfig.ORGANISM_MAX_MUTATION_RATE.set(Math.max(min, max));
        net.github.claraworlddom.serilis.common.SerilisConfig.SPEC.save();
        c.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Mutation rate kept between %.3f and %.3f per gene per split (saved to the server config).", Math.min(min, max), Math.max(min, max))), true);
        return 1;
    }

    private static int setControl(CommandContext<CommandSourceStack> c, String what, Object value) {
        if (!net.github.claraworlddom.serilis.common.SerilisConfig.SPEC.isLoaded()) {
            c.getSource().sendFailure(Component.literal("The server config is not loaded."));
            return 0;
        }
        switch (what) {
            case "mode" -> {
                net.github.claraworlddom.serilis.common.organisms.Population.Control mode;
                try {
                    mode = net.github.claraworlddom.serilis.common.organisms.Population.Control.valueOf(((String) value).toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    c.getSource().sendFailure(Component.literal("Unknown control " + value + ": density, hard or both."));
                    return 0;
                }
                net.github.claraworlddom.serilis.common.SerilisConfig.ORGANISM_POPULATION_CONTROL.set(mode);
            }
            case "limit" -> net.github.claraworlddom.serilis.common.SerilisConfig.ORGANISM_MAX_POPULATION.set((Integer) value);
            case "density" -> net.github.claraworlddom.serilis.common.SerilisConfig.ORGANISM_DENSITY_LIMIT.set((Integer) value);
            case "crowding" -> net.github.claraworlddom.serilis.common.SerilisConfig.ORGANISM_CROWDING_COST.set((Double) value);
            default -> throw new IllegalArgumentException(what);
        }
        net.github.claraworlddom.serilis.common.SerilisConfig.SPEC.save();
        return showControl(c);
    }

    /** The reproduction report: modes and species over the last censuses, gametes, fusions. */
    private static int reproductionReport(CommandContext<CommandSourceStack> c) {
        var p = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(c.getSource().getLevel()).population();
        var history = p.census().history();
        if (history.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No census yet (one every " + net.github.claraworlddom.serilis.common.organisms.Census.INTERVAL + " ticks)."));
            return 0;
        }
        long[] g = p.gameteStats();
        c.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Gametes in the water: %d; eggs fertilised %d (of them %d failed as hybrids), incompatible encounters %d, gametes lost %d. Censuses (time: asexual only / eggs / sperm / hermaphrodite"
                        + " | species | births by splitting / fertilisation | largest species' share | living animal-like / plant-like / fungus-like / chemotroph / walled phagotroph):",
                p.gameteCount(), g[0], g[3], g[1], g[2])), false);
        int step = Math.max(1, history.size() / 10);
        for (int k = Math.max(0, history.size() - 1 - step * 9); k < history.size(); k += step) {
            var e = history.get(k);
            int[] kinds = e.kinds();
            c.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT, "  t%d: %d / %d / %d / %d | %d species | %d / %d births | %.0f%% | kinds %d / %d / %d / %d / %d",
                    e.time(), e.asexual(), e.eggs(), e.sperm(), e.hermaphrodite(), e.species(), e.splitBirths(), e.sexualBirths(), 100 * e.largestShare(),
                    kinds[0], kinds[1], kinds[2], kinds[3], kinds[4])), false);
        }
        return history.size();
    }

    private static int organismStats(CommandContext<CommandSourceStack> c) {
        var world = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(c.getSource().getLevel());
        var p = world.population();
        int living = 0, maxNodes = 0, maxLinks = 0;
        double sizes = 0, energy = 0;
        java.util.Set<net.github.claraworlddom.serilis.common.organisms.Genome> genomes = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i)) continue;
            living++;
            sizes += p.size(i);
            energy += p.energy(i) / net.github.claraworlddom.serilis.common.organisms.Population.capacity(p.size(i));
            genomes.add(p.genome(i));
            maxNodes = Math.max(maxNodes, p.genome(i).nodes());
            maxLinks = Math.max(maxLinks, p.genome(i).links());
        }
        double[] cost = world.cost();
        long[] damageDeaths = p.damageDeaths(), migrated = net.github.claraworlddom.serilis.common.organisms.Genome.ageMigration();
        String damageLine = String.format(java.util.Locale.ROOT,
                " Damage deaths: %d vital tissue, %d stomach, %d network; %d parts lost; %d died out of the water. Genomes migrated from an age sensor since start: %d (%d links to size, %d to damage).",
                damageDeaths[0], damageDeaths[1], damageDeaths[2], damageDeaths[3], p.strandedDeaths(), migrated[0], migrated[1], migrated[2]);
        String line = String.format(java.util.Locale.ROOT,
                "%d living, %d corpses; %d distinct genomes (largest network %d nodes, %d links); mean size %.2f, mean energy %.0f%%; "
                        + "%d births (%d by splitting, %d by fertilisation), %d deaths (%d engulfed, %d of cancer, %d autoimmune), %d parts dropped by autotomy, %d settled as detritus; %d gametes in the water, %d species; "
                        + "jointed bodies: %d with full physics, %d simplified; "
                        + "tick cost %.3f ms mean, %.3f ms worst (last 100 ticks)",
                living, p.count() - living, genomes.size(), maxNodes, maxLinks, living == 0 ? 0 : sizes / living, living == 0 ? 0 : 100 * energy / living,
                p.births(), p.splitBirths(), p.sexualBirths(), p.deaths(), p.engulfed(), p.cancerDeaths(), p.autoimmuneDeaths(), p.autotomies(), p.deposits(), p.gameteCount(),
                p.census().latest() == null ? 0 : p.census().latest().species(), p.detailed(), p.simplified(), cost[0], cost[1]);
        double[] regions = world.regionSummary();
        String regionLine = String.format(java.util.Locale.ROOT,
                " Regions: %d known (%d with water, %d detailed), %d species and %.0f individuals simulated abstractly; regional cost %.3f ms/tick mean, last step %.2f ms.",
                (int) regions[0], (int) regions[1], (int) regions[2], (int) regions[3], regions[4], regions[5], regions[6]);
        c.getSource().sendSuccess(() -> Component.literal(line + damageLine + regionLine + lifeLine(p) + skinLine(p) + OrganismAnalysisCommands.diversityLine(p.census().book())), false);
        return living;
    }

    /** Skin and skeletons (3 December 2026): bites, bites turned away by spines, joints broken. */
    private static String skinLine(net.github.claraworlddom.serilis.common.organisms.Population p) {
        long[] k = p.skinStats();
        return String.format(java.util.Locale.ROOT, " Bites: %d (%d turned away by spines); joints broken: %d.", k[0], k[1], k[2]);
    }

    /**
     * Cell profiles (living per kind, and each profile present) and the life counters: attachment, the shore, oxygen,
     * heat, nucleation, surface feeding.
     */
    private static String lifeLine(net.github.claraworlddom.serilis.common.organisms.Population p) {
        int[] counts = p.profileCounts();
        int[] kinds = new int[net.github.claraworlddom.serilis.common.organisms.Census.KINDS.length];
        StringBuilder profiles = new StringBuilder();
        int attached = 0, ashore = 0;
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i)) continue;
            if (p.attached(i)) attached++;
            if (p.outOfWater(i)) ashore++;
        }
        for (int key = 0; key < counts.length; key++) {
            if (counts[key] == 0) continue;
            var profile = net.github.claraworlddom.serilis.common.organisms.CellProfile.ofKey(key);
            for (int j = 0; j < kinds.length; j++) if (net.github.claraworlddom.serilis.common.organisms.Census.KINDS[j].equals(profile.kind())) kinds[j] += counts[key];
            profiles.append(profiles.isEmpty() ? "" : "; ").append(profile.describe()).append(' ').append(counts[key]);
        }
        long[] life = p.lifeStats();
        double[] food = p.surfaceFood();
        // (3 December 2026) the kinds of life beyond the profiles
        StringBuilder lineages = new StringBuilder();
        var lineageNames = net.github.claraworlddom.serilis.common.organisms.Lineage.values();
        int[] perLineage = p.lineageCounts();
        for (int k = 1; k < lineageNames.length; k++) lineages.append(k == 1 ? "" : ", ").append(perLineage[k]).append(' ').append(lineageNames[k].label);
        long[] kindStats = p.kindStats();
        String kindLine = String.format(java.util.Locale.ROOT, " Kinds of life: %s; spores released %d, slime mould fruitings %d, bites grazed off living producers %d.",
                lineages, kindStats[0], kindStats[1], kindStats[2]);
        return kindLine + String.format(java.util.Locale.ROOT,
                " Kinds: %d animal-like, %d plant-like, %d fungus-like, %d chemotroph, %d walled phagotroph (%s). Held fast %d (settled %d times, torn off %d);"
                        + " ashore %d (thrown up by waves %d, carried back %d); deaths short of oxygen %d, of heat ashore %d; clusters nucleated %d;"
                        + " food filtered %.1f, digested through the sole %.1f.",
                kinds[0], kinds[1], kinds[2], kinds[3], kinds[4], profiles.isEmpty() ? "none" : profiles, attached, life[0], life[1], ashore, life[2], life[3],
                life[4], life[5], life[6], food[0], food[1]);
    }

    /** The abstract model: totals, then the most populous regions with their environment and species. */
    private static int regionReport(CommandContext<CommandSourceStack> c) {
        var world = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(c.getSource().getLevel());
        var model = world.regionModel();
        double[] s = world.regionSummary(), stats = model.stats();
        StringBuilder out = new StringBuilder(String.format(java.util.Locale.ROOT,
                "%d regions (%d with water, %d detailed); %d species, %.0f individuals abstractly; so far %.0f births, %.0f deaths, %.0f migrants, %d speciations, %d extinctions",
                (int) s[0], (int) s[1], (int) s[2], (int) s[3], s[4], stats[0], stats[1], stats[2], (long) stats[3], (long) stats[4]));
        java.util.List<net.github.claraworlddom.serilis.common.organisms.RegionModel.Region> top = new java.util.ArrayList<>(model.regions());
        top.removeIf(r -> r.environment() == null);
        top.sort((a, b) -> Double.compare(b.total(), a.total()));
        String[] foods = {"mats", "plants", "floating", "detritus"};
        for (int k = 0; k < Math.min(6, top.size()); k++) {
            var r = top.get(k);
            var e = r.environment();
            out.append(String.format(java.util.Locale.ROOT, "%n  (%d, %d) blocks %d..%d, %d..%d: depth %.0f, light %.2f, %s; %.0f living in %d species%s; food",
                    r.rx(), r.rz(), r.rx() * 64, r.rx() * 64 + 63, r.rz() * 64, r.rz() * 64 + 63, e.depth(), e.light(), e.salinity() > 0.5 ? "salt" : "fresh",
                    r.total(), r.counts().size(), r.detailed() ? " (detailed)" : ""));
            for (int f = 0; f < foods.length; f++) out.append(String.format(java.util.Locale.ROOT, " %s %.0f", foods[f], r.stock(f)));
        }
        c.getSource().sendSuccess(() -> Component.literal(out.toString()), false);
        return (int) s[3];
    }

    /** Observation stations: where, radius, active or idle, organisms inside and their tick cost. */
    private static int stationReport(CommandContext<CommandSourceStack> c) {
        var stations = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(c.getSource().getLevel()).stations();
        StringBuilder out = new StringBuilder(String.format(java.util.Locale.ROOT, "%d observation stations (at most %d active)", stations.all().size(),
                net.github.claraworlddom.serilis.common.SerilisConfig.organismMaxStations()));
        for (var e : stations.all().entrySet()) {
            double[] load = stations.load(e.getKey());
            boolean active = stations.active(e.getKey());
            out.append(String.format(java.util.Locale.ROOT, "%n  %d, %d, %d: radius %d, %s", e.getKey().getX(), e.getKey().getY(), e.getKey().getZ(), e.getValue(),
                    active ? String.format(java.util.Locale.ROOT, "active, %d organisms, %.3f ms/tick", (int) load[0], load[1] / 1e6) : "idle"));
        }
        c.getSource().sendSuccess(() -> Component.literal(out.toString()), false);
        return stations.all().size();
    }

    private static int inspectOrganism(CommandContext<CommandSourceStack> c) {
        var p = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(c.getSource().getLevel()).population();
        var at = c.getSource().getPosition();
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < p.count(); i++) {
            double d = Math.pow(p.x(i) - at.x, 2) + Math.pow(p.y(i) - at.y, 2) + Math.pow(p.z(i) - at.z, 2);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        if (best < 0) {
            c.getSource().sendFailure(Component.literal("No organisms in this dimension."));
            return 0;
        }
        int i = best;
        int maxParts = net.github.claraworlddom.serilis.common.SerilisConfig.organismRules().limits().maxParts();
        var state = p.body(i);
        StringBuilder muscles = new StringBuilder();
        if (state != null) {
            muscles.append(" Muscles:");
            for (int j = 1; j < state.body().parts(); j++) muscles.append(String.format(java.util.Locale.ROOT, " %.2f", state.muscle(j)));
        }
        String line = String.format(java.util.Locale.ROOT, "organism %d at %.1f %.1f %.1f (%.1f blocks away)%s: size %.2f, energy %.2f/%.2f, age %d. Body: %s.%s Genome: %s",
                p.id(i), p.x(i), p.y(i), p.z(i), Math.sqrt(bestD), p.dead(i) ? " (dead)" : "", p.size(i), p.energy(i),
                net.github.claraworlddom.serilis.common.organisms.Population.capacity(p.size(i)), p.age(i),
                p.genome(i).body().describe(maxParts), muscles + " " + net.github.claraworlddom.serilis.common.organisms.Inspection.life(p, i).replace('\n', ';'),
                p.genome(i).describe());
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int vents(CommandContext<CommandSourceStack> c) {
        CommandSourceStack source = c.getSource();
        TerrainSections sections = sections(source);
        if (sections == null) {
            source.sendFailure(Component.literal("This world has no hydrothermal vents."));
            return 0;
        }
        List<String> lines = HydrothermalActivity.describe(source.getLevel(), sections, BlockPos.containing(source.getPosition()), 4);
        if (lines.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No vents within 4 chunks; try /serilis find fumarole."), false);
            return 0;
        }
        for (String line : lines) source.sendSuccess(() -> Component.literal(line), false);
        return lines.size();
    }
}
