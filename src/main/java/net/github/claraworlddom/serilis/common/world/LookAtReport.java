package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.network.LookAtPayload;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Inspection;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.organisms.SpeciesBook;
import net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.probe.Atmosphere;
import net.github.claraworlddom.serilis.common.world.probe.GeoProbe;
import net.github.claraworlddom.serilis.common.world.tectonic.ColumnProfile;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The server's lines for the look-at panel (see {@link LookAtPayload}): what only the server knows about the target.
 * Cheap enough to answer twice a second: the water's cell lookups, an organism found by id among the population,
 * one rock lookup; the generated column (a few hundred microseconds) and the air (shelter rays) only in debug detail.
 */
public final class LookAtReport {
    private LookAtReport() {
    }

    public static List<String> lines(ServerPlayer player, LookAtPayload.Target target, BlockPos pos, int id, boolean debug) {
        ServerLevel level = player.level();
        List<String> out = new ArrayList<>();
        BlockPos air = pos;
        switch (target) {
            case BLOCK -> {
                block(level, pos, out);
                if (level.getFluidState(pos).is(FluidTags.WATER)) water(level, pos, out);
                air = pos.above();
            }
            case FLUID -> {
                if (level.getFluidState(pos).is(FluidTags.WATER)) water(level, pos, out);
                else out.add(LookAtText.line("Temperature", String.format(Locale.ROOT, "%.0f °C", WorldTemperature.of(level).at(pos))));
            }
            case ORGANISM -> {
                organism(level, id, out);
                if (level.getFluidState(pos).is(FluidTags.WATER)) {
                    out.add(LookAtText.line("Water", String.format(Locale.ROOT, "%.1f °C, oxygen %s", WorldTemperature.of(level).waterTemperature(pos),
                            LookAtText.percent(WaterChemistry.oxygen(level, pos)))));
                }
            }
            case ENTITY -> out.add(LookAtText.line("Temperature", String.format(Locale.ROOT, "%.1f °C", WorldTemperature.of(level).at(pos))));
            case NONE -> air = BlockPos.containing(player.getEyePosition());
        }
        if (debug) {
            if (Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) debug(level, pos, air, target, out);
            else out.add(LookAtText.line("Debug detail", "needs cheats (operator permission)"));
        }
        return out;
    }

    // ---------------------------------------------------------------- blocks

    private static void block(ServerLevel level, BlockPos pos, List<String> out) {
        BlockState state = level.getBlockState(pos);
        RockType rock = GeoProbe.rockOf(state.getBlock());
        if (rock != null) {
            out.add(LookAtText.line("Rock", String.format(Locale.ROOT, "%s, %s%s; weathers to %s soil, %s sand", rock.id().replace('_', ' '),
                    rock.category().name().toLowerCase(Locale.ROOT), rock.layered() ? ", layered" : "",
                    rock.soil().name().toLowerCase(Locale.ROOT).replace('_', ' '), rock.sand().colour())));
        }
        // a producer in water: what it gives the water
        float o2 = WaterChemistry.blockProduction(level, pos);
        if (o2 > 0) out.add(LookAtText.line("Produces", String.format(Locale.ROOT, "%.3f g oxygen a day", o2 * WaterSolver.DAY)));
    }

    // ---------------------------------------------------------------- water

    private static void water(ServerLevel level, BlockPos pos, List<String> out) {
        WorldTemperature temperature = WorldTemperature.of(level);
        double t = temperature.waterTemperature(pos);
        boolean salt = temperature.salty(pos);
        // depth: water above to the surface, and below to the floor (bounded scans)
        int above = 0, below = 0;
        BlockPos.MutableBlockPos m = pos.mutable();
        while (above < 256 && level.getFluidState(m.move(0, 1, 0)).is(FluidTags.WATER)) above++;
        m.set(pos);
        while (below < 512 && level.getFluidState(m.move(0, -1, 0)).is(FluidTags.WATER)) below++;
        if (above >= 256) above = -1;
        double[] carbonate = new double[Carbonate.STATE];
        boolean known = WaterChemistry.carbonate(level, pos, carbonate);
        if (!SerilisConfig.waterChemistry()) {
            out.add(LookAtText.line("Water", String.format(Locale.ROOT, "%.1f °C, %s", t, salt ? "sea water" : "fresh water")));
            out.add(LookAtText.line("Chemistry", "off (waterChemistry in the server config)"));
            return;
        }
        WaterSolver solver = WaterChemistry.of(level).solver();
        long cell = WaterSolver.cellOf(pos.getX(), pos.getY(), pos.getZ());
        boolean background = !solver.has(cell);
        if (background) WaterChemistry.touch(level, pos); // asked about: it joins the field, the next answer is its own
        double depth = Math.max(0, above);
        out.addAll(LookAtText.water(t, salt, solver.oxygen(cell), solver.oxygenMgL(cell), known ? carbonate[0] : Double.NaN,
                carbonate[1], carbonate[2], solver.food(cell, depth), solver.dom(cell, depth), below, above, background));
    }

    // ---------------------------------------------------------------- organisms

    private static void organism(ServerLevel level, int id, List<String> out) {
        Population p = OrganismWorld.of(level).population();
        for (int i = 0; i < p.count(); i++) {
            if ((int) p.id(i) != id) continue;
            Genome g = p.genome(i);
            int speciesId = p.census().species(g);
            SpeciesBook.Species species = speciesId == 0 ? null : p.census().book().get(speciesId);
            out.add(LookAtText.line("Species", species == null ? "not counted yet" : "#" + speciesId + " " + species.name()));
            out.add(LookAtText.line("Kind", g.profile().kind() + ": " + g.profile().describe()));
            float size = p.size(i);
            out.add(LookAtText.line("Size", LookAtText.size(size) + ", " + LookAtText.lifeStage(p.dead(i), size,
                    g.trait(Genome.Trait.MAX_SIZE), g.trait(Genome.Trait.SPLIT_SIZE))));
            out.add(LookAtText.line("Condition", String.format(Locale.ROOT, "energy %s, damage %s, %.1f °C, oxygen %s",
                    LookAtText.percent(p.energy(i) / Math.max(1e-6f, Population.capacity(size))), LookAtText.percent(p.damageLevel(i)),
                    p.bodyTemperature(i), LookAtText.percent(p.oxygenLevel(i)))));
            // skin and skeleton: the inspector's first two lines
            String[] skin = Inspection.skin(p, i, SerilisConfig.organismRules().limits().maxParts()).split("\n");
            for (int k = 0; k < Math.min(2, skin.length); k++) {
                int colon = skin[k].indexOf(": ");
                out.add(colon > 0 ? LookAtText.line(Character.toUpperCase(skin[k].charAt(0)) + skin[k].substring(1, colon), skin[k].substring(colon + 2)) : skin[k]);
            }
            return;
        }
        out.add(LookAtText.line("Organism", "gone (eaten, decayed or moved away)"));
    }

    // ---------------------------------------------------------------- debug detail

    private static void debug(ServerLevel level, BlockPos pos, BlockPos air, LookAtPayload.Target target, List<String> out) {
        Atmosphere.Reading r = Atmosphere.read(level, air);
        if (r != null) {
            out.add(LookAtText.line("Air", String.format(Locale.ROOT, "%.1f °C, humidity %.0f%% (dew point %.1f °C), %.0f hPa",
                    r.temperature(), 100 * r.humidity(), r.dewPoint(), r.pressure())));
            out.add(LookAtText.wind(r.wind().speed(), r.wind().bearing(), r.freeWind().speed(), r.freeWind().bearing(), r.shelter(), r.heightFactor()));
            double rain = PlanetWeather.rainAt(level, air);
            double cloud = WorldTemperature.of(level).cloud(air.getX(), air.getZ());
            out.add(LookAtText.line("Weather", String.format(Locale.ROOT, "%s, cloud %s%s",
                    Double.isNaN(rain) ? "no planetary weather" : rain < PlanetWeather.RAIN_MIN ? "dry" : String.format(Locale.ROOT, "%.1f mm/h", rain),
                    LookAtText.percent(cloud), r.raining() ? " (raining here)" : "")));
        } else {
            out.add(LookAtText.line("Air", String.format(Locale.ROOT, "%.1f °C (biome)", WorldTemperature.of(level).airTemperature(air))));
        }
        out.add(LookAtText.line("Light", String.format(Locale.ROOT, "sky %d, block %d",
                level.getBrightness(net.minecraft.world.level.LightLayer.SKY, air), level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, air))));
        String biome = level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString()).orElse("?");
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
            out.add(LookAtText.line("World", String.format(Locale.ROOT, "%s, generator revision %d, biome %s",
                    generator.period().serializedName().replace('_', ' '), generator.generationRevision(), biome)));
            if (target == LookAtPayload.Target.BLOCK || target == LookAtPayload.Target.FLUID) {
                // the column as generated (its surface material and the formation here): a few hundred microseconds
                TerrainSections terrain = generator.terrainSections(level.getChunkSource().randomState());
                int width = WorldWrap.width(level);
                int x = width == 0 ? pos.getX() : WorldWrap.wrap(pos.getX(), width);
                ColumnProfile column = terrain.column(x, pos.getZ());
                out.add(LookAtText.line("Generated", String.format(Locale.ROOT, "ground y %d%s, surface %s",
                        column.height(), column.hasWater() ? ", water to y " + column.waterLevel() : "",
                        net.github.claraworlddom.serilis.common.world.SLChunkGenerator.materialBlock(column.surfaceMaterial()).getBlock().getName().getString())));
            }
        } else {
            out.add(LookAtText.line("World", "not a Serilis world; biome " + biome));
        }
    }
}
