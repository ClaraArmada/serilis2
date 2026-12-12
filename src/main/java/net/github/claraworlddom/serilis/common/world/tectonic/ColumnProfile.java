package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

/**
 * Everything one column contains, and the single source of truth for it: rock (its {@link Strata}) up to
 * {@link #height}, water up to {@link #waterLevel}, then air — with optional <b>caps</b>, short runs of layers that
 * surface features (soil, sand, snow, ice...) put in place of the rock or water at the top of those runs, or just
 * above the ground (loose rocks), plus sealed caves in soluble rock below the caps. Block placement, heightmaps,
 * base-height queries and previews all read columns
 * through this class. Materials are packed ids (see {@link Material#with}).
 */
public final class ColumnProfile {
    private static final int MAX_CAPS = 6;
    /** Caps a column accepts: 4 before revision 7 (kept, so older worlds are unchanged), 6 from it. */
    private int capLimit = 4;

    private final int height;
    private final int waterLevel;
    private final boolean onMap;
    private final Strata strata;
    private final SolubleCaves caves;
    private final double x, z;
    private final KarstNetwork network;
    /** Bodies replacing the rock (magma, mush, aquifers, cenotes): packed {@link IntervalList} runs, or null. */
    private final int[] bodies;
    private final int bodiesBottom, bodiesTop;
    // caps: each has a top y and its layers from the top down; earlier caps win where they overlap
    private final int[] capTops = new int[MAX_CAPS];
    private final int[][] capLayers = new int[MAX_CAPS][];
    private int caps;
    /** A barren world's column: regolith instead of soil (no plants or animals have ever lived). */
    private boolean barren;
    /** A hydrothermal vent's source under this column (the bottom of its throat), or null. */
    private VentKind vent;
    private int ventSourceY, ventSize;

    public ColumnProfile(int height, int waterLevel, boolean onMap, Strata strata) {
        this(height, waterLevel, onMap, strata, null, 0, 0);
    }

    ColumnProfile(int height, int waterLevel, boolean onMap, Strata strata, SolubleCaves caves, double x, double z) {
        this(height, waterLevel, onMap, strata, caves, x, z, null);
    }

    ColumnProfile(int height, int waterLevel, boolean onMap, Strata strata, SolubleCaves caves, double x, double z, int[] bodies) {
        this.bodies = onMap ? bodies : null;
        this.bodiesBottom = this.bodies == null ? Integer.MAX_VALUE : IntervalList.bottom(this.bodies);
        this.bodiesTop = this.bodies == null ? Integer.MIN_VALUE : IntervalList.top(this.bodies);
        this.height = height;
        this.waterLevel = waterLevel;
        this.onMap = onMap;
        this.strata = strata;
        this.caves = caves;
        this.x = caves == null ? x : caves.canonicalX(x);
        this.z = z;
        this.network = !onMap || caves == null ? KarstNetwork.EMPTY : caves.network(x, z);
    }

    public int height() {
        return height;
    }

    /** Marks this column as a hydrothermal vent's throat, fed from just below {@code sourceY}. */
    void markVent(VentKind kind, int sourceY, int size) {
        this.vent = kind;
        this.ventSourceY = sourceY;
        this.ventSize = size;
    }

    /** The vent whose throat this column is, or null. */
    public VentKind vent() {
        return vent;
    }

    /** Where the vent's heat and water enter the throat: the block below its lowest throat block. */
    public int ventSourceY() {
        return ventSourceY;
    }

    public int ventSize() {
        return ventSize;
    }

    /** Water surface, or {@link TectonicTerrain#NO_WATER} if the column is dry. */
    public int waterLevel() {
        return waterLevel;
    }

    public boolean onMap() {
        return onMap;
    }

    public boolean hasWater() {
        return waterLevel > height;
    }

    public Strata strata() {
        return strata;
    }

    /** Rock index (see {@link net.github.claraworlddom.serilis.common.world.geology.RockType#byIndex}) at {@code y}. */
    public int rockAt(int y) {
        return strata.rockAt(y);
    }

    /** Conservative palette, including cave air/water and cap replacements, without carving or allocating blocks. */
    public boolean anyMaterial(int minY,int maxY,java.util.function.IntPredicate predicate) {
        if(predicate.test(Material.AIR.id()))return true;
        if(!onMap)return false;
        if(bodies!=null)for(int k=0;k<bodies.length;k+=3)if(bodies[k]<=maxY&&bodies[k+1]>=minY&&predicate.test(bodies[k+2]))return true;
        if(predicate.test(Material.WATER.id()))return true;
        if(minY<=height && strata.anyRock(minY,Math.min(maxY,height),r->predicate.test(Material.ROCK.with(r))))return true;
        for(int c=0;c<caps;c++) {
            int first=(int)Math.min(capLayers[c].length,Math.max(0,(long)capTops[c]-maxY));
            int last=(int)Math.max(-1,Math.min(capLayers[c].length-1L,(long)capTops[c]-minY));
            for(int k=first;k<=last;k++)if(predicate.test(capLayers[c][k]))return true;
        }
        return false;
    }

    void markBarren() {
        barren = true;
    }

    /** Revision 11+ barren worlds: how strongly loose sand sheets lie here (above 0 on flat ground), else NaN. */
    private double sandSheet = Double.NaN;

    void sandSheet(double sheet) {
        sandSheet = sheet;
    }

    public double sandSheet() {
        return sandSheet;
    }

    public boolean barren() {
        return barren;
    }

    /**
     * Ground decided by landform (revision 13+): wind-blown cover ({@link AeolianLandforms}), bare rock and boulder
     * aprons on rock forms ({@link LandStyle}), tidal mud on deltaic coasts. The surface rules read it.
     */
    public enum Cover { NONE, DUNES, SAND_SHEET, PAVEMENT, BARE_ROCK, YARDANGS, LOESS, BOULDERS, MUDFLAT }

    private Cover cover = Cover.NONE;

    void cover(Cover cover) {
        this.cover = cover;
    }

    public Cover cover() {
        return cover;
    }

    /** Lets this column take up to {@link #MAX_CAPS} caps (revision 7+). */
    void allowMoreCaps() {
        capLimit = MAX_CAPS;
    }

    /** Puts {@code layers} (packed ids, top first) in place of whatever the column holds from {@code top} downwards. */
    public void cap(int top, int... layers) {
        if (layers.length == 0 || caps >= capLimit) return;
        capTops[caps] = top;
        capLayers[caps] = layers;
        caps++;
    }

    /** Packed material id at {@code y}. */
    public int material(int y) {
        if (!onMap) return Material.AIR.id();
        if (y >= bodiesBottom && y <= bodiesTop) {
            int body = IntervalList.materialAt(bodies, y);
            if (body >= 0) return body;
        }
        if (y <= height && networkCarved(y)) return Material.AIR.id();
        if (y <= height && caves != null && caves.coastalCarved(x, y, z, height, strata.rockAt(y)))
            return y <= caves.seaLevel() - 1 ? Material.WATER.id() : Material.AIR.id();
        for (int c = 0; c < caps; c++) {
            int depth = capTops[c] - y;
            if (depth >= 0 && depth < capLayers[c].length) return capLayers[c][depth];
        }
        if (y <= height) {
            int rock = strata.rockAt(y);
            return caves != null && caves.carved(x, y, z, height, rock, strata) ? Material.AIR.id() : Material.ROCK.with(rock);
        }
        return y <= waterLevel ? Material.WATER.id() : Material.AIR.id();
    }

    /** Whether bodies (magma, mush, aquifers, cenotes) reach into {@code minY..maxY}. */
    boolean bodiesWithin(int minY, int maxY) {
        return bodies != null && bodiesBottom <= maxY && bodiesTop >= minY;
    }

    int bodiesTop() {
        return bodiesTop;
    }

    int bodiesBottom() {
        return bodiesBottom;
    }

    boolean mayHaveCaves(int minY, int maxY, int rock) {
        return caves != null && (caves.mayCarve(minY, maxY, height, rock) || caves.mayHaveCoastalCaves(minY, maxY, height, rock)
                || network.passages.length > 0 && net.github.claraworlddom.serilis.common.world.geology.RockType.byIndex(rock).soluble());
    }

    private boolean networkCarved(int y) {
        return network.passages.length > 0 && KarstNetwork.carbonate(
                net.github.claraworlddom.serilis.common.world.geology.RockType.byIndex(strata.rockAt(y))) && network.carved(x, y, z);
    }

    boolean surfaceOpening() { return onMap && networkCarved(height); }

    /** Highest non-air block, water and loose rocks included (what surface style heightmaps and maps see). */
    public int topNonAirY() {
        int top = Math.max(Math.max(height, waterLevel), bodiesTop);
        for (int c = 0; c < caps; c++) {
            for (int k = 0; k < capLayers[c].length; k++) {
                if (capLayers[c][k] != Material.AIR.id() && capTops[c] - k > top) top = capTops[c] - k;
            }
        }
        while (top >= height - 64 && material(top) == Material.AIR.id()) top--;
        return top;
    }

    /** Highest solid block (what ocean-floor style heightmaps see): rock, ice formed on water, a loose rock. */
    public int topSolidY() {
        int top = height;
        for (int c = 0; c < caps; c++) {
            for (int k = 0; k < capLayers[c].length; k++) {
                if (Material.kind(capLayers[c][k]).solid() && capTops[c] - k > top) top = capTops[c] - k;
            }
        }
        while (top >= height - 64 && !Material.kind(material(top)).solid()) top--;
        return top;
    }

    /**
     * The highest y below {@code y} that may hold something other than open water: the ground's top or a cap block.
     * Lets scans skip straight through deep water.
     */
    public int nextBelowWater(int y) {
        int next = height;
        if (bodiesTop < y && bodiesTop > next) next = bodiesTop;
        for (int c = 0; c < caps; c++) {
            for (int k = 0; k < capLayers[c].length; k++) {
                int capY = capTops[c] - k;
                if (capY < y && capY > next) next = capY;
            }
        }
        return Math.min(next, y - 1);
    }

    /** The material of the ground or water surface seen from above (ignoring loose rocks lying on it). */
    public int surfaceMaterial() {
        int top = Math.max(Math.max(height, waterLevel), bodiesTop);
        while (top >= height - 64 && material(top) == Material.AIR.id()) top--;
        return material(top);
    }

    /** Lowest and highest y covered by caps, or {Integer.MAX_VALUE, Integer.MIN_VALUE} if none. */
    int capBottom() {
        int bottom = Integer.MAX_VALUE;
        for (int c = 0; c < caps; c++) bottom = Math.min(bottom, capTops[c] - capLayers[c].length + 1);
        return bottom;
    }

    int capTop() {
        int top = Integer.MIN_VALUE;
        for (int c = 0; c < caps; c++) top = Math.max(top, capTops[c]);
        return top;
    }
}
