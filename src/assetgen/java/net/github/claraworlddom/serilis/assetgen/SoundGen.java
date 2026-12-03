package net.github.claraworlddom.serilis.assetgen;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Synthesises the organisms' sounds (assets/serilis/sounds/organism/*.ogg), and those of molten rock and hot blocks
 * meeting water (assets/serilis/sounds/lava/*.ogg: hiss, boil, quench, pop): short mono clips, several variants of each,
 * made the way the real sounds are made rather than recorded. Run by hand ({@code gradlew generateSounds}); the clips
 * are committed, so building doesn't need it. Writes 16-bit WAV and encodes it to Ogg Vorbis with ffmpeg (libvorbis):
 * {@code SoundGen <output dir> [ffmpeg]}.
 * <ul>
 *     <li>cilia: band-limited noise, amplitude-modulated at a ciliary beat (14-30 Hz) by two slightly detuned
 *     metachronal waves;</li>
 *     <li>strokes: a low-passed noise burst (water pushed) whose cutoff falls as it slows, over a damped low sine (the
 *     body's thump); jelly pulses rise and fall slower and duller;</li>
 *     <li>clicks: short impulses ringing a stiff, high resonance (mineral knocking on mineral);</li>
 *     <li>ripple: a quickening run of tiny strokes (a wave running down repeated units);</li>
 *     <li>scrape: stick-slip friction (a jittered pulse train of slips) with sparse grit;</li>
 *     <li>squelch and gulp: noise through a resonance swept upwards (liquid drawn through an opening), ending in a pop;</li>
 *     <li>bubbles and plops: van den Doel's bubble model ("Physically based models for liquid sounds", ACM TAP 2005): a
 *     sine at the Minnaert frequency (3.26 kHz·mm / radius), damped at d = 0.043 f + 0.0014 f^1.5 per second and rising
 *     as f(1 + ξ d t) as the bubble nears the surface; a plop is an impact transient, a bubble and a splash.</li>
 * </ul>
 * Everything heard underwater is low-passed a little: water carries high frequencies, but the ear hears it muffled.
 */
public final class SoundGen {
    static final int RATE = 44100;

    private SoundGen() {
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "src/main/resources/assets/serilis/sounds/organism");
        String ffmpeg = args.length > 1 ? args[1] : "ffmpeg";
        Files.createDirectories(out);
        Path tmp = Files.createTempDirectory("serilis-soundgen");
        List<String> made = new ArrayList<>();
        for (int v = 0; v < 6; v++) made.add(write(out, tmp, ffmpeg, "cilia", v, cilia(v)));
        for (int v = 0; v < 6; v++) made.add(write(out, tmp, ffmpeg, "stroke", v, stroke(v)));
        for (int v = 0; v < 4; v++) made.add(write(out, tmp, ffmpeg, "stroke_soft", v, strokeSoft(v)));
        for (int v = 0; v < 5; v++) made.add(write(out, tmp, ffmpeg, "click", v, click(v)));
        for (int v = 0; v < 4; v++) made.add(write(out, tmp, ffmpeg, "ripple", v, ripple(v)));
        for (int v = 0; v < 5; v++) made.add(write(out, tmp, ffmpeg, "scrape", v, scrape(v)));
        for (int v = 0; v < 5; v++) made.add(write(out, tmp, ffmpeg, "squelch", v, squelch(v)));
        for (int v = 0; v < 3; v++) made.add(write(out, tmp, ffmpeg, "gulp", v, gulp(v)));
        for (int v = 0; v < 6; v++) made.add(write(out, tmp, ffmpeg, "bubble", v, bubble(v)));
        for (int v = 0; v < 4; v++) made.add(write(out, tmp, ffmpeg, "plop", v, plop(v)));
        System.out.println("SoundGen: " + made.size() + " clips in " + out);
        // molten rock and hot blocks meeting water: assets/serilis/sounds/lava, beside the organisms' folder
        Path lava = out.toAbsolutePath().getParent().resolve("lava");
        Files.createDirectories(lava);
        made.clear();
        for (int v = 0; v < 4; v++) made.add(write(lava, tmp, ffmpeg, "hiss", v, hiss(v)));
        for (int v = 0; v < 3; v++) made.add(write(lava, tmp, ffmpeg, "boil", v, boil(v)));
        for (int v = 0; v < 4; v++) made.add(write(lava, tmp, ffmpeg, "quench", v, quench(v)));
        for (int v = 0; v < 3; v++) made.add(write(lava, tmp, ffmpeg, "pop", v, pop(v)));
        System.out.println("SoundGen: " + made.size() + " clips in " + lava);
    }

    // ---------------------------------------------------------------- molten rock and water

    /**
     * Hiss: steam venting from a hot contact, a turbulent jet: broadband noise peaking a few kHz up (jet noise peaks
     * near a Strouhal number of 0.2: fast steam through narrow cracks is high-pitched), fluttering as the vapour film
     * collapses and re-forms, with a few spits of crackle; a sharp onset and a tail.
     */
    static float[] hiss(int v) {
        SplittableRandom r = new SplittableRandom(20000 + v);
        float dur = 0.7f + 0.18f * v;
        float[] s = new float[samples(dur)];
        Biquad hp = Biquad.highpass(1400 + 200 * v, 0.7), jet = Biquad.bandpass(3800 + 700 * v, 0.9), flutter = Biquad.lowpass(14, 0.7);
        double tau = 0.25 + 0.12 * v;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            double env = (t < 0.012 ? t / 0.012 : Math.exp(-(t - 0.012) / tau)) * fadeInOut(t, dur, 0.004, 0.08);
            double am = 0.65 + 0.35 * Math.tanh(4 * flutter.step(r.nextDouble() * 2 - 1));
            double n = r.nextDouble() * 2 - 1;
            double x = jet.step(n) * 0.8 + hp.step(n) * 0.35;
            if (r.nextDouble() < 0.0006 * env) x += (r.nextDouble() * 2 - 1) * 2.5; // spits
            s[i] = (float) (x * env * am);
        }
        return finish(s, 0.7f);
    }

    /**
     * Boil: a rolling boil, many steam bubbles (radii 2-9 mm: Minnaert 360-1600 Hz) born at the hot surface and
     * collapsing, in bursts as convection cells overturn, over a low rumble. Long and even, faded at both ends, so
     * repeated clips overlap into a continuous boil.
     */
    static float[] boil(int v) {
        SplittableRandom r = new SplittableRandom(21000 + v);
        float dur = 2.2f + 0.3f * v;
        float[] s = new float[samples(dur)];
        Biquad rumble = Biquad.lowpass(160, 0.8), rumble2 = Biquad.lowpass(160, 0.8), surge = Biquad.lowpass(3, 0.7);
        for (int i = 0; i < s.length; i++) {
            double n = rumble2.step(rumble.step(r.nextDouble() * 2 - 1));
            s[i] = (float) (n * 6 * (0.6 + 0.4 * Math.tanh(3 * surge.step(r.nextDouble() * 2 - 1))));
        }
        double t = 0.02;
        while (t < dur - 0.1) {
            double burst = 0.5 + 0.5 * Math.sin(t * (5 + v) + v);
            double radius = 2 + 7 * Math.pow(r.nextDouble(), 1.5);
            addBubble(s, t, 3260 / radius, 0.15, (0.15 + 0.08 * radius) * (0.4 + 0.6 * burst));
            t += 0.004 + 0.03 * r.nextDouble() * (1.2 - burst);
        }
        for (int i = 0; i < s.length; i++) s[i] *= (float) fadeInOut(i / (double) RATE, dur, 0.25, 0.35);
        return finish(s, 0.6f);
    }

    /**
     * Quench: the crackle of a glassy rind breaking as it is chilled: thermal contraction cracks the glass in a burst of
     * sharp ticks (impulses ringing short, stiff resonances 2-8 kHz), thinning out as the rind cools, over a soft hiss.
     */
    static float[] quench(int v) {
        SplittableRandom r = new SplittableRandom(22000 + v);
        float dur = 0.9f + 0.15f * v;
        float[] s = new float[samples(dur)];
        Biquad bed = Biquad.bandpass(5000, 0.7);
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            s[i] = (float) (bed.step(r.nextDouble() * 2 - 1) * 0.12 * Math.exp(-t / 0.35));
        }
        double t = 0.005;
        while (t < dur - 0.05) {
            double f0 = 2000 + 6000 * r.nextDouble(), amp = (0.3 + 0.7 * r.nextDouble()) * Math.exp(-t / 0.5);
            Biquad ring = Biquad.bandpass(f0, 6 + 6 * r.nextDouble());
            int from = (int) (t * RATE), len = (int) (0.02 * RATE);
            for (int i = 0; i < len && from + i < s.length; i++) {
                double x = i < 12 ? (r.nextDouble() * 2 - 1) : 0;
                s[from + i] += (float) (ring.step(x) * amp * 3);
            }
            t += 0.003 + r.nextDouble() * 0.06 * (1 + 3 * t / dur);
        }
        return finish(s, 0.7f);
    }

    /**
     * Pop: a steam burst, water trapped under melt flashing to steam: a low thump (the gas pocket's first expansion),
     * a large bubble's ring (Minnaert at a few centimetres), and a spray of hissing droplets after.
     */
    static float[] pop(int v) {
        SplittableRandom r = new SplittableRandom(23000 + v);
        float dur = 0.9f + 0.1f * v;
        float[] s = new float[samples(dur)];
        Biquad lp = Biquad.lowpass(400, 0.8), spray = Biquad.bandpass(3500, 0.8);
        double phase = 0, f0 = 55 + 12 * v;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            phase += 2 * Math.PI * f0 * (1 - 0.3 * Math.min(1, t / 0.15)) / RATE;
            double thump = Math.sin(phase) * (t < 0.003 ? t / 0.003 : Math.exp(-(t - 0.003) / 0.09));
            double crack = lp.step(r.nextDouble() * 2 - 1) * Math.exp(-t / 0.03) * 2.5;
            double tail = t > 0.05 ? spray.step(r.nextDouble() * 2 - 1) * Math.exp(-(t - 0.05) / 0.3) * 0.35 : 0;
            s[i] = (float) (thump + crack + tail);
        }
        addBubble(s, 0.01, 120 + 40 * v + 30 * r.nextDouble(), 0.2, 0.6);
        return finish(s, 0.85f);
    }

    // ---------------------------------------------------------------- the sounds

    static float[] cilia(int v) {
        SplittableRandom r = new SplittableRandom(1000 + v);
        float dur = 0.7f + 0.12f * v;
        float[] s = new float[samples(dur)];
        double rate = 14 + 3.2 * v + r.nextDouble() * 2;
        double fc = 1300 + 380 * ((v * 3) % 6) + r.nextDouble() * 200, q = 0.7 + 0.1 * (v % 4);
        Biquad band = Biquad.bandpass(fc, q), lp = Biquad.lowpass(4500, 0.7), tilt = Biquad.lowpass(fc * 1.6, 0.5);
        double a = r.nextDouble() * 6.28, b = r.nextDouble() * 6.28;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            double wobble = 1 + 0.05 * Math.sin(2 * Math.PI * 0.7 * t + v);
            a += 2 * Math.PI * rate * wobble / RATE;
            b += 2 * Math.PI * rate * 1.07 * wobble / RATE;
            double am1 = Math.pow(0.5 + 0.5 * Math.sin(a), 2), am2 = Math.pow(0.5 + 0.5 * Math.sin(b), 2);
            double am = 0.3 + 0.7 * 0.5 * (am1 + am2);
            double x = band.step(r.nextDouble() * 2 - 1) * 0.8 + tilt.step(r.nextDouble() * 2 - 1) * 0.15;
            s[i] = (float) (lp.step(x) * am * fadeInOut(t, dur, 0.18, 0.3));
        }
        return normalise(s, 0.5f);
    }

    static float[] stroke(int v) {
        SplittableRandom r = new SplittableRandom(2000 + v);
        float dur = 0.45f + 0.03f * v;
        float[] s = new float[samples(dur)];
        double top = 1000 + 150 * v, bottom = 200 + 20 * v, tau = 0.12 + 0.012 * v;
        double f0 = 64 + 8 * v, thumpTau = 0.05 + 0.006 * v, attack = 0.02 + 0.004 * (v % 3);
        Biquad lp = Biquad.lowpass(top, 0.9), swish = Biquad.bandpass(550 + 60 * v, 1.2);
        double phase = 0;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            if (i % 32 == 0) lp.setLowpass(bottom + (top - bottom) * Math.exp(-t / (dur * 0.35)), 0.9);
            double env = (t < attack ? t / attack : Math.exp(-(t - attack) / tau));
            double noise = lp.step(r.nextDouble() * 2 - 1) * env;
            phase += 2 * Math.PI * f0 * (1 - 0.15 * Math.min(1, t / 0.1)) / RATE;
            double thump = Math.sin(phase) * (t < 0.005 ? t / 0.005 : Math.exp(-(t - 0.005) / thumpTau));
            double tail = swish.step(r.nextDouble() * 2 - 1) * (t < 0.04 ? t / 0.04 : Math.exp(-(t - 0.04) / 0.2)) * 0.12;
            s[i] = (float) (noise * 1.0 + thump * 0.4 + tail);
        }
        return finish(s, 0.8f);
    }

    static float[] strokeSoft(int v) {
        SplittableRandom r = new SplittableRandom(3000 + v);
        float dur = 0.75f + 0.05f * v;
        float[] s = new float[samples(dur)];
        double attack = 0.09 + 0.015 * v, tau = 0.2 + 0.02 * v, top = 600 + 60 * v, bottom = 180;
        Biquad lp = Biquad.lowpass(top, 0.7), lp2 = Biquad.lowpass(top, 0.7);
        double phase = 0, f0 = 75 + 6 * v;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            if (i % 32 == 0) {
                double fc = bottom + (top - bottom) * Math.exp(-t / (dur * 0.4));
                lp.setLowpass(fc, 0.7);
                lp2.setLowpass(fc, 0.7);
            }
            double rise = Math.sin(Math.min(1, t / attack) * Math.PI / 2);
            double env = t < attack ? rise * rise : Math.exp(-(t - attack) / tau);
            phase += 2 * Math.PI * f0 / RATE;
            double thump = Math.sin(phase) * (t < 0.06 ? t / 0.06 : Math.exp(-(t - 0.06) / 0.15));
            s[i] = (float) (lp2.step(lp.step(r.nextDouble() * 2 - 1)) * env * 1.4 + thump * 0.15);
        }
        return finish(s, 0.7f);
    }

    static float[] click(int v) {
        SplittableRandom r = new SplittableRandom(4000 + v);
        float dur = 0.2f;
        float[] e = new float[samples(dur)];
        int clicks = v % 3 + 1;
        int at = (int) (0.004 * RATE);
        for (int c = 0; c < clicks; c++) {
            float amp = c == 0 ? 1 : 0.5f + 0.4f * (float) r.nextDouble();
            for (int k = 0; k < (int) (0.002 * RATE) && at + k < e.length; k++) e[at + k] += (float) ((r.nextDouble() * 2 - 1) * amp * Math.exp(-k / (0.0004 * RATE)));
            at += (int) ((0.025 + 0.03 * r.nextDouble()) * RATE);
        }
        Biquad ring = Biquad.bandpass(2400 + 400 * v, 12), knock = Biquad.bandpass(950 + 90 * v, 6);
        float[] s = new float[e.length];
        for (int i = 0; i < s.length; i++) s[i] = (float) (ring.step(e[i]) * 1.0 + knock.step(e[i]) * 0.6);
        return finish(s, 0.7f);
    }

    static float[] ripple(int v) {
        SplittableRandom r = new SplittableRandom(5000 + v);
        int grains = 7 + 2 * v;
        double interval = 0.07, total = 0;
        for (int k = 0; k < grains; k++) total += interval * (1 - 0.35 * k / (double) grains);
        float dur = (float) (total + 0.15);
        float[] s = new float[samples(dur)];
        double start = 0.005;
        for (int k = 0; k < grains; k++) {
            double shape = 0.4 + 0.6 * Math.pow(Math.sin(Math.PI * k / (grains - 1.0)), 0.7);
            Biquad lp = Biquad.lowpass(800 + 500 * r.nextDouble(), 0.9);
            double f0 = 110 + 20 * r.nextDouble(), phase = 0;
            int from = (int) (start * RATE);
            for (int i = 0; i < (int) (0.09 * RATE) && from + i < s.length; i++) {
                double t = i / (double) RATE;
                double env = t < 0.006 ? t / 0.006 : Math.exp(-(t - 0.006) / 0.018);
                phase += 2 * Math.PI * f0 / RATE;
                s[from + i] += (float) ((lp.step(r.nextDouble() * 2 - 1) * 1.0 + Math.sin(phase) * 0.12) * env * shape);
            }
            start += interval * (1 - 0.35 * k / (double) grains);
        }
        return finish(s, 0.7f);
    }

    static float[] scrape(int v) {
        SplittableRandom r = new SplittableRandom(6000 + v);
        float dur = 0.55f + 0.07f * v;
        float[] s = new float[samples(dur)];
        Biquad body = Biquad.bandpass(850 + 150 * v, 1.2), grit = Biquad.bandpass(2200 + 200 * v, 4), lp = Biquad.lowpass(3500, 0.7);
        double slipRate = 9 + 1.5 * v, nextSlip = 0, slip = 0;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            if (t >= nextSlip) {
                slip = 0.5 + 0.5 * r.nextDouble();
                nextSlip = t + (1 / slipRate) * (0.6 + 0.8 * r.nextDouble());
            }
            slip *= Math.exp(-1.0 / (0.025 * RATE));
            double g = r.nextDouble() < 0.0015 ? (r.nextDouble() * 2 - 1) * 3 : 0;
            double x = body.step(r.nextDouble() * 2 - 1) * (0.25 + slip) + grit.step(g) * 0.6;
            s[i] = (float) (lp.step(x) * fadeInOut(t, dur, 0.08, 0.15));
        }
        return normalise(s, 0.6f);
    }

    static float[] squelch(int v) {
        SplittableRandom r = new SplittableRandom(7000 + v);
        float dur = 0.3f + 0.035f * v;
        float body = dur - 0.08f;
        float[] s = new float[samples(dur)];
        double from = 320 + 30 * v, to = 1100 + 120 * v;
        Biquad res = Biquad.bandpass(from, 5), lp = Biquad.lowpass(4000, 0.7);
        double phase = 0;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            double k = Math.min(1, t / body);
            double fc = from * Math.pow(to / from, k * k);
            if (i % 16 == 0) res.setBandpass(fc, 5);
            double env = t < 0.02 ? t / 0.02 : t < body ? 1 - 0.4 * k : 0.6 * Math.exp(-(t - body) / 0.02);
            phase += 2 * Math.PI * fc * 0.5 / RATE;
            s[i] = (float) (lp.step(res.step(r.nextDouble() * 2 - 1) * 1.2 + Math.sin(phase) * 0.15) * env);
        }
        // a small pop or two as it closes
        int pops = 1 + v % 2;
        for (int p = 0; p < pops; p++) addBubble(s, body - 0.03 + 0.04 * p, 900 + 250 * r.nextDouble(), 0.15, 0.5);
        return finish(s, 0.7f);
    }

    static float[] gulp(int v) {
        SplittableRandom r = new SplittableRandom(8000 + v);
        float dur = 0.5f + 0.04f * v;
        float[] s = new float[samples(dur)];
        Biquad formant = Biquad.bandpass(380 + 40 * v, 3), lp = Biquad.lowpass(2500, 0.7);
        double phase = 0;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            double f = 170 - 75 * Math.min(1, t / 0.22) - 8 * v;
            phase += 2 * Math.PI * f / RATE;
            double env = t < 0.03 ? t / 0.03 : Math.exp(-(t - 0.03) / 0.12);
            s[i] = (float) (lp.step(Math.sin(phase) * 0.7 + formant.step(r.nextDouble() * 2 - 1) * 0.9) * env);
        }
        addBubble(s, 0.22, 380 + 40 * v + 30 * r.nextDouble(), 0.3, 0.8);
        return finish(s, 0.8f);
    }

    static float[] bubble(int v) {
        SplittableRandom r = new SplittableRandom(9000 + v);
        float dur = 0.45f;
        float[] s = new float[samples(dur)];
        int count = 1 + v % 4;
        for (int b = 0; b < count; b++) {
            double radiusMm = 1.4 + 3.6 * r.nextDouble();
            double f0 = 3260 / radiusMm;
            addBubble(s, 0.01 + 0.3 * r.nextDouble() * (b == 0 ? 0.2 : 1), f0, 0.1, 0.4 + 0.15 * radiusMm);
        }
        return finish(s, 0.6f);
    }

    static float[] plop(int v) {
        SplittableRandom r = new SplittableRandom(10000 + v);
        float dur = 0.35f;
        float[] s = new float[samples(dur)];
        Biquad lp = Biquad.lowpass(2500, 0.7), hp = Biquad.highpass(1500, 0.7), muffle = Biquad.lowpass(4000, 0.7);
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            double impact = t < 0.004 ? lp.step(r.nextDouble() * 2 - 1) * (1 - t / 0.004) * 0.5 : lp.step(0);
            double splash = t > 0.01 ? muffle.step(hp.step(r.nextDouble() * 2 - 1)) * Math.exp(-(t - 0.01) / 0.06) * 0.08 : 0;
            s[i] = (float) (impact + splash);
        }
        addBubble(s, 0.003, 320 + 110 * v + 60 * r.nextDouble(), 0.3, 1);
        return finish(s, 0.75f);
    }

    /**
     * Adds one bubble (van den Doel): a sine at {@code f0} Hz, damped at d = 0.043 f0 + 0.0014 f0^1.5 per second, its
     * frequency rising as f0 (1 + ξ d t).
     */
    static void addBubble(float[] s, double at, double f0, double xi, double amp) {
        double d = 0.043 * f0 + 0.0014 * Math.pow(f0, 1.5);
        int from = (int) (at * RATE), length = (int) (6 / d * RATE);
        double phase = 0;
        for (int i = 0; i < length && from + i < s.length; i++) {
            double t = i / (double) RATE;
            phase += 2 * Math.PI * f0 * (1 + xi * d * t) / RATE;
            double attack = Math.min(1, t / 0.0008);
            s[from + i] += (float) (Math.sin(phase) * Math.exp(-d * t) * amp * attack);
        }
    }

    // ---------------------------------------------------------------- helpers

    static int samples(float seconds) {
        return Math.round(seconds * RATE);
    }

    static double fadeInOut(double t, double dur, double in, double out) {
        double a = Math.min(1, t / in), b = Math.min(1, Math.max(0, (dur - t) / out));
        return Math.sin(a * Math.PI / 2) * Math.sin(a * Math.PI / 2) * Math.sin(b * Math.PI / 2) * Math.sin(b * Math.PI / 2);
    }

    /** Short fades at both ends (no clicks), then normalised. */
    static float[] finish(float[] s, float peak) {
        int edge = (int) (0.002 * RATE);
        for (int i = 0; i < edge && i < s.length; i++) {
            s[i] *= i / (float) edge;
            s[s.length - 1 - i] *= i / (float) edge;
        }
        int tail = Math.min(s.length / 4, (int) (0.03 * RATE));
        for (int i = 0; i < tail; i++) s[s.length - 1 - i] *= i / (float) tail;
        return normalise(s, peak);
    }

    static float[] normalise(float[] s, float peak) {
        float max = 1e-9f;
        for (float x : s) max = Math.max(max, Math.abs(x));
        for (int i = 0; i < s.length; i++) s[i] *= peak / max;
        return s;
    }

    static String write(Path out, Path tmp, String ffmpeg, String name, int variant, float[] s) throws IOException, InterruptedException {
        String file = name + "_" + (variant + 1);
        Path wav = tmp.resolve(file + ".wav"), ogg = out.resolve(file + ".ogg");
        Files.write(wav, wav(s));
        Process p = new ProcessBuilder(ffmpeg, "-y", "-loglevel", "error", "-i", wav.toString(), "-c:a", "libvorbis", "-q:a", "3", "-ac", "1", ogg.toString())
                .inheritIO().start();
        if (p.waitFor() != 0) throw new IOException("ffmpeg failed on " + file);
        Files.delete(wav);
        return file;
    }

    /** 16-bit mono PCM WAV. */
    static byte[] wav(float[] s) {
        ByteBuffer b = ByteBuffer.allocate(44 + s.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + s.length * 2).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes()).putInt(s.length * 2);
        for (float x : s) b.putShort((short) Math.round(Math.clamp(x, -1f, 1f) * 32767));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.writeBytes(b.array());
        return o.toByteArray();
    }

    /** An RBJ biquad (direct form I). */
    static final class Biquad {
        double b0, b1, b2, a1, a2, x1, x2, y1, y2;

        static Biquad lowpass(double fc, double q) {
            Biquad f = new Biquad();
            f.setLowpass(fc, q);
            return f;
        }

        static Biquad highpass(double fc, double q) {
            Biquad f = new Biquad();
            double w = 2 * Math.PI * fc / RATE, c = Math.cos(w), alpha = Math.sin(w) / (2 * q), a0 = 1 + alpha;
            f.b0 = (1 + c) / 2 / a0;
            f.b1 = -(1 + c) / a0;
            f.b2 = (1 + c) / 2 / a0;
            f.a1 = -2 * c / a0;
            f.a2 = (1 - alpha) / a0;
            return f;
        }

        static Biquad bandpass(double fc, double q) {
            Biquad f = new Biquad();
            f.setBandpass(fc, q);
            return f;
        }

        void setLowpass(double fc, double q) {
            double w = 2 * Math.PI * Math.min(fc, RATE * 0.45) / RATE, c = Math.cos(w), alpha = Math.sin(w) / (2 * q), a0 = 1 + alpha;
            b0 = (1 - c) / 2 / a0;
            b1 = (1 - c) / a0;
            b2 = (1 - c) / 2 / a0;
            a1 = -2 * c / a0;
            a2 = (1 - alpha) / a0;
        }

        /** Constant 0 dB peak gain. */
        void setBandpass(double fc, double q) {
            double w = 2 * Math.PI * Math.min(fc, RATE * 0.45) / RATE, c = Math.cos(w), alpha = Math.sin(w) / (2 * q), a0 = 1 + alpha;
            b0 = alpha / a0;
            b1 = 0;
            b2 = -alpha / a0;
            a1 = -2 * c / a0;
            a2 = (1 - alpha) / a0;
        }

        double step(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            return y;
        }
    }
}
