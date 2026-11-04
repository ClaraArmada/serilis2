package net.github.claraworlddom.serilis.common.world.cubic;

/** A bounded rectangular cube window. Moving it visits only entering slabs, with no duplicates at their edges. */
public record SectionWindow(int x, int y, int z, int sizeX, int sizeY, int sizeZ) {
    @FunctionalInterface public interface Visitor { void visit(int x, int y, int z); }

    public SectionWindow {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) throw new IllegalArgumentException("empty section window");
    }

    public boolean contains(int sx, int sy, int sz) {
        return (long) sx - x >= 0 && (long) sx - x < sizeX && (long) sy - y >= 0 && (long) sy - y < sizeY
                && (long) sz - z >= 0 && (long) sz - z < sizeZ;
    }

    public void entering(SectionWindow old, Visitor visitor) {
        int x1 = x + sizeX, y1 = y + sizeY, z1 = z + sizeZ;
        if (old == null) { visit(x, x1, y, y1, z, z1, visitor); return; }
        int ix0 = Math.max(x, old.x), ix1 = Math.min(x1, old.x + old.sizeX);
        int iy0 = Math.max(y, old.y), iy1 = Math.min(y1, old.y + old.sizeY);
        int iz0 = Math.max(z, old.z), iz1 = Math.min(z1, old.z + old.sizeZ);
        if (ix0 >= ix1 || iy0 >= iy1 || iz0 >= iz1) { visit(x, x1, y, y1, z, z1, visitor); return; }
        visit(x, ix0, y, y1, z, z1, visitor);
        visit(ix1, x1, y, y1, z, z1, visitor);
        visit(ix0, ix1, y, iy0, z, z1, visitor);
        visit(ix0, ix1, iy1, y1, z, z1, visitor);
        visit(ix0, ix1, iy0, iy1, z, iz0, visitor);
        visit(ix0, ix1, iy0, iy1, iz1, z1, visitor);
    }

    private static void visit(int x0, int x1, int y0, int y1, int z0, int z1, Visitor visitor) {
        for (int sz = z0; sz < z1; sz++) for (int sy = y0; sy < y1; sy++) for (int sx = x0; sx < x1; sx++)
            visitor.visit(sx, sy, sz);
    }
}
