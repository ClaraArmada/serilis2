package net.github.claraworlddom.serilis.client.wind;

import net.github.claraworlddom.serilis.client.ClientWind;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.wind.WindExposure;
import net.minecraft.world.level.Level;

/**
 * The wind particles drift in this tick: the free wind around the player (from the server, see {@code ClientWind}) in
 * blocks per tick, sheltered per block by {@link WindExposure} (cached, so a particle's lookup is a table probe).
 */
public final class ParticleWind {
    /** Below this free wind (m/s) particles are left alone. */
    static final double CALM = 0.5;
    /** Relaxation per tick towards the wind for a weightless particle (smoke reaches the wind speed in ~1 s)... */
    static final double LIGHT_DRAG = 0.08;
    /** ...divided by 1 + this × gravity (block fragments, gravity 1, are hardly moved). */
    static final double GRAVITY_WEIGHT = 15;

    private static ParticleWind current;
    private static int stamps;

    private final double windX, windZ, x, z;
    private final int stamp;

    private ParticleWind(double windX, double windZ, int stamp) {
        this.windX = windX;
        this.windZ = windZ;
        this.x = windX / 20;
        this.z = windZ / 20;
        this.stamp = stamp;
    }

    /** This tick's wind, or null when calm or turned off. */
    public static ParticleWind current() {
        return current;
    }

    /** Called once per client tick. */
    public static void update() {
        double wx = ClientWind.windX(), wz = ClientWind.windZ();
        if (!SerilisClientConfig.windParticles() || wx * wx + wz * wz < CALM * CALM) {
            current = null;
            return;
        }
        ParticleWind old = current;
        if (old != null && old.windX == wx && old.windZ == wz) return;
        current = new ParticleWind(wx, wz, ++stamps);
    }

    /** Wind towards +x, blocks per tick (free, before shelter). */
    public double x() {
        return x;
    }

    public double z() {
        return z;
    }

    public double speed() {
        return Math.sqrt(windX * windX + windZ * windZ);
    }

    public double windX() {
        return windX;
    }

    public double windZ() {
        return windZ;
    }

    /** Changes whenever the wind does (particles then refresh their exposure). */
    public int stamp() {
        return stamp;
    }

    public float exposure(Level level, int bx, int by, int bz) {
        return WindExposure.exposure(level, bx, by, bz, windX, windZ);
    }

    /** Fraction of the gap to the wind closed per tick, by the particle's gravity (a stand-in for its fall speed). */
    public static double drag(float gravity) {
        return LIGHT_DRAG / (1 + GRAVITY_WEIGHT * Math.max(0, gravity));
    }
}
