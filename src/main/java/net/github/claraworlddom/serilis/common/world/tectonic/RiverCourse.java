package net.github.claraworlddom.serilis.common.world.tectonic;

/** A routed reach traced once into short player-scale chords. Coordinates stay unwrapped until queried. */
final class RiverCourse {
    static final int STEPS = 16;
    final double[] x, z;
    final double minX, maxX, minZ, maxZ;

    RiverCourse(double[] x, double[] z) {
        this.x = x;
        this.z = z;
        double x0 = x[0], x1 = x[0], z0 = z[0], z1 = z[0];
        for (int k = 1; k < x.length; k++) {
            x0 = Math.min(x0, x[k]);
            x1 = Math.max(x1, x[k]);
            z0 = Math.min(z0, z[k]);
            z1 = Math.max(z1, z[k]);
        }
        minX = x0;
        maxX = x1;
        minZ = z0;
        maxZ = z1;
    }

    /** Hermite joins share the main stem's tangent; bend displacement and its derivative vanish at both ends. */
    static RiverCourse trace(double ax, double az, double bx, double bz, double tx0, double tz0,
                             double tx1, double tz1, double amplitude, double phase) {
        double length = Math.hypot(bx - ax, bz - az);
        double nx = length > 0 ? -(bz - az) / length : 0, nz = length > 0 ? (bx - ax) / length : 0;
        double[] x = new double[STEPS + 1], z = new double[STEPS + 1];
        for (int k = 0; k <= STEPS; k++) {
            double t = k / (double) STEPS, t2 = t * t, t3 = t2 * t;
            double h0 = 2 * t3 - 3 * t2 + 1, h1 = t3 - 2 * t2 + t, h2 = -2 * t3 + 3 * t2, h3 = t3 - t2;
            double envelope = Math.sin(Math.PI * t);
            double bend = amplitude * envelope * envelope * Math.sin(2 * Math.PI * t + phase);
            x[k] = h0 * ax + h1 * tx0 * length + h2 * bx + h3 * tx1 * length + nx * bend;
            z[k] = h0 * az + h1 * tz0 * length + h2 * bz + h3 * tz1 * length + nz * bend;
        }
        return new RiverCourse(x, z);
    }

    /** An abandoned horseshoe beside a cutoff reach; the missing arc leaves the pool disconnected. */
    static RiverCourse oxbow(double ax, double az, double bx, double bz, double radius, double side) {
        return oxbow(ax, az, bx, bz, radius, side, 0);
    }

    static RiverCourse oxbow(double ax, double az, double bx, double bz, double radius, double side, double phase) {
        double length = Math.hypot(bx - ax, bz - az);
        double ux = (bx - ax) / length, uz = (bz - az) / length;
        double nx = -uz * side, nz = ux * side;
        double cx = (ax + bx) / 2 + nx * radius * 1.8, cz = (az + bz) / 2 + nz * radius * 1.8;
        double[] x = new double[STEPS + 1], z = new double[STEPS + 1];
        for (int k = 0; k <= STEPS; k++) {
            double angle = -0.3 * Math.PI + 1.6 * Math.PI * k / STEPS;
            // The abandoned bend inherits a stretched, skewed meander, rather than tracing a compass circle.
            double along = radius * ((1.18 + 0.12 * Math.sin(phase)) * Math.cos(angle) + 0.14 * Math.sin(2 * angle + phase));
            double across = radius * (0.87 * Math.sin(angle) + 0.09 * Math.cos(3 * angle + phase));
            x[k] = cx + ux * along + nx * across;
            z[k] = cz + uz * along + nz * across;
        }
        return new RiverCourse(x, z);
    }

    record Hit(double distance, double t) {
    }

    double[] point(double t) {
        double at = Math.clamp(t, 0, 1) * (x.length - 1);
        int k = Math.min(x.length - 2, (int) Math.floor(at));
        return new double[]{TerrainNoise.lerp(at - k, x[k], x[k + 1]), TerrainNoise.lerp(at - k, z[k], z[k + 1])};
    }

    Hit nearest(double qx, double qz, double reach) {
        if (qx < minX - reach || qx > maxX + reach || qz < minZ - reach || qz > maxZ + reach) return null;
        double best = Double.POSITIVE_INFINITY, at = 0;
        for (int k = 0; k < x.length - 1; k++) {
            double dx = x[k + 1] - x[k], dz = z[k + 1] - z[k], square = dx * dx + dz * dz;
            double t = square > 0 ? Math.clamp(((qx - x[k]) * dx + (qz - z[k]) * dz) / square, 0, 1) : 0;
            double ex = x[k] + t * dx - qx, ez = z[k] + t * dz - qz, distance = ex * ex + ez * ez;
            if (distance < best) {
                best = distance;
                at = (k + t) / (x.length - 1);
            }
        }
        return new Hit(Math.sqrt(best), at);
    }
}
