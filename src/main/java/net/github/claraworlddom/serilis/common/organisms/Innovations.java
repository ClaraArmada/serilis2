package net.github.claraworlddom.serilis.common.organisms;

import java.util.HashMap;
import java.util.Map;

/**
 * Historical markings, as in NEAT (Stanley and Miikkulainen, 2002): every gene-network node and link, and every body
 * node and connection, carries an innovation ID given when that structure first appears. Recombination lines genes up
 * by ID, and genome distance counts the genes one parent has and the other lacks.
 * <ul>
 *     <li>The same structural mutation appearing again (the same link between the same nodes, the same link split by a
 *     new node, the same body part grown off the same parent) gets the same ID, so lineages that evolve it
 *     independently still align.</li>
 *     <li>Fixed structures have reserved IDs, shared by every lineage: the network's sensors and outputs (their
 *     index), links between them ({@link #fixedLink}), the demonstration founders' rhythm and body parts.</li>
 *     <li>One registry per population, saved with it. IDs stay below 2<sup>24</sup>, so they fit exactly in the float
 *     arrays genomes are saved as.</li>
 * </ul>
 */
public final class Innovations {
    /** The first ID handed out; below are reserved. */
    static final int FIRST = 10_000, LIMIT = 1 << 24;
    // reserved
    static final int RHYTHM_NODE = 3000, RHYTHM_LINKS = 3001, BODY_ROOT = 4000, BODY_PRESET_NODES = 4001, BODY_PRESET_CONNECTIONS = 4100,
            SEX_SWITCH = 5000, FOUNDER_OPENING = 5100, FOUNDER_STOMACH = 5150, FOUNDER_HEART = 5151, FIXED_LINKS = 5200;
    /** A registry for code that has no population at hand (tests, tools). */
    static final Innovations DETACHED = new Innovations();

    private int next = FIRST;
    private final Map<Long, Integer> table = new HashMap<>();

    /** Links between fixed nodes (and their repeats): reserved, the same everywhere (room for 32 fixed nodes, below {@link #FIRST}). */
    static int fixedLink(int fromId, int toId, int occurrence) {
        return FIXED_LINKS + ((fromId * 32 + toId) * 4 + Math.min(occurrence, 3));
    }

    private int lookup(long key) {
        Integer id = table.get(key);
        if (id != null) return id;
        int fresh = fresh();
        if (table.size() < 500_000) table.put(key, fresh);
        return fresh;
    }

    /** A brand-new ID. */
    synchronized int fresh() {
        if (next >= LIMIT - 1) next = FIRST; // a wrap after 16 million innovations; old ones are long gone
        return next++;
    }

    /** A network link from node {@code fromId} to {@code toId}, the {@code occurrence}-th between them in a genome. */
    synchronized int link(int fromId, int toId, int occurrence) {
        if (fromId < Genome.FIXED && toId < Genome.FIXED && occurrence < 4) return fixedLink(fromId, toId, occurrence);
        return lookup(1L << 60 | (long) fromId << 34 | (long) toId << 8 | Math.min(occurrence, 255));
    }

    /** A hidden network node inserted into link {@code linkId}. */
    synchronized int split(int linkId) {
        return lookup(2L << 60 | linkId);
    }

    /** A copy of switch gene {@code switchId} (gene duplication). */
    synchronized int duplicate(int switchId) {
        return lookup(5L << 60 | switchId);
    }

    /** A body node grown off body node {@code parentId}, its {@code occurrence}-th new child there. */
    synchronized int bodyNode(int parentId, int occurrence) {
        return lookup(3L << 60 | (long) parentId << 8 | Math.min(occurrence, 255));
    }

    /** A body connection from body node {@code fromId} to {@code toId}, the {@code occurrence}-th between them. */
    synchronized int bodyConnection(int fromId, int toId, int occurrence) {
        return lookup(4L << 60 | (long) fromId << 34 | (long) toId << 8 | Math.min(occurrence, 255));
    }

    // ---------------------------------------------------------------- saving

    /** Flat form: next ID, then (key high, key low, id) triples. */
    public synchronized int[] save() {
        int[] out = new int[1 + table.size() * 3];
        out[0] = next;
        int k = 1;
        for (var e : table.entrySet()) {
            out[k++] = (int) (e.getKey() >>> 32);
            out[k++] = (int) (long) e.getKey();
            out[k++] = e.getValue();
        }
        return out;
    }

    public synchronized void load(int[] in) {
        table.clear();
        if (in.length == 0) return;
        next = Math.max(FIRST, in[0]);
        for (int k = 1; k + 2 < in.length; k += 3) table.put((long) in[k] << 32 | (in[k + 1] & 0xFFFFFFFFL), in[k + 2]);
    }

    public synchronized int size() {
        return table.size();
    }
}
