package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Surface features placed during generation. Each chunk (section footprint) first builds the list of features that
 * can apply anywhere in it, from a cheap summary of its columns; only those are then evaluated per column. Adding a
 * feature means adding it to {@link #ALL}. Earlier features win where their caps overlap (snow lies over the soil).
 * <p>
 * The ground follows the same rules as the rock: what weathers out of the rock at the surface ({@link
 * RockType#soil()}, {@link RockType#sand()}), shaped by climate and slope:
 * <ul>
 *     <li>steep slopes are bare rock, scree slopes carry the rock's gravel;</li>
 *     <li>soils deepen with humidity and flatness; their type comes from the parent rock (sandy, clayey, silty,
 *     loamy, chalky, volcanic) and the climate (red clay in the humid tropics, sandier when dry), with peat on wet
 *     cool flats, permafrost under frozen ground and silty alluvium on low wet plains;</li>
 *     <li>deserts and beaches are sand of the local rock's colour (black on basalt, white on limestone...);</li>
 *     <li>sea floors grade from sand in the shallows through silt on the shelf to clay in the deep (red clay in the
 *     abyss), river beds are gravel and lake beds silt or clay;</li>
 *     <li>loose rocks of the rock below lie scattered on the ground, more on scree, and boulders that have rolled down
 *     lie on scree and at the foot of steep slopes.</li>
 * </ul>
 */
public final class SurfaceFeatures {
    /** Salt water freezes a little below 0 °C, fresh water at 0 °C. */
    static final double SEA_FREEZING = -1.8, FRESH_FREEZING = 0;
    /** Slopes (blocks per block) above which the ground is bare rock, and above which it is scree. */
    static final double BARE_SLOPE = 1.5, SCREE_SLOPE = 0.95;

    /** What a footprint's columns look like, for the per-chunk pre-filter. */
    public record Summary(double minTemperature, double maxTemperature, boolean anyLand, boolean anyWater, boolean anySea) {
    }

    /**
     * What a feature sees of one column.
     *
     * @param humidity    moisture availability 0..1
     * @param slope       smooth landform gradient magnitude, in blocks per block
     * @param oceanWeight how much of the surroundings is ocean (0..1), for beaches
     */
    public record Column(ColumnProfile profile, int x, int z, double temperature, double humidity, double slope,
                         boolean sea, double oceanWeight, int seaLevel, double verticalScale, LandformContext landform,
                         Hydrology.WaterBody waterBody, double erosionPosition) {
        public Column(ColumnProfile profile, int x, int z, double temperature, double humidity, double slope,
                      boolean sea, double oceanWeight, int seaLevel, double verticalScale, LandformContext landform,
                      Hydrology.WaterBody waterBody) {
            this(profile, x, z, temperature, humidity, slope, sea, oceanWeight, seaLevel, verticalScale, landform,
                    waterBody, 0);
        }
        public Column(ColumnProfile profile, int x, int z, double temperature, double humidity, double slope,
                      boolean sea, double oceanWeight, int seaLevel, double verticalScale, LandformContext landform) {
            this(profile, x, z, temperature, humidity, slope, sea, oceanWeight, seaLevel, verticalScale, landform,
                    sea ? Hydrology.WaterBody.SEA : profile.hasWater() ? Hydrology.WaterBody.RIVER : Hydrology.WaterBody.LAND);
        }
        /** The rock at the top of the ground. */
        RockType surfaceRock() {
            return RockType.byIndex(profile.rockAt(profile.height()));
        }

        /** A stable per-column random in 0..1. */
        double random(int salt) {
            return TerrainNoise.unit(TerrainNoise.mix(x * 0x9E3779B97F4A7C15L ^ TerrainNoise.mix(z * 0xD1B54A32D192ED03L + salt)));
        }

        double shelter() {
            // Curvature still describes cliffs and glacial chutes. Only blend where analytical incision is active.
            double weight = Math.min(0.5, Math.abs(erosionPosition));
            return TerrainNoise.lerp(weight, landform.valleyPosition(verticalScale), erosionPosition);
        }
    }

    public interface Feature {
        /** Cheap test: can this feature appear anywhere in a footprint like this? */
        boolean appliesTo(Summary summary);

        void apply(Column column);
    }

    /**
     * Snow on cold land (mountains included, as temperature falls with altitude), deeper the colder it is; the
     * coldest gentle ground carries an ice cap of snow over firn over packed ice. On steep faces, sheltered gullies
     * retain snow while exposed rock ribs shed it. This is a generation-time retention rule, not ice flow.
     */
    public static final Feature SNOW = new Feature() {
        @Override
        public boolean appliesTo(Summary summary) {
            return summary.anyLand() && summary.minTemperature() < 0;
        }

        @Override
        public void apply(Column column) {
            ColumnProfile p = column.profile();
            double t = column.temperature();
            if (p.hasWater() || t >= 0) return;
            // Retention follows the visible face angle, like the bare-cliff rule. Dividing by relief exaggeration
            // made steep x4-world ribs behave like gentle ground and buried the reference's branching rock ribs.
            double slope = column.landform().slope();
            double steep = Math.clamp((slope - 0.55) / 0.85, 0, 1);
            double shelter = column.shelter();
            // A colder climate extends cover onto open slopes; convex ribs stay exposed on steep faces.
            double poleward = Math.sin(column.landform().aspect()) * (column.z() < 0 ? -1 : 1);
            double retention = 1 - steep + steep * (shelter - 0.12 + Math.min(0.25, -t / 80)
                    + 0.06 * poleward);
            if (retention <= 0.08) return;
            if (steep > 0.25) {
                int depth = (int) Math.clamp(Math.ceil(retention * (1 + -t / 5)), 1, 4);
                int[] layers = new int[depth];
                Arrays.fill(layers, Material.SNOW.id());
                p.cap(p.height(), layers);
                return;
            }
            if (t < -16) {
                int firn = t < -24 ? 3 : 2;
                int packed = (int) Math.min(6, 2 + (-16 - t) / 4);
                int[] layers = new int[1 + firn + packed];
                layers[0] = Material.SNOW.id();
                for (int i = 1; i <= firn; i++) layers[i] = Material.FIRN.id();
                for (int i = firn + 1; i < layers.length; i++) layers[i] = Material.PACKED_ICE.id();
                p.cap(p.height(), layers);
            } else {
                int[] layers = new int[(int) Math.min(4, 1 + -t / 5)];
                Arrays.fill(layers, Material.SNOW.id());
                p.cap(p.height(), layers);
            }
        }
    };

    /**
     * Ice on cold water, thickening as it gets colder: thin plain ice; then firn forming on top; at the coldest,
     * firn over packed ice. Never freezes the water column solid to the bottom.
     */
    public static final Feature ICE = new Feature() {
        @Override
        public boolean appliesTo(Summary summary) {
            return summary.anyWater() && summary.minTemperature() < FRESH_FREEZING;
        }

        @Override
        public void apply(Column column) {
            ColumnProfile p = column.profile();
            double t = column.temperature();
            double freezing = column.sea() ? SEA_FREEZING : FRESH_FREEZING;
            if (!p.hasWater() || t >= freezing) return;
            int depth = p.waterLevel() - p.height();
            int thickness = (int) Math.min(Math.min(10, 1 + (freezing - t) / 2.5), Math.max(1, depth - 1));
            int[] layers = new int[thickness];
            int firn = t > -7 ? 0 : t > -14 ? (int) (1 + (-7 - t) / 3.5) : (int) Math.min(3, 2 + (-14 - t) / 8);
            firn = Math.min(firn, thickness);
            int below = (t > -14 ? Material.ICE : Material.PACKED_ICE).id();
            for (int i = 0; i < thickness; i++) layers[i] = i < firn ? Material.FIRN.id() : below;
            p.cap(p.waterLevel(), layers);
        }
    };

    /**
     * Sea, lake and river beds: sand in the shallows, silt on the shelf, clay in the deep (red clay in the abyss),
     * gravel in rivers and on steep underwater slopes; bare rock where it is steepest.
     */
    public static final Feature WATER_BEDS = new Feature() {
        @Override
        public boolean appliesTo(Summary summary) {
            return summary.anyWater();
        }

        @Override
        public void apply(Column column) {
            ColumnProfile p = column.profile();
            if (!p.hasWater() || column.slope() > BARE_SLOPE) return;
            RockType rock = column.surfaceRock();
            int depth = p.waterLevel() - p.height();
            double v = column.verticalScale();
            int bed;
            if (column.slope() > SCREE_SLOPE * 0.7) {
                bed = Material.GRAVEL.with(rock.ordinal());
            } else if (column.sea()) {
                // revision 13+: deltaic coasts have muddy tidal flats and delta fronts
                if (p.cover() == ColumnProfile.Cover.MUDFLAT) bed = soil(depth <= 3 ? SoilType.SILTY_CLAY : SoilType.SILT);
                else if (depth <= 3 + 2 * Math.sqrt(v)) bed = Material.SAND.with(rock.sand().ordinal());
                else if (depth <= 30 * v) bed = soil(SoilType.SILT);
                else if (depth <= 160 * v) bed = soil(SoilType.CLAY);
                else bed = soil(SoilType.RED_CLAY);
            } else {
                // fresh water: rivers are shallow and run over gravel; lakes collect silt, then clay
                if (column.waterBody() == Hydrology.WaterBody.RIVER && column.landform().slope() > 0.08 * v) {
                    bed = Material.GRAVEL.with(rock.ordinal());
                } else if (depth <= 12) bed = soil(SoilType.SILT);
                else bed = soil(SoilType.CLAY);
            }
            int thickness = Math.min(depth > 1 ? 3 : 2, 1 + (int) Math.round(Math.sqrt(v)));
            int[] layers = new int[thickness];
            Arrays.fill(layers, bed);
            p.cap(p.height(), layers);
        }
    };

    /** Evaporites on closed arid basin floors; never a blanket over ordinary deserts. */
    public static final Feature PLAYA = new Feature() {
        @Override
        public boolean appliesTo(Summary summary) {
            return summary.anyLand();
        }

        @Override
        public void apply(Column c) {
            if (!c.profile().hasWater() && c.waterBody() == Hydrology.WaterBody.PLAYA && c.slope() < 0.3) {
                c.profile().cap(c.profile().height(), Material.ROCK.with(RockType.ROCK_SALT.ordinal()), soil(SoilType.CLAY), soil(SoilType.SILT));
            }
        }
    };

    /** Debris where a moderate slope bends up into a cliff, using the terrain's fall-line curvature. */
    public static final Feature CLIFF_DEBRIS = new Feature() {
        @Override
        public boolean appliesTo(Summary summary) {
            return summary.anyLand();
        }

        @Override
        public void apply(Column c) {
            if (c.profile().hasWater() || c.temperature() < -16 || c.slope() < 0.15 || c.slope() > BARE_SLOPE) return;
            LandformContext f = c.landform();
            double along = f.curvature() - f.crossSlopeCurvature();
            double apron = Math.clamp(24 * along / c.verticalScale(), 0, 1);
            if (c.random(33) >= smooth((apron - 0.08) / 0.25)) return;
            int gravel = Material.GRAVEL.with(c.surfaceRock().ordinal());
            int[] layers = new int[1 + (int) Math.round(apron * 2)];
            Arrays.fill(layers, gravel);
            c.profile().cap(c.profile().height(), layers);
            if (c.temperature() >= 0 && c.random(31) < 0.025 * apron) {
                int facing = (int) (c.random(32) * 4);
                c.profile().cap(c.profile().height() + 1, Material.BOULDER.with(c.surfaceRock().ordinal() | facing << 5));
            }
        }
    };

    /** Soil, sand, scree and loose rocks on dry land. */
    public static final Feature GROUND = new Feature() {
        @Override
        public boolean appliesTo(Summary summary) {
            return summary.anyLand();
        }

        @Override
        public void apply(Column column) {
            ColumnProfile p = column.profile();
            double t = column.temperature(), h = column.humidity(), slope = column.slope();
            if (p.hasWater() || t < -16) return;
            // Weathered cover thins out across a slope interval. Integer one-block height differences used to
            // switch entire strips between rock, scree and soil at once; the shared smooth slope avoids that grid.
            if (column.random(41) >= 1 - smooth((slope - BARE_SLOPE + 0.25) / 0.5)) return;
            RockType rock = column.surfaceRock();
            int height = p.height();
            double thick = Math.sqrt(column.verticalScale());
            int gravel = Material.GRAVEL.with(rock.ordinal());
            int sand = Material.SAND.with(rock.sand().ordinal());
            double looseChance, boulderChance = 0;

            double beach = smooth((column.seaLevel() + 1 + Math.round(thick) - height) / 4.0)
                    * smooth((column.oceanWeight() - 0.08) / 0.08) * (1 - smooth((slope - 0.65) / 0.5));
            if (column.random(42) < smooth((slope - SCREE_SLOPE + 0.2) / 0.4)) {
                p.cap(height, gravel, gravel);
                looseChance = 0.06;
                boulderChance = 0.012;
            } else if (column.random(43) < beach) {
                p.cap(height, sand, sand, sand); // beach
                looseChance = 0.004;
            } else if (p.cover() != ColumnProfile.Cover.NONE) {
                // revision 13+: ground decided by landform (wind, bare rock forms, tidal mud)
                looseChance = 0.01;
                switch (p.cover()) {
                    case DUNES -> {
                        p.cap(height, sand, sand, sand, sand);
                        looseChance = 0;
                    }
                    case SAND_SHEET -> {
                        p.cap(height, sand, sand);
                        looseChance = 0.004;
                    }
                    case PAVEMENT -> {
                        // a lag of stones the wind could not move, over the winnowed sand below
                        p.cap(height, gravel, sand);
                        looseChance = 0.08;
                    }
                    case BOULDERS -> {
                        // corestones and talus around rock forms
                        p.cap(height, gravel);
                        looseChance = 0.07;
                        boulderChance = 0.05;
                    }
                    case BARE_ROCK -> {
                        looseChance = 0.02;
                        boulderChance = 0.006;
                    }
                    case LOESS -> p.cap(height, soil(p.barren() ? SoilType.SILT : SoilType.SILTY_LOAM), soil(SoilType.SILT), soil(SoilType.SILT));
                    case MUDFLAT -> {
                        p.cap(height, soil(SoilType.SILTY_CLAY), soil(SoilType.SILT));
                        looseChance = 0;
                    }
                    default -> {
                        // yardangs: bare, wind-fluted rock
                    }
                }
            } else if (h < 0.16 && t > 10) {
                p.cap(height, sand, sand, sand, sand); // desert
                looseChance = 0.01;
            } else if (p.barren()) {
                // no soil without plants: a thin regolith of the rock's own grit and fragments
                int regolith = rock.soil() == RockType.SoilParent.SANDY || h < 0.25 ? sand : gravel;
                // revision 11+: patchy sand sheets on low, gentle ground; gravel lag on slopes and between them
                if (regolith == gravel && !Double.isNaN(p.sandSheet())
                        && p.sandSheet() + 0.15 * smooth((column.seaLevel() + 24 - height) / 24.0) - 1.2 * slope > 0) regolith = sand;
                if (h > 0.5 && slope < 0.25) p.cap(height, regolith, gravel);
                else p.cap(height, regolith);
                looseChance = 0.03 * (1 + slope);
                boulderChance = slope > 0.5 ? 0.003 * slope : 0.0005;
            } else {
                int depth = (int) Math.clamp(1 + Math.round(3.2 * h * (1 - slope / SCREE_SLOPE)), 1, 4);
                // A narrow seeded ecotone between climate-selected soil types, retaining the original climate
                // for thickness, frozen ground and peat. The weathering changes; the bedrock contact stays intact.
                double soilTemperature = t + (column.random(44) - 0.5) * 2;
                double soilHumidity = Math.clamp(h + (column.random(45) - 0.5) * 0.08, 0, 1);
                int top = soil(soilFor(rock, column, soilTemperature, soilHumidity, slope, thick));
                // Fine sediment collects in sheltered, humid hollows instead of being scattered by another noise mask.
                if (h > 0.55 && slope < 0.35 && column.shelter() > 0.3) {
                    top = soil(h > 0.8 ? SoilType.SILTY_CLAY : SoilType.SILT);
                }
                int[] layers = new int[depth];
                Arrays.fill(layers, top);
                if (t > -4 && t < 14 && h > 0.72 && slope < 0.12) {
                    // peat on wet, cool flats
                    layers[0] = soil(SoilType.PEAT);
                    if (depth > 1) layers[1] = soil(SoilType.PEAT);
                } else if (t < -4) {
                    // frozen ground: a thin active layer over permafrost
                    for (int k = 1; k < depth; k++) layers[k] = soil(SoilType.PERMAFROST);
                    if (depth == 1) layers[0] = soil(SoilType.PERMAFROST);
                }
                if (depth >= 3) layers[depth - 1] = gravel; // weathered rock under the soil
                p.cap(height, layers);
                looseChance = 0.012 * (1 + slope);
                boulderChance = slope > 0.5 ? 0.002 * slope : 0.0002;
            }
            if (t < 0) return; // under snow
            // a loose rock or boulder of the rock below, facing a random way (two bits above the rock index)
            int facing = (int) (column.random(2) * 4);
            double roll = column.random(1);
            if (roll < boulderChance) p.cap(height + 1, Material.BOULDER.with(rock.ordinal() | facing << 5));
            else if (roll < boulderChance + looseChance) p.cap(height + 1, Material.LOOSE_ROCK.with(rock.ordinal() | facing << 5));
        }
    };

    public static final List<Feature> ALL = List.of(SNOW, ICE, WATER_BEDS, PLAYA, CLIFF_DEBRIS, GROUND);

    private SurfaceFeatures() {
    }

    /** The features that can apply in a footprint with this summary (evaluated once per chunk). */
    public static List<Feature> validFor(Summary summary) {
        List<Feature> valid = new ArrayList<>(ALL.size());
        for (Feature feature : ALL) if (feature.appliesTo(summary)) valid.add(feature);
        return valid;
    }

    static int soil(SoilType soil) {
        return Material.SOIL.with(soil.ordinal());
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** The soil that forms on a rock in a climate. */
    static SoilType soilFor(RockType rock, Column column, double t, double h, double slope, double thick) {
        boolean tropical = t > 21 && h > 0.68, dry = h < 0.3, wet = h > 0.65;
        // alluvium on low, wet, flat plains
        if (column.profile().height() < column.seaLevel() + 4 * thick && slope < 0.15 && h > 0.45 && !tropical) return SoilType.SILTY_LOAM;
        return switch (rock.soil()) {
            case SANDY -> tropical ? SoilType.SANDY_CLAY_LOAM : dry ? SoilType.LOAMY_SAND : SoilType.SANDY_LOAM;
            case CLAYEY -> tropical ? SoilType.RED_CLAY : wet ? SoilType.SILTY_CLAY : dry ? SoilType.SANDY_CLAY : SoilType.CLAY_LOAM;
            case SILTY -> wet ? SoilType.SILTY_CLAY_LOAM : dry ? SoilType.SILT : SoilType.SILTY_LOAM;
            case LOAMY -> tropical ? SoilType.CLAY_LOAM : dry ? SoilType.SANDY_LOAM : wet ? SoilType.SILTY_LOAM : SoilType.LOAM;
            case CHALKY -> tropical ? SoilType.CLAY : SoilType.CHALKY_SOIL;
            case VOLCANIC -> tropical ? SoilType.RED_CLAY : SoilType.VOLCANIC_SOIL;
        };
    }
}
