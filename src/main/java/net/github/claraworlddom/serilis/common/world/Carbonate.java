package net.github.claraworlddom.serilis.common.world;

/**
 * The water's carbonate chemistry (pure; 3 December 2026): from dissolved inorganic carbon (DIC) and carbonate
 * alkalinity, the pH, the dissolved CO2 and the saturation state of calcite and aragonite (Ω), as oceanographers work
 * them out, reduced to what is cheap.
 * <ul>
 *     <li><b>Units</b>: DIC and alkalinity in µmol/kg, taken as mmol per block of water (a cubic metre; the density of
 *     sea water, 1.025, is ignored).</li>
 *     <li><b>Alkalinity</b> is carbonate alkalinity only ([HCO3-] + 2 [CO3--]); borate, phosphate and water's own
 *     ions are left out. With them DIC and alkalinity fix [H+] through one quadratic, so speciation is a square root.</li>
 *     <li><b>Constants</b>: K1 and K2 of carbonic acid from Lueker, Dickson and Keeling (2000) for sea water (total pH
 *     scale) and Millero (1979) for fresh water; CO2 solubility K0 from Weiss (1974); calcite and aragonite
 *     solubility products from Mucci (1983), corrected for pressure after Millero (1995): a kilometre down the
 *     products are a quarter larger and at 4 km about twice, which with the cold and the CO2 respired into deep water is
 *     why deep water dissolves carbonate (the saturation horizons and the carbonate compensation depth).</li>
 *     <li><b>Calcium</b>: 10.28 mmol/kg in sea water of 35 ‰ (scaled with salinity); in fresh water half the
 *     alkalinity (river water's alkalinity mostly comes from weathered limestone, a calcium for every two
 *     equivalents), at least 0.02 mmol/kg.</li>
 * </ul>
 * Constants depend only on temperature, salinity and depth, so the solver works them out when it counts a cell's blocks
 * and each update only solves the quadratic.
 */
public final class Carbonate {
    private Carbonate() {
    }

    /** Calcium in sea water of 35 ‰ (mol/kg). */
    public static final double SEA_CALCIUM = 0.01028;
    /**
     * Carbonate alkalinity of fresh water (µmol/kg): about the world rivers' mean (Meybeck 1987: ~1 mmol/kg, most of it
     * from weathered limestone); over limestone it rises, on granite it is a fraction of this.
     */
    public static final double FRESH_ALKALINITY = 1000;
    /** Today's sea water's carbonate alkalinity (µmol/kg; total alkalinity is ~2300, of which ~100 is borate). */
    public static final double SEA_ALKALINITY = 2200;
    /** Pre-industrial CO2 (µatm). */
    public static final double MODERN_CO2 = 280;
    /**
     * Carbon fixed or respired per gram of oxygen made or used (mmol): 31.25 mmol of O2 a gram, over a photosynthetic and
     * respiratory quotient of 1.3 (Redfield-like organic matter: 138 O2 to 106 C).
     */
    public static final double C_PER_O2 = 1000 / 32.0 / 1.3;
    /**
     * CO2 respired into deep water as it ages (µmol/kg, reached over {@link #REGEN_SCALE} metres below the surface) and
     * the alkalinity that comes with it (shells and skeletons dissolving: about 0.4 per carbon). Today's deep sea holds
     * 100-300 µmol/kg more DIC than the surface; 120 puts today's aragonite saturation horizon near 1 km and the
     * calcite one near 2.7 km at 2 °C, between the real Atlantic's and Pacific's.
     */
    public static final double REGEN_DIC = 120, REGEN_SCALE = 500, REGEN_ALK = 0.4;
    /** Calcium carbonate per block of shell or rock (mol: 2.71 g/cm³, 100 g/mol). */
    public static final double CACO3_PER_BLOCK = 27100;
    /** Gas constant in cm³ bar / (mol K), for the pressure corrections. */
    private static final double R = 83.131;

    /** Indices into a constants array. */
    public static final int K0 = 0, K1 = 1, K2 = 2, KSP_CALCITE = 3, KSP_ARAGONITE = 4, CALCIUM = 5, CONSTANTS = 6;

    /**
     * The equilibrium constants for water at {@code t} °C, salinity {@code s} ‰ and {@code metres} under the surface,
     * into {@code out}: K0 (mol/kg/atm), K1, K2 (mol/kg), the calcite and aragonite solubility products (mol²/kg²) and the
     * sea water's calcium (mol/kg; 0 for fresh water, whose calcium follows its alkalinity: {@link #calcium}).
     */
    public static void constants(double t, double s, double metres, double[] out) {
        t = Math.clamp(t, -2, 60);
        s = Math.clamp(s, 0, 45);
        double tk = t + 273.15, lnT = Math.log(tk), t100 = tk / 100;
        double pk1, pk2;
        if (s >= 5) {
            double ss = Math.max(19, s); // (Lueker's fit holds from 19 to 43 ‰)
            pk1 = 3633.86 / tk - 61.2172 + 9.6777 * lnT - 0.011555 * ss + 0.0001152 * ss * ss;
            pk2 = 471.78 / tk + 25.9290 - 3.16967 * lnT - 0.01781 * ss + 0.0001122 * ss * ss;
        } else {
            pk1 = -126.34048 + 6320.813 / tk + 19.568224 * lnT;
            pk2 = -90.18333 + 5143.692 / tk + 14.613358 * lnT;
        }
        out[K1] = Math.pow(10, -pk1);
        out[K2] = Math.pow(10, -pk2);
        out[K0] = Math.exp(-60.2409 + 93.4517 / t100 + 23.3585 * Math.log(t100) + s * (0.023517 - 0.023656 * t100 + 0.0047036 * t100 * t100));
        double sq = Math.sqrt(s), log10T = Math.log10(tk), s15 = s * sq;
        double logC = -171.9065 - 0.077993 * tk + 2839.319 / tk + 71.595 * log10T + (-0.77712 + 0.0028426 * tk + 178.34 / tk) * sq - 0.07711 * s + 0.0041249 * s15;
        double logA = -171.945 - 0.077993 * tk + 2903.293 / tk + 71.595 * log10T + (-0.068393 + 0.0017276 * tk + 88.135 / tk) * sq - 0.10018 * s + 0.0059415 * s15;
        // pressure (bar, 10 m of water a bar): ln(Kp/K) = -(ΔV/RT) P + 0.5 (Δκ/RT) P²
        double p = Math.max(0, metres) / 10, dk = (-11.76 + 0.3692 * t) * 1e-3, rt = R * tk;
        double lnC = -(-48.76 + 0.5304 * t) / rt * p + 0.5 * dk / rt * p * p, lnA = -(-45.96 + 0.5304 * t) / rt * p + 0.5 * dk / rt * p * p;
        out[KSP_CALCITE] = Math.pow(10, logC) * Math.exp(lnC);
        out[KSP_ARAGONITE] = Math.pow(10, logA) * Math.exp(lnA);
        out[CALCIUM] = s >= 5 ? SEA_CALCIUM * s / 35 : 0;
    }

    /** Calcium (mol/kg): the sea water's (constants' {@link #CALCIUM}), or for fresh water half its alkalinity. */
    public static double calcium(double seaCalcium, double alk) {
        return seaCalcium > 0 ? seaCalcium : Math.max(2e-5, 0.5e-6 * alk);
    }

    /**
     * [H+] (mol/kg) of water with this DIC and carbonate alkalinity (µmol/kg): the positive root of
     * A H² + (A − D) K1 H + (A − 2D) K1 K2 = 0, in its numerically stable form. Alkalinity is held within (0, 2 DIC),
     * where carbonate alkalinity can be.
     */
    public static double hydrogen(double dic, double alk, double k1, double k2) {
        double d = Math.max(1e-3, dic) * 1e-6, a = Math.clamp(alk, 1e-3, 1.999 * Math.max(1e-3, dic)) * 1e-6;
        double b = (a - d) * k1, c = (a - 2 * d) * k1 * k2;
        double root = Math.sqrt(b * b - 4 * a * c);
        return b >= 0 ? 2 * c / (-b - root) : (-b + root) / (2 * a);
    }

    /** Dissolved CO2 (µmol/kg) at this [H+]. */
    public static double co2(double dic, double h, double k1, double k2) {
        return dic * h * h / (h * h + k1 * h + k1 * k2);
    }

    /** Carbonate ion (µmol/kg) at this [H+]. */
    public static double carbonateIon(double dic, double h, double k1, double k2) {
        return dic * k1 * k2 / (h * h + k1 * h + k1 * k2);
    }

    /**
     * DIC (µmol/kg) of water with this carbonate alkalinity in equilibrium with dissolved CO2 {@code co2} (µmol/kg,
     * K0 × pCO2): alkalinity = CO2 (K1/H + 2 K1K2/H²) is a quadratic in H.
     */
    public static double equilibriumDic(double alk, double co2, double k1, double k2) {
        double a = Math.max(1e-3, alk) * 1e-6, c = Math.max(1e-9, co2) * 1e-6;
        double h = (c * k1 + Math.sqrt(c * c * k1 * k1 + 8 * a * c * k1 * k2)) / (2 * a);
        return co2 * (1 + k1 / h + k1 * k2 / (h * h));
    }

    /** CO2 respired into water this far under the surface ({@link #REGEN_DIC}, µmol/kg). */
    public static double regenerated(double metres) {
        return metres <= 0 ? 0 : REGEN_DIC * (1 - Math.exp(-metres / REGEN_SCALE));
    }

    /**
     * Water at rest in equilibrium with the air (pCO2 in µatm, surface alkalinity in µmol/kg) as it is this far down,
     * with the respired CO2 and dissolved carbonate of its depth: {DIC, alkalinity} into {@code out}.
     */
    public static void background(double[] k, double pco2, double surfaceAlk, double metres, double[] out) {
        double regen = regenerated(metres);
        out[0] = equilibriumDic(surfaceAlk, k[K0] * pco2, k[K1], k[K2]) + regen;
        out[1] = surfaceAlk + REGEN_ALK * regen;
    }

    /** Indices into a state array. */
    public static final int PH = 0, OMEGA_CALCITE = 1, OMEGA_ARAGONITE = 2, PCO2 = 3, STATE = 4;

    /** pH (total scale), Ω of calcite and aragonite, and pCO2 (µatm) of water with this DIC and alkalinity into {@code out}. */
    public static void state(double dic, double alk, double[] k, double[] out) {
        double h = hydrogen(dic, alk, k[K1], k[K2]);
        double co3 = carbonateIon(dic, h, k[K1], k[K2]) * 1e-6, ca = calcium(k[CALCIUM], alk);
        out[PH] = -Math.log10(h);
        out[OMEGA_CALCITE] = ca * co3 / k[KSP_CALCITE];
        out[OMEGA_ARAGONITE] = ca * co3 / k[KSP_ARAGONITE];
        out[PCO2] = co2(dic, h, k[K1], k[K2]) / k[K0];
    }
}
