package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import java.util.List;

/**
 * Life on the shores, seas and wet ground (generator revision 9+), placed on the finished surface: each organism in
 * its own patches (kelp forests, seagrass meadows, sponge grounds, lines of sargassum, blooms), and only where
 * {@link Organism#thrives} holds, judged the way the running world judges it, so what generates also survives there.
 * A barren world keeps only microbes and algae; in the Early Ediacaran ({@link Period#abundantMats}) microbial crusts
 * cover most open dry ground.
 */
final class Biota {
    private static final int SALT = 0x42494F54;
    /** Floor organisms, first matching wins. */
    private static final List<Organism> FLOOR = List.of(Organism.KELP, Organism.SEAGRASS, Organism.SEA_SPONGE, Organism.RED_SEAWEED,
            Organism.SEA_LETTUCE, Organism.MOSS);
    private static final List<Organism> FLOATING = List.of(Organism.SARGASSUM, Organism.RED_TIDE, Organism.GREEN_BLOOM);
    private static final List<Organism> LAND = List.of(Organism.MOSS, Organism.MICROBIAL_CRUST);

    private final TectonicTerrain terrain;
    private final ClimateModel climate;
    private final TerrainNoise noise;
    private final int seaLevel;
    private final boolean barren;
    /** Revisions 9-10: the static macroalgae, seagrass and sponges too ({@link TectonicTerrain#staticMacroLife}). */
    private final boolean macroLife;
    /** Where a crust patch's noise must exceed: lower is more ground covered (before revision 13). */
    private final double crustThreshold;
    /** Revision 13+: crusts follow moisture ({@link #crustPatch}); the most ground they cover. */
    private final boolean moistureCrusts;
    private final double crustScale;
    /**
     * Revision 13+: how densely a crust patch is covered, and the scale its patch field's levels are cut with (the
     * field's standard deviation is 0.19; 0.21 fits its tails better, as BiotaCrustTest measures cover against target).
     */
    static final double CRUST_DENSITY = 0.85, CRUST_FIELD_SD = 0.21;

    Biota(TectonicTerrain terrain, ClimateModel climate, int seaLevel) {
        this.terrain = terrain;
        this.climate = climate;
        this.noise = new TerrainNoise(terrain.seed() ^ 0x42494F5441L);
        this.seaLevel = seaLevel;
        this.barren = terrain.barren();
        this.macroLife = terrain.staticMacroLife();
        this.crustThreshold = terrain.period().abundantMats() ? -0.45 : barren ? -0.1 : 0.25;
        this.moistureCrusts = terrain.moistureCrusts();
        // no plants (Precambrian) leaves crusts the open ground; most where nothing grazes them yet (Early Ediacaran)
        this.crustScale = terrain.period().abundantMats() ? 0.8 : barren ? 0.65 : 0.35;
    }

    ClimateModel climate() {
        return climate;
    }

    /** Whether a column's water is sea (as the running world decides it: its natural water at or below sea level). */
    boolean sea(int waterLevel) {
        return waterLevel <= seaLevel;
    }

    /** What a surface material offers to grow on. */
    static Organism.Substrate substrate(int material) {
        return switch (Material.kind(material)) {
            case ROCK, DEPOSIT, BOULDER, MUSH -> Organism.Substrate.ROCK;
            case GRAVEL, LOOSE_ROCK -> Organism.Substrate.GRAVEL;
            case SAND -> Organism.Substrate.SAND;
            case SOIL -> Organism.Substrate.MUD;
            default -> Organism.Substrate.NONE;
        };
    }

    /**
     * How much of the floor or water surface a patch of an organism covers at a column (0 outside its patches): its
     * own noise field at its own scale, so each kind forms its own beds, meadows, lines or blooms.
     */
    double patch(Organism o, double x, double z) {
        int salt = SALT + o.ordinal() * 7;
        return switch (o) {
            case SARGASSUM -> {
                // windrows: long thin lines where surface currents converge
                double ridge = 1 - Math.abs(noise.noise(x / 260.0, z / 260.0, 1, salt));
                yield ridge > 0.965 ? 0.55 : 0;
            }
            case RED_TIDE, GREEN_BLOOM -> noise.noise(x / 180.0, z / 180.0, 2, salt) > 0.55 ? 0.85 : 0;
            case KELP -> noise.noise(x / 110.0, z / 110.0, 3, salt) > 0.2 ? 0.35 : 0;
            case SEAGRASS -> noise.noise(x / 80.0, z / 80.0, 4, salt) > 0.1 ? 0.6 : 0;
            case SEA_SPONGE -> noise.noise(x / 60.0, z / 60.0, 5, salt) > 0.4 ? 0.15 : 0;
            case RED_SEAWEED -> noise.noise(x / 50.0, z / 50.0, 6, salt) > 0.3 ? 0.3 : 0;
            case SEA_LETTUCE -> noise.noise(x / 30.0, z / 30.0, 7, salt) > 0.4 ? 0.4 : 0;
            case MOSS -> noise.noise(x / 35.0, z / 35.0, 8, salt) > 0.2 ? 0.5 : 0;
            case MICROBIAL_CRUST -> moistureCrusts ? crustPatch(x, z, salt)
                    : noise.noise(x / 22.0, z / 22.0, 9, salt) > crustThreshold ? (crustThreshold < -0.2 ? 0.85 : 0.7) : 0;
        };
    }

    /**
     * Revision 13+: microbial crust follows moisture. The share of ground it covers comes from the humidity
     * ({@link Organism#crustCover}, interpolated between climate cells so its edges follow the climate, not the cell
     * grid); where it lies is a patch field at two scales (blotches a few dozen blocks across, ragged at a few blocks),
     * cut at the level that leaves that share covered: in dry country scattered patches in bare ground, in damp
     * country continuous crust with holes. Inside a patch it is dense but not unbroken ({@link #CRUST_DENSITY}).
     */
    double crustPatch(double x, double z, int salt) {
        double share = crustShare(x, z);
        if (share <= 0) return 0;
        if (share >= 1) return CRUST_DENSITY;
        return crustField(x, z, salt) > crustLevel(share) ? CRUST_DENSITY : 0;
    }

    /** The share of ground inside crust patches at a column (revision 13+). */
    double crustShare(double x, double z) {
        return Organism.crustCover(climate.smoothHumidity(x, z), crustScale) / CRUST_DENSITY;
    }

    double crustField(double x, double z, int salt) {
        return 0.7 * noise.noise(x / 24.0, z / 24.0, 9, salt) + 0.3 * noise.noise(x / 6.0, z / 6.0, 10, salt);
    }

    /** The field level exceeded on {@code share} of the ground (a logistic fit to the field's distribution). */
    static double crustLevel(double share) {
        return CRUST_FIELD_SD * 0.5513 * Math.log((1 - share) / share);
    }

    /** The humidity organisms on dry ground judge by: smooth from revision 13, the climate cell's before. */
    double landHumidity(double x, double z) {
        return moistureCrusts ? climate.smoothHumidity(x, z) : climate.humidity(x, z);
    }

    private double roll(double x, double z, Organism o) {
        return TerrainNoise.unit(TerrainNoise.mix(Double.doubleToLongBits(x * 7919 + z) ^ (SALT + o.ordinal() * 0x9E3779B97F4A7C15L)));
    }

    /** Whether this world has (or ever had) this organism: a barren one only microbes and algae. */
    boolean allows(Organism o) {
        return allowed(o);
    }

    private boolean allowed(Organism o) {
        return (!barren || o.barrenAllowed()) && (macroLife || !o.retired());
    }

    /** Puts organisms on a finished column: on its floor, floating on its water, or on its dry ground. */
    void surface(double x, double z, ColumnProfile p) {
        int height = p.height();
        if (p.hasWater() && p.waterLevel() > height) {
            int water = p.waterLevel(), depth = water - height;
            boolean salt = sea(water);
            double temperature = climate.temperature(x, z, water), humidity = climate.humidity(x, z);
            // floating mats on the surface (the block above the water)
            if (p.material(water + 1) == Material.AIR.id()) {
                Organism.Conditions surface = new Organism.Conditions(true, salt, depth, 15, temperature, Organism.Substrate.NONE, humidity);
                for (Organism o : FLOATING) {
                    if (!allowed(o) || !o.thrives(surface)) continue;
                    double cover = patch(o, x, z);
                    if (cover > 0 && roll(x, z, o) < cover) {
                        p.cap(water + 1, Material.LIFE.with(o.ordinal() << 1));
                        break;
                    }
                }
            }
            // on the floor: only if nothing already stands there
            if (p.material(height + 1) != Material.WATER.id()) return;
            Organism.Substrate ground = substrate(p.material(height));
            double floorTemperature = climate.temperature(x, z, height + 1);
            // sky light reaching the floor (one less per block of water), less one for safety
            Organism.Conditions floor = new Organism.Conditions(true, salt, depth, Math.max(0, 15 - depth - 1), floorTemperature, ground, humidity);
            for (Organism o : FLOOR) {
                if (!allowed(o) || !o.thrives(floor)) continue;
                double cover = patch(o, x, z);
                if (cover <= 0 || roll(x, z, o) >= cover) continue;
                int wet = Material.LIFE.with(o.ordinal() << 1 | 1);
                if (o == Organism.KELP) {
                    // a column of kelp up towards the light, stopping a block or two under the surface
                    int top = Math.min(water - 1, height + 3 + (int) (roll(x + 1, z, o) * Math.max(1, depth - 3)));
                    int[] layers = new int[top - height];
                    java.util.Arrays.fill(layers, wet);
                    p.cap(top, layers);
                } else {
                    p.cap(height + 1, wet);
                }
                return;
            }
            return;
        }
        // dry ground: a thin cover on what lies on top, if the block above it is open
        if (p.material(height + 1) != Material.AIR.id()) return;
        // (revision 13+) nothing crusts over moving sand: active dunes and sand sheets stay bare
        if (p.cover() == ColumnProfile.Cover.DUNES || p.cover() == ColumnProfile.Cover.SAND_SHEET) return;
        Organism.Substrate ground = substrate(p.material(height));
        if (ground == Organism.Substrate.NONE) return;
        double temperature = climate.temperature(x, z, height + 1), humidity = landHumidity(x, z);
        if (temperature < 0) return; // under snow
        Organism.Conditions land = new Organism.Conditions(false, false, 0, 15, temperature, ground, humidity);
        // moss in the open needs very wet country (it can't tell shade from generation's side)
        for (Organism o : LAND) {
            if (!allowed(o) || !o.thrives(land)) continue;
            double cover = patch(o, x, z);
            if (cover > 0 && roll(x, z, o) < cover) {
                p.cap(height + 1, Material.LIFE.with(o.ordinal() << 1));
                return;
            }
        }
    }

    /** For the finder: whether an organism would live at a column of known height and water. */
    boolean candidate(Organism o, double x, double z, int height, int waterLevel) {
        if (!allowed(o) || patch(o, x, z) <= 0) return false;
        double humidity = o.form == Organism.Form.CARPET ? landHumidity(x, z) : climate.humidity(x, z);
        boolean wet = waterLevel > height;
        return switch (o.form) {
            case FLOATING -> wet && o.thrives(new Organism.Conditions(true, sea(waterLevel), waterLevel - height, 15,
                    climate.temperature(x, z, waterLevel), Organism.Substrate.NONE, humidity));
            case CARPET -> o == Organism.MOSS && wet
                    ? o.thrives(new Organism.Conditions(true, sea(waterLevel), waterLevel - height, Math.max(0, 14 - waterLevel + height),
                    climate.temperature(x, z, height + 1), Organism.Substrate.ROCK, humidity))
                    : !wet && o.thrives(new Organism.Conditions(false, false, 0, 15, climate.temperature(x, z, height + 1), Organism.Substrate.SAND, humidity));
            default -> wet && sea(waterLevel) && (o.thrives(floorConditions(x, z, height, waterLevel, Organism.Substrate.ROCK, humidity))
                    || o.thrives(floorConditions(x, z, height, waterLevel, Organism.Substrate.SAND, humidity)));
        };
    }

    private Organism.Conditions floorConditions(double x, double z, int height, int waterLevel, Organism.Substrate ground, double humidity) {
        int depth = waterLevel - height;
        return new Organism.Conditions(true, sea(waterLevel), depth, Math.max(0, 14 - depth), climate.temperature(x, z, height + 1), ground, humidity);
    }
}
