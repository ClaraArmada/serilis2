package net.github.claraworlddom.serilis.common.organisms;

/**
 * The moving state of one jointed organism (one-part organisms have none): orientation, spin and velocity, each
 * joint's angle and muscle, the signals reaching each muscle, what each part senses, and the current pose. Plain
 * arrays in one small object per jointed organism; no entity.
 */
public final class BodyState {
    final Phenotype body;
    /** Orientation (w, x, y, z), angular velocity (world, rad/tick), velocity (world, blocks/tick, current included). */
    final float[] q = {1, 0, 0, 0}, spin = new float[3], velocity = new float[3];
    /** Per joint: angle, angular speed, muscle activation, excitation, signal conducted from neighbouring muscles, and
     * the gene network's rhythm as it has reached this joint. */
    final float[] angle, angleSpeed, activation, excitation, conducted, rhythm;
    /**
     * Per part: touch (0/1), chemicals (food, 0..1), flow past it (0..1), fat (volume as a share of the organism's), and
     * its developed size (1 full; parts with a size node start at their minimum and grow or shrink as the node says).
     */
    final float[] touch, chemical, flow, fatShare, scale;
    /**
     * Per part: condition, 0 (fine) .. 1 (weakened), raised while the part is being resorbed and slowly recovering
     * after. It weakens the part's muscle now; health and defences will read it when they exist.
     */
    final float[] condition;
    /**
     * Per part: what its muscle can do, 0..1, set by the population on thinking steps (room the organs leave it, and
     * damage to the muscle and its tissue).
     */
    final float[] strength;
    /**
     * A rigid cell wall (the lineage's {@link CellProfile}): muscles can't contract, and every joint is stiff against
     * its load (turgor-walled tissue bears weight). Set by the population.
     */
    boolean rigid;
    /** Cached fat swelling per part, and the fat share and developed volume it was worked out for. */
    final float[] swellFat, swellScale, swellValue;
    /**
     * Per part: hydrostatic stretch (length ratio: above 1 longer and thinner, below 1 shorter and thicker, at constant
     * volume), the share of its repeated units grown so far (1: all), and how far its joint is bent by its load
     * (weight and drag) beyond what the muscle asks (radians).
     */
    final float[] stretch, unitShare, sag;
    /**
     * Per part and axis (n×3): its extent now as a share of its full-grown extent, from development, units and stretch
     * (worked out with the pose).
     */
    final float[] dim;
    /** Per part: area touching the floor (blocks², from the last contact check), and whether it touched anything solid. */
    final float[] contact;
    final boolean[] touched;
    /** Pose in the body frame, in units of size, centred on the centre of mass: positions (n×3), last tick's, rotations (n×9). */
    final float[] position, previous, rotation;
    boolean primed;
    /** Averages the simplified model uses: swimming from muscles (body frame, per unit size), spin (body frame), muscle cost (per unit surface and metabolism). */
    final float[] averageSwim = new float[3], averageSpin = new float[3];
    float averageCost;
    boolean averaged;
    /**
     * Crawling, for the simplified model on the floor (3 December 2026): the body's motion over the floor while it
     * touches it (body frame, horizontal, per unit size: what its muscles and cilia make of the grip, peristalsis
     * included, and the floor's friction against its cilia), measured under full physics; until measured, the plan's
     * own (a crawl in still water on a flat floor). Not saved: after a restart the plan's is used until the full model
     * measures it again.
     */
    final float[] averageCrawl = new float[3];
    boolean crawled;
    /** Tissue grown since the population last looked (volume, as a share of size cubed): cell divisions, for cancer. */
    float grown;
    /**
     * Per joint (3 December 2026): 0 intact, up to 1 broken (healing down to 0). A broken joint is limp: its muscle
     * moves nothing, its limits are gone and it gives under any load.
     */
    final float[] fracture;
    /** Joints broken since the population last looked (bit per part), for the wound they make. */
    long newBreaks;
    /** How much the skeleton is weakened by its labile mineral drawn on (0..1, set by the population). */
    float weakness;

    /** A part's centre in the world, for a body centred at (x, y, z) of this size (into {@code out}). */
    public void partWorld(int p, float size, double x, double y, double z, double[] out) {
        float[] m = BodyPhysics.matrix(q, new float[9]);
        float px = position[p * 3], py = position[p * 3 + 1], pz = position[p * 3 + 2];
        out[0] = x + (m[0] * px + m[1] * py + m[2] * pz) * size;
        out[1] = y + (m[3] * px + m[4] * py + m[5] * pz) * size;
        out[2] = z + (m[6] * px + m[7] * py + m[8] * pz) * size;
    }

    /** Mass and (scalar) inertia from the last full tick, for contact impulses. */
    float mass, inertia;
    /** Push out of solid blocks found by the last collision check (world, blocks). */
    final float[] push = new float[3];
    /** Solid blocks around the body (a small grid, refreshed when the body moves on or every few ticks). */
    int gridX, gridY, gridZ, gridW, gridH, gridD, gridAge = Integer.MAX_VALUE;
    boolean[] solid = new boolean[0];
    /** The grid holds no solid block (and covers the body's whole reach): contact checks can be skipped. */
    boolean gridClear;
    /** The body's reach (blocks, with a margin), the size it was worked out for, and ticks until it is again. */
    float radius, radiusSize;
    int radiusAge;
    /** Ticks since the body last touched something (contacts), for the simplified model's averages. */
    int contactAge = Integer.MAX_VALUE / 2;

    BodyState(Phenotype body) {
        this.body = body;
        int n = body.n;
        angle = new float[n];
        angleSpeed = new float[n];
        activation = new float[n];
        excitation = new float[n];
        conducted = new float[n];
        rhythm = new float[n];
        touch = new float[n];
        chemical = new float[n];
        flow = new float[n];
        fatShare = new float[n];
        scale = new float[n];
        condition = new float[n];
        strength = new float[n];
        swellFat = new float[n];
        swellScale = new float[n];
        swellValue = new float[n];
        stretch = new float[n];
        unitShare = new float[n];
        sag = new float[n];
        dim = new float[n * 3];
        contact = new float[n];
        touched = new boolean[n];
        fracture = new float[n];
        java.util.Arrays.fill(stretch, 1);
        for (int p = 0; p < n; p++) unitShare[p] = body.unitGrowth[p] > 0 ? Math.max(1f / body.units[p], 1 - body.unitGrowth[p]) : 1;
        java.util.Arrays.fill(strength, 1);
        for (int p = 0; p < n; p++) scale[p] = body.sizeNode[p] >= 0 ? body.sizeMin[p] : 1;
        position = new float[n * 3];
        previous = new float[n * 3];
        rotation = new float[n * 9];
        for (int j = 1; j < n; j++) angle[j] = body.relaxed[j];
        BodyPhysics.pose(body, this);
    }

    /** A fresh state for a (possibly new) body, keeping this one's orientation, motion and averages. */
    BodyState carry(Phenotype to) {
        BodyState s = new BodyState(to);
        System.arraycopy(q, 0, s.q, 0, 4);
        System.arraycopy(spin, 0, s.spin, 0, 3);
        System.arraycopy(velocity, 0, s.velocity, 0, 3);
        if (to.n == body.n) {
            System.arraycopy(scale, 0, s.scale, 0, scale.length);
            System.arraycopy(fracture, 0, s.fracture, 0, fracture.length); // (the halves of a split keep the break)
            for (int p = 0; p < to.n; p++) if (to.units[p] == body.units[p]) s.unitShare[p] = unitShare[p];
        }
        System.arraycopy(averageSwim, 0, s.averageSwim, 0, 3);
        System.arraycopy(averageSpin, 0, s.averageSpin, 0, 3);
        s.averageCost = averageCost;
        s.averaged = averaged;
        System.arraycopy(averageCrawl, 0, s.averageCrawl, 0, 3);
        s.crawled = crawled;
        return s;
    }

    public Phenotype body() {
        return body;
    }

    /** A part's offset from the organism's position, world axes, blocks (into {@code out} at {@code at}). */
    public void partOffset(int p, float size, float[] out, int at) {
        float x = position[p * 3], y = position[p * 3 + 1], z = position[p * 3 + 2];
        float[] m = BodyPhysics.matrix(q, new float[9]);
        out[at] = (m[0] * x + m[1] * y + m[2] * z) * size;
        out[at + 1] = (m[3] * x + m[4] * y + m[5] * z) * size;
        out[at + 2] = (m[6] * x + m[7] * y + m[8] * z) * size;
    }

    /** A part's world orientation as a quaternion (w, x, y, z) into {@code out} at {@code at}. */
    public void partOrientation(int p, float[] out, int at) {
        float[] m = BodyPhysics.matrix(q, new float[9]), r = new float[9];
        Phenotype.mul(m, 0, rotation, p * 9, r, 0);
        BodyPhysics.quaternion(r, out, at);
    }

    /**
     * Every part's offset from the organism (world axes, blocks; n×3 into {@code offsets}) and world orientation
     * (quaternion w, x, y, z; n×4 into {@code orientations}), in one pass.
     */
    public void parts(float size, float[] offsets, float[] orientations) {
        float[] m = BodyPhysics.matrix(q, new float[9]), r = new float[9];
        for (int p = 0; p < body.n; p++) {
            float x = position[p * 3], y = position[p * 3 + 1], z = position[p * 3 + 2];
            offsets[p * 3] = (m[0] * x + m[1] * y + m[2] * z) * size;
            offsets[p * 3 + 1] = (m[3] * x + m[4] * y + m[5] * z) * size;
            offsets[p * 3 + 2] = (m[6] * x + m[7] * y + m[8] * z) * size;
            Phenotype.mul(m, 0, rotation, p * 9, r, 0);
            BodyPhysics.quaternion(r, orientations, p * 4);
        }
    }

    public float muscle(int joint) {
        return activation[joint];
    }

    /**
     * Save format version (first value) and the per-part arrays in order (version 1 had no sizes, version 2 no
     * condition, version 3 no stretch, units grown or sag).
     */
    private static final float SAVE_VERSION = 5;

    private float[][] perPart(int version) {
        return switch (version) {
            case 1 -> new float[][]{angle, angleSpeed, activation, excitation, conducted, rhythm, touch, chemical, flow};
            case 2 -> new float[][]{angle, angleSpeed, activation, excitation, conducted, rhythm, touch, chemical, flow, scale};
            case 3 -> new float[][]{angle, angleSpeed, activation, excitation, conducted, rhythm, touch, chemical, flow, scale, condition};
            case 4 -> new float[][]{angle, angleSpeed, activation, excitation, conducted, rhythm, touch, chemical, flow, scale, condition,
                    stretch, unitShare, sag};
            default -> new float[][]{angle, angleSpeed, activation, excitation, conducted, rhythm, touch, chemical, flow, scale, condition,
                    stretch, unitShare, sag, fracture};
        };
    }

    /** Per-part arrays a save of this version holds (version 5 added broken joints). */
    private static int perPartCount(int version) {
        return version <= 3 ? 8 + version : version == 4 ? 14 : 15;
    }

    /** A joint's fracture: 0 intact .. 1 just broken (healing towards 0). */
    public float fracture(int p) {
        return fracture[p];
    }

    /** Whether a joint is broken (limp). */
    public boolean broken(int p) {
        return fracture[p] > 0;
    }

    /** A part's stretch (length ratio, 1 at rest) and the share of its repeated units grown. */
    public float stretch(int p) {
        return stretch[p];
    }

    public float unitShare(int p) {
        return unitShare[p];
    }

    /** Repeated units a part has now (at least 1). */
    public int unitsNow(int p) {
        return Math.max(1, Math.round(body.units[p] * unitShare[p]));
    }

    /** A part's extent along its own axis now (blocks), for an organism of size {@code s}, fat swelling aside. */
    public float extent(int p, int axis, float s) {
        return 2 * body.half[p * 3 + axis] * dim[p * 3 + axis] * s;
    }

    /** A part's volume now (blocks³), for an organism of size {@code s} (fat aside). */
    public float volume(int p, float s) {
        return BodyPhysics.volume(body, this, p) * s * s * s;
    }

    /** A part's surface area now (blocks²), for an organism of size {@code s} (fat aside). */
    public float surfaceArea(int p, float s) {
        float x = extent(p, 0, s), y = extent(p, 1, s), z = extent(p, 2, s);
        return 2 * (x * y + y * z + x * z);
    }

    /**
     * A part's area resting on the floor (blocks²), from the last contact check (full physics only; 0 in open water or
     * under the simplified model). For skin breathing, feeding through the underside and attachment to build on.
     */
    public float floorContact(int p) {
        return contact[p];
    }

    /** A part's condition: 0 fine .. 1 weakened by resorbing. */
    public float condition(int p) {
        return condition[p];
    }

    /** A part's developed size (1: full). */
    public float scale(int p) {
        return scale[p];
    }

    /**
     * Everything that moves, flat, so an organism resumes exactly as it was after a reload: per joint the angle, its
     * speed, the muscle's activation and excitation, the conducted signal and the rhythm as it had reached the joint;
     * per part what it sensed (touch, chemicals, flow) and last tick's pose; orientation, spin, the muscles' velocity;
     * the simplified model's averages. (The pose itself follows from the angles; the body plan from the genome.)
     */
    public float[] save() {
        int n = body.n;
        float[] out = new float[3 + perPartCount(5) * n + 3 * n + 4 + 3 + 3 + 3 + 3 + 2];
        int k = 0;
        out[k++] = SAVE_VERSION;
        out[k++] = n;
        out[k++] = primed ? 1 : 0;
        for (float[] a : perPart(5)) {
            System.arraycopy(a, 0, out, k, n);
            k += n;
        }
        System.arraycopy(previous, 0, out, k, 3 * n);
        k += 3 * n;
        for (float[] a : new float[][]{q, spin, velocity, averageSwim, averageSpin}) {
            System.arraycopy(a, 0, out, k, a.length);
            k += a.length;
        }
        out[k++] = averageCost;
        out[k] = averaged ? 1 : 0;
        return out;
    }

    /** Restores {@link #save}; false (and nothing changed) if it was saved for a different body. */
    public boolean load(float[] in) {
        int n = body.n;
        int version = in.length > 0 ? (int) in[0] : 0;
        if (in.length < 2 || (int) in[1] != n || version < 1 || version > 5 || in.length != 3 + (perPartCount(version) + 3) * n + 18) return false;
        if (version < 5) java.util.Arrays.fill(fracture, 0);
        int k = 2;
        primed = in[k++] != 0;
        if (version < 2) java.util.Arrays.fill(scale, 1);
        if (version < 3) java.util.Arrays.fill(condition, 0);
        if (version < 4) {
            java.util.Arrays.fill(stretch, 1);
            java.util.Arrays.fill(sag, 0);
        }
        for (float[] a : perPart(version)) {
            System.arraycopy(in, k, a, 0, n);
            k += n;
        }
        System.arraycopy(in, k, previous, 0, 3 * n);
        k += 3 * n;
        for (float[] a : new float[][]{q, spin, velocity, averageSwim, averageSpin}) {
            System.arraycopy(in, k, a, 0, a.length);
            k += a.length;
        }
        averageCost = in[k++];
        averaged = in[k] != 0;
        BodyPhysics.pose(body, this);
        return true;
    }

    public float[] orientation() {
        return q;
    }
}
