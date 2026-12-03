package net.github.claraworlddom.serilis.mixin.client.wind;

import net.github.claraworlddom.serilis.client.wind.ParticleWind;
import net.github.claraworlddom.serilis.client.wind.WindDrifting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Every particle drifts with the wind: its horizontal velocity relaxes towards the local wind (free wind × the
 * exposure of its block), faster for light particles (smoke, ash, dust, snow: little gravity) than heavy ones (block
 * fragments, drips). The exposure is looked up when the particle enters a new block and every 16 ticks.
 */
@Mixin(Particle.class)
public abstract class ParticleWindMixin implements WindDrifting {
    @Shadow
    @Final
    protected ClientLevel level;
    @Shadow
    protected double x;
    @Shadow
    protected double y;
    @Shadow
    protected double z;
    @Shadow
    protected double xd;
    @Shadow
    protected double zd;
    @Shadow
    protected float gravity;
    @Shadow
    protected int age;

    @Unique
    private int serilis$bx, serilis$by, serilis$bz;
    @Unique
    private float serilis$exposure = Float.NaN;
    @Unique
    private int serilis$windStamp = -1;

    @Override
    public void serilis$drift(ParticleWind wind) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (Float.isNaN(serilis$exposure) || bx != serilis$bx || by != serilis$by || bz != serilis$bz
                || (age & 15) == 0 || serilis$windStamp != wind.stamp()) {
            serilis$bx = bx;
            serilis$by = by;
            serilis$bz = bz;
            serilis$windStamp = wind.stamp();
            serilis$exposure = wind.exposure(level, bx, by, bz);
        }
        float exposure = serilis$exposure;
        if (exposure <= 0) return;
        double k = ParticleWind.drag(gravity);
        xd += (wind.x() * exposure - xd) * k;
        zd += (wind.z() * exposure - zd) * k;
    }
}
