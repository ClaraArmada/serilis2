package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.random.RandomGenerator;

/**
 * The body genome: a directed graph after Karl Sims, "Evolving Virtual Creatures" (SIGGRAPH 1994). Not a list of
 * parts: {@link Phenotype#expand expanding} the graph from node 0 builds the parts. A connection may lead back to its
 * own node (or round a loop), repeating it up to that node's recursion limit, so segmented bodies are one node with a
 * self-connection; a connection may be mirrored (bilateral pairs) or repeated round the parent (radial symmetry).
 * <ul>
 *     <li><b>Nodes</b>: a cuboid part's half extents (relative; one of them can be very thin, for fins, paddles and
 *     flaps: thin boxes, never zero-thickness planes), a recursion limit (1-5), small hue and translucency offsets
 *     from the organism's own colour, the part's fat store: capacity (as a share of the part's volume) and how fast it
 *     stores and releases, and its development: a gene-network node whose activity sets the part's size (from its
 *     minimum, when the node is off, to full), so parts can grow, shrink or appear later in life.</li>
 *     <li><b>Connections</b>: from a node to a node (possibly itself): the face of the parent and the point on it where
 *     the child attaches, the child's orientation and scale (children shrink or grow down a chain), symmetry, the joint
 *     (a hinge about one of the child's axes) and its muscle: relaxed and contracted angles, stiffness, strength,
 *     ramp and relaxation speeds, and what drives it ({@link Drive}).</li>
 *     <li>Every node and connection carries an innovation ID ({@link Innovations}), so bodies recombine gene by gene
 *     ({@link #cross}) and can be compared ({@link #compare}).</li>
 * </ul>
 * Immutable and shared by clones, like {@link Genome}. The single-node, connection-free {@link #SINGLE} is the original
 * one-cube body; the caps on graph size are {@link #MAX_NODES} and {@link #MAX_CONNECTIONS}, and on expanded parts
 * {@link Genome.Limits#maxParts()}.
 */
public final class Body {
    /** What drives a muscle. Pre-neural control allows only local inputs and the gene network's slow rhythms. */
    public enum Drive {
        /** Touch: the muscle's own part pressing on something solid. */
        TOUCH,
        /** Flow: water moving past the muscle's own part. */
        FLOW,
        /** Chemicals: food (organic matter) at the muscle's own part. */
        CHEMICAL,
        /** A gene-network node's activity (a rhythm, if the network makes one). */
        RHYTHM
    }

    /**
     * Graph caps (raised from 8 and 10 on 3 December 2026, so life stages and body plans with several distinct parts
     * fit; expanded parts stay capped by {@link Genome.Limits#maxParts()}).
     */
    public static final int MAX_NODES = 12, MAX_CONNECTIONS = 16;

    // node fields
    static final int HX = 0, HY = 1, HZ = 2, LIMIT = 3, HUE = 4, CLEAR = 5, FAT_CAP = 6, FAT_IN = 7, FAT_OUT = 8, NODE_ID = 9,
            SIZE_NODE = 10, SIZE_MIN = 11,
            // tissue (format -10): water content (jelly), mineral skeleton (amount, outside or inside, joined or a free bone)
            WATER = 12, MINERAL = 13, EXTERNAL = 14, FREE_BONE = 15,
            // repeated units: how many (at full growth), the share of them added as the organism grows, glide offset
            UNITS = 16, UNIT_GROWTH = 17, UNIT_GLIDE = 18,
            // hydrostatic muscles: + circular (excited: longer and thinner), - longitudinal (shorter and thicker); range
            HYDRO = 19, HYDRO_RANGE = 20,
            // skin and skeleton (format -12): cover weights of the outer surface and of the sole (Integument order:
            // bare, cilia, shell, spines, mucus, symbionts), shell thickness, the endoskeleton's kind
            SKIN = 21, SOLE_SKIN = SKIN + Integument.COVERS, SHELL_THICK = SOLE_SKIN + Integument.COVERS, SKELETON = SHELL_THICK + 1,
            NODE_FIELDS = SKELETON + 1;
    // connection fields
    static final int FROM = 0, TO = 1, FACE = 2, U = 3, V = 4, YAW = 5, PITCH = 6, ROLL = 7, SCALE = 8, SYM = 9, AXIS = 10,
            RELAXED = 11, CONTRACTED = 12, STIFF = 13, STRENGTH = 14, RAMP = 15, RELAX = 16, DRIVE = 17, DRIVE_NODE = 18,
            GAIN = 19, THRESHOLD = 20, COUPLING = 21, CONNECTION_ID = 22,
            // glide symmetry (format -10): a mirrored copy shifted along the parent's x by this share of its half length
            GLIDE = 23,
            // joint strength (format -12): ligament investment (stronger joints, a little upkeep)
            LIGAMENT = 24, CONNECTION_FIELDS = 25;
    /**
     * Body-wide genes after the connections (format -12): the toolkit (what the lineage has expressed: see
     * {@link Integument}), the mouth's kind, gape, teeth and their size, and the jaw.
     */
    static final int TOOLKIT = 0, MOUTH = 1, GAPE = 2, TEETH = 3, TOOTH_SIZE = 4, JAW = 5, HARD_FIELDS = 6;
    /**
     * Field counts of earlier layouts: before fat and innovation IDs (6 node, 22 connection fields), before development
     * (10 node fields), before tissue, units and hydrostatic muscles (formats -5 to -9: 12 node, 23 connection fields).
     */
    static final int LEGACY_NODE_FIELDS = 6, V4_NODE_FIELDS = 10, V9_NODE_FIELDS = 12, LEGACY_CONNECTION_FIELDS = 22, V9_CONNECTION_FIELDS = 23,
            // formats -10 and -11 (before skin, skeleton kinds, ligaments and the mouth genes)
            V11_NODE_FIELDS = 21, V11_CONNECTION_FIELDS = 24;
    /** The most radial copies (3, 4, 5, 8 and the rest are all reachable). */
    static final int MAX_RADIAL = 8;
    /** Most repeated units in one part. */
    static final int MAX_UNITS = 128;

    /** Bounds per field: min, max, and 1 if whole numbers, 2 if never mutated (IDs). */
    private static final float[][] NODE_BOUNDS = {
            {0.03f, 1, 0}, {0.03f, 1, 0}, {0.03f, 1, 0}, {1, 5, 1}, {-0.08f, 0.08f, 0}, {-0.25f, 0.25f, 0},
            {0, 0.5f, 0}, {0, 0.05f, 0}, {0, 0.05f, 0}, {0, Innovations.LIMIT, 2}, {-1, 63, 1}, {0, 1, 0},
            {0, 0.95f, 0}, {0, 1, 0}, {0, 1, 1}, {0, 1, 1}, {1, MAX_UNITS, 1}, {0, 1, 0}, {0, 0.5f, 0}, {-1, 1, 0}, {0.05f, 1, 0},
            {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0},
            {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0},
            {0.01f, 0.1f, 0}, {0, Integument.KINDS - 1, 1}};
    private static final float[][] CONNECTION_BOUNDS = {
            {0, MAX_NODES - 1, 1}, {0, MAX_NODES - 1, 1}, {0, 5, 1}, {-0.9f, 0.9f, 0}, {-0.9f, 0.9f, 0},
            {(float) -Math.PI, (float) Math.PI, 0}, {(float) -Math.PI, (float) Math.PI, 0}, {(float) -Math.PI, (float) Math.PI, 0},
            {0.4f, 1.2f, 0}, {0, MAX_RADIAL, 1}, {0, 2, 1},
            {-1.2f, 1.2f, 0}, {-1.2f, 1.2f, 0}, {0.02f, 0.2f, 0}, {0.1f, 2, 0}, {1, 4, 0}, {1, 4, 0},
            {0, Drive.values().length - 1, 1}, {0, 63, 1}, {0, 3, 0}, {0, 0.9f, 0}, {0, 0.95f, 0}, {0, Innovations.LIMIT, 2},
            {-0.5f, 0.5f, 0}, {0, 1, 0}};
    /** Bounds of the body-wide genes (the toolkit is never drifted: it follows what is expressed). */
    private static final float[][] HARD_BOUNDS = {{0, 31, 2}, {0, Mouth.KINDS - 1, 1}, {0.1f, 1, 0}, {0, 32, 1}, {0, 1, 0}, {0, 1, 0}};
    /** The founders' body-wide genes: no toolkit, a ciliated mouth of the old gape, no teeth, no jaw. */
    static final float[] HARD_DEFAULT = {0, Mouth.CILIATED, Mouth.GAPE_DEFAULT, 0, 0, 0};
    /** Ligaments of joints saved before format -12, and of new ones. */
    static final float LIGAMENT_DEFAULT = 0.3f;
    /** Body plans {@link #preset} knows (besides the one-part blob). */
    public static final java.util.List<String> PRESETS = java.util.List.of("worm", "paddler", "radial", "crawler", "frond", "dickinsonia",
            "tribrachidium", "cloudina", "namacalathus", "medusa", "medusa4");

    /** Defaults of the fields format -10 added, for nodes (from {@link #WATER}) and connections ({@link #GLIDE}). */
    private static final float[] NEW_NODE_DEFAULTS = {0, 0, 0, 0, 1, 0, 0, 0, 0.3f};
    static final float HYDRO_RANGE_DEFAULT = 0.3f;

    /** Default fat genes: a modest store, slow in and out. */
    static final float FAT_CAP_DEFAULT = 0.15f, FAT_RATE_DEFAULT = 0.01f;

    /** The original body: one cube (slightly flattened), no joints. */
    public static final Body SINGLE = new Body(node(0.5f, 0.4f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), new float[0]);

    final float[] nodes, connections;
    /** Body-wide genes ({@link #HARD_FIELDS}: toolkit and mouth). */
    final float[] hard;
    private volatile Phenotype phenotype;
    private volatile int phenotypeCap = -1;

    Body(float[] nodes, float[] connections) {
        this(nodes, connections, HARD_DEFAULT.clone());
    }

    Body(float[] nodes, float[] connections, float[] hard) {
        this.nodes = nodes;
        this.connections = connections;
        this.hard = hard;
    }

    /** A body-wide gene ({@link #TOOLKIT} .. {@link #JAW}). */
    float hard(int field) {
        return hard[field];
    }

    /** What the lineage has expressed (toolkit bits, {@link Integument}). */
    public int toolkit() {
        return (int) hard[TOOLKIT];
    }

    /** A copy with these body-wide genes (the toolkit then includes whatever the body expresses). */
    Body withHard(float[] h) {
        float[] c = h.clone();
        Body b = new Body(nodes, connections, c);
        c[TOOLKIT] = (int) c[TOOLKIT] | b.expressed();
        return b;
    }

    /**
     * Toolkit bits this body expresses now: a hydrostatic skeleton or muscle, mineral in the skin (shell or spines on
     * a tenth of a surface), teeth, cartilage, bone of any kind.
     */
    int expressed() {
        int bits = 0;
        float[] f = new float[Integument.COVERS * 2];
        for (int n = 0; n < nodeCount(); n++) {
            if (Math.abs(node(n, HYDRO)) > 0.1f) bits |= Integument.T_HYDRO;
            boolean external = node(n, EXTERNAL) >= 0.5f;
            if (node(n, MINERAL) > 0.05f) bits |= external ? Integument.T_DERMAL : Integument.bit(Math.round(node(n, SKELETON)));
            Integument.fractions(this, n, SKIN, f, 0);
            Integument.fractions(this, n, SOLE_SKIN, f, Integument.COVERS);
            for (int s = 0; s < 2; s++) {
                if (f[s * Integument.COVERS + Integument.SHELL] + f[s * Integument.COVERS + Integument.SPINES] > 0.1f) bits |= Integument.T_DERMAL;
            }
        }
        if (hard[TEETH] >= 1 && hard[TOOTH_SIZE] > 0.05f) bits |= Integument.T_TEETH;
        return bits;
    }

    public int nodeCount() {
        return nodes.length / NODE_FIELDS;
    }

    public int connectionCount() {
        return connections.length / CONNECTION_FIELDS;
    }

    float node(int n, int field) {
        return nodes[n * NODE_FIELDS + field];
    }

    float connection(int c, int field) {
        return connections[c * CONNECTION_FIELDS + field];
    }

    int nodeId(int n) {
        return (int) node(n, NODE_ID);
    }

    int connectionId(int c) {
        return (int) connection(c, CONNECTION_ID);
    }

    /** The parts this body grows into, with at most {@code maxParts} of them (cached). */
    public Phenotype phenotype(int maxParts) {
        Phenotype p = phenotype;
        if (p == null || phenotypeCap != maxParts) {
            p = Phenotype.expand(this, maxParts);
            phenotype = p;
            phenotypeCap = maxParts;
        }
        return p;
    }

    // ---------------------------------------------------------------- building

    static float[] node(float hx, float hy, float hz, int limit, float hue, float clear, int id) {
        float[] n = new float[NODE_FIELDS];
        float[] head = {hx, hy, hz, limit, hue, clear, FAT_CAP_DEFAULT, FAT_RATE_DEFAULT, FAT_RATE_DEFAULT, id, -1, 1};
        System.arraycopy(head, 0, n, 0, head.length);
        System.arraycopy(NEW_NODE_DEFAULTS, 0, n, WATER, NEW_NODE_DEFAULTS.length);
        skinDefaults(n, 0);
        return n;
    }

    /**
     * The skin and skeleton genes format -12 added, as founders have them and older genomes get them: founders' covers
     * ({@link Integument#OUTER_DEFAULT}, {@link Integument#SOLE_DEFAULT}), a shell of the reference thickness if one
     * grows, and solid bone as the kind of any mineral skeleton (what the mineral gene meant before). An old outer
     * skeleton becomes a shell over that share of both surfaces (it covered the part, cilia and all), the rest of the
     * skin keeping the founders' proportions.
     */
    static void skinDefaults(float[] n, int at) {
        System.arraycopy(Integument.OUTER_DEFAULT, 0, n, at + SKIN, Integument.COVERS);
        System.arraycopy(Integument.SOLE_DEFAULT, 0, n, at + SOLE_SKIN, Integument.COVERS);
        n[at + SHELL_THICK] = Integument.SHELL_REF;
        n[at + SKELETON] = Integument.BONE;
        if (n[at + EXTERNAL] >= 0.5f && n[at + MINERAL] > 0) {
            float m = Math.min(1, n[at + MINERAL]);
            for (int k = 0; k < Integument.COVERS; k++) {
                n[at + SKIN + k] *= 1 - m;
                n[at + SOLE_SKIN + k] *= 1 - m;
            }
            n[at + SKIN + Integument.SHELL] = m;
            n[at + SOLE_SKIN + Integument.SHELL] = m;
            n[at + MINERAL] = 0;
            n[at + EXTERNAL] = 0;
        }
    }

    /** Sets a node's covers on one surface (weights in {@link Integument} order), for presets and tests. */
    static void covers(float[] node, int surface, float... weights) {
        System.arraycopy(weights, 0, node, surface == Integument.OUTER ? SKIN : SOLE_SKIN, Integument.COVERS);
    }

    /** A connection's genes (see the field constants), with defaults for the muscle and control. */
    static float[] connection(int from, int to, int face, float u, float v, float yaw, float pitch, float roll, float scale, int sym, int axis,
                              float relaxed, float contracted, Drive drive, int driveNode, int id) {
        float[] c = new float[CONNECTION_FIELDS];
        c[FROM] = from;
        c[TO] = to;
        c[FACE] = face;
        c[U] = u;
        c[V] = v;
        c[YAW] = yaw;
        c[PITCH] = pitch;
        c[ROLL] = roll;
        c[SCALE] = scale;
        c[SYM] = sym;
        c[AXIS] = axis;
        c[RELAXED] = relaxed;
        c[CONTRACTED] = contracted;
        c[STIFF] = 0.08f;
        c[STRENGTH] = 1;
        c[RAMP] = 1;
        c[RELAX] = 1;
        c[DRIVE] = drive.ordinal();
        c[DRIVE_NODE] = driveNode;
        c[GAIN] = 3;
        c[THRESHOLD] = 0.45f;
        c[COUPLING] = 0.5f;
        c[CONNECTION_ID] = id;
        c[LIGAMENT] = LIGAMENT_DEFAULT;
        return c;
    }

    static Body of(float[][] nodeList, float[][] connectionList) {
        float[] n = new float[nodeList.length * NODE_FIELDS], c = new float[connectionList.length * CONNECTION_FIELDS];
        for (int k = 0; k < nodeList.length; k++) System.arraycopy(nodeList[k], 0, n, k * NODE_FIELDS, NODE_FIELDS);
        for (int k = 0; k < connectionList.length; k++) System.arraycopy(connectionList[k], 0, c, k * CONNECTION_FIELDS, CONNECTION_FIELDS);
        Body b = new Body(n, c);
        b.hard[TOOLKIT] = b.expressed(); // (what it shows, its lineage has)
        return b;
    }

    /**
     * Test and demonstration bodies (the {@code body} argument of {@code /serilis organisms spawn}); natural founders
     * are {@link #SINGLE}. Their muscles follow gene-network node {@code rhythmNode}. Their genes carry reserved
     * innovation IDs, the same in every lineage.
     * <ul>
     *     <li>{@code worm}: a segment that repeats itself (one node, a self-connection, recursion limit 5), tapering;
     *     the rhythm drives the first joint and passes down the body joint by joint.</li>
     *     <li>{@code paddler}: a body with a mirrored pair of thin paddles.</li>
     *     <li>{@code radial}: a flat disc with five thin arms round it (radial symmetry), like a medusa's bell margin.</li>
     *     <li>Early animals (format -10 genes), none of them out of evolution's reach: {@code crawler} (a peristaltic
     *     worm of hydrostatic segments), {@code frond} (a rangeomorph: holdfast, stalk, gliding branched blades),
     *     {@code dickinsonia} (a flat oval of glide units, growing by adding them), {@code tribrachidium} (a triradial
     *     disc), {@code cloudina} (a tube of mineralised funnels), {@code namacalathus} (a mineralised cup on a stalk),
     *     {@code medusa} and {@code medusa4} (a jelly bell with eight or four rowing flaps).</li>
     * </ul>
     */
    public static Body preset(String name, int rhythmNode) {
        int root = Innovations.BODY_ROOT, nodes = Innovations.BODY_PRESET_NODES, connections = Innovations.BODY_PRESET_CONNECTIONS;
        return switch (name) {
            case "worm" -> {
                float[] self = connection(0, 0, 0, 0, 0, 0, 0, 0, 0.85f, 0, 0, -0.35f, 0.35f, Drive.RHYTHM, rhythmNode, connections);
                self[COUPLING] = 0.9f;
                yield of(new float[][]{node(0.5f, 0.3f, 0.35f, 5, 0, 0, root)}, new float[][]{self});
            }
            case "paddler" -> of(new float[][]{node(0.6f, 0.35f, 0.4f, 1, 0, 0, root), node(0.35f, 0.3f, 0.04f, 1, 0.03f, 0.15f, nodes)},
                    // a paddle on the +z side, mirrored to -z, its broad face fore and aft; hinged about its own y (it
                    // sweeps fore and aft, rowing)
                    new float[][]{connection(0, 1, 4, 0, 0, 0, 0, 0, 1, 1, 0, 0.7f, -0.7f, Drive.RHYTHM, rhythmNode, connections + 1)});
            case "radial" -> of(new float[][]{node(0.5f, 0.15f, 0.5f, 1, 0, 0, root), node(0.4f, 0.03f, 0.18f, 1, -0.02f, 0.2f, nodes + 1)},
                    // an arm off the disc's +x face, repeated five times round it; hinged about its own z (it flaps)
                    new float[][]{connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 5, 1, -0.2f, 0.6f, Drive.RHYTHM, rhythmNode, connections + 2)});
            case "crawler" -> {
                // a worm of hydrostatic segments with circular muscle: excited, a segment lengthens and thins; relaxed, it
                // is short and thick and grips the floor. The rhythm passing down the body is a peristaltic wave
                float[] segment = node(0.5f, 0.3f, 0.35f, 5, 0, 0, root);
                segment[HYDRO] = 0.9f;
                segment[HYDRO_RANGE] = 0.6f;
                float[] self = connection(0, 0, 0, 0, 0, 0, 0, 0, 0.95f, 0, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections);
                self[COUPLING] = 0.9f;
                yield of(new float[][]{segment}, new float[][]{self});
            }
            case "frond" -> {
                // a rangeomorph frond (Charnia): a holdfast disc, a stalk of three segments standing up from it, and on
                // each segment a pair of blades, the right one shifted up (glide), each blade a row of branches
                // (repeated units, alternating left and right). Soft, stiffened by the pressure of its fluid
                float[] holdfast = node(0.5f, 0.15f, 0.5f, 1, 0, 0, root);
                float[] stalk = node(0.6f, 0.07f, 0.07f, 3, 0.02f, 0.1f, nodes + 10);
                stalk[HYDRO] = 0.4f;
                float[] blade = node(0.05f, 0.03f, 0.3f, 1, 0.04f, 0.2f, nodes + 11);
                blade[UNITS] = 10;
                blade[UNIT_GLIDE] = 0.5f;
                blade[HYDRO] = 0.3f;
                float[] up = connection(0, 1, 2, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections + 10);
                float[] chain = connection(1, 1, 0, 0, 0, 0, 0, 0, 0.9f, 0, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections + 11);
                float[] blades = connection(1, 2, 4, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections + 12);
                blades[GLIDE] = 0.4f;
                yield of(new float[][]{holdfast, stalk, blade}, new float[][]{up, chain, blades});
            }
            case "dickinsonia" -> {
                // a flat oval of many repeated units (segments, isomers), the left and right rows offset by half a unit
                // (glide symmetry, as in Dickinsonia's offset isomers); one part, flat on the floor, growing by adding
                // units at its end
                float[] body = node(0.03f, 0.03f, 0.6f, 1, 0, 0, root);
                body[UNITS] = 32;
                body[UNIT_GLIDE] = 0.5f;
                body[UNIT_GROWTH] = 0.6f;
                yield of(new float[][]{body}, new float[0][]);
            }
            case "tribrachidium" -> {
                // a low disc with three arms round it (triradial symmetry)
                float[] disc = node(0.5f, 0.12f, 0.5f, 1, 0, 0, root);
                float[] arm = node(0.3f, 0.05f, 0.14f, 1, -0.02f, 0.1f, nodes + 12);
                yield of(new float[][]{disc, arm},
                        new float[][]{connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 3, 1, 0.1f, 0.4f, Drive.RHYTHM, rhythmNode, connections + 13)});
            }
            case "cloudina" -> {
                // a tube of nested funnels with a mineral (carbonate) wall outside: segments stacked end to end
                float[] funnel = node(0.3f, 0.25f, 0.25f, 6, 0.03f, -0.1f, root);
                funnel[MINERAL] = 0.8f;
                funnel[EXTERNAL] = 1;
                skinDefaults(funnel, 0); // (a shell over the funnel)
                yield of(new float[][]{funnel},
                        new float[][]{connection(0, 0, 0, 0, 0, 0, 0, 0, 1.02f, 0, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections + 14)});
            }
            case "namacalathus" -> {
                // a cup on a stalk, mineralised (outside), from a holdfast on the floor
                float[] holdfast = node(0.4f, 0.1f, 0.4f, 1, 0, 0, root);
                float[] stalk = node(0.6f, 0.06f, 0.06f, 1, 0.02f, 0, nodes + 13);
                stalk[MINERAL] = 0.6f;
                stalk[EXTERNAL] = 1;
                skinDefaults(stalk, 0);
                float[] cup = node(0.3f, 0.3f, 0.3f, 1, 0.04f, 0.1f, nodes + 14);
                cup[MINERAL] = 0.6f;
                cup[EXTERNAL] = 1;
                skinDefaults(cup, 0);
                yield of(new float[][]{holdfast, stalk, cup}, new float[][]{
                        connection(0, 1, 2, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections + 15),
                        connection(1, 2, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, Drive.RHYTHM, rhythmNode, connections + 16)});
            }
            case "medusa", "medusa4" -> {
                // a jelly bell (mostly water: cheap, nearly neutral, springing back by itself) with flaps round its
                // margin (8, or 4), rowing as the rhythm contracts them
                float[] bell = node(0.5f, 0.3f, 0.5f, 1, 0, 0.15f, root);
                bell[WATER] = 0.95f;
                float[] flap = node(0.3f, 0.03f, 0.15f, 1, 0.02f, 0.2f, nodes + 15);
                flap[WATER] = 0.9f;
                yield of(new float[][]{bell, flap}, new float[][]{
                        connection(0, 1, 0, 0, -0.5f, 0, 0, 0, 1, name.equals("medusa") ? 8 : 4, 1, -0.3f, 0.6f, Drive.RHYTHM, rhythmNode, connections + 17)});
            }
            default -> SINGLE;
        };
    }

    // ---------------------------------------------------------------- mutation

    /**
     * A child's body: unchanged (this one) unless mutation strikes. Each gene drifts with the given rate; nodes and
     * connections are added and removed (rarely), and nodes no longer reachable from node 0 are dropped. New nodes and
     * connections get their innovation IDs from {@code innovations}.
     */
    Body mutate(RandomGenerator random, double rate, Innovations innovations) {
        if (rate <= 0) return this;
        boolean changed = false;
        float[] n = nodes.clone(), c = connections.clone();
        int nodeCount = nodeCount(), connectionCount = connectionCount(), toolkit = toolkit();
        for (int k = 0; k < n.length; k++) {
            int field = k % NODE_FIELDS;
            float[] bounds = NODE_BOUNDS[field];
            if (bounds[2] == 2 || random.nextDouble() >= rate * 0.5 * fieldRate(field, n[k])) continue;
            float before = n[k];
            n[k] = mutateNodeField(random, field, n[k], bounds, toolkit);
            // a skeleton appearing takes a kind the lineage can make
            if (field == MINERAL && before <= 0 && n[k] > 0) n[k - MINERAL + SKELETON] = entryKind(random, toolkit);
            changed |= n[k] != before;
        }
        for (int k = 0; k < c.length; k++) {
            int field = k % CONNECTION_FIELDS;
            float[] bounds = field == FROM || field == TO ? new float[]{0, nodeCount - 1, 1} : CONNECTION_BOUNDS[field];
            if (bounds[2] == 2 || random.nextDouble() >= rate * 0.5) continue;
            c[k] = drift(random, c[k], bounds);
            changed = true;
        }
        // a new node, joined to an existing one
        if (random.nextDouble() < rate * 0.15 && nodeCount < MAX_NODES && connectionCount < MAX_CONNECTIONS) {
            int parent = random.nextInt(nodeCount), parentId = (int) n[parent * NODE_FIELDS + NODE_ID];
            float[] node = new float[NODE_FIELDS];
            for (int f = 0; f < NODE_FIELDS; f++) node[f] = uniform(random, NODE_BOUNDS[f]);
            node[LIMIT] = 1;
            node[SIZE_NODE] = random.nextFloat() < 0.7f ? -1 : node[SIZE_NODE];
            // most new parts are plain soft tissue, one unit, no hydrostatic muscle; some carry over a novelty
            node[WATER] = random.nextFloat() < 0.7f ? 0 : node[WATER];
            node[MINERAL] = random.nextFloat() < 0.85f ? 0 : node[MINERAL];
            node[UNITS] = random.nextFloat() < 0.7f ? 1 : 1 << random.nextInt(7);
            node[UNIT_GROWTH] = random.nextFloat() < 0.7f ? 0 : node[UNIT_GROWTH];
            node[UNIT_GLIDE] = random.nextFloat() < 0.8f ? 0 : node[UNIT_GLIDE];
            node[HYDRO] = random.nextFloat() < 0.7f ? 0 : node[HYDRO];
            // a new part grows its parent's skin (mostly), and only a skeleton the lineage can make
            if (random.nextFloat() < 0.8f) {
                System.arraycopy(n, parent * NODE_FIELDS + SKIN, node, SKIN, SHELL_THICK + 1 - SKIN);
            } else {
                for (int s = SKIN; s < SHELL_THICK; s++) {
                    int cover = (s - SKIN) % Integument.COVERS;
                    boolean dermal = cover == Integument.SHELL || cover == Integument.SPINES;
                    if (dermal && (toolkit & Integument.T_DERMAL) == 0 && random.nextFloat() < 0.85f) node[s] = 0;
                }
            }
            node[SKELETON] = entryKind(random, toolkit);
            node[NODE_ID] = unique(innovations.bodyNode(parentId, count(c, FROM, parent)), n, NODE_FIELDS, NODE_ID, innovations);
            n = Arrays.copyOf(n, n.length + NODE_FIELDS);
            System.arraycopy(node, 0, n, nodeCount * NODE_FIELDS, NODE_FIELDS);
            c = append(c, randomConnection(random, parent, nodeCount, n, c, innovations));
            nodeCount++;
            connectionCount++;
            changed = true;
        }
        // a new connection between existing nodes (perhaps a node to itself: a repeat)
        if (random.nextDouble() < rate * 0.15 && connectionCount < MAX_CONNECTIONS) {
            c = append(c, randomConnection(random, random.nextInt(nodeCount), random.nextInt(nodeCount), n, c, innovations));
            connectionCount++;
            changed = true;
        }
        // a connection lost
        if (random.nextDouble() < rate * 0.1 && connectionCount > 0) {
            int k = random.nextInt(connectionCount);
            float[] shorter = new float[c.length - CONNECTION_FIELDS];
            System.arraycopy(c, 0, shorter, 0, k * CONNECTION_FIELDS);
            System.arraycopy(c, (k + 1) * CONNECTION_FIELDS, shorter, k * CONNECTION_FIELDS, c.length - (k + 1) * CONNECTION_FIELDS);
            c = shorter;
            changed = true;
        }
        // the mouth: kind, gape, teeth and jaw, gated by the toolkit
        float[] h = hard.clone();
        for (int f = MOUTH; f < HARD_FIELDS; f++) {
            // (a new kind of mouth is a rare innovation; teeth and a jaw appearing rarer than changing)
            if (random.nextDouble() >= rate * 0.5 * (f == MOUTH ? 0.1 : h[f] <= 0 ? 0.3 : 1)) continue;
            float v = drift(random, h[f], HARD_BOUNDS[f]);
            if (f == MOUTH && Math.round(v) == Mouth.TOOTHED && (toolkit & Integument.T_TEETH) == 0 && h[TEETH] < 1) continue;
            if ((f == TEETH || f == TOOTH_SIZE) && h[f] <= 0 && !Integument.teethAllowed(toolkit)) continue;
            if (f == JAW && h[f] <= 0 && !Integument.jawAllowed(toolkit)) continue;
            if (v != h[f]) {
                h[f] = v;
                changed = true;
            }
        }
        if (!changed) return this;
        Body child = new Body(n, c, h).reachable();
        // the toolkit: what the child expresses joins it; what it no longer expresses is lost now and then (the genes
        // for a structure decay when nothing selects for them)
        int kept = toolkit, now = child.expressed();
        for (int bit = 1; bit <= Integument.T_BONE; bit <<= 1) {
            if ((kept & bit) != 0 && (now & bit) == 0 && random.nextDouble() < rate * 0.02) kept &= ~bit;
        }
        child.hard[TOOLKIT] = kept | now;
        return child;
    }

    /** A kind for a skeleton appearing: the simplest the lineage has, or now and then any it can make. */
    private static int entryKind(RandomGenerator random, int toolkit) {
        int best = Integument.HYDROSTATIC;
        for (int k = Integument.HYDROSTATIC; k <= Integument.BONE; k++) if (Integument.allowed(k, toolkit) && (toolkit & Integument.bit(k)) != 0) best = k;
        if (random.nextFloat() < 0.3f) {
            int k = random.nextInt(Integument.KINDS);
            if (Integument.allowed(k, toolkit)) return k;
        }
        return best;
    }

    /**
     * A skeleton's kind changing: one step along hydrostatic, cartilage, bone, then bone to hollow, marrow or spongy
     * bone (and back), only to kinds the toolkit allows.
     */
    static int nextKind(RandomGenerator random, int kind, int toolkit) {
        int to = switch (kind) {
            case Integument.HYDROSTATIC -> Integument.CARTILAGE;
            case Integument.CARTILAGE -> random.nextBoolean() ? Integument.HYDROSTATIC : Integument.BONE;
            case Integument.BONE -> random.nextFloat() < 0.25f ? Integument.CARTILAGE : Integument.HOLLOW + random.nextInt(3);
            default -> Integument.BONE;
        };
        return Integument.allowed(to, toolkit) ? to : kind;
    }

    /**
     * How often a node field mutates, relative to the rest: a mineral skeleton appears rarely where there is none (an
     * innovation), and whether it is outside or inside, joined or free, changes rarely.
     */
    private static double fieldRate(int field, float value) {
        return switch (field) {
            case MINERAL -> value <= 0 ? 0.15 : 1;
            case FREE_BONE, SKELETON -> 0.1;
            // (an outer skeleton is now the shell cover: the flag stays in the layout, never set)
            case EXTERNAL -> 0;
            default -> 1;
        };
    }

    /** A node field's mutation: drift, but units also double or halve now and then (segments duplicated or lost). */
    private static float mutateNodeField(RandomGenerator random, int field, float v, float[] bounds, int toolkit) {
        if (field == SKELETON) return nextKind(random, Math.round(v), toolkit);
        if (field >= SKIN && field < SHELL_THICK && v <= 0.01f) {
            // a cover appearing on a surface (mineral in the skin is an innovation: rare)
            int cover = (field - SKIN) % Integument.COVERS;
            boolean dermal = cover == Integument.SHELL || cover == Integument.SPINES;
            if (dermal && random.nextFloat() > 0.15f) return v;
            return 0.02f + random.nextFloat() * 0.15f;
        }
        if (field == UNITS && random.nextFloat() < 0.3f) return Math.clamp(random.nextBoolean() ? v * 2 : Math.round(v / 2), bounds[0], bounds[1]);
        if (field == EXTERNAL || field == FREE_BONE) return 1 - v;
        if (field == MINERAL && v <= 0) return 0.05f + random.nextFloat() * 0.25f;
        return drift(random, v, bounds);
    }

    private static int count(float[] c, int field, int value) {
        int k = 0;
        for (int i = field; i < c.length; i += CONNECTION_FIELDS) if ((int) c[i] == value) k++;
        return k;
    }

    /** {@code id}, or a fresh one if the genome already uses it (the same innovation twice in one genome). */
    private static int unique(int id, float[] genes, int stride, int field, Innovations innovations) {
        for (int i = field; i < genes.length; i += stride) if ((int) genes[i] == id) return innovations.fresh();
        return id;
    }

    private static float[] append(float[] c, float[] connection) {
        float[] out = Arrays.copyOf(c, c.length + CONNECTION_FIELDS);
        System.arraycopy(connection, 0, out, c.length, CONNECTION_FIELDS);
        return out;
    }

    private static float[] randomConnection(RandomGenerator random, int from, int to, float[] n, float[] c, Innovations innovations) {
        float[] conn = new float[CONNECTION_FIELDS];
        for (int f = 0; f < CONNECTION_FIELDS; f++) conn[f] = uniform(random, CONNECTION_BOUNDS[f]);
        conn[FROM] = from;
        conn[TO] = to;
        conn[SCALE] = 0.6f + random.nextFloat() * 0.4f;
        conn[SYM] = random.nextFloat() < 0.6f ? 0 : random.nextFloat() < 0.6f ? 1 : 2 + random.nextInt(MAX_RADIAL - 1);
        conn[GLIDE] = random.nextFloat() < 0.8f ? 0 : conn[GLIDE];
        conn[RAMP] = 1 + random.nextFloat();
        conn[RELAX] = 1 + random.nextFloat();
        int same = 0;
        for (int i = 0; i < c.length; i += CONNECTION_FIELDS) if ((int) c[i + FROM] == from && (int) c[i + TO] == to) same++;
        int fromId = (int) n[from * NODE_FIELDS + NODE_ID], toId = (int) n[to * NODE_FIELDS + NODE_ID];
        conn[CONNECTION_ID] = unique(innovations.bodyConnection(fromId, toId, same), c, CONNECTION_FIELDS, CONNECTION_ID, innovations);
        return conn;
    }

    private static float uniform(RandomGenerator random, float[] bounds) {
        if (bounds[2] == 2) return 0;
        float v = bounds[0] + random.nextFloat() * (bounds[1] - bounds[0]);
        return bounds[2] == 1 ? Math.round(v) : v;
    }

    private static float drift(RandomGenerator random, float v, float[] bounds) {
        if (bounds[2] == 1) {
            v += random.nextBoolean() ? 1 : -1;
            return Math.clamp(v, bounds[0], bounds[1]);
        }
        return (float) Math.clamp(v + random.nextGaussian() * 0.12 * (bounds[1] - bounds[0]), bounds[0], bounds[1]);
    }

    /** This body without nodes unreachable from node 0 (renumbered) and the connections touching them. */
    Body reachable() {
        int count = nodeCount();
        boolean[] seen = new boolean[count];
        seen[0] = true;
        for (boolean grew = true; grew; ) {
            grew = false;
            for (int k = 0; k < connectionCount(); k++) {
                int a = (int) connection(k, FROM), b = (int) connection(k, TO);
                if (a < count && b < count && seen[a] && !seen[b]) {
                    seen[b] = true;
                    grew = true;
                }
            }
        }
        int[] renumber = new int[count];
        int kept = 0;
        for (int k = 0; k < count; k++) renumber[k] = seen[k] ? kept++ : -1;
        boolean dangling = false;
        for (int k = 0; k < connectionCount(); k++) {
            int a = (int) connection(k, FROM), b = (int) connection(k, TO);
            if (a >= count || b >= count || !seen[a] || !seen[b]) dangling = true;
        }
        if (kept == count && !dangling) return this;
        float[] n = new float[kept * NODE_FIELDS];
        for (int k = 0; k < count; k++) if (seen[k]) System.arraycopy(nodes, k * NODE_FIELDS, n, renumber[k] * NODE_FIELDS, NODE_FIELDS);
        float[] c = new float[connections.length];
        int kc = 0;
        for (int k = 0; k < connectionCount(); k++) {
            int a = (int) connection(k, FROM), b = (int) connection(k, TO);
            if (a >= count || b >= count || !seen[a] || !seen[b]) continue;
            System.arraycopy(connections, k * CONNECTION_FIELDS, c, kc * CONNECTION_FIELDS, CONNECTION_FIELDS);
            c[kc * CONNECTION_FIELDS + FROM] = renumber[a];
            c[kc * CONNECTION_FIELDS + TO] = renumber[b];
            kc++;
        }
        return new Body(n, Arrays.copyOf(c, kc * CONNECTION_FIELDS), hard);
    }

    /**
     * This body with every reference to a network node mapped: muscles' drive nodes and parts' size nodes (network
     * index to node ID and back, around recombination; old indices to today's on loading).
     */
    Body mapNetworkNodes(IntUnaryOperator map) {
        float[] n = nodes.clone(), c = connections.clone();
        for (int i = DRIVE_NODE; i < c.length; i += CONNECTION_FIELDS) c[i] = map.applyAsInt((int) c[i]);
        boolean any = c.length > 0;
        for (int i = SIZE_NODE; i < n.length; i += NODE_FIELDS) {
            if (n[i] < 0) continue;
            n[i] = map.applyAsInt((int) n[i]);
            any = true;
        }
        return any ? new Body(n, c, hard) : this;
    }

    // ---------------------------------------------------------------- recombination and distance

    /**
     * Recombines two bodies gene by gene, as NEAT does: nodes and connections with the same innovation ID come from
     * either parent at random; those only the first parent ({@code primary}, the egg's) has are kept; those only the
     * other has are kept half the time, with the nodes they need. Node 0 (the core) is the primary's. Within the caps.
     */
    static Body cross(Body primary, Body other, RandomGenerator random) {
        Map<Integer, Integer> otherNode = new HashMap<>(), otherConnection = new HashMap<>();
        for (int k = 0; k < other.nodeCount(); k++) otherNode.put(other.nodeId(k), k);
        for (int k = 0; k < other.connectionCount(); k++) otherConnection.put(other.connectionId(k), k);
        // nodes: the primary's, each matching one from either parent
        float[] n = new float[MAX_NODES * NODE_FIELDS];
        Map<Integer, Integer> childNode = new HashMap<>();
        int nc = 0;
        for (int k = 0; k < primary.nodeCount(); k++) {
            Integer o = otherNode.get(primary.nodeId(k));
            float[] src = o != null && random.nextBoolean() ? other.nodes : primary.nodes;
            System.arraycopy(src, (o != null && src == other.nodes ? o : k) * NODE_FIELDS, n, nc * NODE_FIELDS, NODE_FIELDS);
            childNode.put(primary.nodeId(k), nc++);
        }
        float[] c = new float[MAX_CONNECTIONS * CONNECTION_FIELDS];
        int cc = 0;
        // the primary's connections (matching ones from either parent)
        for (int k = 0; k < primary.connectionCount() && cc < MAX_CONNECTIONS; k++) {
            Integer o = otherConnection.get(primary.connectionId(k));
            boolean fromOther = o != null && random.nextBoolean();
            float[] src = fromOther ? other.connections : primary.connections;
            int at = (fromOther ? o : k) * CONNECTION_FIELDS;
            System.arraycopy(src, at, c, cc * CONNECTION_FIELDS, CONNECTION_FIELDS);
            Body owner = fromOther ? other : primary;
            Integer a = childNode.get(owner.nodeId((int) src[at + FROM])), b = childNode.get(owner.nodeId((int) src[at + TO]));
            if (a == null || b == null) {
                // the other parent's version points at a node the child lacks: use the primary's
                System.arraycopy(primary.connections, k * CONNECTION_FIELDS, c, cc * CONNECTION_FIELDS, CONNECTION_FIELDS);
                a = childNode.get(primary.nodeId((int) primary.connection(k, FROM)));
                b = childNode.get(primary.nodeId((int) primary.connection(k, TO)));
            }
            c[cc * CONNECTION_FIELDS + FROM] = a;
            c[cc * CONNECTION_FIELDS + TO] = b;
            cc++;
        }
        // the other's own connections, half of them, bringing their nodes
        java.util.Set<Integer> primaryConnections = new java.util.HashSet<>();
        for (int k = 0; k < primary.connectionCount(); k++) primaryConnections.add(primary.connectionId(k));
        for (int k = 0; k < other.connectionCount() && cc < MAX_CONNECTIONS; k++) {
            if (primaryConnections.contains(other.connectionId(k)) || !random.nextBoolean()) continue;
            int[] ends = {(int) other.connection(k, FROM), (int) other.connection(k, TO)};
            int[] mapped = new int[2];
            boolean fits = true;
            for (int e = 0; e < 2; e++) {
                Integer m = childNode.get(other.nodeId(ends[e]));
                if (m == null) {
                    if (nc >= MAX_NODES) {
                        fits = false;
                        break;
                    }
                    System.arraycopy(other.nodes, ends[e] * NODE_FIELDS, n, nc * NODE_FIELDS, NODE_FIELDS);
                    childNode.put(other.nodeId(ends[e]), m = nc++);
                }
                mapped[e] = m;
            }
            if (!fits) continue;
            System.arraycopy(other.connections, k * CONNECTION_FIELDS, c, cc * CONNECTION_FIELDS, CONNECTION_FIELDS);
            c[cc * CONNECTION_FIELDS + FROM] = mapped[0];
            c[cc * CONNECTION_FIELDS + TO] = mapped[1];
            cc++;
        }
        // the body-wide genes: each from either parent; the toolkit is both parents' (a hybrid carries both sets)
        float[] h = new float[HARD_FIELDS];
        for (int f = 0; f < HARD_FIELDS; f++) h[f] = random.nextBoolean() ? primary.hard[f] : other.hard[f];
        h[TOOLKIT] = (int) primary.hard[TOOLKIT] | (int) other.hard[TOOLKIT];
        Body child = new Body(Arrays.copyOf(n, nc * NODE_FIELDS), Arrays.copyOf(c, cc * CONNECTION_FIELDS), h).reachable();
        return child.equals(SINGLE) ? SINGLE : child;
    }

    /**
     * How two bodies differ: {genes only one has, genes in all (the larger body's count), summed parameter difference of
     * matching genes (each field as a share of its range), matching genes}.
     */
    static float[] compare(Body a, Body b) {
        Map<Integer, Integer> bn = new HashMap<>(), bc = new HashMap<>();
        for (int k = 0; k < b.nodeCount(); k++) bn.put(b.nodeId(k), k);
        for (int k = 0; k < b.connectionCount(); k++) bc.put(b.connectionId(k), k);
        int matching = 0;
        float diff = 0;
        for (int k = 0; k < a.nodeCount(); k++) {
            Integer o = bn.get(a.nodeId(k));
            if (o == null) continue;
            matching++;
            float d = 0;
            for (int f = 0; f < NODE_FIELDS; f++) {
                if (f != NODE_ID) d += Math.abs(a.node(k, f) - b.node(o, f)) / (NODE_BOUNDS[f][1] - NODE_BOUNDS[f][0]);
            }
            diff += d / (NODE_FIELDS - 1);
        }
        for (int k = 0; k < a.connectionCount(); k++) {
            Integer o = bc.get(a.connectionId(k));
            if (o == null) continue;
            matching++;
            float d = 0;
            for (int f = FACE; f < CONNECTION_FIELDS; f++) {
                if (f == DRIVE_NODE || f == CONNECTION_ID) continue;
                d += Math.abs(a.connection(k, f) - b.connection(o, f)) / (CONNECTION_BOUNDS[f][1] - CONNECTION_BOUNDS[f][0]);
            }
            diff += d / (CONNECTION_FIELDS - FACE - 2);
        }
        // the mouth genes, as one more matching gene (the toolkit is history, not a parameter)
        float d = 0;
        for (int f = MOUTH; f < HARD_FIELDS; f++) d += Math.abs(a.hard[f] - b.hard[f]) / (HARD_BOUNDS[f][1] - HARD_BOUNDS[f][0]);
        diff += d / (HARD_FIELDS - MOUTH);
        matching++;
        int genesA = a.nodeCount() + a.connectionCount() + 1, genesB = b.nodeCount() + b.connectionCount() + 1;
        return new float[]{genesA + genesB - 2 * matching, Math.max(genesA, genesB), diff, matching};
    }

    // ---------------------------------------------------------------- saving

    /** Flat form: node count, connection count, node genes, connection genes, the body-wide genes. */
    float[] encode() {
        float[] out = new float[2 + nodes.length + connections.length + HARD_FIELDS];
        out[0] = nodeCount();
        out[1] = connectionCount();
        System.arraycopy(nodes, 0, out, 2, nodes.length);
        System.arraycopy(connections, 0, out, 2 + nodes.length, connections.length);
        System.arraycopy(hard, 0, out, 2 + nodes.length + connections.length, HARD_FIELDS);
        return out;
    }

    /**
     * Reads {@link #encode} from {@code in} at {@code at}, clamping every gene to its bounds; SINGLE if malformed.
     * {@code nodeFields} gives the layout it was saved in: {@link #NODE_FIELDS} (today's), {@link #V9_NODE_FIELDS}
     * (formats -5 to -9, before tissue, units, hydrostatic muscles and glide: soft tissue, one unit, no stretching, which
     * the defaults give, so old bodies behave as they did), {@link #V4_NODE_FIELDS} (before development: parts keep a
     * fixed size) or {@link #LEGACY_NODE_FIELDS} (before fat and innovation IDs, 22 connection fields: fat takes the
     * defaults, node 0 the core's ID, the rest fresh IDs). Network references of the two oldest layouts are mapped with
     * {@code networkMap} (indices moved when sensors and outputs were added).
     */
    static Body decode(float[] in, int at, int nodeFields, Innovations innovations, IntUnaryOperator networkMap) {
        if (at + 2 > in.length) return SINGLE;
        boolean legacy = nodeFields == LEGACY_NODE_FIELDS;
        int nodeCount = (int) in[at], connectionCount = (int) in[at + 1];
        int nf = nodeFields, cf = connectionFields(nodeFields);
        if (nodeCount < 1 || nodeCount > MAX_NODES || connectionCount < 0 || connectionCount > MAX_CONNECTIONS
                || at + encodedLength(in, at, nodeFields) > in.length) return SINGLE;
        float[] n = new float[nodeCount * NODE_FIELDS], c = new float[connectionCount * CONNECTION_FIELDS];
        for (int k = 0; k < nodeCount; k++) {
            System.arraycopy(in, at + 2 + k * nf, n, k * NODE_FIELDS, nf);
            if (nf < V9_NODE_FIELDS) {
                n[k * NODE_FIELDS + SIZE_NODE] = -1;
                n[k * NODE_FIELDS + SIZE_MIN] = 1;
            }
            if (nf < V11_NODE_FIELDS) System.arraycopy(NEW_NODE_DEFAULTS, 0, n, k * NODE_FIELDS + WATER, NEW_NODE_DEFAULTS.length);
            // (before format -12: founders' skin, an outer skeleton turned into a shell, inner mineral as solid bone)
            if (nf < NODE_FIELDS) skinDefaults(n, k * NODE_FIELDS);
            if (legacy) {
                n[k * NODE_FIELDS + FAT_CAP] = FAT_CAP_DEFAULT;
                n[k * NODE_FIELDS + FAT_IN] = FAT_RATE_DEFAULT;
                n[k * NODE_FIELDS + FAT_OUT] = FAT_RATE_DEFAULT;
                n[k * NODE_FIELDS + NODE_ID] = k == 0 ? Innovations.BODY_ROOT : innovations.fresh();
            }
        }
        int cAt = at + 2 + nodeCount * nf;
        for (int k = 0; k < connectionCount; k++) {
            System.arraycopy(in, cAt + k * cf, c, k * CONNECTION_FIELDS, cf);
            if (legacy) {
                int from = Math.clamp((int) c[k * CONNECTION_FIELDS + FROM], 0, nodeCount - 1), to = Math.clamp((int) c[k * CONNECTION_FIELDS + TO], 0, nodeCount - 1);
                c[k * CONNECTION_FIELDS + CONNECTION_ID] = innovations.bodyConnection((int) n[from * NODE_FIELDS + NODE_ID], (int) n[to * NODE_FIELDS + NODE_ID], k);
            }
            if (nf < V9_NODE_FIELDS) c[k * CONNECTION_FIELDS + DRIVE_NODE] = networkMap.applyAsInt((int) c[k * CONNECTION_FIELDS + DRIVE_NODE]);
            if (cf < CONNECTION_FIELDS) c[k * CONNECTION_FIELDS + LIGAMENT] = LIGAMENT_DEFAULT;
        }
        float[] h = HARD_DEFAULT.clone();
        if (nf == NODE_FIELDS) {
            System.arraycopy(in, cAt + connectionCount * cf, h, 0, HARD_FIELDS);
            for (int f = 0; f < HARD_FIELDS; f++) h[f] = Math.clamp(h[f], HARD_BOUNDS[f][0], HARD_BOUNDS[f][1]);
        }
        for (int k = 0; k < n.length; k++) n[k] = Math.clamp(n[k], NODE_BOUNDS[k % NODE_FIELDS][0], NODE_BOUNDS[k % NODE_FIELDS][1]);
        for (int k = 0; k < c.length; k++) {
            int f = k % CONNECTION_FIELDS;
            float max = f == FROM || f == TO ? nodeCount - 1 : CONNECTION_BOUNDS[f][1];
            c[k] = Math.clamp(c[k], CONNECTION_BOUNDS[f][0], max);
        }
        if (c.length == 0 && Arrays.equals(n, SINGLE.nodes) && Arrays.equals(h, SINGLE.hard)) return SINGLE;
        Body body = new Body(n, c, h).reachable();
        // (older bodies: the toolkit from what they already express, so their lineage can go on from there)
        if (nf < NODE_FIELDS) body.hard[TOOLKIT] = body.expressed();
        return body;
    }

    /** Connection fields of the layout with {@code nodeFields} node fields. */
    static int connectionFields(int nodeFields) {
        return nodeFields == LEGACY_NODE_FIELDS ? LEGACY_CONNECTION_FIELDS : nodeFields < V11_NODE_FIELDS ? V9_CONNECTION_FIELDS
                : nodeFields < NODE_FIELDS ? V11_CONNECTION_FIELDS : CONNECTION_FIELDS;
    }

    /** Length of a saved body at {@code at} in the layout with {@code nodeFields} node fields (for readers skipping past it). */
    static int encodedLength(float[] in, int at, int nodeFields) {
        return 2 + (int) in[at] * nodeFields + (int) in[at + 1] * connectionFields(nodeFields) + (nodeFields == NODE_FIELDS ? HARD_FIELDS : 0);
    }

    /** Length of {@link #encode} (for readers skipping past it). */
    int encodedLength() {
        return 2 + nodes.length + connections.length + HARD_FIELDS;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Body b && Arrays.equals(nodes, b.nodes) && Arrays.equals(connections, b.connections) && Arrays.equals(hard, b.hard);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * Arrays.hashCode(nodes) + Arrays.hashCode(connections)) + Arrays.hashCode(hard);
    }

    /** One line, for {@code /serilis organisms inspect}. */
    public String describe(int maxParts) {
        StringBuilder sb = new StringBuilder();
        if (connectionCount() == 0) {
            sb.append("one part");
        } else {
            sb.append(phenotype(maxParts).parts()).append(" parts from ").append(nodeCount()).append(" nodes:");
            for (int k = 0; k < nodeCount(); k++) {
                sb.append(String.format(Locale.ROOT, " n%d[%.2fx%.2fx%.2f, x%d, fat %.2f%s]", k, node(k, HX) * 2, node(k, HY) * 2, node(k, HZ) * 2,
                        (int) node(k, LIMIT), node(k, FAT_CAP), tissue(k)));
            }
            for (int k = 0; k < connectionCount(); k++) {
                int sym = (int) connection(k, SYM);
                sb.append(String.format(Locale.ROOT, " n%d>n%d(%s, %s %.2f/t%.2f)", (int) connection(k, FROM), (int) connection(k, TO),
                        sym == 0 ? "single" : sym == 1 ? connection(k, GLIDE) != 0 ? "glide" : "mirrored" : "radial x" + sym,
                        Drive.values()[(int) connection(k, DRIVE)].name().toLowerCase(Locale.ROOT)
                                + (connection(k, DRIVE) == Drive.RHYTHM.ordinal() ? " node " + (int) connection(k, DRIVE_NODE) : ""),
                        connection(k, GAIN), connection(k, THRESHOLD)));
            }
        }
        if (connectionCount() == 0) sb.append(String.format(Locale.ROOT, " (fat %.2f%s)", node(0, FAT_CAP), tissue(0)));
        // skin per node, the mouth and the lineage's toolkit (format -12)
        float[] f = new float[Integument.COVERS * 2];
        for (int k = 0; k < nodeCount(); k++) {
            Integument.fractions(this, k, SKIN, f, 0);
            Integument.fractions(this, k, SOLE_SKIN, f, Integument.COVERS);
            sb.append(String.format(Locale.ROOT, " | n%d skin [%s] sole [%s]", k, Integument.describeCovers(f, 0), Integument.describeCovers(f, Integument.COVERS)));
        }
        sb.append(String.format(Locale.ROOT, " | mouth %s, gape %.2f%s%s | toolkit: %s", Mouth.NAMES[Math.round(hard[MOUTH])], hard[GAPE],
                hard[TEETH] >= 1 ? String.format(Locale.ROOT, ", %d teeth (%.2f)", Math.round(hard[TEETH]), hard[TOOTH_SIZE]) : "",
                hard[JAW] > 0.01f ? String.format(Locale.ROOT, ", jaw %.2f", hard[JAW]) : "", Integument.describeToolkit(toolkit())));
        return sb.toString();
    }

    /** A node's tissue, units and hydrostatic muscle, where they aren't the plain defaults (for {@link #describe}). */
    private String tissue(int k) {
        StringBuilder sb = new StringBuilder();
        if (node(k, WATER) > 0.05f) sb.append(String.format(Locale.ROOT, ", water %.2f", node(k, WATER)));
        if (node(k, MINERAL) > 0) {
            sb.append(String.format(Locale.ROOT, ", %s %.2f%s%s", node(k, EXTERNAL) >= 0.5f ? "mineral" : Integument.KIND_NAMES[Math.round(node(k, SKELETON))],
                    node(k, MINERAL), node(k, EXTERNAL) >= 0.5f ? " outside" : "", node(k, FREE_BONE) >= 0.5f ? " free" : ""));
        }
        int units = Math.round(node(k, UNITS));
        if (units > 1) {
            sb.append(String.format(Locale.ROOT, ", %d units%s%s", units, node(k, UNIT_GLIDE) > 0 ? " gliding" : "",
                    node(k, UNIT_GROWTH) > 0 ? String.format(Locale.ROOT, " (%.0f%% added growing)", node(k, UNIT_GROWTH) * 100) : ""));
        }
        if (node(k, HYDRO) != 0) sb.append(String.format(Locale.ROOT, ", %s muscle %.2f", node(k, HYDRO) > 0 ? "circular" : "longitudinal", Math.abs(node(k, HYDRO))));
        return sb.toString();
    }
}
