package net.github.claraworlddom.serilis.common.organisms;

/**
 * Water physics for jointed organisms. No fluid simulation: every part feels drag on its faces, and the body moves as
 * the sum of those forces says.
 * <ul>
 *     <li><b>Muscles</b>: each joint is a hinge with a spring whose rest angle the muscle sets (between the relaxed and
 *     contracted angles, by its activation). Activation follows the control's excitation, no faster than the
 *     control allows ({@link MuscleControl}). Holding a contraction costs energy: activation × strength × surface ×
 *     metabolism.</li>
 *     <li><b>Drag</b>: for each part and each of its three axes, the face across that axis meets the water with its
 *     area and its velocity along the axis (the part's own motion, the body's, minus the current), and is pushed back
 *     by {@code area × (LINEAR × v + QUADRATIC × v|v|)}. At these sizes water drag is almost all the quadratic
 *     term; it is also what makes a fast power stroke and a slow recovery give net thrust (with drag linear in speed
 *     alone, any back-and-forth stroke goes nowhere, however it is timed: the scallop theorem).</li>
 *     <li><b>Body</b>: internal motion keeps the centre of mass still (the pose is centred on it); the drag forces'
 *     sum moves the body (solved semi-implicitly, so thin fins with large faces and little mass stay stable) and
 *     their torques turn it.</li>
 *     <li><b>Carried along</b>: the current carries every part alike, and cilia and buoyancy (fat against tissue)
 *     give the body a slip speed through the water, as for one-part organisms. Both move the body directly; the
 *     physics computes only what the muscles add on top ({@link BodyState#velocity}), so with still muscles a jointed
 *     body moves exactly as a one-part organism would, and the simplified model can stand in for it exactly. Each
 *     part's buoyancy still turns the body when the centre of buoyancy and the centre of mass part ways.</li>
 *     <li><b>Contact</b> ({@link #collide}): every part collides with solid blocks, with friction and a little
 *     restitution, through impulses on the whole body (so a fin touching the ground moves and turns all of it). Contact
 *     only takes motion away: pushing off the ground works only through the muscles, which pay for it. A part found
 *     inside a block is pushed out the shortest way.</li>
 * </ul>
 * Away from players a simplified model replaces this ({@link #simplified}): one body moving with its recent average
 * muscle-driven swimming and spin (or, before it has any, a per-body calibration), with the same average cost.
 */
public final class BodyPhysics {
    static final float LINEAR = 0.00001f, QUADRATIC = 0.5f, ADDED_MASS = 1.5f, MUSCLE_COST = 0.002f;
    static final float CALIBRATION_SIZE = 0.25f;
    /** Gravity (9.8 m/s² in blocks per tick²): what fat's buoyancy pushes against. */
    static final float GRAVITY = 9.8f / 400;
    /** How quickly the averages for the simplified model follow the full one (per tick). */
    static final float AVERAGE = 1 / 400f;
    /** Scratch per part: arm (world, 3), velocity through the water apart from the body's own (3), face normals (9), drag coefficients (3). */
    private static final int STRIDE = 18;
    /** Reused 3×3 matrices: joint, local, body orientation, part in the world. */
    private static final ThreadLocal<Work> WORK = ThreadLocal.withInitial(Work::new);
    /**
     * The last thread's work arrays, kept at hand: bodies are ticked on one thread (the server's), and asking the
     * thread-local every call cost more than the arithmetic it fed.
     */
    private static volatile Work last;

    /** Work arrays of one thread. */
    private static final class Work {
        final Thread owner = Thread.currentThread();
        final float[][] matrices = {new float[9], new float[9], new float[9], new float[9]};
        float[] scratch = new float[64 * STRIDE];
        final float[] dist = new float[6];
        float[] load = new float[64 * 6];
        int[] sampleStart = new int[65];
        final float[] halves = new float[64 * 3];
    }

    private static Work work() {
        Work w = last;
        if (w != null && w.owner == Thread.currentThread()) return w;
        w = WORK.get();
        last = w;
        return w;
    }

    private BodyPhysics() {
    }

    /** Smallest developed size a part is given in the physics (a part grown from nothing starts as a speck). */
    static final float MIN_SCALE = 0.01f;

    /**
     * Each part's extents now ({@link BodyState#dim}): its developed size, the share of its repeated units grown (along
     * its x) and its hydrostatic stretch (longer and thinner, or shorter and thicker, at the same volume).
     */
    static void shape(Phenotype ph, BodyState st) {
        for (int p = 0; p < ph.n; p++) {
            float k = Math.max(MIN_SCALE, st.scale[p]), l = st.stretch[p], t = l == 1 ? 1 : (float) (1 / Math.sqrt(l));
            st.dim[p * 3] = k * l * st.unitShare[p];
            st.dim[p * 3 + 1] = k * t;
            st.dim[p * 3 + 2] = k * t;
        }
    }

    /** Builds the pose (body frame, centred on the centre of mass) from the joint angles and the parts' shapes. */
    static void pose(Phenotype ph, BodyState st) {
        shape(ph, st);
        float[] dim = st.dim;
        float[][] mats = work().matrices;
        float[] pos = st.position, rot = st.rotation, joint = mats[0], local = mats[1];
        Phenotype.identity(rot, 0);
        pos[0] = pos[1] = pos[2] = 0;
        for (int p = 1; p < ph.n; p++) {
            int par = ph.parent[p];
            Phenotype.rotation(ph.axis, p * 3, st.angle[p], joint, 0);
            Phenotype.mul(ph.base, p * 9, joint, 0, local, 0);
            Phenotype.mul(rot, par * 9, local, 0, rot, p * 9);
            // the attachment point moves with the parent's shape (developed size, units, stretch), the anchor with the child's
            float ax = ph.attach[p * 3] * dim[par * 3], ay = ph.attach[p * 3 + 1] * dim[par * 3 + 1], az = ph.attach[p * 3 + 2] * dim[par * 3 + 2];
            float bx = ph.anchor[p * 3] * dim[p * 3], by = ph.anchor[p * 3 + 1] * dim[p * 3 + 1], bz = ph.anchor[p * 3 + 2] * dim[p * 3 + 2];
            for (int r = 0; r < 3; r++) {
                float viaParent = rot[par * 9 + r * 3] * ax + rot[par * 9 + r * 3 + 1] * ay + rot[par * 9 + r * 3 + 2] * az;
                float back = rot[p * 9 + r * 3] * bx + rot[p * 9 + r * 3 + 1] * by + rot[p * 9 + r * 3 + 2] * bz;
                pos[p * 3 + r] = pos[par * 3 + r] + viaParent - back;
            }
        }
        // centre of mass: each part's tissue (as dense as water, mineral denser) and its fat (lighter)
        float cx = 0, cy = 0, cz = 0, mass = 0;
        for (int p = 0; p < ph.n; p++) {
            float m = partMass(ph, st, p);
            cx += m * pos[p * 3];
            cy += m * pos[p * 3 + 1];
            cz += m * pos[p * 3 + 2];
            mass += m;
        }
        cx /= mass;
        cy /= mass;
        cz /= mass;
        for (int p = 0; p < ph.n; p++) {
            pos[p * 3] -= cx;
            pos[p * 3 + 1] -= cy;
            pos[p * 3 + 2] -= cz;
        }
    }

    /** A part's mass (share of size cubed, water 1): tissue (mineral heavier) and fat. */
    static float partMass(Phenotype ph, BodyState st, int p) {
        return volume(ph, st, p) * ph.density[p] + Population.FAT_DENSITY * st.fatShare[p];
    }

    /** How fast a hydrostatic part's shape follows its muscles (share of the way per tick: fluid moving inside it). */
    static final float HYDRO_RATE = 0.15f;
    /** Share of a muscle's work watery tissue (mesoglea) gives back by springing back on its own (elastic recoil). */
    static final float ELASTIC = 0.4f;
    /** How far past its muscle's range a joint between articulated skeletal elements can be pushed (radians). */
    static final float JOINT_PLAY = 0.2f;

    // ---------------------------------------------------------------- broken joints (3 December 2026)

    /**
     * A broken joint's remaining stiffness (torn tissue still holds the part on, limply) and a broken part's bending
     * stiffness against an intact one's.
     */
    static final float LIMP = 0.002f, BROKEN_RIGIDITY = 0.1f;
    /** A turgor-walled joint's strength against a flexible one's (cellulose walls bear load). */
    static final float WALL_STRENGTH = 5;
    /** How long an impact lasts (ticks): its impulse over this is the moment the joint takes. */
    static final float IMPACT_TICKS = 4;

    /**
     * The moment a joint takes before it breaks: its strength per unit section ({@link Phenotype#jointSigma}: soft
     * tissue, the skeletons meeting there, ligaments) × width × thickness² of the part at the joint (a beam's fracture
     * moment goes with its section modulus), less where the skeleton's labile mineral has been drawn on.
     */
    static float breakMoment(Phenotype ph, BodyState st, int p, float s) {
        float a = 2 * ph.half[p * 3 + 1] * st.dim[p * 3 + 1] * s, b = 2 * ph.half[p * 3 + 2] * st.dim[p * 3 + 2] * s;
        float w = Math.max(a, b), t = Math.min(a, b);
        return ph.jointSigma[p] * w * t * t * (1 - 0.5f * st.weakness) * (st.rigid ? WALL_STRENGTH : 1);
    }

    /**
     * A load on a joint (a moment, force × blocks): past what it takes ({@link #breakMoment}) the joint breaks, goes
     * limp and is marked for the population (the wound, healing). Returns whether it broke now.
     */
    static boolean stress(Phenotype ph, BodyState st, int p, float moment, float s) {
        if (p <= 0 || st.fracture[p] > 0 || Math.abs(moment) <= breakMoment(ph, st, p, s)) return false;
        st.fracture[p] = 1;
        if (p < 64) st.newBreaks |= 1L << p;
        st.activation[p] = 0;
        return true;
    }
    /** The stiffest a joint's spring may be (per tick squared): stiffer would be unstable at one step a tick. */
    static final float MAX_SPRING = 0.5f;
    /** A rigid cell wall's stiffening of tissue against bending (turgor-walled tissue: stalks and blades bear load). */
    static final float WALL_RIGIDITY = 20;

    /**
     * Muscles for one tick (shared by both models): excitation to activation to joint motion and hydrostatic stretch;
     * returns the energy cost.
     * <ul>
     *     <li><b>Joints</b>: a spring whose rest angle the muscle sets, its stiffness from the stiffness and strength
     *     genes, the part's size, fat, condition and damage; watery (jelly) parts have weak muscles but spring back by
     *     themselves (elastic recoil: part of the work comes back free); skeletal elements meeting across a joint make
     *     it stiffer (a lever) and stop it past its range (joint limits). The joint also gives under its load
     *     ({@link BodyState#sag}).</li>
     *     <li><b>Hydrostatic muscles</b> (worms, anemones, early bilaterians): a part with circular muscle lengthens
     *     and thins as it is excited, one with longitudinal muscle shortens and thickens, at constant volume (fluid
     *     inside: a hydrostatic skeleton). The same excitation drives them (the core's comes from its children); they
     *     cost energy and wear as joints' muscles do. An outer skeleton holds a part's shape (a tube can't stretch).</li>
     * </ul>
     */
    static float muscles(Phenotype ph, BodyState st, MuscleControl control, float[] network, int offset, int nodes, float s, float metabolism) {
        control.excite(ph, st, network, offset, nodes);
        float cost = 0;
        for (int j = 0; j < ph.n; j++) {
            if (j == 0 && ph.hydro[0] == 0) continue;
            // (a rigid wall doesn't contract; a broken joint's muscle pulls on nothing)
            float e = st.rigid || st.fracture[j] > 0 ? 0 : st.excitation[j], a = st.activation[j];
            float tau = e > a ? control.minRampTicks() * Math.max(1, ph.ramp[j]) : control.minRelaxTicks() * Math.max(1, ph.relax[j]);
            a += (e - a) / tau;
            st.activation[j] = a;
            float w = ph.water[j], recoil = 1 - ELASTIC * w, condition = st.condition[j];
            if (ph.hydro[j] != 0) {
                float range = ph.hydroRange[j] * (1 - ph.shell[j]); // (a shell holds the part's shape)
                float drive = ph.hydro[j] * a * st.strength[j] * (1 - 0.6f * condition);
                float target = (float) Math.pow(1 + range, drive);
                st.stretch[j] += (target - st.stretch[j]) * HYDRO_RATE;
                cost += a * Math.abs(ph.hydro[j]) * (1 + condition) * recoil;
            }
            if (j == 0) continue;
            float strength = ph.strength[j];
            cost += a * strength * recoil;
            // a spring whose rest angle the muscle sets
            // a fat part is heavier to move: the muscle pulls it round more slowly and pays more for it
            // (and a shelled or boned one, its hard parts)
            float load = ph.density[j] + st.fatShare[j] / Math.max(1e-6f, volume(ph, st, j));
            cost += a * strength * (load - 1);
            // a smaller (or stretched thinner) part has a thinner muscle (its cross-section); one in poor condition
            // (resorbing) is weaker still and works harder
            float section = st.dim[j * 3 + 1] * st.dim[j * 3 + 2];
            cost += a * strength * condition;
            float art = ph.articulation[j];
            float target = ph.relaxed[j] + a * (ph.contracted[j] - ph.relaxed[j]) + st.sag[j];
            float k = ph.stiffness[j] * strength / load * section * (1 - 0.6f * condition) * st.strength[j] * (1 - 0.7f * w) * (1 + 3 * art);
            // watery tissue springs back towards rest by itself, faster than the muscle relaxes
            if (w > 0 && (target - ph.relaxed[j]) * (st.angle[j] - target) > 0) k *= 1 + 2 * w;
            boolean broken = st.fracture[j] > 0;
            if (broken) {
                // limp: torn tissue holds the part on loosely, round where its load leaves it
                k = LIMP;
                target = st.sag[j];
            }
            k = Math.min(MAX_SPRING, k);
            st.angleSpeed[j] += k * (target - st.angle[j]) - 2 * (float) Math.sqrt(k) * st.angleSpeed[j];
            float angle = Math.clamp(st.angle[j] + st.angleSpeed[j], -1.6f, 1.6f);
            if (art > 0.2f && !broken) {
                // bones meeting across the joint stop it a little past the muscle's range; stopped hard, the joint
                // takes the part's momentum (overextension can break it)
                float lo = Math.min(ph.relaxed[j], ph.contracted[j]) - JOINT_PLAY, hi = Math.max(ph.relaxed[j], ph.contracted[j]) + JOINT_PLAY;
                if (angle < lo || angle > hi) {
                    angle = Math.clamp(angle, lo, hi);
                    float l = ph.half[j * 3] * st.dim[j * 3] * s;
                    stress(ph, st, j, partMass(ph, st, j) * s * s * s * l * l * Math.abs(st.angleSpeed[j]) / IMPACT_TICKS, s);
                    st.angleSpeed[j] = 0;
                }
            }
            st.angle[j] = angle;
        }
        return cost * MUSCLE_COST * s * s * metabolism;
    }

    /**
     * One tick of the full model; leaves the velocity the muscles add in {@link BodyState#velocity} (world, blocks/tick:
     * the body also moves with the {@code current} and its {@code slip}, which the caller adds). Returns the muscles'
     * energy cost.
     */
    static float full(Phenotype ph, BodyState st, float s, float[] current, float[] slip, float metabolism, MuscleControl control,
                      float[] network, int offset, int nodes) {
        int n = ph.n;
        float cost = muscles(ph, st, control, network, offset, nodes, s, metabolism);
        System.arraycopy(st.position, 0, st.previous, 0, n * 3);
        pose(ph, st);
        float[][] mats = work().matrices;
        float[] q = matrix(st.q, mats[2]);
        Work work = work();
        float[] scratch = work.scratch;
        if (scratch.length < n * STRIDE) work.scratch = scratch = new float[n * STRIDE];
        float k00 = 0, k01 = 0, k02 = 0, k11 = 0, k12 = 0, k22 = 0, b0 = 0, b1 = 0, b2 = 0;
        float[] world = mats[3];
        for (int p = 0; p < n; p++) {
            int o = p * STRIDE;
            float px = st.position[p * 3], py = st.position[p * 3 + 1], pz = st.position[p * 3 + 2];
            float ux = st.primed ? px - st.previous[p * 3] : 0, uy = st.primed ? py - st.previous[p * 3 + 1] : 0, uz = st.primed ? pz - st.previous[p * 3 + 2] : 0;
            for (int r = 0; r < 3; r++) {
                scratch[o + r] = (q[r * 3] * px + q[r * 3 + 1] * py + q[r * 3 + 2] * pz) * s;
                scratch[o + 3 + r] = (q[r * 3] * ux + q[r * 3 + 1] * uy + q[r * 3 + 2] * uz) * s;
            }
            Phenotype.mul(q, 0, st.rotation, p * 9, world, 0);
            float swell = swell(ph, st, p); // (once per part, not per face)
            for (int a = 0; a < 3; a++) {
                float nx = world[a], ny = world[3 + a], nz = world[6 + a];
                scratch[o + 6 + a * 3] = nx;
                scratch[o + 7 + a * 3] = ny;
                scratch[o + 8 + a * 3] = nz;
                float kx = scratch[o + 3], ky = scratch[o + 4], kz = scratch[o + 5];
                float rel = nx * (st.velocity[0] + kx) + ny * (st.velocity[1] + ky) + nz * (st.velocity[2] + kz);
                float c = ph.area[p * 3 + a] * st.dim[p * 3 + (a + 1) % 3] * st.dim[p * 3 + (a + 2) % 3] * swell * s * s * (LINEAR + QUADRATIC * Math.abs(rel));
                scratch[o + 15 + a] = c;
                k00 += c * nx * nx;
                k01 += c * nx * ny;
                k02 += c * nx * nz;
                k11 += c * ny * ny;
                k12 += c * ny * nz;
                k22 += c * nz * nz;
                float along = nx * kx + ny * ky + nz * kz;
                b0 += c * nx * along;
                b1 += c * ny * along;
                b2 += c * nz * along;
            }
        }
        // (m + K) v' = m v - b (buoyancy is in the slip, as a rising or sinking speed; its torque below)
        float bodyMass = 0;
        for (int p = 0; p < n; p++) bodyMass += partMass(ph, st, p);
        float m = ADDED_MASS * s * s * s * bodyMass;
        float a00 = m + k00, a11 = m + k11, a22 = m + k22;
        float r0 = m * st.velocity[0] - b0, r1 = m * st.velocity[1] - b1, r2 = m * st.velocity[2] - b2;
        float det = a00 * (a11 * a22 - k12 * k12) - k01 * (k01 * a22 - k12 * k02) + k02 * (k01 * k12 - a11 * k02);
        float vx = (r0 * (a11 * a22 - k12 * k12) - k01 * (r1 * a22 - k12 * r2) + k02 * (r1 * k12 - a11 * r2)) / det;
        float vy = (a00 * (r1 * a22 - k12 * r2) - r0 * (k01 * a22 - k12 * k02) + k02 * (k01 * r2 - r1 * k02)) / det;
        float vz = (a00 * (a11 * r2 - r1 * k12) - k01 * (k01 * r2 - r1 * k02) + r0 * (k01 * k12 - a11 * k02)) / det;
        // torques of the drag forces about the centre of mass; spin damped implicitly
        float tx = 0, ty = 0, tz = 0, inertia = m * s * s / 6;
        float[] load = work.load;
        if (load.length < n * 6) work.load = load = new float[n * 6];
        // what bends parts: their weight and the water's push, on a body held by something solid (the floor, a wall)
        // against them. A free body sinks or drifts as a whole, its weight met by the water all along it, so nothing
        // bends it (and its own motion comes from its parts' motion: feeding that back into their bending would make
        // them flail, a body lifting itself by its bootstraps)
        boolean held = st.contactAge < CONTACT_MEMORY;
        float ex = held ? vx : 0, ey = held ? vy : 0, ez = held ? vz : 0;
        for (int p = 0; p < n; p++) {
            int o = p * STRIDE;
            float rx = scratch[o], ry = scratch[o + 1], rz = scratch[o + 2];
            float wx = vx + scratch[o + 3], wy = vy + scratch[o + 4], wz = vz + scratch[o + 5];
            float fx = 0, fy = 0, fz = 0, lx = 0, ly = 0, lz = 0;
            for (int a = 0; a < 3; a++) {
                float nx = scratch[o + 6 + a * 3], ny = scratch[o + 7 + a * 3], nz = scratch[o + 8 + a * 3], c = scratch[o + 15 + a];
                float along = c * (nx * wx + ny * wy + nz * wz), external = c * (nx * ex + ny * ey + nz * ez);
                fx -= nx * along;
                fy -= ny * along;
                fz -= nz * along;
                lx -= nx * external;
                ly -= ny * external;
                lz -= nz * external;
            }
            float r2s = rx * rx + ry * ry + rz * rz;
            // each part's own buoyancy (fat lifts, tissue sinks, mineral sinks a lot) acts where the part is: with the
            // centre of buoyancy off the centre of mass, it turns the body (posture)
            float lift = GRAVITY * Population.netBuoyancy(volume(ph, st, p), st.fatShare[p], ph.excess[p]) * s * s * s;
            fy += lift;
            if (held) ly += lift;
            tx += ry * fz - rz * fy;
            ty += rz * fx - rx * fz;
            tz += rx * fy - ry * fx;
            inertia += ADDED_MASS * partMass(ph, st, p) * s * s * s * r2s;
            float flowSpeed = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
            st.flow[p] = Math.min(1, flowSpeed / 0.02f);
            // (load on the part: force, and its moment about the centre of mass)
            load[p * 6] = lx;
            load[p * 6 + 1] = ly;
            load[p * 6 + 2] = lz;
            load[p * 6 + 3] = ry * lz - rz * ly;
            load[p * 6 + 4] = rz * lx - rx * lz;
            load[p * 6 + 5] = rx * ly - ry * lx;
        }
        if (held) sag(ph, st, s, load, scratch);
        else {
            // (free: nothing bends it; any give left over relaxes)
            for (int p = 1; p < n; p++) if (st.sag[p] != 0) st.sag[p] = Math.abs(st.sag[p]) < 1e-4f ? 0 : st.sag[p] * (1 - SAG_RATE);
        }
        float rotDamping = 0;
        for (int p = 0; p < n; p++) {
            int o = p * STRIDE;
            float r2s = scratch[o] * scratch[o] + scratch[o + 1] * scratch[o + 1] + scratch[o + 2] * scratch[o + 2] + s * s * 0.1f;
            rotDamping += (scratch[o + 15] + scratch[o + 16] + scratch[o + 17]) * r2s;
        }
        for (int k = 0; k < 3; k++) {
            float t = k == 0 ? tx : k == 1 ? ty : tz;
            st.spin[k] = (inertia * st.spin[k] + t) / (inertia + rotDamping);
        }
        st.mass = m;
        st.inertia = inertia;
        st.velocity[0] = vx;
        st.velocity[1] = vy;
        st.velocity[2] = vz;
        turn(st);
        st.primed = true;
        // averages for the simplified model: the swimming muscles add (body frame, per unit size), spin, cost
        float dx = vx, dy = vy, dz = vz;
        if (!st.averaged) {
            st.averaged = true;
            java.util.Arrays.fill(st.averageSwim, 0);
            java.util.Arrays.fill(st.averageSpin, 0);
            st.averageCost = 0;
        }
        // (not while touching anything, nor shortly after: there the velocity holds the contacts' answer to the current,
        // sinking and cilia pressing the body against a wall or the floor, which the simplified model would otherwise
        // carry on as swimming, in the body's frame, wherever the body went)
        if (st.contactAge++ < CONTACT_MEMORY) return cost;
        for (int r = 0; r < 3; r++) {
            float bodySwim = (q[r] * dx + q[3 + r] * dy + q[6 + r] * dz) / s;
            float bodySpin = q[r] * st.spin[0] + q[3 + r] * st.spin[1] + q[6 + r] * st.spin[2];
            st.averageSwim[r] += (bodySwim - st.averageSwim[r]) * AVERAGE;
            st.averageSpin[r] += (bodySpin - st.averageSpin[r]) * AVERAGE;
        }
        st.averageCost += (cost / Math.max(1e-9f, s * s * metabolism) - st.averageCost) * AVERAGE;
        return cost;
    }

    /** How fast a joint's give follows its load (share of the way per tick). */
    static final float SAG_RATE = 0.1f;
    /** Most a joint gives under its load (radians). */
    static final float MAX_SAG = 1.3f;

    /**
     * Each joint gives under the load on everything beyond it (the weight of a body resting on something solid, and the
     * water's push on a body held against a current): the load's moment about the joint's hinge, over the part's bending
     * stiffness (its tissue's rigidity × width × thickness³ / length, as for a beam). Soft, slender parts sag and bend
     * over in a current; a mineral skeleton (or a pressurised hydrostatic one) holds them up, so long, tall and large
     * parts need support. The moment is taken with the part as it would stand unbent (small deflections, as beam theory
     * has it), so a bend never feeds itself. Sets {@link BodyState#sag}, which the joint's spring adds to the angle its
     * muscle asks for.
     */
    private static void sag(Phenotype ph, BodyState st, float s, float[] load, float[] scratch) {
        int n = ph.n;
        for (int p = n - 1; p >= 1; p--) {
            int o = p * 6, par = ph.parent[p], w0 = p * STRIDE + 6;
            // the hinge's axis and the part's length as it would point unbent (its x turned back by its sag); the part's
            // axes in the world are its faces' normals, from the drag pass
            float ax = 0, ay = 0, az = 0;
            for (int k = 0; k < 3; k++) {
                float h = ph.axis[p * 3 + k];
                ax += scratch[w0 + k * 3] * h;
                ay += scratch[w0 + k * 3 + 1] * h;
                az += scratch[w0 + k * 3 + 2] * h;
            }
            float xx = scratch[w0], xy = scratch[w0 + 1], xz = scratch[w0 + 2], bent = st.sag[p];
            // (small bends, the usual case, by their series: trigonometry per joint per tick showed in the tick's cost)
            float b2 = bent * bent, c, sn;
            if (b2 < 0.09f) {
                c = 1 - b2 / 2 + b2 * b2 / 24;
                sn = -bent * (1 - b2 / 6);
            } else {
                c = (float) Math.cos(bent);
                sn = (float) -Math.sin(bent);
            }
            float dot = ax * xx + ay * xy + az * xz;
            float rx = xx * c + (ay * xz - az * xy) * sn + ax * dot * (1 - c);
            float ry = xy * c + (az * xx - ax * xz) * sn + ay * dot * (1 - c);
            float rz = xz * c + (ax * xy - ay * xx) * sn + az * dot * (1 - c);
            float l = Math.max(1e-4f, 2 * ph.half[p * 3] * st.dim[p * 3] * s);
            // the load on everything beyond the joint, as if at the part's middle
            float fx = load[o], fy = load[o + 1], fz = load[o + 2];
            float torque = 0.5f * l * (fx * (ay * rz - az * ry) + fy * (az * rx - ax * rz) + fz * (ax * ry - ay * rx));
            // bending stiffness: width × thickness³ / length (blocks), a hydrostatic part stiffened by its pressure
            float a = 2 * ph.half[p * 3 + 1] * st.dim[p * 3 + 1] * s, b = 2 * ph.half[p * 3 + 2] * st.dim[p * 3 + 2] * s;
            float w = Math.max(a, b), t = Math.min(a, b);
            float rigidity = ph.rigidity[p] * (1 + 2 * Math.abs(ph.hydro[p])) * (st.rigid ? WALL_RIGIDITY : 1) * (st.fracture[p] > 0 ? BROKEN_RIGIDITY : 1);
            float stiffness = rigidity * w * t * t * t / l + 1e-12f;
            float give = Math.clamp(torque / stiffness, -MAX_SAG, MAX_SAG);
            // the joint takes the moment; a part bent over by it catches much less of the water (flexible bodies
            // reconfigure in a flow, their drag growing about linearly with speed instead of with its square: Vogel
            // 1984; here as cos² of the bend), a stiff one takes all of it, and can snap
            // (soft tissue gives way instead: a soft part bent over lies on whatever holds it, it doesn't snap; only
            // what a skeleton or a wall holds up can)
            float upright = Math.max(0, c);
            if (ph.support[p] > 0.2f || st.rigid) stress(ph, st, p, torque * upright * upright, s);
            st.sag[p] += (give - st.sag[p]) * SAG_RATE;
            // the parent carries all of it
            load[par * 6] += fx;
            load[par * 6 + 1] += fy;
            load[par * 6 + 2] += fz;
        }
    }

    /**
     * One tick of the simplified model: the pose stays as it was; the muscles add their average swimming (to the current
     * and slip, which the caller adds) and turn the body at its average spin; the cost is the average cost.
     */
    static float simplified(Phenotype ph, BodyState st, float s, float[] current, float[] slip, float metabolism) {
        return simplified(ph, st, s, current, slip, metabolism, false);
    }

    /**
     * As {@link #simplified(Phenotype, BodyState, float, float[], float[], float)}; {@code onFloor}: it lies on the floor,
     * so its muscles crawl (the measured crawl, {@link BodyState#averageCrawl}, or the plan's) instead of swimming.
     */
    static float simplified(Phenotype ph, BodyState st, float s, float[] current, float[] slip, float metabolism, boolean onFloor) {
        if (!st.averaged) {
            float[] c = calibrate(ph);
            System.arraycopy(c, 0, st.averageSwim, 0, 3);
            System.arraycopy(c, 3, st.averageSpin, 0, 3);
            st.averageCost = c[6];
            st.averaged = true;
        }
        // (no contact is measured here: what touches the floor is judged from the body's height, see Population.contact)
        java.util.Arrays.fill(st.contact, 0, ph.n, 0);
        float[] q = matrix(st.q, work().matrices[2]);
        float[] move = st.averageSwim;
        // on the floor: the crawl measured under full physics (it holds the floor's friction against its cilia too),
        // else the plan's, with the share of the cilia's glide its friction would take away
        float lost = 0;
        if (onFloor) {
            if (st.crawled) move = st.averageCrawl;
            else {
                float[] plan = calibrateCrawl(ph);
                move = plan;
                lost = 1 - plan[3];
            }
        }
        for (int r = 0; r < 3; r++) {
            st.velocity[r] = (q[r * 3] * move[0] + q[r * 3 + 1] * move[1] + q[r * 3 + 2] * move[2]) * s - lost * slip[r];
            st.spin[r] = q[r * 3] * st.averageSpin[0] + q[r * 3 + 1] * st.averageSpin[1] + q[r * 3 + 2] * st.averageSpin[2];
        }
        if (onFloor) st.velocity[1] = 0; // (over the floor: its weight is on it)
        turn(st);
        st.primed = false;
        return st.averageCost * s * s * metabolism;
    }

    /**
     * What a body's muscles do on average, for organisms the simplified model takes over before the full one has
     * measured them: 1600 ticks of the full model in still water at unit size, with every gene-network node following
     * a slow square wave (400 ticks on, 400 off), at a typical size ({@value #CALIBRATION_SIZE}). Returns {swim x, y, z
     * (body frame, per unit size), spin x, y, z, cost per unit surface and metabolism}, cached per body.
     */
    static float[] calibrate(Phenotype ph) {
        float[] c = ph.calibration;
        if (c != null) return c;
        BodyState st = new BodyState(ph);
        float[] network = new float[64], zero = new float[3];
        float[] sum = new float[7];
        int counted = 0;
        float s = CALIBRATION_SIZE;
        for (int t = 0; t < 1600; t++) {
            java.util.Arrays.fill(network, (t / 400) % 2 == 0 ? 1 : 0);
            float cost = full(ph, st, s, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 64);
            if (t < 800) continue;
            float[] q = matrix(st.q, new float[9]);
            for (int r = 0; r < 3; r++) {
                sum[r] += (q[r] * st.velocity[0] + q[3 + r] * st.velocity[1] + q[6 + r] * st.velocity[2]) / s;
                sum[3 + r] += q[r] * st.spin[0] + q[3 + r] * st.spin[1] + q[6 + r] * st.spin[2];
            }
            sum[6] += cost / (s * s);
            counted++;
        }
        for (int k = 0; k < 7; k++) sum[k] /= counted;
        ph.calibration = sum;
        return sum;
    }

    /**
     * Crawling, measured under full physics after the contacts (call after {@link #collide}): while any part touches
     * the floor, the body's horizontal motion over it in the body frame (per unit size) is averaged, for the simplified
     * model to carry on when the body lies on the floor out of the detailed area.
     */
    static void measureCrawl(Phenotype ph, BodyState st, float s) {
        boolean floor = false;
        for (int p = 0; p < ph.n && !floor; p++) floor = st.contact[p] > 0;
        if (!floor) return;
        float[] q = matrix(st.q, work().matrices[2]);
        float vx = st.velocity[0], vz = st.velocity[2];
        for (int r = 0; r < 3; r++) {
            float along = (q[r] * vx + q[6 + r] * vz) / s;
            // (the first measurement starts the average; it settles over a few hundred ticks on the floor)
            st.averageCrawl[r] = st.crawled ? st.averageCrawl[r] + (along - st.averageCrawl[r]) * CRAWL_AVERAGE : along;
        }
        st.crawled = true;
    }

    /** A flat floor (below y = 0) under still water, for measuring crawls. */
    private static final Habitat FLAT_FLOOR = new Habitat() {
        @Override
        public Medium medium(int x, int y, int z) {
            return y < 0 ? Medium.SOLID : Medium.WATER;
        }

        @Override
        public float food(int x, int y, int z) {
            return 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            return 0;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            out[0] = out[1] = out[2] = 0;
        }

        @Override
        public void deposit(int x, int y, int z, float size) {
        }
    };

    /**
     * A plan's crawl, for bodies the simplified model takes over on the floor before the full one has measured them:
     * 1600 ticks of the full model with contacts on a flat floor in still water, sinking onto it, every gene-network
     * node following the same slow square wave as {@link #calibrate}, at a typical size ({@value #CALIBRATION_SIZE}).
     * The body-frame horizontal motion over the floor per unit size, averaged over the second half while it touches;
     * cached per body.
     */
    static float[] calibrateCrawl(Phenotype ph) {
        float[] c = ph.crawlCalibration;
        if (c != null) return c;
        // twice: sinking onto the floor only (the muscles' crawl), and with cilia pushing it forwards as well (how much
        // of a glide the floor's friction lets through)
        float[] still = crawlRun(ph, 0), gliding = crawlRun(ph, CRAWL_GLIDE);
        float kept = Math.clamp(1 + (gliding[0] - still[0]) * CALIBRATION_SIZE / CRAWL_GLIDE, 0f, 1f);
        c = new float[]{still[0], still[1], still[2], kept};
        ph.crawlCalibration = c;
        return c;
    }

    /** A cilia glide (blocks/tick, forwards) for measuring how much of it a body on the floor keeps. */
    static final float CRAWL_GLIDE = 0.004f;
    /** Share of the way the measured crawl follows each tick on the floor. */
    static final float CRAWL_AVERAGE = 1 / 100f;

    /** One calibration run of {@link #calibrateCrawl}: the mean body-frame motion over the floor per unit size. */
    private static float[] crawlRun(Phenotype ph, float glide) {
        BodyState st = new BodyState(ph);
        float[] network = new float[64], zero = new float[3], slip = new float[3];
        float[] sum = new float[3];
        int counted = 0;
        float s = CALIBRATION_SIZE;
        double px = 0.5, py = 0.5 * s, pz = 0.5;
        for (int t = 0; t < 1600; t++) {
            java.util.Arrays.fill(network, (t / 400) % 2 == 0 ? 1 : 0);
            float[] q = matrix(st.q, new float[9]);
            slip[0] = q[0] * glide;
            slip[1] = q[3] * glide - 0.002f; // (sinking onto the floor)
            slip[2] = q[6] * glide;
            full(ph, st, s, zero, slip, 1, PreNeuralControl.INSTANCE, network, 0, 64);
            collide(ph, st, s, px, py, pz, zero, slip, FLAT_FLOOR);
            if (t >= 800) {
                boolean touching = false;
                for (int p = 0; p < ph.n && !touching; p++) touching = st.contact[p] > 0;
                if (touching) {
                    q = matrix(st.q, q);
                    for (int r = 0; r < 3; r++) sum[r] += (q[r] * st.velocity[0] + q[6 + r] * st.velocity[2]) / s;
                    counted++;
                }
            }
            px += st.velocity[0] + st.push[0] + slip[0];
            py = Math.max(0.005, py + st.velocity[1] + st.push[1] + slip[1]);
            pz += st.velocity[2] + st.push[2] + slip[2];
            st.push[0] = st.push[1] = st.push[2] = 0;
        }
        if (counted > 0) for (int k = 0; k < 3; k++) sum[k] /= counted;
        return sum;
    }

    static final float FAT_MASS = Population.FAT_DENSITY;
    /** Ticks after a contact before the averages for the simplified model are measured again. */
    static final int CONTACT_MEMORY = 40;

    /** Contacts: restitution (bounce), friction coefficient, ticks between re-reading the blocks around a body. */
    static final float RESTITUTION = 0.2f, FRICTION = 0.6f;
    static final int GRID_REFRESH = 10, GRID_MAX = 8;
    /** How close above the floor a point counts as resting on it (blocks). */
    static final float SKIN = 0.03f;
    /** Approach speed (blocks/tick) below which a contact is resting and doesn't bounce. */
    static final float BOUNCE_SPEED = 0.01f;
    /** Part collisions on (the server config can turn them off; simplified bodies never have them). */
    public static volatile boolean partCollisions = true;
    /** Sample points on a part's box: centre, 8 corners, 6 face centres (in half extents). */
    private static final float[][] SAMPLES;

    static {
        java.util.List<float[]> points = new java.util.ArrayList<>();
        points.add(new float[]{0, 0, 0});
        for (int c = 0; c < 8; c++) points.add(new float[]{(c & 1) == 0 ? -1 : 1, (c & 2) == 0 ? -1 : 1, (c & 4) == 0 ? -1 : 1});
        for (int a = 0; a < 3; a++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                float[] f = new float[3];
                f[a] = sign;
                points.add(f);
            }
        }
        SAMPLES = points.toArray(new float[0][]);
    }

    private static boolean solidAt(BodyState st, Habitat habitat, int x, int y, int z) {
        int gx = x - st.gridX, gy = y - st.gridY, gz = z - st.gridZ;
        if (gx >= 0 && gy >= 0 && gz >= 0 && gx < st.gridW && gy < st.gridH && gz < st.gridD) {
            return st.solid[(gx * st.gridH + gy) * st.gridD + gz];
        }
        return habitat.medium(x, y, z) == Habitat.Medium.SOLID;
    }

    /**
     * Part contacts for one tick of full physics, after {@link #full}. Each part is tested as a box (its centre,
     * corners and face centres) against the solid blocks it would overlap after this tick's motion (the organism moves
     * by {@code current + slip + velocity}). A point moving into a block gets an impulse on the whole body (mass and
     * inertia from {@link #full}): the approach is stopped and bounced back a little ({@value #RESTITUTION}), sliding
     * is resisted ({@value #FRICTION} × the normal impulse), and the contacting part's joint is braked. Impulses only
     * remove motion, so contact makes no energy. A point inside a block is pushed out along the shortest path to open
     * space ({@link BodyState#push}, which the caller adds to the move). Returns the number of contacts.
     */
    static int collide(Phenotype ph, BodyState st, float s, double px, double py, double pz, float[] current, float[] slip, Habitat habitat) {
        st.push[0] = st.push[1] = st.push[2] = 0;
        int n = ph.n;
        java.util.Arrays.fill(st.contact, 0, n, 0);
        java.util.Arrays.fill(st.touched, 0, n, false);
        if (!partCollisions) return 0;
        float[][] mats = work().matrices;
        float[] q = matrix(st.q, mats[2]), world = mats[3];
        double cx = px + current[0] + slip[0] + st.velocity[0], cy = py + current[1] + slip[1] + st.velocity[1], cz = pz + current[2] + slip[2] + st.velocity[2];
        // open water all round (the last grid read, still covering the body's reach): nothing to test. The reach is
        // worked out every few ticks (it changes slowly: posture, growth, fat), with a tenth to spare
        if (st.radiusAge-- <= 0 || st.radiusSize != s) {
            float radius = 0;
            for (int p = 0; p < n; p++) {
                float hx = ph.half[p * 3] * st.dim[p * 3], hy = ph.half[p * 3 + 1] * st.dim[p * 3 + 1], hz = ph.half[p * 3 + 2] * st.dim[p * 3 + 2];
                float reach = (float) Math.sqrt(st.position[p * 3] * st.position[p * 3] + st.position[p * 3 + 1] * st.position[p * 3 + 1]
                        + st.position[p * 3 + 2] * st.position[p * 3 + 2]) + (float) Math.sqrt(hx * hx + hy * hy + hz * hz) * lengthSwell(ph, st, p);
                radius = Math.max(radius, reach * s);
            }
            // (with room for a hydrostatic part stretching meanwhile)
            st.radius = radius * 1.25f;
            st.radiusSize = s;
            st.radiusAge = 8;
        }
        float radius = st.radius;
        if (st.gridClear && st.gridAge + 1 < GRID_REFRESH
                && cx - radius >= st.gridX && cy - radius >= st.gridY && cz - radius >= st.gridZ
                && cx + radius < st.gridX + st.gridW && cy + radius < st.gridY + st.gridH && cz + radius < st.gridZ + st.gridD) {
            st.gridAge++;
            return 0;
        }
        Work work = work();
        float[] scratch = work.scratch;
        int[] start = work.sampleStart;
        // how many sample points each part gets: its centre, corners and face centres, or for a part more than a
        // block across a lattice over its surface at most half a block apart (so a block can't slip between them)
        int total = 0;
        float[] halves = work.halves;
        for (int p = 0; p < n; p++) {
            start[p] = total;
            float swell = lengthSwell(ph, st, p) * s;
            float hx = ph.half[p * 3] * st.dim[p * 3] * swell, hy = ph.half[p * 3 + 1] * st.dim[p * 3 + 1] * swell, hz = ph.half[p * 3 + 2] * st.dim[p * 3 + 2] * swell;
            halves[p * 3] = hx;
            halves[p * 3 + 1] = hy;
            halves[p * 3 + 2] = hz;
            if (hx <= 0.5f && hy <= 0.5f && hz <= 0.5f) {
                total += SAMPLES.length;
                continue;
            }
            int la = Math.max(1, lattice(hx)), lb = Math.max(1, lattice(hy)), lc = Math.max(1, lattice(hz));
            total += (la + 1) * (lb + 1) * (lc + 1) - (la - 1) * (lb - 1) * (lc - 1);
        }
        start[n] = total;
        if (scratch.length < total * 3) work.scratch = scratch = new float[total * 3];
        // sample points, relative to the centre of mass (world axes, blocks)
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int p = 0; p < n; p++) {
            Phenotype.mul(q, 0, st.rotation, p * 9, world, 0);
            float hx = halves[p * 3], hy = halves[p * 3 + 1], hz = halves[p * 3 + 2];
            float ox = st.position[p * 3], oy = st.position[p * 3 + 1], oz = st.position[p * 3 + 2];
            float rx = (q[0] * ox + q[1] * oy + q[2] * oz) * s, ry = (q[3] * ox + q[4] * oy + q[5] * oz) * s, rz = (q[6] * ox + q[7] * oy + q[8] * oz) * s;
            int ix = lattice(hx), iy = lattice(hy), iz = lattice(hz), samples = start[p + 1] - start[p];
            boolean plain = ix == 0 && iy == 0 && iz == 0;
            int la = Math.max(1, ix), lb = Math.max(1, iy), lc = Math.max(1, iz), ci = 0, cj = 0, ck = 0;
            for (int k = 0; k < samples; k++) {
                float fx, fy, fz;
                if (plain) {
                    float[] f = SAMPLES[k];
                    fx = f[0];
                    fy = f[1];
                    fz = f[2];
                } else {
                    // the lattice's surface, column by column (a whole column on the box's sides, only the two ends
                    // of one through its middle)
                    fx = 2f * ci / la - 1;
                    fy = 2f * cj / lb - 1;
                    fz = 2f * ck / lc - 1;
                    boolean side = ci == 0 || ci == la || cj == 0 || cj == lb;
                    if (side ? ck < lc : ck == 0) ck = side ? ck + 1 : lc;
                    else {
                        ck = 0;
                        if (++cj > lb) {
                            cj = 0;
                            ci++;
                        }
                    }
                }
                float lx = fx * hx, ly = fy * hy, lz = fz * hz;
                int o = (start[p] + k) * 3;
                scratch[o] = rx + world[0] * lx + world[1] * ly + world[2] * lz;
                scratch[o + 1] = ry + world[3] * lx + world[4] * ly + world[5] * lz;
                scratch[o + 2] = rz + world[6] * lx + world[7] * ly + world[8] * lz;
                minX = Math.min(minX, cx + scratch[o]);
                maxX = Math.max(maxX, cx + scratch[o]);
                minY = Math.min(minY, cy + scratch[o + 1]);
                maxY = Math.max(maxY, cy + scratch[o + 1]);
                minZ = Math.min(minZ, cz + scratch[o + 2]);
                maxZ = Math.max(maxZ, cz + scratch[o + 2]);
            }
        }
        // the blocks around the body: re-read when it moves on, and every few ticks (blocks placed or broken)
        // (the grid reaches a block round the body's whole reach, so slow drifting stays inside it)
        int bx0 = (int) Math.floor(Math.min(minX, cx - radius)) - 1, by0 = (int) Math.floor(Math.min(minY, cy - radius)) - 1, bz0 = (int) Math.floor(Math.min(minZ, cz - radius)) - 1;
        int bx1 = (int) Math.floor(Math.max(maxX, cx + radius)) + 1, by1 = (int) Math.floor(Math.max(maxY, cy + radius)) + 1, bz1 = (int) Math.floor(Math.max(maxZ, cz + radius)) + 1;
        boolean inside = bx0 >= st.gridX && by0 >= st.gridY && bz0 >= st.gridZ && bx1 < st.gridX + st.gridW && by1 < st.gridY + st.gridH && bz1 < st.gridZ + st.gridD;
        if (!inside || ++st.gridAge >= GRID_REFRESH) {
            st.gridX = bx0;
            st.gridY = by0;
            st.gridZ = bz0;
            st.gridW = Math.min(GRID_MAX, bx1 - bx0 + 1);
            st.gridH = Math.min(GRID_MAX, by1 - by0 + 1);
            st.gridD = Math.min(GRID_MAX, bz1 - bz0 + 1);
            int cells = st.gridW * st.gridH * st.gridD;
            if (st.solid.length < cells) st.solid = new boolean[cells];
            boolean clear = st.gridW == bx1 - bx0 + 1 && st.gridH == by1 - by0 + 1 && st.gridD == bz1 - bz0 + 1;
            for (int gx = 0; gx < st.gridW; gx++) {
                for (int gy = 0; gy < st.gridH; gy++) {
                    for (int gz = 0; gz < st.gridD; gz++) {
                        boolean solid = habitat.medium(bx0 + gx, by0 + gy, bz0 + gz) == Habitat.Medium.SOLID;
                        st.solid[(gx * st.gridH + gy) * st.gridD + gz] = solid;
                        clear &= !solid;
                    }
                }
            }
            st.gridAge = 0;
            st.gridClear = clear;
        }
        int contacts = 0;
        float deepest = 0;
        // impulses are worked out from the same incoming motion for every contact and their average applied (so the
        // supports of a resting body share the load and their torques cancel, whatever order they are found in)
        float sumVx = 0, sumVy = 0, sumVz = 0, sumWx = 0, sumWy = 0, sumWz = 0;
        float v0x = st.velocity[0], v0y = st.velocity[1], v0z = st.velocity[2], w0x = st.spin[0], w0y = st.spin[1], w0z = st.spin[2];
        for (int p = 0; p < n; p++) {
            // a thick (shortened) hydrostatic part grips the floor harder, a stretched thin one slides: the anchoring
            // that lets a peristaltic wave crawl (the soft-bodied worm's way: thick segments hold, thin ones reach on)
            float grip = FRICTION * Math.clamp(1 / st.stretch[p], 0.4f, 2.5f);
            int floorPoints = 0;
            // the part's own motion within the body (its joints, its stretching)
            float ux = 0, uy = 0, uz = 0;
            if (st.primed) {
                float dx = st.position[p * 3] - st.previous[p * 3], dy = st.position[p * 3 + 1] - st.previous[p * 3 + 1], dz = st.position[p * 3 + 2] - st.previous[p * 3 + 2];
                ux = (q[0] * dx + q[1] * dy + q[2] * dz) * s;
                uy = (q[3] * dx + q[4] * dy + q[5] * dz) * s;
                uz = (q[6] * dx + q[7] * dy + q[8] * dz) * s;
            }
            boolean touched = false;
            for (int k = start[p]; k < start[p + 1]; k++) {
                int o = k * 3;
                float rx = scratch[o], ry = scratch[o + 1], rz = scratch[o + 2];
                double wx = cx + rx, wy = cy + ry, wz = cz + rz;
                int x = (int) Math.floor(wx), y = (int) Math.floor(wy), z = (int) Math.floor(wz);
                if (!solidAt(st, habitat, x, y, z)) {
                    // resting on the floor: within a hair above it (what touches it, though nothing pushes in)
                    if (wy - y < SKIN && solidAt(st, habitat, x, y - 1, z)) {
                        touched = true;
                        floorPoints++;
                    }
                    continue;
                }
                // the shortest way out: the nearest face of this block with open space beyond it
                float nx = 0, ny = 0, nz = 0, depth = Float.MAX_VALUE;
                float[] dist = work.dist;
                dist[0] = (float) (wx - x);
                dist[1] = (float) (x + 1 - wx);
                dist[2] = (float) (wy - y);
                dist[3] = (float) (y + 1 - wy);
                dist[4] = (float) (wz - z);
                dist[5] = (float) (z + 1 - wz);
                for (int f = 0; f < 6; f++) {
                    int ax = f < 2 ? (f == 0 ? -1 : 1) : 0, ay = f / 2 == 1 ? (f == 2 ? -1 : 1) : 0, az = f >= 4 ? (f == 4 ? -1 : 1) : 0;
                    if (dist[f] < depth && !solidAt(st, habitat, x + ax, y + ay, z + az)) {
                        depth = dist[f];
                        nx = ax;
                        ny = ay;
                        nz = az;
                    }
                }
                if (depth == Float.MAX_VALUE) {
                    // buried: the nearest open block within three
                    float best = Float.MAX_VALUE;
                    for (int r = 1; r <= 3 && best == Float.MAX_VALUE; r++) {
                        for (int ax = -r; ax <= r; ax++) for (int ay = -r; ay <= r; ay++) for (int az = -r; az <= r; az++) {
                            if (Math.max(Math.abs(ax), Math.max(Math.abs(ay), Math.abs(az))) != r || solidAt(st, habitat, x + ax, y + ay, z + az)) continue;
                            double tx = Math.clamp(wx, x + ax, x + ax + 1) - wx, ty = Math.clamp(wy, y + ay, y + ay + 1) - wy, tz = Math.clamp(wz, z + az, z + az + 1) - wz;
                            float d = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                            if (d < best) {
                                best = d;
                                nx = (float) (tx / Math.max(d, 1e-6));
                                ny = (float) (ty / Math.max(d, 1e-6));
                                nz = (float) (tz / Math.max(d, 1e-6));
                            }
                        }
                    }
                    if (best == Float.MAX_VALUE) continue;
                    depth = best;
                }
                touched = true;
                if (ny > 0.5f) floorPoints++;
                if (depth > deepest) {
                    deepest = depth;
                    st.push[0] = nx * (depth + 1e-3f);
                    st.push[1] = ny * (depth + 1e-3f);
                    st.push[2] = nz * (depth + 1e-3f);
                }
                // the point's velocity: the body's, its spin, the part's own motion (current and slip included)
                float vx = current[0] + slip[0] + v0x + w0y * rz - w0z * ry + ux;
                float vy = current[1] + slip[1] + v0y + w0z * rx - w0x * rz + uy;
                float vz = current[2] + slip[2] + v0z + w0x * ry - w0y * rx + uz;
                float vn = vx * nx + vy * ny + vz * nz;
                if (vn >= 0) continue; // already leaving
                // normal impulse, on the whole body (its mass, and its inertia about the centre of mass)
                float cnx = ry * nz - rz * ny, cny = rz * nx - rx * nz, cnz = rx * ny - ry * nx;
                float kn = 1 / st.mass + (cnx * cnx + cny * cny + cnz * cnz) / st.inertia;
                // resting contact (slow approach: cilia or buoyancy pressing it down) doesn't bounce
                float jn = -(1 + (vn < -BOUNCE_SPEED ? RESTITUTION : 0)) * vn / kn;
                // a hard knock: the part's own momentum stopped (at most the impulse), over the part's length, as a
                // moment on its joint (resting contact never; the knock is cushioned over a few ticks). Only a joint
                // that holds (skeletal elements meeting) takes it: a soft one gives way and bends
                if (p > 0 && vn < -BOUNCE_SPEED && (ph.articulation[p] > 0.2f || st.rigid)) {
                    float stopped = Math.min(jn, partMass(ph, st, p) * s * s * s * -vn * (1 + RESTITUTION));
                    stress(ph, st, p, stopped / IMPACT_TICKS * ph.half[p * 3] * st.dim[p * 3] * s, s);
                }
                // friction against sliding, at most FRICTION × the normal impulse
                float tx = vx - vn * nx, ty = vy - vn * ny, tz = vz - vn * nz, vt = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                float jx = jn * nx, jy = jn * ny, jz = jn * nz;
                if (vt > 1e-7f) {
                    tx /= vt;
                    ty /= vt;
                    tz /= vt;
                    float ctx = ry * tz - rz * ty, cty = rz * tx - rx * tz, ctz = rx * ty - ry * tx;
                    float kt = 1 / st.mass + (ctx * ctx + cty * cty + ctz * ctz) / st.inertia;
                    float jt = Math.min(vt / kt, grip * jn);
                    jx -= jt * tx;
                    jy -= jt * ty;
                    jz -= jt * tz;
                }
                sumVx += jx / st.mass;
                sumVy += jy / st.mass;
                sumVz += jz / st.mass;
                sumWx += (ry * jz - rz * jy) / st.inertia;
                sumWy += (rz * jx - rx * jz) / st.inertia;
                sumWz += (rx * jy - ry * jx) / st.inertia;
                contacts++;
            }
            // the joint carrying a part that hit something is held back
            if (touched && p > 0) st.angleSpeed[p] *= 0.5f;
            st.touched[p] = touched;
            if (floorPoints > 0) st.contact[p] = Math.min(1, floorPoints / 5f) * underside(ph, st, p, q, s);
        }
        for (int p = 0; p < n; p++) if (st.touched[p]) st.contactAge = 0;
        if (contacts > 0) {
            st.velocity[0] += sumVx / contacts;
            st.velocity[1] += sumVy / contacts;
            st.velocity[2] += sumVz / contacts;
            st.spin[0] += sumWx / contacts;
            st.spin[1] += sumWy / contacts;
            st.spin[2] += sumWz / contacts;
        }
        return contacts;
    }

    /** Lattice divisions along a half extent (blocks) for a part's sample points: 0 when under half a block. */
    private static int lattice(float half) {
        return half <= 0.5f ? 0 : Math.min(12, (int) Math.ceil(half * 2 / 0.5f));
    }

    /** The area of a part's face turned most nearly downwards (blocks²). */
    private static float underside(Phenotype ph, BodyState st, int p, float[] q, float s) {
        float[] world = work().matrices[3];
        Phenotype.mul(q, 0, st.rotation, p * 9, world, 0);
        int down = 0;
        for (int a = 1; a < 3; a++) if (Math.abs(world[3 + a]) > Math.abs(world[3 + down])) down = a;
        int b = (down + 1) % 3, c = (down + 2) % 3;
        return 4 * ph.half[p * 3 + b] * st.dim[p * 3 + b] * ph.half[p * 3 + c] * st.dim[p * 3 + c] * s * s;
    }

    /** How much a part's faces grow with its fat: (1 + fat / volume)^(2/3). */
    static float swell(Phenotype ph, BodyState st, int p) {
        float f = st.fatShare[p];
        if (f <= 0) return 1;
        // (kept per part until its fat or developed size changes: a power per face per tick was a large share of the tick)
        float v = volume(ph, st, p);
        if (st.swellFat[p] != f || st.swellScale[p] != v) {
            st.swellFat[p] = f;
            st.swellScale[p] = v;
            st.swellValue[p] = (float) Math.pow(1 + f / Math.max(1e-6f, v), 2 / 3.0);
        }
        return st.swellValue[p];
    }

    /** How much its fat swells a part's lengths (the cube root of its volume growth). */
    static float lengthSwell(Phenotype ph, BodyState st, int p) {
        return (float) Math.sqrt(swell(ph, st, p));
    }

    /** A part's tissue volume as developed (share of the organism's size cubed). */
    static float volume(Phenotype ph, BodyState st, int p) {
        float k = Math.max(MIN_SCALE, st.scale[p]);
        return ph.volume[p] * k * k * k * st.unitShare[p];
    }

    /** Share of the way to its target size a developing part goes per tick (a full change takes several minutes). */
    static final float DEVELOPMENT = 0.0005f;

    /** Development: each part with a size node moves its size towards what the node says, slowly (on thinking steps). */
    static float develop(Phenotype ph, BodyState st, float[] network, int offset, int nodes, int ticks, float s) {
        return develop(ph, st, network, offset, nodes, ticks, s, 0);
    }

    /**
     * Development and regrowth for one thinking step: parts with a size node grow or shrink towards what it says; a
     * part without one that is below full size (a stub left by autotomy) grows back at its regrowth rate (×4 the
     * development speed at regrowth 1; never at 0). Growing pays for the new tissue (and counts it in
     * {@link BodyState#grown}); resorbing is slower, gives back a fifth and weakens the part. Returns the energy cost.
     */
    static float develop(Phenotype ph, BodyState st, float[] network, int offset, int nodes, int ticks, float s, float regrowth) {
        return develop(ph, st, network, offset, nodes, ticks, s, regrowth, 1);
    }

    /**
     * As {@link #develop(Phenotype, BodyState, float[], int, int, int, float, float)}, and parts made of repeated units
     * that grow by adding them (indeterminate growth along a chain, as segmented worms and fronds grow) add units as the
     * organism grows: a share {@code 1 - growth} of them from birth, the rest in step with the organism's size against its
     * maximum ({@code grownShare}, 0..1). New units cost what new tissue costs; they are not taken back.
     */
    static float develop(Phenotype ph, BodyState st, float[] network, int offset, int nodes, int ticks, float s, float regrowth, float grownShare) {
        float cost = 0, s3 = s * s * s;
        for (int p = 0; p < ph.n; p++) {
            if (ph.unitGrowth[p] > 0) {
                int units = ph.units[p];
                int now = Math.max(1, Math.round(units * (1 - ph.unitGrowth[p] + ph.unitGrowth[p] * Math.clamp(grownShare, 0, 1))));
                float share = now / (float) units;
                if (share > st.unitShare[p]) {
                    float before = volume(ph, st, p);
                    st.unitShare[p] = share;
                    float added = volume(ph, st, p) - before;
                    cost += added * s3 * GROWTH_COST;
                    st.grown += added;
                }
            }
            boolean shrinking = false;
            int node = ph.sizeNode[p];
            if (node < 0 && st.scale[p] < 1 && regrowth > 0) {
                float before = volume(ph, st, p);
                st.scale[p] = Math.min(1, st.scale[p] + (1 - st.scale[p]) * Math.min(1, DEVELOPMENT * 4 * regrowth * ticks));
                float added = volume(ph, st, p) - before;
                cost += added * s3 * GROWTH_COST;
                st.grown += added;
            }
            if (node >= 0) {
                float a = node < nodes ? network[offset + node] : 0;
                float target = ph.sizeMin[p] + (1 - ph.sizeMin[p]) * a, before = volume(ph, st, p);
                float gap = target - st.scale[p];
                if (gap > 0) {
                    // growing: new tissue costs what a body's growth costs per volume
                    st.scale[p] += gap * Math.min(1, DEVELOPMENT * ticks);
                    cost += (volume(ph, st, p) - before) * s3 * GROWTH_COST;
                    st.grown += volume(ph, st, p) - before;
                } else if (gap < 0) {
                    // resorbing: slower, gives back only a fraction, and leaves the part in poor condition for a while
                    float was = st.scale[p];
                    st.scale[p] += gap * Math.min(1, DEVELOPMENT * RESORB_SPEED * ticks);
                    cost -= (before - volume(ph, st, p)) * s3 * GROWTH_COST * RESORB_RETURN;
                    st.condition[p] = Math.min(1, st.condition[p] + (was - st.scale[p]) * CONDITION_PER_SHRINK);
                    // (the last creep towards the minimum doesn't count as shrinking: the part recovers)
                    shrinking = was - st.scale[p] > SHRINKING * ticks;
                }
            }
            if (!shrinking) st.condition[p] = Math.max(0, st.condition[p] - CONDITION_RECOVERY * ticks);
        }
        return cost;
    }

    /** Energy per unit of volume (× size cubed) to grow tissue: as for growing the whole body (half its capacity). */
    static final float GROWTH_COST = 200;
    /** Resorbing goes at a quarter of the growing speed and gives back a fifth of the energy. */
    static final float RESORB_SPEED = 0.25f, RESORB_RETURN = 0.2f;
    /**
     * Condition (0 fine .. 1 badly weakened) gained per unit of size lost (losing a quarter of a part's size: fully
     * weakened), and recovered per tick once it stops shrinking (about 100 s from the worst).
     */
    static final float CONDITION_PER_SHRINK = 4, CONDITION_RECOVERY = 0.0005f;
    /** Size lost per tick below which a part counts as settled rather than shrinking. */
    static final float SHRINKING = 2e-5f;

    /** Turns the orientation by the spin for one tick (and keeps it a unit quaternion). */
    private static void turn(BodyState st) {
        float[] q = st.q;
        float wx = st.spin[0], wy = st.spin[1], wz = st.spin[2];
        float dw = 0.5f * (-wx * q[1] - wy * q[2] - wz * q[3]), dx = 0.5f * (wx * q[0] + wy * q[3] - wz * q[2]);
        float dy = 0.5f * (wy * q[0] + wz * q[1] - wx * q[3]), dz = 0.5f * (wz * q[0] + wx * q[2] - wy * q[1]);
        q[0] += dw;
        q[1] += dx;
        q[2] += dy;
        q[3] += dz;
        float len = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        for (int k = 0; k < 4; k++) q[k] /= len;
    }

    /** Rotation matrix (row-major) of a unit quaternion (w, x, y, z). */
    static float[] matrix(float[] q, float[] m) {
        float w = q[0], x = q[1], y = q[2], z = q[3];
        m[0] = 1 - 2 * (y * y + z * z);
        m[1] = 2 * (x * y - w * z);
        m[2] = 2 * (x * z + w * y);
        m[3] = 2 * (x * y + w * z);
        m[4] = 1 - 2 * (x * x + z * z);
        m[5] = 2 * (y * z - w * x);
        m[6] = 2 * (x * z - w * y);
        m[7] = 2 * (y * z + w * x);
        m[8] = 1 - 2 * (x * x + y * y);
        return m;
    }

    /** Unit quaternion (w, x, y, z) of a rotation matrix (row-major). */
    static void quaternion(float[] m, float[] out, int at) {
        float trace = m[0] + m[4] + m[8], w, x, y, z;
        if (trace > 0) {
            float s = (float) Math.sqrt(trace + 1) * 2;
            w = 0.25f * s;
            x = (m[7] - m[5]) / s;
            y = (m[2] - m[6]) / s;
            z = (m[3] - m[1]) / s;
        } else if (m[0] > m[4] && m[0] > m[8]) {
            float s = (float) Math.sqrt(1 + m[0] - m[4] - m[8]) * 2;
            w = (m[7] - m[5]) / s;
            x = 0.25f * s;
            y = (m[1] + m[3]) / s;
            z = (m[2] + m[6]) / s;
        } else if (m[4] > m[8]) {
            float s = (float) Math.sqrt(1 + m[4] - m[0] - m[8]) * 2;
            w = (m[2] - m[6]) / s;
            x = (m[1] + m[3]) / s;
            y = 0.25f * s;
            z = (m[5] + m[7]) / s;
        } else {
            float s = (float) Math.sqrt(1 + m[8] - m[0] - m[4]) * 2;
            w = (m[3] - m[1]) / s;
            x = (m[2] + m[6]) / s;
            y = (m[5] + m[7]) / s;
            z = 0.25f * s;
        }
        out[at] = w;
        out[at + 1] = x;
        out[at + 2] = y;
        out[at + 3] = z;
    }
}
