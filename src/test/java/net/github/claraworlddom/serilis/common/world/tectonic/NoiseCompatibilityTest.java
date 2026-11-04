package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class NoiseCompatibilityTest {
    @Test void optimizedCornerHashesRetainThePreviousNoiseBits() {
        var noise=new TerrainNoise(777);
        var random=new Random(41);long checksum=0;
        for(int i=0;i<10000;i++) {
            double x=(random.nextDouble()-.5)*40_000_000,y=(random.nextDouble()-.5)*100,z=(random.nextDouble()-.5)*40_000_000;
            checksum=(checksum^Double.doubleToLongBits(noise.noise(x,y,z,random.nextInt())))*0x100000001B3L;
        }
        // Captured from the original eight-independent-corner implementation before optimizing it.
        assertEquals(-9018639756829797316L,checksum);
    }
}
