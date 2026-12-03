package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Organism;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Finds examples of volcanic and underground features near a point (generator revision 5+), for the
 * {@code /serilis find} command and the offline {@code Scenes find} tool. Searches nearest first and stops once it has
 * enough, so common things are quick and rare ones take a wider search.
 */
public final class FeatureFinder {
    /** What can be found. */
    public enum Feature {
        // any world and revision: where the water is (organisms live only in water)
        OCEAN, WATER,
        VOLCANO, STRATOVOLCANO, SHIELD, CALDERA, CINDER_FIELD, RIDGE_VENTS, ACTIVE_VOLCANO, PLUME, LAVA_LAKE, RIFT_ZONE,
        MAGMA_CHAMBER, FUMAROLE, HOT_SPRING, GEYSER, LAKE_VENT, BLACK_SMOKER, CENOTE, SPRING, OASIS, AQUIFER,
        // revision 7+
        ERRATIC, TOR, KIMBERLITE_PIPE, PEGMATITE, MASSIVE_SULFIDE, GOSSAN, NODULE_FIELD, STROMATOLITES, ANCIENT_STROMATOLITES,
        // revision 9+ (plants and animals: none in a barren world)
        KELP_FOREST, SEAGRASS_MEADOW, SEA_SPONGES, SEAWEED, MOSS, FLOATING_ALGAE, MICROBIAL_CRUST;

        /** The organisms a life feature looks for, or null for other features. */
        List<Organism> organisms() {
            return switch (this) {
                case KELP_FOREST -> List.of(Organism.KELP);
                case SEAGRASS_MEADOW -> List.of(Organism.SEAGRASS);
                case SEA_SPONGES -> List.of(Organism.SEA_SPONGE);
                case SEAWEED -> List.of(Organism.RED_SEAWEED, Organism.SEA_LETTUCE);
                case MOSS -> List.of(Organism.MOSS);
                case FLOATING_ALGAE -> List.of(Organism.SARGASSUM, Organism.RED_TIDE, Organism.GREEN_BLOOM);
                case MICROBIAL_CRUST -> List.of(Organism.MICROBIAL_CRUST);
                default -> null;
            };
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Feature byId(String id) {
            return Arrays.stream(values()).filter(f -> f.id().equals(id)).findFirst().orElse(null);
        }

        boolean surfaceGeology() {
            return ordinal() >= ERRATIC.ordinal() && ordinal() < KELP_FOREST.ordinal();
        }

        boolean aquiferFeature() {
            return this == CENOTE || this == SPRING || this == OASIS || this == AQUIFER;
        }

        VentKind vent() {
            return switch (this) {
                case FUMAROLE -> VentKind.FUMAROLE;
                case HOT_SPRING -> VentKind.HOT_SPRING;
                case GEYSER -> VentKind.GEYSER;
                case LAKE_VENT -> VentKind.LAKE_VENT;
                case BLACK_SMOKER -> VentKind.BLACK_SMOKER;
                default -> null;
            };
        }
    }

    /** A find: where to go ({@code y} is the ground, or the body itself where that is the point), and what it is. */
    public record Found(Feature feature, int x, int y, int z, double distance, String note) {
        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s at %d %d %d (%.0f blocks)%s", feature.id(), x, y, z, distance, note.isEmpty() ? "" : ": " + note);
        }
    }

    private final TerrainSections sections;
    /** When a search must stop and report what it has (System.nanoTime), or 0 for no limit. */
    private long deadline;

    /** Stops searches after {@code millis} and reports what they have found by then (0: no limit). */
    public FeatureFinder within(long millis) {
        this.deadline = millis <= 0 ? 0 : System.nanoTime() + millis * 1_000_000;
        return this;
    }

    boolean timeUp() {
        return deadline != 0 && System.nanoTime() > deadline;
    }

    FeatureFinder(TerrainSections sections) {
        this.sections = sections;
    }

    /** Up to {@code limit} examples of {@code feature} within {@code radius} blocks of (x, z), nearest first. */
    public List<Found> find(Feature feature, int x, int z, int radius, int limit) {
        Volcanism volcanism = sections.terrain().volcanism();
        Underground underground = sections.underground();
        List<Found> found = new ArrayList<>();
        if (limit <= 0) return found;
        if (feature == Feature.OCEAN || feature == Feature.WATER) {
            water(feature, x, z, radius, limit, found);
            return found;
        }
        if (volcanism == null || underground == null) return found;
        if (feature.organisms() != null) {
            if (underground.biota != null) life(feature, x, z, Math.min(radius, 4000), limit, found);
        } else if (feature.surfaceGeology()) {
            if (underground.surfaceGeology != null) underground.surfaceGeology.find(feature, x, z, radius, limit, found, this);
        } else if (feature.aquiferFeature()) {
            underground.findAquifers(feature, x, z, radius, limit, found);
        } else {
            for (Volcanism.Volcano v : volcanism.around(x, z, radius)) {
                double d = Math.hypot(volcanism.dx(x, v.x), z - v.z);
                // vents lie within the volcano's reach: stop once nothing nearer can turn up
                if (found.size() >= limit && d - v.reach > found.get(limit - 1).distance()) break;
                volcano(feature, v, x, z, d, underground, found);
                found.sort(Comparator.comparingDouble(Found::distance));
            }
        }
        found.sort(Comparator.comparingDouble(Found::distance));
        return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
    }

    /**
     * The nearest water, coarse to fine, so it stays quick on the largest planets.
     * <ol>
     *     <li>Rivers and lakes: exact samples on a 48-block grid, but only within {@link #LOCAL_WATER} blocks (rivers are
     *     everywhere on land, so the nearest is usually close; {@link Feature#WATER} only).</li>
     *     <li>The sea: rings outwards on the cheap base height (no rivers, no routing), the step growing with distance so
     *     a ring costs about the same however far out it is. The first point well below sea level is the sea, if one
     *     exact sample there agrees; then it walks back towards the start to the coast and reports the first water
     *     there.</li>
     * </ol>
     */
    private void water(Feature feature, int x, int z, int radius, int limit, List<Found> out) {
        TectonicTerrain terrain = sections.terrain();
        WorldShape shape = terrain.shape();
        if (feature == Feature.WATER) {
            int step = 48, rings = Math.min(radius, LOCAL_WATER) / step;
            long localEnd = System.nanoTime() + LOCAL_WATER_MS * 1_000_000;
            for (int ring = 0; ring <= rings && out.size() < limit && !timeUp() && System.nanoTime() < localEnd; ring++) {
                for (int dz = -ring; dz <= ring && out.size() < limit; dz++) for (int dx = -ring; dx <= ring && out.size() < limit; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int px = shape.canonicalX(x + dx * step), pz = z + dz * step;
                    if (!shape.contains(px, pz)) continue;
                    int[] g = terrain.lodColumnAt(px, pz);
                    if (g[1] <= g[0]) continue;
                    out.add(new Found(feature, px, g[1] + 1, pz, Math.hypot(dx * step, dz * step),
                            (g[1] <= terrain.seaLevel() ? "sea" : "fresh water") + ", " + (g[1] - g[0]) + " blocks deep"));
                }
            }
            if (!out.isEmpty()) return;
        }
        double r = 0;
        while (r <= radius && out.size() < limit && !timeUp()) {
            double step = Math.max(64, r / 24);
            int around = Math.max(1, (int) Math.ceil(2 * Math.PI * r / step));
            for (int k = 0; k < around && out.size() < limit; k++) {
                double a = (k + 0.5 * (r / step % 2)) * 2 * Math.PI / around;
                double px = x + Math.cos(a) * r, pz = z + Math.sin(a) * r;
                int cx = shape.canonicalX((int) Math.floor(px)), cz = (int) Math.floor(pz);
                if (!shape.contains(cx, cz) || !sea(terrain, cx, cz, 0.75)) continue;
                Found coast = coast(feature, x, z, px, pz);
                if (coast != null && out.stream().noneMatch(f -> Math.hypot(f.x() - coast.x(), f.z() - coast.z()) < 200)) out.add(coast);
            }
            r += step;
        }
        out.sort(java.util.Comparator.comparingDouble(Found::distance));
    }

    /**
     * Whether a point is sea, the way the terrain decides it: the hydrology's planet-wide ocean weight (built once with
     * the world, cheap to sample), so a basin below sea level that never joins the ocean doesn't count. Unbounded maps
     * have no hydrology: there anything well below sea level is sea, as their columns are.
     */
    private static boolean sea(TectonicTerrain terrain, int x, int z, double weight) {
        Hydrology water = terrain.hydrology();
        return water != null ? water.oceanWeight(x, z) >= weight : terrain.baseHeight(x, z) < terrain.seaLevel() - 4;
    }

    /** Exact rivers and lakes are looked for only this far (blocks); beyond it, the sea. */
    static final int LOCAL_WATER = 800;
    /** ...and for at most this long (ms): exact columns in a region nobody has visited need its river routing built. */
    static final long LOCAL_WATER_MS = 4000;

    /**
     * From a point out at sea, back along the line to the start until the coast; the first exact water from there
     * seawards (null if the base height misled: no sea there after all).
     */
    private Found coast(Feature feature, int x, int z, double sx, double sz) {
        TectonicTerrain terrain = sections.terrain();
        WorldShape shape = terrain.shape();
        double dx = x - sx, dz = z - sz, length = Math.hypot(dx, dz);
        double ux = length > 0 ? dx / length : 0, uz = length > 0 ? dz / length : 0;
        double t = 0;
        // coarse: towards the start while still well below sea level on the base height
        for (double stepLen = Math.max(16, length / 64); t + stepLen < length; t += stepLen) {
            int cx = shape.canonicalX((int) Math.floor(sx + ux * (t + stepLen))), cz = (int) Math.floor(sz + uz * (t + stepLen));
            if (!shape.contains(cx, cz) || !sea(terrain, cx, cz, 0.6)) break;
        }
        // fine: seawards from there until the exact column is sea (deep enough for the ocean)
        for (int k = 0; k < 40; k++, t -= 8) {
            if (t < -8 * 40) break;
            int cx = shape.canonicalX((int) Math.floor(sx + ux * t)), cz = (int) Math.floor(sz + uz * t);
            if (!shape.contains(cx, cz)) continue;
            // the eroded height decides the sea (rivers and their routing don't matter here, and building that routing for a
            // far-off region would cost seconds)
            int ground = (int) Math.floor(terrain.erodedSample(cx, cz)), surface = terrain.seaLevel() - 1;
            if (!sea(terrain, cx, cz, 0.55) || surface - ground < (feature == Feature.OCEAN ? 4 : 1)) continue;
            return new Found(feature, cx, surface + 1, cz, Math.hypot(cx - x, cz - z), "sea, about " + (surface - ground) + " blocks deep");
        }
        return null;
    }

    /** Life features: sampled outwards on a grid, cheaply rejected outside the organism's patches. */
    private void life(Feature feature, int x, int z, int radius, int limit, List<Found> out) {
        Biota biota = sections.underground().biota;
        WorldShape shape = sections.terrain().shape();
        // a barren world never had plants or animals: nothing to look for
        List<Organism> organisms = feature.organisms().stream().filter(biota::allows).toList();
        if (organisms.isEmpty()) return;
        int step = 32, rings = radius / step;
        for (int ring = 0; ring <= rings && out.size() < limit && !timeUp(); ring++) {
            for (int dz = -ring; dz <= ring && out.size() < limit; dz++) for (int dx = -ring; dx <= ring && out.size() < limit; dx++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                int px = shape.canonicalX(x + dx * step), pz = z + dz * step;
                if (!shape.contains(px, pz)) continue;
                for (Organism o : organisms) {
                    if (biota.patch(o, px, pz) <= 0) continue;
                    int[] g = sections.terrain().groundColumnAt(px, pz);
                    if (!biota.candidate(o, px, pz, g[0], g[1])) continue;
                    // confirm on the exact ground nearby (what it stands on decides), and report where it really is
                    int[] at = confirm(o, px, pz);
                    if (at == null) continue;
                    out.add(new Found(feature, at[0], at[1], at[2], Math.hypot(at[0] - x, at[2] - z), o.title));
                    break;
                }
            }
        }
    }

    /** The first block of an organism among exact columns around a point, {x, y, z}, or null. */
    private int[] confirm(Organism o, int x, int z) {
        int wet = TerrainSections.Material.LIFE.with(o.ordinal() << 1 | 1), dry = TerrainSections.Material.LIFE.with(o.ordinal() << 1);
        for (int dz = -6; dz <= 6; dz += 3) for (int dx = -6; dx <= 6; dx += 3) {
            int cx = sections.terrain().shape().canonicalX(x + dx), cz = z + dz;
            ColumnProfile p = sections.column(cx, cz);
            int top = Math.max(p.height(), p.waterLevel()) + 2;
            for (int y = p.height() + 1; y <= top; y++) {
                int m = p.material(y);
                if (m == wet || m == dry) return new int[]{cx, y, cz};
            }
        }
        return null;
    }

    private void volcano(Feature feature, Volcanism.Volcano v, int x, int z, double d, Underground underground, List<Found> out) {
        TectonicTerrain terrain = sections.terrain();
        Volcanism volcanism = terrain.volcanism();
        String about = (v.active ? "active " : "dormant ") + v.composition.id() + " " + v.kind.name().toLowerCase(Locale.ROOT).replace('_', ' ')
                + (v.plume ? ", plume-fed" : "");
        int vx = terrain.shape().canonicalX((int) Math.floor(v.x)), vz = (int) Math.floor(v.z);
        boolean match = switch (feature) {
            case VOLCANO -> true;
            case STRATOVOLCANO -> v.kind == Volcanism.Kind.STRATO;
            case SHIELD -> v.kind == Volcanism.Kind.SHIELD;
            case CALDERA -> v.kind == Volcanism.Kind.CALDERA;
            case CINDER_FIELD -> v.kind == Volcanism.Kind.CINDER_FIELD;
            case RIDGE_VENTS -> v.kind == Volcanism.Kind.RIDGE_VENTS;
            case ACTIVE_VOLCANO -> v.active;
            case PLUME -> v.plume;
            case LAVA_LAKE -> !Double.isNaN(v.lavaLake);
            case RIFT_ZONE -> v.plumbing.rifts().length > 0;
            case MAGMA_CHAMBER -> v.active && !Double.isNaN(v.chamberY) && v.kind != Volcanism.Kind.CINDER_FIELD;
            default -> false;
        };
        if (match) {
            int y = switch (feature) {
                case LAVA_LAKE -> (int) Math.floor(v.lavaLake);
                case MAGMA_CHAMBER -> (int) Math.floor(v.chamberY);
                default -> terrain.groundColumnAt(vx, vz)[0];
            };
            out.add(new Found(feature, vx, y, vz, d, feature == Feature.MAGMA_CHAMBER ? about + ", chamber centre (deep underground)" : about));
            return;
        }
        VentKind wanted = feature.vent();
        if (wanted == null) return;
        for (Volcanism.Vent vent : v.vents) {
            int ventX = terrain.shape().canonicalX((int) Math.floor(vent.x())), ventZ = (int) Math.floor(vent.z());
            if (underground.kind(vent) != wanted) continue;
            int[] ground = terrain.groundColumnAt(ventX, ventZ);
            out.add(new Found(feature, ventX, Math.max(ground[0], ground[1]), ventZ, Math.hypot(volcanism.dx(x, vent.x()), z - vent.z()),
                    "size " + vent.size() + ", " + about));
        }
    }
}
