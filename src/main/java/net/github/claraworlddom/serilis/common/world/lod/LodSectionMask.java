package net.github.claraworlddom.serilis.common.world.lod;

/** A 3D section mask packed into a 2D R8 texture: (x, z * layers + y). */
public final class LodSectionMask {
    public static final int SECTION = 1, WATER_SECTION = 2, NATIVE_COLUMN = 128;
    private LodSectionMask() {}
    public static int index(int x, int layer, int z, int side, int layers) { return (z * layers + layer) * side + x; }
    public static boolean covered(byte[] data, int x, int layer, int z, int side, int layers) {
        return x >= 0 && x < side && z >= 0 && z < side && layer >= 0 && layer < layers
                && (data[index(x, layer, z, side, layers)] & SECTION) != 0;
    }
    public static boolean columnReady(byte[] data, int x, int z, int side, int layers) {
        return layers > 0 && x >= 0 && x < side && z >= 0 && z < side
                && (data[index(x,0,z,side,layers)] & NATIVE_COLUMN) != 0;
    }
    public static boolean waterCovered(byte[] data, int x, int layer, int z, int side, int layers) {
        return x >= 0 && x < side && z >= 0 && z < side && layer >= 0 && layer < layers
                && (data[index(x,layer,z,side,layers)] & WATER_SECTION) != 0;
    }
    public static boolean columnCovered(byte[] data, int x, int z, int side, int layers) {
        for (int y = 0; y < layers; y++) if (!covered(data, x, y, z, side, layers)) return false;
        return layers > 0;
    }
}
