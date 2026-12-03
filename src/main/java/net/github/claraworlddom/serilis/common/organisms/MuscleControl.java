package net.github.claraworlddom.serilis.common.organisms;

/**
 * How muscles are told to contract: the one interface between control and body, the same with or without neurons.
 * A control sets each joint's excitation (0..1) in {@link BodyState#excitation}; the muscle itself (shared code, in
 * {@link BodyPhysics}) turns excitation into activation, no faster than the control's limits allow, and activation into
 * force and energy cost. Evolving neurons will swap the control ({@link PreNeuralControl} now; a neuron controller
 * later) without changing the body or the muscles.
 */
public interface MuscleControl {
    /** Fewest ticks for a muscle to reach most of a contraction (the activation's time constant rising). */
    int minRampTicks();

    /** Fewest ticks for a muscle to relax (the activation's time constant falling). */
    int minRelaxTicks();

    /**
     * Sets every joint's excitation from what the parts sense and the gene network's node activities
     * ({@code network[offset .. offset + nodes)}), once per tick.
     */
    void excite(Phenotype body, BodyState state, float[] network, int offset, int nodes);
}
