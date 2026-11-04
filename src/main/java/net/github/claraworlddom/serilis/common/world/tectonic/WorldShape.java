package net.github.claraworlddom.serilis.common.world.tectonic;

/**
 * Size and projection of the world map. The map is centred on (0, 0); north is -z, as in Minecraft.
 * <p>
 * Spherical projections treat the map as a picture of a planet: each column is mapped to a point on the sphere, so
 * terrain is generated on the globe and then distorted by the projection, exactly like a real world map. The planet's
 * circumference equals {@code width}, so one block at the equator is one block of planet surface.
 *
 * @param width       east-west size of the map in blocks; for {@link Projection#FLAT}, 0 means unbounded
 * @param aspectRatio width / height
 */
public record WorldShape(Projection projection, int width, double aspectRatio) {
    public static final WorldShape UNBOUNDED = new WorldShape(Projection.FLAT, 0, 1);

    /** World creation uses a complete 2:1 planet; old projection/aspect settings remain readable in saves. */
    public static WorldShape planet(int circumference) {
        if (circumference < 4096 || circumference > WorldScales.EARTH_WIDTH || circumference % 32 != 0)
            throw new IllegalArgumentException("Circumference must be 4096–40000000 blocks, in multiples of 32");
        return new WorldShape(Projection.EQUIRECTANGULAR, circumference, 2);
    }

    public enum Projection {
        /** A plain plane: no distortion. */
        FLAT,
        /** Longitude and latitude spread evenly. 2:1 shows the whole globe; other ratios stretch it vertically. */
        EQUIRECTANGULAR,
        /** Conformal: shapes are kept but scale grows towards the poles. The aspect ratio sets how far north/south the map reaches. */
        MERCATOR
    }

    public WorldShape {
        if (width < 0 || (width == 0 && projection != Projection.FLAT)) {
            throw new IllegalArgumentException("width must be positive" + (projection == Projection.FLAT ? " or 0 (unbounded)" : ""));
        }
        if (!(aspectRatio > 0) || !Double.isFinite(aspectRatio)) throw new IllegalArgumentException("aspect ratio must be finite and positive");
        if (width > 59_999_968 || (width > 0 && (width / aspectRatio > 59_999_968 || Math.round(width / aspectRatio) < 1)))
            throw new IllegalArgumentException("map dimensions exceed Minecraft's coordinate range");
    }

    public boolean bounded() {
        return width > 0;
    }

    /** North-south size of the map in blocks (0 if unbounded). */
    public int height() {
        return (int) Math.round(width / aspectRatio);
    }

    public boolean contains(int x, int z) {
        if (!bounded()) return true;
        return x >= -width / 2 && x < width - width / 2 && z >= -height() / 2 && z < height() - height() / 2;
    }

    /** Planet radius in blocks, for spherical projections. */
    public double radius() {
        return width / (2 * Math.PI);
    }

    /** Highest latitude on the map, in degrees (90 for flat maps, which have no poles). */
    public double maxLatitude() {
        return switch (projection) {
            case FLAT -> 90;
            case EQUIRECTANGULAR -> 90;
            case MERCATOR -> Math.toDegrees(Math.atan(Math.sinh(Math.PI / aspectRatio)));
        };
    }

    /**
     * Whether the map wraps around east-west (spherical projections: the east edge is the west edge). Anything laid
     * out on a planar grid has to repeat every {@link #periodX()} blocks for the seam to be invisible.
     */
    public boolean wrapsX() {
        return projection != Projection.FLAT && bounded();
    }

    /** East-west period in blocks ({@code width} when the map wraps, else 0). */
    public int periodX() {
        return wrapsX() ? width : 0;
    }

    /**
     * A planar grid's cell size, adjusted (by at most half a cell over the whole planet) so that a whole number of
     * cells fits around a wrapping map. Use with {@link #wrapCellX}.
     */
    public double periodicCell(double cell) {
        return wrapsX() ? width / (double) Math.max(1, Math.round(width / cell)) : cell;
    }

    /** A block x as seen around the planet (in -width/2..width/2 when the map wraps), for per-column hashing. */
    public int canonicalX(int x) {
        return wrapsX() ? Math.floorMod(x + width / 2, width) - width / 2 : x;
    }

    /** A grid cell's x index as seen around the planet, for hashing: cells one period apart are the same cell. */
    public int wrapCellX(int cellX, double cell) {
        return wrapsX() ? Math.floorMod(cellX, (int) Math.round(width / cell)) : cellX;
    }

    /**
     * The point on the planet's surface (in blocks) for a map column. On spherical maps longitude simply carries on
     * past the east and west edges (the planet wraps); latitude is clamped at the poles, so the result is always defined.
     */
    public Vec surfacePoint(double x, double z) {
        if (projection == Projection.FLAT) {
            return new Vec(x, 0, z);
        }
        double longitude = x / width * 2 * Math.PI;
        double latitude = switch (projection) {
            case EQUIRECTANGULAR -> -Math.clamp(z / height(), -0.5, 0.5) * Math.PI;
            case MERCATOR -> Math.atan(Math.sinh(-Math.clamp(z, -height() / 2.0, height() / 2.0) / width * 2 * Math.PI));
            case FLAT -> throw new AssertionError();
        };
        double r = radius(), cosLat = Math.cos(latitude);
        return new Vec(r * cosLat * Math.cos(longitude), r * Math.sin(latitude), r * cosLat * Math.sin(longitude));
    }

    /** Blocks between repeats of the climate bands on unbounded flat maps (pole to pole and back). */
    public static final double UNBOUNDED_CLIMATE_PERIOD = 32768;

    /**
     * Latitude of a column in degrees (north positive). Spherical maps use the real latitude; bounded flat maps run
     * from pole to pole over their height; unbounded flat maps repeat the climate bands every
     * {@link #UNBOUNDED_CLIMATE_PERIOD} blocks.
     */
    public double latitude(double x, double z) {
        return switch (projection) {
            case EQUIRECTANGULAR -> -Math.clamp(z / height(), -0.5, 0.5) * 180;
            case MERCATOR -> Math.toDegrees(Math.atan(Math.sinh(-Math.clamp(z, -height() / 2.0, height() / 2.0) / width * 2 * Math.PI)));
            case FLAT -> bounded()
                    ? -Math.clamp(z / height(), -0.5, 0.5) * 180
                    : Math.toDegrees(Math.asin(Math.sin(-z / UNBOUNDED_CLIMATE_PERIOD * 2 * Math.PI)));
        };
    }

    /**
     * Whether a cell of a 3D lattice (with the given spacing) contributes a Voronoi site: only cells whose centre lies
     * within half a cell of the surface do. This depends only on the cell, so every column sees the same sites.
     */
    public boolean usesCell(int cx, int cy, int cz, double spacing) {
        if (projection == Projection.FLAT) return cy == 0;
        Vec centre = new Vec((cx + 0.5) * spacing, (cy + 0.5) * spacing, (cz + 0.5) * spacing);
        return Math.abs(centre.length() - radius()) < spacing / 2;
    }

    /** Moves a point onto the surface (straight down for flat maps, towards the centre for spheres). */
    public Vec project(Vec point) {
        return projection == Projection.FLAT ? new Vec(point.x(), 0, point.z()) : point.normalize().scale(radius());
    }

    /** Unit "up" direction of the surface at a point near it (used to keep plate motion along the surface). */
    public Vec up(Vec point) {
        return projection == Projection.FLAT ? new Vec(0, 1, 0) : point.normalize();
    }

    public record Vec(double x, double y, double z) {
        public Vec add(Vec o) {
            return new Vec(x + o.x, y + o.y, z + o.z);
        }

        public Vec sub(Vec o) {
            return new Vec(x - o.x, y - o.y, z - o.z);
        }

        public Vec scale(double s) {
            return new Vec(x * s, y * s, z * s);
        }

        public double dot(Vec o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public double distSq(Vec o) {
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return dx * dx + dy * dy + dz * dz;
        }

        public double length() {
            return Math.sqrt(dot(this));
        }

        public Vec normalize() {
            double l = length();
            return l == 0 ? this : scale(1 / l);
        }
    }
}
