package net.github.claraworlddom.serilis.common.organisms;

import java.util.LinkedHashMap;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;

/**
 * Diagnostic circulation on a bounded, lazy ocean grid. Velocities are blocks per tick.
 * East is +x, south +z. The tide reverses every half period. The baroclinic term
 * reverses below the mixed layer and coastal vertical motion vanishes at both boundaries.
 */
public final class OceanCirculation {
    public record Site(double depth, double temperature, double salinity, double windX, double windZ, double latitude) {
        double density() { return 0.78 * (salinity - 35) - 0.2 * (temperature - 15); }
    }

    @FunctionalInterface public interface Surface { Site sample(int x, int z); }
    private static final int STEP = 64;
    private final Surface surface;
    private final LinkedHashMap<Long, Site> sites = new LinkedHashMap<>(512, 0.75f, true);

    public OceanCirculation(Surface surface) { this.surface = surface; }

    public static OceanCirculation climate(ClimateModel model) {
        var terrain = model.terrain();
        return new OceanCirculation((x,z) -> {
            x = terrain.shape().canonicalX(x);
            int[] column = terrain.lodColumnAt(x, z);
            var wind = model.wind(x,z);
            double temperature = model.temperature(x, z, terrain.seaLevel());
            // Surface freshwater balance. A freshwater outlet contributes to the density gradient.
            double salt = column[1] > terrain.seaLevel() ? 0 : 35 + 2 * (0.5 - model.smoothHumidity(x,z));
            return new Site(Math.max(0, column[1] - column[0]), temperature, salt,
                    wind.x(), wind.z(), terrain.shape().latitude(x,z));
        });
    }

    private Site site(int x, int z) {
        long key = ((long)x << 32) ^ (z & 0xffffffffL);
        Site value = sites.get(key);
        if (value == null) {
            value = surface.sample(x,z);
            if (sites.size() >= 8192) sites.pollFirstEntry();
            sites.put(key, value);
        }
        return value;
    }

    public void at(double x, double z, double depth, long time, float[] out, Currents.Column coast) {
        int x0 = Math.floorDiv((int)Math.floor(x), STEP) * STEP;
        int z0 = Math.floorDiv((int)Math.floor(z), STEP) * STEP;
        double a = (x - x0) / STEP, b = (z - z0) / STEP;
        out[0] = out[1] = out[2] = 0;
        for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++) {
            double weight = (i == 0 ? 1-a : a) * (j == 0 ? 1-b : b);
            if (weight == 0) continue;
            int u = x0 + i * STEP, v = z0 + j * STEP;
            Site c = site(u,v);
            if (c.depth <= 0) continue;
            Site e = site(u+STEP,v), w = site(u-STEP,v), n = site(u,v-STEP), s = site(u,v+STEP);
            double hemisphere = Math.tanh(c.latitude / 12);
            double driftX = (c.windX - 0.5 * hemisphere * c.windZ) * 0.003;
            double driftZ = (c.windZ + 0.5 * hemisphere * c.windX) * 0.003;
            double dx = (e.depth > 0 ? e.density() : c.density()) - (w.depth > 0 ? w.density() : c.density());
            double dz = (s.depth > 0 ? s.density() : c.density()) - (n.depth > 0 ? n.density() : c.density());
            double f = Math.clamp(depth / c.depth, 0, 1);
            double mixed = Math.exp(-Math.max(0, depth) / 24);
            double shear = 0.008 * (1 - 2*f);
            double gx = Currents.coast(e.depth) - Currents.coast(w.depth);
            double gz = Currents.coast(s.depth) - Currents.coast(n.depth);
            double shelter = 4 - Currents.coast(e.depth) - Currents.coast(w.depth)
                    - Currents.coast(s.depth) - Currents.coast(n.depth);
            double tide = Currents.TIDE_SPEED * Math.sin(time * 2 * Math.PI / Currents.TIDE_PERIOD)
                    * (1 + 0.65 * shelter) * Math.exp(-Math.max(0,depth) / 40);
            double vx = driftX * mixed + shear * (dx - hemisphere * dz) + tide * (1 + Math.abs(gz));
            double vz = driftZ * mixed + shear * (dz + hemisphere * dx) + tide * gx;
            // Redirect blocked transport along the coast. Offshore surface drift draws deep water up.
            double up = (driftX * gx + driftZ * gz) * 0.35;
            if (gx != 0 && vx * gx < 0) vx *= 1 - Math.abs(gx);
            if (gz != 0 && vz * gz < 0) vz *= 1 - Math.abs(gz);
            double scale = weight * Math.min(1, Currents.MAX_SPEED / Math.max(1e-8, Math.hypot(vx,vz)));
            out[0] += vx * scale;
            out[2] += vz * scale;
            out[1] += weight * Math.clamp(up, -0.012, 0.012) * 4*f*(1-f);
        }
        if (coast != null) {
            double h = coast.waterDepth(x,z);
            if (h <= 0) out[0] = out[1] = out[2] = 0;
            else {
                if (depth >= h || depth <= 0) out[1] = 0;
                if (coast.waterDepth(x + Math.signum(out[0]), z) <= 0) out[0] = 0;
                if (coast.waterDepth(x, z + Math.signum(out[2])) <= 0) out[2] = 0;
            }
        }
    }
}
