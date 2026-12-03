package net.github.claraworlddom.serilis.common.organisms;

/**
 * Muscle control before nervous systems, the only kind organisms have yet. What biology allows without neurons:
 * <ul>
 *     <li><b>Slow</b>: contraction ramps over at least {@value #RAMP} ticks (3 s) and relaxes over at least
 *     {@value #RELAX} (8 s), like a sponge's contractions; genes can only make muscles slower than that.</li>
 *     <li><b>Local</b>: a muscle responds only to what its own part senses (touch, flow past it, chemicals) or to the
 *     gene network's activity, read as a slow rhythm.</li>
 *     <li><b>Conducted</b>: the gene network runs in the body's core; its signal reaches a joint through the tissue,
 *     one joint at a time (a lag of about {@value #CONDUCTION} ticks per joint from the core), and a contracting
 *     muscle excites the muscles sharing a part with it the same slow way (epithelial conduction). Distant parts can't
 *     contract in step.</li>
 * </ul>
 * Cilia stay the main way these organisms move; muscles bend, flap and row slowly.
 */
public final class PreNeuralControl implements MuscleControl {
    public static final PreNeuralControl INSTANCE = new PreNeuralControl();
    public static final int RAMP = 60, RELAX = 160, CONDUCTION = 20;

    private PreNeuralControl() {
    }

    @Override
    public int minRampTicks() {
        return RAMP;
    }

    @Override
    public int minRelaxTicks() {
        return RELAX;
    }

    @Override
    public void excite(Phenotype body, BodyState state, float[] network, int offset, int nodes) {
        if (body.hydro[0] != 0) {
            // the core's own (hydrostatic) muscle: excited by its children's contractions, conducted through the tissue
            float neighbour = 0;
            for (int k : body.neighbours[0]) neighbour = Math.max(neighbour, state.activation[k]);
            state.conducted[0] += (0.9f * neighbour - state.conducted[0]) / CONDUCTION;
            state.excitation[0] = state.conducted[0];
        }
        for (int j = 1; j < body.n; j++) {
            // the network's activity, reaching this joint from the core through the tissue
            int node = body.driveNode[j];
            float source = node < nodes ? network[offset + node] : 0;
            state.rhythm[j] += (source - state.rhythm[j]) / (CONDUCTION * body.depth[j]);
            // a contracting neighbour's signal, spreading cell to cell
            float neighbour = 0;
            for (int k : body.neighbours[j]) neighbour = Math.max(neighbour, state.activation[k]);
            state.conducted[j] += (body.coupling[j] * neighbour - state.conducted[j]) / CONDUCTION;
            float sensed = switch (body.drive[j]) {
                case 0 -> state.touch[j];
                case 1 -> state.flow[j];
                case 2 -> state.chemical[j];
                default -> state.rhythm[j];
            };
            float t = body.threshold[j];
            float local = sensed > t ? Math.min(1, body.gain[j] * (sensed - t) / (1 - t)) : 0;
            state.excitation[j] = Math.max(local, state.conducted[j]);
        }
    }
}
