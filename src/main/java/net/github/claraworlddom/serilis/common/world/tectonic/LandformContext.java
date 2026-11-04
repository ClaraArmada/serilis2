package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.function.DoubleBinaryOperator;

/** Local terrain derivatives in map blocks, before surface caps. Positive curvature means a hollow. */
public record LandformContext(double dx, double dz, double dxx, double dxz, double dzz) {
    public double slope() {
        return Math.hypot(dx, dz);
    }

    /** Downhill aspect in radians: 0 is east, pi/2 is south; flat ground has no preferred aspect. */
    public double aspect() {
        return slope() == 0 ? 0 : Math.atan2(-dz, -dx);
    }

    public double curvature() {
        return dxx + dzz;
    }

    /** Curvature across the slope, so a downhill chute is a hollow even on a steep face. */
    public double crossSlopeCurvature() {
        double lengthSquared = dx * dx + dz * dz;
        return lengthSquared < 1e-8 ? curvature() / 2
                : (dz * dz * dxx - 2 * dx * dz * dxz + dx * dx * dzz) / lengthSquared;
    }

    /** Signed shelter in -1..1: positive in gullies, negative on ribs. Independent of vertical exaggeration. */
    public double valleyPosition(double verticalScale) {
        return Math.tanh(16 * crossSlopeCurvature() / Math.max(verticalScale, 1e-6));
    }

    static LandformContext sample(DoubleBinaryOperator height, double x, double z, double step) {
        double c = height.applyAsDouble(x, z);
        double w = height.applyAsDouble(x - step, z), e = height.applyAsDouble(x + step, z);
        double n = height.applyAsDouble(x, z - step), s = height.applyAsDouble(x, z + step);
        double nw = height.applyAsDouble(x - step, z - step), ne = height.applyAsDouble(x + step, z - step);
        double sw = height.applyAsDouble(x - step, z + step), se = height.applyAsDouble(x + step, z + step);
        double square = step * step;
        return new LandformContext((e - w) / (2 * step), (s - n) / (2 * step),
                (e - 2 * c + w) / square, (se - sw - ne + nw) / (4 * square), (s - 2 * c + n) / square);
    }

    static LandformContext lerp(double t, LandformContext a, LandformContext b) {
        return new LandformContext(TerrainNoise.lerp(t, a.dx, b.dx), TerrainNoise.lerp(t, a.dz, b.dz),
                TerrainNoise.lerp(t, a.dxx, b.dxx), TerrainNoise.lerp(t, a.dxz, b.dxz), TerrainNoise.lerp(t, a.dzz, b.dzz));
    }
}
