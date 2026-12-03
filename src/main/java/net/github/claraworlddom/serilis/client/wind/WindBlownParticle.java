package net.github.claraworlddom.serilis.client.wind;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ARGB;

/**
 * A grain of sand hopping along the ground (saltation: short ballistic hops, most of the flux within the lowest half
 * metre) or a puff of dust carried off in suspension.
 */
public final class WindBlownParticle extends SingleQuadParticle {
    private final boolean dust;
    private final float maxAlpha;

    WindBlownParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
                      TextureAtlasSprite sprite, int colour, boolean dust) {
        super(level, x, y, z, sprite);
        this.dust = dust;
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        this.rCol = ARGB.red(colour) / 255f;
        this.gCol = ARGB.green(colour) / 255f;
        this.bCol = ARGB.blue(colour) / 255f;
        this.friction = 0.98f;
        if (dust) {
            setSize(0.1f, 0.1f);
            quadSize = 0.2f + random.nextFloat() * 0.3f;
            lifetime = 60 + random.nextInt(80);
            gravity = (random.nextFloat() - 0.6f) * 0.01f; // eddies keep fine dust up: some settles, some rises
            maxAlpha = 0.25f + random.nextFloat() * 0.15f;
            alpha = 0;
            roll = oRoll = random.nextFloat() * (float) (Math.PI * 2);
        } else {
            setSize(0.02f, 0.02f);
            quadSize = 0.025f + random.nextFloat() * 0.025f;
            lifetime = 20 + random.nextInt(30);
            gravity = 0.6f;
            maxAlpha = 1;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (dust) {
            float t = (age + 1) / (float) lifetime;
            alpha = maxAlpha * Math.clamp(Math.min(t * 5, (1 - t) * 3), 0f, 1f);
            oRoll = roll;
            roll += 0.02f;
        } else if (onGround && age < lifetime - 4 && random.nextFloat() < 0.4f) {
            // lands and kicks off again (or knocks another grain up: reptation)
            yd = 0.06 + random.nextFloat() * 0.08;
        }
    }

    @Override
    protected Layer getLayer() {
        return dust ? Layer.TRANSLUCENT : Layer.OPAQUE;
    }
}
