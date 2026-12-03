package net.github.claraworlddom.serilis.common.organisms;

import java.util.ArrayList;
import java.util.List;

/**
 * A body genome grown into parts: flat arrays, parents before children (part 0 is the core, with no joint). Every
 * other part hangs from its parent by a hinge joint with one muscle. Lengths are in units of the organism's size
 * (scaled so the parts' volumes add up to one: an organism of size s has the volume of an s-sided cube, whatever its
 * shape, so energy and growth work as for one-part organisms).
 * <p>
 * Expansion follows Sims: from node 0, each connection of a node adds a child part for its target node unless that
 * node already occurs as often as its recursion limit along the path from the core (a node connected to itself repeats
 * that many times). A mirrored connection adds the child and its mirror image across the parent's x-y plane (the whole
 * subtree mirrored); a radial one adds n copies round the parent's y axis. Expansion stops at the part cap.
 */
public final class Phenotype {
    final int n;
    final int[] parent, depth;
    /** The body node each part grew from. */
    final int[] partNode;
    /** Half extents (n×3); attachment point on the parent, in its frame (n×3); the child's own anchor (n×3). */
    final float[] half, attach, anchor;
    /** The child's rotation in its parent's frame with the joint at 0 (n×9, row-major); hinge axis in the child (n×3). */
    final float[] base, axis;
    /** Muscle genes per joint (part). */
    final float[] relaxed, contracted, stiffness, strength, ramp, relax, gain, threshold, coupling;
    final int[] drive, driveNode;
    /** Volume share (sums to 1) and face areas per local axis (n×3: the face across x, y, z). */
    final float[] volume, area;
    /** Colour offsets per part. */
    final float[] hue, clear;
    /** Fat genes per part: capacity (share of the part's volume), storing and releasing rates (share of capacity per tick). */
    final float[] fatCap, fatIn, fatOut;
    /** Development per part: the network node setting its size (-1: none, full size always) and its size with that node off. */
    final int[] sizeNode;
    final float[] sizeMin;
    /** For each joint, the joints sharing a part with it (signals spread cell to cell through shared tissue). */
    final int[][] neighbours;
    /**
     * Tissue per part: water content (0..0.95: jelly, mesoglea), mineral skeleton (0..1; {@link #mineralShare} of the
     * part's volume is mineral at 1), whether the skeleton is outside (a tube or shell) or inside (rods, spicules), and
     * whether it is a free element (support, but no articulation with its neighbours' skeletons: a floating bone).
     */
    final float[] water, mineral;
    final boolean[] external, freeBone;
    /** Repeated units per part (at full growth), the share of them added as the organism grows, glide offset (drawing). */
    final int[] units;
    final float[] unitGrowth, unitGlide;
    /** Hydrostatic muscle per part (+ circular, - longitudinal, 0 none) and how far it stretches (ratio - 1). */
    final float[] hydro, hydroRange;
    /**
     * Derived per part: mass per volume (water 1: mineral is heavier), excess density over water (what sinks it: tissue,
     * less when watery; mineral much more), bending stiffness of its joint to the parent (support), armour.
     */
    final float[] density, excess, rigidity, armour;
    /**
     * Derived per joint: how far skeletal elements meet across it (0: soft or free bones; up to 1: both sides mineralised
     * and articulated: joint limits, stiffer joint, lever action).
     */
    final float[] articulation;
    /** Living (non-water) share of the body's volume at full growth, and the mineral's share (for costs). */
    float living = 1, mineralVolume;
    /** Energy capacity and upkeep per volume against ordinary tissue's (see {@link Population#tissue}). */
    float tissue = 1;
    /**
     * How much ciliated surface the body has against a cube of its volume (square root: thrust grows with it, and so
     * does drag), against a founder's ciliated share: flat and branched bodies more, a skin given over to other covers
     * (shell, spines, mucus...) less.
     */
    float ciliated = 1;
    // ---- skin and skeletons (3 December 2026, format -12; see Integument)
    /** Per part, per surface (outer, sole), the covers' fractions (n × 12, {@link Integument} order; each six sum to 1). */
    final float[] cover;
    /**
     * Per part: how freely gas and dissolved matter pass its surface against a founder's (1); shell on its outer surface
     * (0..1, after the legacy outer-skeleton flag); spines on its outer surface; skeletal support at its joints (0..1:
     * cartilage, bone or shell articulating; joint limits and levers); its joint's strength per unit of section
     * (soft tissue, the skeletons meeting there, the ligament gene); the ligament gene; its endoskeleton's kind.
     */
    final float[] permeable, shell, spines, support, jointSigma, ligament;
    final int[] skeleton;
    /**
     * Whole-body numbers at full growth: dissolved-matter uptake of the skin, the sole's uptake (digestion pressed
     * against the floor), mucus on the sole and overall (against founders': 1), shell and spines as shares of the
     * surface, symbionts as a share of the upper surface, the covers' and ligaments' upkeep (× basal), mass per volume
     * (water 1: shell and bone are heavy), what the covers and weight leave of cilia's swimming, the labile mineral
     * store (volume share; spongy bone most), marrow (volume share) and the skeletal mineral (volume share).
     */
    float absorptive = 1, soleUptake = 1, soleMucus = 1, mucus = 1, shellShare, spineShare, symbiont, skinUpkeep, heaviness = 1, coverSpeed = 1,
            calciumStore, marrow, skeletal;
    /** Cilia's share of the surface against a founder's (what they pump and push with). */
    float ciliaCover = 1;
    /** Carbonate in shell and spines (volume share at full growth; what acid water dissolves: 3 December 2026). */
    float carbonateVolume;
    /** Soft tissue's joint strength and a full skeleton's (per unit of width × thickness², as for a beam's fracture moment). */
    static final float JOINT_SOFT = 0.04f, JOINT_BONE = 0.5f;
    /** A marrow cavity's extra energy store (fat in yellow marrow), as a share of capacity per unit of marrow volume share. */
    static final float MARROW_STORE = 2;

    /** Average swimming from muscles alone, as the simplified model uses it (see {@link BodyPhysics#calibrate}). */
    volatile float[] calibration;
    /** The plan's crawl over a flat floor (see {@link BodyPhysics#calibrateCrawl}), measured once. */
    volatile float[] crawlCalibration;

    private Phenotype(int n) {
        this.n = n;
        parent = new int[n];
        depth = new int[n];
        partNode = new int[n];
        half = new float[n * 3];
        attach = new float[n * 3];
        anchor = new float[n * 3];
        base = new float[n * 9];
        axis = new float[n * 3];
        relaxed = new float[n];
        contracted = new float[n];
        stiffness = new float[n];
        strength = new float[n];
        ramp = new float[n];
        relax = new float[n];
        gain = new float[n];
        threshold = new float[n];
        coupling = new float[n];
        drive = new int[n];
        driveNode = new int[n];
        volume = new float[n];
        area = new float[n * 3];
        hue = new float[n];
        clear = new float[n];
        fatCap = new float[n];
        sizeNode = new int[n];
        sizeMin = new float[n];
        fatIn = new float[n];
        fatOut = new float[n];
        neighbours = new int[n][];
        water = new float[n];
        mineral = new float[n];
        external = new boolean[n];
        freeBone = new boolean[n];
        units = new int[n];
        unitGrowth = new float[n];
        unitGlide = new float[n];
        hydro = new float[n];
        hydroRange = new float[n];
        density = new float[n];
        excess = new float[n];
        rigidity = new float[n];
        armour = new float[n];
        articulation = new float[n];
        cover = new float[n * Integument.COVERS * 2];
        permeable = new float[n];
        shell = new float[n];
        spines = new float[n];
        support = new float[n];
        jointSigma = new float[n];
        ligament = new float[n];
        skeleton = new int[n];
    }


    public int parts() {
        return n;
    }

    /** Whether this is more than one part (one-part organisms keep the simple model). */
    public boolean jointed() {
        return n > 1;
    }

    public float hue(int p) {
        return hue[p];
    }

    public float clear(int p) {
        return clear[p];
    }

    /** The first part grown from a body node (the core if none). */
    public int partOf(int node) {
        for (int p = 0; p < n; p++) if (partNode[p] == node) return p;
        return 0;
    }

    public float volume(int p) {
        return volume[p];
    }

    public float fatCapacity(int p) {
        return fatCap[p];
    }

    public float half(int p, int axis) {
        return half[p * 3 + axis];
    }

    /** A part's repeated units at full growth (1: a plain part). */
    public int units(int p) {
        return units[p];
    }

    /** A part's glide offset between its left and right rows of units (0: whole units), for drawing. */
    public float unitGlide(int p) {
        return unitGlide[p];
    }

    /** A part's mineral skeleton (0..1) and whether it is outside (a tube, a shell) rather than inside. */
    public float mineral(int p) {
        return mineral[p];
    }

    public boolean externalSkeleton(int p) {
        return external[p];
    }

    /** A part's water content (0..0.95). */
    public float water(int p) {
        return water[p];
    }

    /** A part's surface area at full growth (share of the organism's size squared). */
    public float surface(int p) {
        return 2 * (area[p * 3] + area[p * 3 + 1] + area[p * 3 + 2]);
    }

    /**
     * Armour of a part against contact and predators, 0..1: a shell protects fully (by its thickness), an inner skeleton
     * a little. Bites get through only what of it their teeth and jaw penetrate (format -12).
     */
    public float armour(int p) {
        return armour[p];
    }

    /** Living (non-water) share of the body's volume at full growth: what upkeep and energy capacity scale with. */
    public float living() {
        return living;
    }

    /** Ciliated surface against a cube's of the same volume (square root; see {@link #ciliated}). */
    public float ciliated() {
        return ciliated;
    }

    /** Mineral's share of the body's volume at full growth (what a skeleton costs to grow and keep). */
    public float mineralVolume() {
        return mineralVolume;
    }

    // ---------------------------------------------------------------- expansion

    /** One part as expansion records it, before the arrays are built. */
    private record Part(int parent, int node, int connection, float scale, boolean mirrored, float angle, boolean glide) {
    }

    /** Largest half extent of a part (in units of the organism's size): very long chains of units are capped. */
    static final float MAX_HALF = 3;
    /** Share of a part's volume that is mineral at full mineralisation, and how much denser than water mineral is (calcite). */
    static final float MINERAL_SHARE = 0.2f, MINERAL_EXCESS = 1.7f;
    /**
     * Bending stiffness of soft tissue and of a skeleton at full mineralisation (per unit of a joint's beam stiffness,
     * width × thickness³ / length): a soft stalk a block long and a tenth thick bends right over in a current of 0.03
     * blocks a tick; mineralised, it stands.
     */
    static final float E_SOFT = 0.015f, E_BONE = 3f;

    static Phenotype expand(Body body, int maxParts) {
        maxParts = Math.clamp(maxParts, 1, 64);
        List<Part> parts = new ArrayList<>();
        parts.add(new Part(-1, 0, -1, 1, false, 0, false));
        int[] counts = new int[body.nodeCount()];
        counts[0] = 1;
        grow(body, 0, 0, 1, false, counts, parts, maxParts);
        Phenotype ph = new Phenotype(parts.size());
        for (int p = 0; p < ph.n; p++) {
            Part part = parts.get(p);
            int node = part.node();
            ph.parent[p] = part.parent();
            ph.partNode[p] = node;
            ph.depth[p] = p == 0 ? 0 : ph.depth[part.parent()] + 1;
            ph.half[p * 3] = body.node(node, Body.HX) * part.scale();
            ph.half[p * 3 + 1] = body.node(node, Body.HY) * part.scale();
            ph.half[p * 3 + 2] = body.node(node, Body.HZ) * part.scale();
            ph.hue[p] = body.node(node, Body.HUE);
            ph.clear[p] = body.node(node, Body.CLEAR);
            ph.fatCap[p] = body.node(node, Body.FAT_CAP);
            ph.fatIn[p] = body.node(node, Body.FAT_IN);
            ph.fatOut[p] = body.node(node, Body.FAT_OUT);
            ph.sizeNode[p] = (int) body.node(node, Body.SIZE_NODE);
            ph.sizeMin[p] = body.node(node, Body.SIZE_MIN);
            ph.water[p] = body.node(node, Body.WATER);
            ph.mineral[p] = body.node(node, Body.MINERAL);
            ph.external[p] = body.node(node, Body.EXTERNAL) >= 0.5f;
            ph.freeBone[p] = body.node(node, Body.FREE_BONE) >= 0.5f;
            ph.units[p] = Math.max(1, Math.round(body.node(node, Body.UNITS)));
            ph.unitGrowth[p] = body.node(node, Body.UNIT_GROWTH);
            ph.unitGlide[p] = body.node(node, Body.UNIT_GLIDE);
            ph.hydro[p] = body.node(node, Body.HYDRO);
            ph.hydroRange[p] = body.node(node, Body.HYDRO_RANGE);
            // repeated units lie along the part's own x (away from its parent): they set its length
            ph.half[p * 3] *= ph.units[p];
            if (p == 0) {
                identity(ph.base, 0);
                continue;
            }
            int c = part.connection(), par = part.parent();
            // the attachment point on the parent's face
            int face = (int) body.connection(c, Body.FACE), normal = face / 2;
            float sign = face % 2 == 0 ? 1 : -1;
            int b = (normal + 1) % 3, d = (normal + 2) % 3;
            float[] a = new float[3];
            a[normal] = sign * ph.half[par * 3 + normal];
            a[b] = body.connection(c, Body.U) * ph.half[par * 3 + b];
            a[d] = body.connection(c, Body.V) * ph.half[par * 3 + d];
            // the child points out of the face, then turns by its own angles
            float[] r = new float[9], f = faceRotation(face), e = euler(body.connection(c, Body.YAW), body.connection(c, Body.PITCH), body.connection(c, Body.ROLL));
            mul(f, 0, e, 0, r, 0);
            float[] ax = new float[3];
            ax[switch ((int) body.connection(c, Body.AXIS)) {
                case 0 -> 1;
                case 1 -> 2;
                default -> 0;
            }] = 1;
            // radial copies: turned round the parent's y axis, kept on its surface
            if (part.angle() != 0) {
                float[] turn = rotation(new float[]{0, 1, 0}, part.angle()), turned = new float[9];
                mul(turn, 0, r, 0, turned, 0);
                r = turned;
                float x = turn[0] * a[0] + turn[2] * a[2], z = turn[6] * a[0] + turn[8] * a[2];
                float hx = ph.half[par * 3], hz = ph.half[par * 3 + 2];
                float m = Math.max(Math.abs(x) / hx, Math.abs(z) / hz);
                if (normal != 1 || m > 1) {
                    x /= m;
                    z /= m;
                }
                a[0] = x;
                a[2] = z;
            }
            // glide symmetry: the mirrored copy also shifted along the parent's x (alternating left and right)
            if (part.glide()) {
                float hx = ph.half[par * 3];
                a[0] = Math.clamp(a[0] + body.connection(c, Body.GLIDE) * hx, -hx, hx);
            }
            // mirror images: the whole subtree reflected across the parent's x-y plane
            if (part.mirrored()) {
                a[2] = -a[2];
                for (int k : new int[]{2, 5, 6, 7}) r[k] = -r[k];
                ax[0] = -ax[0];
                ax[1] = -ax[1];
            }
            System.arraycopy(a, 0, ph.attach, p * 3, 3);
            System.arraycopy(r, 0, ph.base, p * 9, 9);
            System.arraycopy(ax, 0, ph.axis, p * 3, 3);
            ph.anchor[p * 3] = -ph.half[p * 3];
            ph.relaxed[p] = body.connection(c, Body.RELAXED);
            ph.contracted[p] = body.connection(c, Body.CONTRACTED);
            ph.stiffness[p] = body.connection(c, Body.STIFF);
            ph.strength[p] = body.connection(c, Body.STRENGTH);
            ph.ramp[p] = body.connection(c, Body.RAMP);
            ph.relax[p] = body.connection(c, Body.RELAX);
            ph.drive[p] = (int) body.connection(c, Body.DRIVE);
            ph.driveNode[p] = (int) body.connection(c, Body.DRIVE_NODE);
            ph.gain[p] = body.connection(c, Body.GAIN);
            ph.threshold[p] = body.connection(c, Body.THRESHOLD);
            ph.coupling[p] = body.connection(c, Body.COUPLING);
            ph.ligament[p] = body.connection(c, Body.LIGAMENT);
        }
        // scale to unit volume
        float total = 0;
        for (int p = 0; p < ph.n; p++) total += 8 * ph.half[p * 3] * ph.half[p * 3 + 1] * ph.half[p * 3 + 2];
        float k = (float) Math.cbrt(1 / total);
        for (int i = 0; i < ph.n * 3; i++) {
            ph.half[i] *= k;
            ph.attach[i] *= k;
            ph.anchor[i] *= k;
        }
        // (a part longer than the cap is cut short, and its children and anchor move in with its end)
        for (int p = 0; p < ph.n; p++) {
            for (int a = 0; a < 3; a++) {
                float h = ph.half[p * 3 + a];
                if (h <= MAX_HALF) continue;
                ph.half[p * 3 + a] = MAX_HALF;
                if (a == 0) ph.anchor[p * 3] = -MAX_HALF;
                for (int q = p + 1; q < ph.n; q++) {
                    if (ph.parent[q] == p) ph.attach[q * 3 + a] *= MAX_HALF / h;
                }
            }
        }
        for (int p = 0; p < ph.n; p++) {
            float hx = ph.half[p * 3], hy = ph.half[p * 3 + 1], hz = ph.half[p * 3 + 2];
            ph.volume[p] = 8 * hx * hy * hz;
            ph.area[p * 3] = 4 * hy * hz;
            ph.area[p * 3 + 1] = 4 * hx * hz;
            ph.area[p * 3 + 2] = 4 * hx * hy;
        }
        // joints sharing tissue: the parent's joint, siblings, children
        for (int j = 1; j < ph.n; j++) {
            List<Integer> nb = new ArrayList<>();
            if (ph.parent[j] > 0) nb.add(ph.parent[j]);
            for (int q = 1; q < ph.n; q++) if (q != j && (ph.parent[q] == ph.parent[j] || ph.parent[q] == j)) nb.add(q);
            ph.neighbours[j] = nb.stream().mapToInt(Integer::intValue).toArray();
        }
        // the core's muscles (hydrostatic) hear its children's
        List<Integer> core = new ArrayList<>();
        for (int q = 1; q < ph.n; q++) if (ph.parent[q] == 0) core.add(q);
        ph.neighbours[0] = core.stream().mapToInt(Integer::intValue).toArray();
        // tissue, skin and skeletons: mass, sinking, support, armour, joints, what passes the skin, cilia (format -12)
        skin(body, ph);
        return ph;
    }

    /**
     * Tissue, skin and skeleton per part and for the whole body: covers' fractions, mass, sinking, stiffness, support
     * and joint strength, armour, what passes the skin, cilia, upkeep and the mineral it costs (see {@link Integument}).
     */
    private static void skin(Body body, Phenotype ph) {
        int C = Integument.COVERS;
        float living = 0, mineral = 0, store = 0, marrow = 0, skeletal = 0, mass = 0, totalVolume = 0, carbonate = 0;
        float area = 0, permeableArea = 0, soleArea = 0, soleUptake = 0, soleMucus = 0, mucusArea = 0, shellArea = 0, spineArea = 0,
                upperArea = 0, symbiontArea = 0, upkeep = 0, ciliaArea = 0;
        float[] strengthOf = new float[ph.n];
        for (int p = 0; p < ph.n; p++) {
            int node = ph.partNode[p], o = p * C * 2;
            Integument.fractions(body, node, Body.SKIN, ph.cover, o);
            Integument.fractions(body, node, Body.SOLE_SKIN, ph.cover, o + C);
            float m = ph.mineral[p], w = ph.water[p];
            // (an outer skeleton flag still set is read as the shell it now is)
            if (ph.external[p] && m > 0) {
                for (int s = 0; s < 2; s++) {
                    for (int k = 0; k < C; k++) ph.cover[o + s * C + k] *= 1 - Math.min(1, m);
                    ph.cover[o + s * C + Integument.SHELL] += Math.min(1, m);
                }
                m = 0;
            }
            int kind = ph.skeleton[p] = Math.clamp(Math.round(body.node(node, Body.SKELETON)), 0, Integument.KINDS - 1);
            float thick = body.node(node, Body.SHELL_THICK), thickness = Math.clamp(thick / Integument.SHELL_REF, 0.3f, 3f);
            float volume = ph.volume[p], sole = ph.area[p * 3 + 1], outer = Math.max(0, ph.surface(p) - sole);
            float shellO = ph.cover[o + Integument.SHELL], shellS = ph.cover[o + C + Integument.SHELL];
            ph.shell[p] = shellO;
            ph.spines[p] = ph.cover[o + Integument.SPINES];
            // hard parts' volume: shell over its area at its thickness (at most most of the part), spines sparser,
            // the inner skeleton a fifth of the part at full mineral
            float shellVolume = Math.min(0.6f * volume, (shellO * outer + shellS * sole) * thick);
            float spineVolume = (ph.cover[o + Integument.SPINES] * outer + ph.cover[o + C + Integument.SPINES] * sole) * thick * Integument.SPINE_MINERAL;
            float boneVolume = MINERAL_SHARE * m * volume;
            float hard = (Integument.EXCESS[kind] * boneVolume + shellVolume + spineVolume) / Math.max(1e-9f, volume);
            ph.density[p] = 1 + MINERAL_EXCESS * hard;
            ph.excess[p] = Population.TISSUE_EXCESS * (1 - w) * (1 - Math.min(0.9f, hard)) + MINERAL_EXCESS * hard;
            float shellSupport = shellO * Math.min(1.5f, thickness);
            ph.rigidity[p] = E_SOFT * (1 - 0.5f * w) + E_BONE * (m * Integument.STIFFNESS[kind] + 0.7f * shellSupport);
            ph.armour[p] = Math.min(1, shellSupport + 0.3f * m * Integument.STIFFNESS[kind]);
            ph.support[p] = Math.min(1, Math.max(Integument.articulates(kind) ? m : 0, shellSupport));
            strengthOf[p] = Math.min(1.5f, Math.max(m * Integument.STRENGTH[kind], 0.8f * shellSupport));
            living += volume * (1 - w);
            mineral += Integument.COST[kind] * boneVolume + shellVolume + spineVolume;
            carbonate += shellVolume + spineVolume;
            skeletal += boneVolume;
            store += Integument.STORE[kind] * boneVolume + 0.1f * shellVolume;
            if (kind == Integument.MARROW) marrow += boneVolume;
            mass += volume * ph.density[p];
            totalVolume += volume;
            // what passes each surface, and the covers' shares by area
            float permO = 0, permS = 0;
            for (int k = 0; k < C; k++) {
                permO += ph.cover[o + k] * Integument.PERMEABILITY[k];
                permS += ph.cover[o + C + k] * Integument.PERMEABILITY[k];
                upkeep += (ph.cover[o + k] * outer + ph.cover[o + C + k] * sole) * Integument.COVER_UPKEEP[k];
            }
            float surface = outer + sole;
            ph.permeable[p] = (permO * outer + permS * sole) / Math.max(1e-9f, surface) / Integument.PERMEABLE_REF;
            area += surface;
            permeableArea += ph.permeable[p] * surface;
            soleArea += sole;
            soleUptake += sole * (ph.cover[o + C + Integument.BARE] + ph.cover[o + C + Integument.MUCUS] + 0.5f * ph.cover[o + C + Integument.CILIA]);
            soleMucus += sole * ph.cover[o + C + Integument.MUCUS];
            mucusArea += ph.cover[o + Integument.MUCUS] * outer + ph.cover[o + C + Integument.MUCUS] * sole;
            shellArea += shellO * outer + shellS * sole;
            spineArea += ph.cover[o + Integument.SPINES] * outer + ph.cover[o + C + Integument.SPINES] * sole;
            ciliaArea += ph.cover[o + Integument.CILIA] * outer + ph.cover[o + C + Integument.CILIA] * sole;
            upperArea += sole;
            symbiontArea += ph.cover[o + Integument.SYMBIONTS] * sole; // (the top face: the same area as the sole)
        }
        for (int p = 1; p < ph.n; p++) {
            int par = ph.parent[p];
            boolean joined = !ph.freeBone[p] && !ph.freeBone[par];
            ph.articulation[p] = joined ? Math.min(ph.support[p], ph.support[par]) : 0;
            // a joint is as strong as the weaker side's skeleton (soft tissue at least), and its ligaments
            // (a free bone isn't joined to its neighbour's: the joint is soft tissue round the base of its own)
            float bone = joined ? Math.min(strengthOf[p], strengthOf[par]) : 0.5f * strengthOf[p];
            ph.jointSigma[p] = (JOINT_SOFT + JOINT_BONE * bone) * (0.5f + ph.ligament[p]);
            upkeep += 0.01f * (ph.ligament[p] - Body.LIGAMENT_DEFAULT);
        }
        ph.living = living;
        ph.mineralVolume = mineral;
        ph.carbonateVolume = carbonate;
        ph.calciumStore = store;
        ph.marrow = marrow;
        ph.skeletal = skeletal;
        ph.tissue = 0.25f + 0.75f * Math.min(1, living) + MARROW_STORE * marrow;
        float cube = 6 * (float) Math.pow(Math.max(1e-6, totalVolume), 2 / 3.0);
        ph.ciliaCover = ciliaArea / Math.max(1e-9f, area) / Integument.CILIA_REF;
        // ciliated surface against a cube's of the same volume (square root), against a founder's share of it
        ph.ciliated = (float) Math.sqrt(ciliaArea / Integument.CILIA_REF / cube);
        ph.absorptive = permeableArea / Math.max(1e-9f, area);
        ph.soleUptake = soleUptake / Math.max(1e-9f, soleArea) / Integument.SOLE_UPTAKE_REF;
        ph.soleMucus = soleMucus / Math.max(1e-9f, soleArea) / Integument.SOLE_MUCUS_REF;
        ph.mucus = mucusArea / Math.max(1e-9f, area) / Integument.MUCUS_REF;
        ph.shellShare = shellArea / Math.max(1e-9f, area);
        ph.spineShare = spineArea / Math.max(1e-9f, area);
        ph.symbiont = symbiontArea / Math.max(1e-9f, upperArea);
        // (beyond what founders' skin costs, which their basal metabolism already pays)
        ph.skinUpkeep = upkeep / Math.max(1e-9f, area) - Integument.UPKEEP_REF;
        ph.heaviness = mass / Math.max(1e-9f, totalVolume);
        // spines drag; weight has to be carried (cilia hold a heavy body up as well as pushing it)
        ph.coverSpeed = 1 / ((1 + 0.6f * ph.spineShare) * (float) Math.sqrt(ph.heaviness));
    }

    // ---- skin and skeletons: accessors (3 December 2026)

    /** A part's cover fraction on a surface ({@link Integument#OUTER} or {@link Integument#SOLE}). */
    public float cover(int p, int surface, int kind) {
        return cover[(p * 2 + surface) * Integument.COVERS + kind];
    }

    /** The covers' fractions of the whole body by area, per surface (outer then sole, 12 values), for display. */
    public float[] bodyCovers() {
        float[] out = new float[Integument.COVERS * 2];
        float[] total = new float[2];
        for (int p = 0; p < n; p++) {
            float sole = area[p * 3 + 1], outer = Math.max(0, surface(p) - sole);
            for (int s = 0; s < 2; s++) {
                float a = s == 0 ? outer : sole;
                total[s] += a;
                for (int k = 0; k < Integument.COVERS; k++) out[s * Integument.COVERS + k] += a * cover(p, s, k);
            }
        }
        for (int s = 0; s < 2; s++) for (int k = 0; k < Integument.COVERS; k++) out[s * Integument.COVERS + k] /= Math.max(1e-9f, total[s]);
        return out;
    }

    /** A part's endoskeleton kind ({@link Integument}) and its joint's strength per unit section. */
    public int skeleton(int p) {
        return skeleton[p];
    }

    public float jointSigma(int p) {
        return jointSigma[p];
    }

    /** Mass per volume (water 1). */
    public float heaviness() {
        return heaviness;
    }

    /** Carbonate in shell and spines (volume share). */
    public float carbonateVolume() {
        return carbonateVolume;
    }

    public float shellShare() {
        return shellShare;
    }

    public float spineShare() {
        return spineShare;
    }

    private static void grow(Body body, int node, int part, float scale, boolean mirrored, int[] counts, List<Part> parts, int maxParts) {
        for (int c = 0; c < body.connectionCount(); c++) {
            if ((int) body.connection(c, Body.FROM) != node) continue;
            int target = (int) body.connection(c, Body.TO);
            if (counts[target] >= (int) body.node(target, Body.LIMIT)) continue;
            int sym = (int) body.connection(c, Body.SYM), copies = sym == 0 ? 1 : sym == 1 ? 2 : sym;
            float childScale = scale * body.connection(c, Body.SCALE);
            for (int k = 0; k < copies; k++) {
                if (parts.size() >= maxParts) return;
                boolean m = sym == 1 && k == 1 ? !mirrored : mirrored;
                float angle = sym >= 2 ? (float) (2 * Math.PI * k / sym) : 0;
                parts.add(new Part(part, target, c, childScale, m, angle, sym == 1 && k == 1 && body.connection(c, Body.GLIDE) != 0));
                counts[target]++;
                grow(body, target, parts.size() - 1, childScale, m, counts, parts, maxParts);
                counts[target]--;
            }
        }
    }

    // ---------------------------------------------------------------- small matrix helpers (row-major 3×3)

    static void identity(float[] m, int at) {
        for (int k = 0; k < 9; k++) m[at + k] = k % 4 == 0 ? 1 : 0;
    }

    static void mul(float[] a, int ao, float[] b, int bo, float[] out, int oo) {
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                out[oo + r * 3 + c] = a[ao + r * 3] * b[bo + c] + a[ao + r * 3 + 1] * b[bo + 3 + c] + a[ao + r * 3 + 2] * b[bo + 6 + c];
            }
        }
    }

    /** Rotation about a unit axis by an angle (radians). */
    static float[] rotation(float[] u, float angle) {
        float[] m = new float[9];
        rotation(u, 0, angle, m, 0);
        return m;
    }

    static void rotation(float[] u, int uo, float angle, float[] m, int mo) {
        float x = u[uo], y = u[uo + 1], z = u[uo + 2], c = (float) Math.cos(angle), s = (float) Math.sin(angle), t = 1 - c;
        m[mo] = t * x * x + c;
        m[mo + 1] = t * x * y - s * z;
        m[mo + 2] = t * x * z + s * y;
        m[mo + 3] = t * x * y + s * z;
        m[mo + 4] = t * y * y + c;
        m[mo + 5] = t * y * z - s * x;
        m[mo + 6] = t * x * z - s * y;
        m[mo + 7] = t * y * z + s * x;
        m[mo + 8] = t * z * z + c;
    }

    /** Turns +x to the outward normal of a face (0 +x, 1 -x, 2 +y, 3 -y, 4 +z, 5 -z). */
    private static float[] faceRotation(int face) {
        return switch (face) {
            case 1 -> rotation(new float[]{0, 1, 0}, (float) Math.PI);
            case 2 -> rotation(new float[]{0, 0, 1}, (float) (Math.PI / 2));
            case 3 -> rotation(new float[]{0, 0, 1}, (float) (-Math.PI / 2));
            case 4 -> rotation(new float[]{0, 1, 0}, (float) (-Math.PI / 2));
            case 5 -> rotation(new float[]{0, 1, 0}, (float) (Math.PI / 2));
            default -> rotation(new float[]{0, 1, 0}, 0);
        };
    }

    /** Yaw about y, then pitch about z, then roll about x. */
    private static float[] euler(float yaw, float pitch, float roll) {
        float[] a = rotation(new float[]{0, 1, 0}, yaw), b = rotation(new float[]{0, 0, 1}, pitch), c = rotation(new float[]{1, 0, 0}, roll);
        float[] ab = new float[9], out = new float[9];
        mul(a, 0, b, 0, ab, 0);
        mul(ab, 0, c, 0, out, 0);
        return out;
    }
}
