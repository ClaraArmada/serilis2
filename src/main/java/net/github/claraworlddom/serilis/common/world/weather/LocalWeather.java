package net.github.claraworlddom.serilis.common.world.weather;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared 256-block cells around players when a global cell is larger than the cloud view.
 * The coarse forecast drives an open boundary. Wind transports the humidity anomaly and
 * condensate, cold air lowers saturation, and showers deplete the local cloud reservoir.
 * Rebuild only the union of occupied windows. No per-player copies of overlapping cells.
 */
final class LocalWeather {
    static final int CELL = 256, RADIUS = 16;
    record Window(int x, int z) {}
    record Air(double moist, double cloud, double front, double rain, double storm) {}
    private Map<Long,Air> cells = Map.of();
    private long step = Long.MIN_VALUE;

    void reset() { cells = Map.of(); step = Long.MIN_VALUE; }

    /** Inject a compact weather command into the moving air, even between snapshot ticks. */
    void seed(long now, double x, double z, int radius, double rain, double storm) {
        Map<Long, Air> next = new HashMap<>(cells);
        int range = Math.min(RADIUS + 2, (int) Math.ceil((double) radius / CELL) + 1);
        for (int j = cell(z) - range; j <= cell(z) + range; j++) {
            for (int i = cell(x) - range; i <= cell(x) + range; i++) {
                double d = Math.hypot((i + 0.5) * CELL - x, (j + 0.5) * CELL - z);
                double strength = 1 - d / Math.max(CELL, radius);
                if (strength <= 0) continue;
                if (rain == 0) next.put(key(i,j), new Air(0.35, 0, 0, 0, 0));
                else next.put(key(i,j), new Air(0.8 + 0.5 * strength, Math.min(1, 1.8 * strength),
                        3 * storm * strength, rain * strength, storm * strength));
            }
        }
        cells = next;
        step = now;
    }

    static boolean needed(Atmosphere.Grid g) { return Math.max(g.cellX(),g.cellZ()) > 2048; }
    static int cell(double x) { return (int)Math.floor(x / CELL); }
    private static long key(int x, int z) { return (long)x << 32 ^ (z & 0xffffffffL); }

    private static double noise(int x, int z, long seed) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-52 - 1;
    }

    private static double patch(double x, double z, long seed) {
        int i = (int)Math.floor(x), j = (int)Math.floor(z);
        double a = x-i, b = z-j;
        return (1-b)*((1-a)*noise(i,j,seed)+a*noise(i+1,j,seed))
                + b*((1-a)*noise(i,j+1,seed)+a*noise(i+1,j+1,seed));
    }

    private static Air blend(Air a, Air b, double f) {
        return new Air(a.moist + (b.moist-a.moist)*f, a.cloud + (b.cloud-a.cloud)*f,
                a.front + (b.front-a.front)*f, a.rain + (b.rain-a.rain)*f, a.storm + (b.storm-a.storm)*f);
    }

    Air at(double x, double z) {
        if (cells.isEmpty()) return null;
        double u = x/CELL - 0.5, v = z/CELL - 0.5;
        int i = (int)Math.floor(u), j = (int)Math.floor(v);
        Air a = cells.get(key(i,j)), b = cells.get(key(i+1,j)), c = cells.get(key(i,j+1)), d = cells.get(key(i+1,j+1));
        if (a == null || b == null || c == null || d == null) return null;
        return blend(blend(a,b,u-i), blend(c,d,u-i), v-j);
    }

    void update(Atmosphere model, Atmosphere.State s, Iterable<Window> windows, long seed) {
        Atmosphere.Grid grid = model.grid;
        Map<Long, Air> next = new HashMap<>();
        boolean advance = step != s.step;
        for (Window w : windows) for (int j = w.z-RADIUS-2; j <= w.z+RADIUS+2; j++) {
            for (int i = w.x-RADIUS-2; i <= w.x+RADIUS+2; i++) {
                long k = key(i,j);
                if (next.containsKey(k)) continue;
                if (!advance && cells.containsKey(k)) { next.put(k,cells.get(k)); continue; }
                double x = (i+0.5)*CELL, z = (j+0.5)*CELL;
                double u = grid.sample(s.windX,x,z)*model.params().windScale();
                double v = grid.sample(s.windZ,x,z)*model.params().windScale();
                double cover = grid.sample(s.cover,x,z), rain = grid.sample(s.rain,x,z);
                double humidity = grid.sample(s.rh,x,z);
                double band = patch((x-u*s.ticks)/1152, (z-v*s.ticks)/1152, seed);
                double cells = patch((x-u*s.ticks)/420, (z-v*s.ticks)/420, seed+1);
                double front = 3*band + cells;
                double target = Math.clamp(cover + 0.42*band + 0.22*cells, 0, 1);
                Air upstream = step+1 == s.step ? at(x-u*Atmosphere.STEP_TICKS,z-v*Atmosphere.STEP_TICKS) : null;
                double vapour = humidity + 0.12*cells, cloud = target;
                if (upstream != null) {
                    front = 0.9*upstream.front + 0.1*front;
                    vapour = 0.85*upstream.moist + 0.15*vapour;
                    cloud = 0.85*upstream.cloud + 0.15*target;
                }
                double condensation = Math.clamp(vapour - (1 + 0.055*front), -cloud*0.05, 0.12);
                vapour -= condensation;
                cloud = Math.clamp(cloud + condensation, 0, 1);
                double shower = rain * Math.clamp(cloud / Math.max(0.1,cover),0,1.8)
                        + Math.max(0,cloud-0.72)*Math.max(0,vapour-0.65)*36;
                double thunder = grid.sample(s.storm,x,z) * Math.min(1, cloud*2);
                if (upstream != null) {
                    shower = Math.max(shower, upstream.rain * 0.86);
                    thunder = Math.max(thunder, upstream.storm * 0.86);
                }
                next.put(k,new Air(vapour, Math.max(0,cloud-shower*0.002), front, shower, thunder));
            }
        }
        cells = next;
        step = s.step;
    }

    WeatherSnapshot snapshot(Atmosphere a, Atmosphere.State s, int cx, int cz, double offset) {
        int side = 2*RADIUS+1, n = side*side;
        WeatherSnapshot snap = new WeatherSnapshot(cx-RADIUS,cz-RADIUS,side,side,0,0,CELL,CELL,
                Atmosphere.STEP_TICKS,a.params().windScale(),s.step,new float[n],new float[n],new float[n],
                new float[n],new float[n],new float[n],new float[n],new float[n],new float[n]);
        var g = a.grid;
        for (int j = 0; j < side; j++) for (int i = 0; i < side; i++) {
            int k = j*side+i, ix = snap.ix0()+i, iz = snap.iz0()+j;
            double x = (ix+0.5)*CELL, z = (iz+0.5)*CELL;
            Air air = cells.get(key(ix,iz));
            snap.cover()[k] = (float) air.cloud;
            snap.rain()[k] = (float) air.rain;
            snap.storm()[k] = (float) air.storm;
            snap.instability()[k] = (float) g.sample(s.instability,x,z);
            snap.base()[k] = (float) (g.sample(s.base,x,z)+air.front*8);
            snap.top()[k] = (float) Math.max(snap.base()[k]+40+air.cloud*100,g.sample(s.top,x,z));
            snap.snowY()[k] = (float) (g.sample(s.snowY,x,z)+offset+air.front*12);
            snap.windX()[k] = (float) g.sample(s.windX,x,z);
            snap.windZ()[k] = (float) g.sample(s.windZ,x,z);
        }
        return snap;
    }
}
