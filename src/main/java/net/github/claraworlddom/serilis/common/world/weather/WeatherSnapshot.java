package net.github.claraworlddom.serilis.common.world.weather;

import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;

/**
 * What a client is told of the atmosphere round it (pure; see {@link PlanetWeather#snapshot}): a block of cells
 * (indices unwrapped, so they line up with the player's own coordinates across the seam) with, per cell, cloud cover,
 * rain at the ground (mm/h), thunderstorm strength, instability, cloud base and top, the snow line (block y) and the
 * wind (m/s). Also the whole planet at a glance for the debug map ({@link #encodeMap}).
 *
 * @param ix0      unwrapped index of the first column
 * @param stepTicks ticks between the atmosphere's steps (the client blends from the previous snapshot over this)
 * @param windScale blocks a tick that weather moves per m/s of wind
 */
public record WeatherSnapshot(int ix0, int iz0, int width, int height, double gridX0, double gridZ0, double cellX, double cellZ, int stepTicks,
                              double windScale, long step, float[] cover, float[] rain, float[] storm, float[] instability, float[] base, float[] top, float[] snowY,
                              float[] windX, float[] windZ) {
    static final int FORMAT = 1, CELL_BYTES = 14;
    /** Rain is sent on a square-root scale up to this (mm/h). */
    static final double MAX_RAIN = 60;

    public int cells() {
        return width * height;
    }

    /** Index into the arrays for an unwrapped cell, or -1 outside. */
    public int index(int ix, int iz) {
        int x = ix - ix0, z = iz - iz0;
        if (x < 0 || z < 0 || x >= width || z >= height) return -1;
        return z * width + x;
    }

    public byte[] encode() {
        ByteBuffer b = ByteBuffer.allocate(64 + cells() * CELL_BYTES);
        b.put((byte) FORMAT).putInt(ix0).putInt(iz0).putShort((short) width).putShort((short) height)
                .putDouble(gridX0).putDouble(gridZ0).putDouble(cellX).putDouble(cellZ).putInt(stepTicks).putDouble(windScale).putLong(step);
        for (int i = 0; i < cells(); i++) {
            b.put(unit(cover[i])).put(unit(Math.sqrt(Math.max(0, rain[i]) / MAX_RAIN))).put(unit(storm[i])).put(unit(instability[i]))
                    .putShort(clampShort(base[i])).putShort(clampShort(top[i])).putShort(clampShort(snowY[i]))
                    .put((byte) Math.clamp(Math.round(windX[i]), -127, 127)).put((byte) Math.clamp(Math.round(windZ[i]), -127, 127));
        }
        byte[] out = new byte[b.position()];
        b.flip().get(out);
        return out;
    }

    public static @Nullable WeatherSnapshot decode(byte[] data) {
        try {
            ByteBuffer b = ByteBuffer.wrap(data);
            if (b.get() != FORMAT) return null;
            int ix0 = b.getInt(), iz0 = b.getInt(), w = b.getShort(), h = b.getShort();
            double gx = b.getDouble(), gz = b.getDouble(), cx = b.getDouble(), cz = b.getDouble();
            int stepTicks = b.getInt();
            double windScale = b.getDouble();
            long step = b.getLong();
            int n = w * h;
            float[] cover = new float[n], rain = new float[n], storm = new float[n], inst = new float[n], base = new float[n], top = new float[n],
                    snow = new float[n], wx = new float[n], wz = new float[n];
            for (int i = 0; i < n; i++) {
                cover[i] = unit(b.get());
                double r = unit(b.get());
                rain[i] = (float) (r * r * MAX_RAIN);
                storm[i] = unit(b.get());
                inst[i] = unit(b.get());
                base[i] = b.getShort();
                top[i] = b.getShort();
                snow[i] = b.getShort();
                wx[i] = b.get();
                wz[i] = b.get();
            }
            return new WeatherSnapshot(ix0, iz0, w, h, gx, gz, cx, cz, stepTicks, windScale, step, cover, rain, storm, inst, base, top, snow, wx, wz);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static byte unit(double v) {
        return (byte) Math.round(Math.clamp(v, 0, 1) * 255);
    }

    private static float unit(byte v) {
        return (v & 0xFF) / 255f;
    }

    private static short clampShort(double v) {
        return (short) Math.clamp(Math.round(v), Short.MIN_VALUE, Short.MAX_VALUE);
    }

    // ---------------------------------------------------------------- the whole planet, for the debug map

    /** The planet for the debug map: per cell cover, rain (sqrt scale), pressure anomaly (hPa + 128) and storm, a byte each. */
    public record Map(int nx, int nz, double x0, double z0, double cellX, double cellZ, byte[] cover, byte[] rain, byte[] pressure, byte[] storm) {
        public double cover(int i) {
            return (cover[i] & 0xFF) / 255.0;
        }

        public double rain(int i) {
            double r = (rain[i] & 0xFF) / 255.0;
            return r * r * MAX_RAIN;
        }

        public double pressure(int i) {
            return (pressure[i] & 0xFF) - 128;
        }

        public double storm(int i) {
            return (storm[i] & 0xFF) / 255.0;
        }

        /** The cell at a block position (wrapping east-west), or -1 beyond the poles. */
        public int at(double x, double z) {
            int iz = (int) Math.floor((z - z0) / cellZ);
            if (iz < 0 || iz >= nz) return -1;
            int ix = Math.floorMod((int) Math.floor((x - x0) / cellX), nx);
            return iz * nx + ix;
        }
    }

    public static byte[] encodeMap(Atmosphere.Grid grid, Atmosphere.State s) {
        int n = grid.cells();
        ByteBuffer b = ByteBuffer.allocate(64 + 4 * n);
        b.put((byte) FORMAT).putShort((short) grid.nx()).putShort((short) grid.nz()).putDouble(grid.x0()).putDouble(grid.z0())
                .putDouble(grid.cellX()).putDouble(grid.cellZ());
        for (int i = 0; i < n; i++) b.put(unit(s.cover[i]));
        for (int i = 0; i < n; i++) b.put(unit(Math.sqrt(Math.max(0, s.rain[i]) / MAX_RAIN)));
        for (int i = 0; i < n; i++) b.put((byte) Math.clamp(Math.round(s.p[i]) + 128, 0, 255));
        for (int i = 0; i < n; i++) b.put(unit(s.storm[i]));
        byte[] out = new byte[b.position()];
        b.flip().get(out);
        return out;
    }

    public static @Nullable Map decodeMap(byte[] data) {
        try {
            ByteBuffer b = ByteBuffer.wrap(data);
            if (b.get() != FORMAT) return null;
            int nx = b.getShort(), nz = b.getShort();
            double x0 = b.getDouble(), z0 = b.getDouble(), cx = b.getDouble(), cz = b.getDouble();
            int n = nx * nz;
            byte[] cover = new byte[n], rain = new byte[n], pressure = new byte[n], storm = new byte[n];
            b.get(cover).get(rain).get(pressure).get(storm);
            return new Map(nx, nz, x0, z0, cx, cz, cover, rain, pressure, storm);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
