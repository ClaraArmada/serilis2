package net.github.claraworlddom.serilis.common.sky;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The stars: the brightest real ones, then fainter ones generated to match how stars are spread over Earth's sky (a
 * world's own faint stars, from its seed).
 * <ul>
 *     <li><b>Real stars</b>: about 130 of the brightest (and those that complete the familiar patterns: Orion, the
 *     Plough, Cassiopeia, the Southern Cross, Scorpius, the Summer Triangle, the Pleiades...), J2000 positions, visual
 *     magnitude and B-V colour. Typed in from standard values, rounded: good to a fraction of a degree, not an
 *     astrometric catalogue.</li>
 *     <li><b>Generated stars</b> down to magnitude 6.5 (about 8,000, as many as the naked eye sees): counts rising with
 *     magnitude as Earth's do, crowding towards the galactic plane (more so the fainter), colours drawn from the
 *     spread of real stars' (most white to orange, a few blue or red).</li>
 *     <li><b>Deep time</b>: stars move: over a few hundred thousand years the constellations dissolve. Beyond
 *     {@link #CONSTELLATION_YEARS} the real stars are replaced by generated bright ones; the galaxy stays.</li>
 * </ul>
 * Each star: equatorial unit vector (x to the equinox, z to the north celestial pole), magnitude, colour (RGB).
 */
public final class StarCatalog {
    /** Beyond this many years ago, today's constellations are gone. */
    public static final double CONSTELLATION_YEARS = 200_000;
    /** Faintest star drawn. */
    public static final double LIMIT = 6.5;

    /** {RA hours, Dec degrees, V magnitude, B-V}. */
    static final double[][] BRIGHT = {
            {6.752, -16.716, -1.46, 0.00}, // Sirius
            {6.399, -52.696, -0.74, 0.15}, // Canopus
            {14.660, -60.834, -0.27, 0.71}, // Alpha Centauri
            {14.261, 19.182, -0.05, 1.23}, // Arcturus
            {18.616, 38.784, 0.03, 0.00}, // Vega
            {5.278, 45.998, 0.08, 0.80}, // Capella
            {5.242, -8.202, 0.13, -0.03}, // Rigel
            {7.655, 5.225, 0.34, 0.42}, // Procyon
            {1.629, -57.237, 0.46, -0.16}, // Achernar
            {5.919, 7.407, 0.50, 1.85}, // Betelgeuse
            {14.064, -60.373, 0.61, -0.23}, // Hadar
            {19.846, 8.868, 0.76, 0.22}, // Altair
            {12.443, -63.099, 0.76, -0.24}, // Acrux
            {4.599, 16.509, 0.86, 1.54}, // Aldebaran
            {16.490, -26.432, 0.96, 1.83}, // Antares
            {13.420, -11.161, 0.97, -0.23}, // Spica
            {7.755, 28.026, 1.14, 1.00}, // Pollux
            {22.961, -29.622, 1.16, 0.09}, // Fomalhaut
            {20.690, 45.280, 1.25, 0.09}, // Deneb
            {12.795, -59.689, 1.25, -0.24}, // Mimosa
            {10.140, 11.967, 1.40, -0.11}, // Regulus
            {6.977, -28.972, 1.50, -0.21}, // Adhara
            {7.577, 31.888, 1.58, 0.03}, // Castor
            {17.560, -37.104, 1.62, -0.22}, // Shaula
            {12.519, -57.113, 1.63, 1.60}, // Gacrux
            {5.419, 6.350, 1.64, -0.22}, // Bellatrix
            {5.438, 28.608, 1.65, -0.13}, // Elnath
            {9.220, -69.717, 1.67, 0.07}, // Miaplacidus
            {5.604, -1.202, 1.69, -0.18}, // Alnilam
            {22.137, -46.961, 1.73, -0.07}, // Alnair
            {5.679, -1.943, 1.77, -0.21}, // Alnitak
            {12.900, 55.960, 1.77, -0.02}, // Alioth
            {11.062, 61.751, 1.79, 1.07}, // Dubhe
            {3.405, 49.861, 1.79, 0.48}, // Mirfak
            {7.140, -26.393, 1.83, 0.68}, // Wezen
            {17.622, -42.998, 1.86, 0.40}, // Sargas
            {18.403, -34.385, 1.85, -0.03}, // Kaus Australis
            {8.375, -59.509, 1.86, 1.28}, // Avior
            {13.792, 49.313, 1.86, -0.19}, // Alkaid
            {5.992, 44.948, 1.90, 0.08}, // Menkalinan
            {16.811, -69.028, 1.91, 1.45}, // Atria
            {6.629, 16.399, 1.92, 0.00}, // Alhena
            {20.427, -56.735, 1.94, -0.20}, // Peacock
            {8.745, -54.709, 1.96, 0.04}, // delta Velorum
            {6.378, -17.956, 1.98, -0.24}, // Mirzam
            {9.460, -8.659, 1.98, 1.44}, // Alphard
            {2.530, 89.264, 1.98, 0.60}, // Polaris
            {2.120, 23.462, 2.00, 1.15}, // Hamal
            {10.333, 19.842, 2.01, 1.13}, // Algieba
            {0.727, -17.987, 2.04, 1.02}, // Diphda
            {18.921, -26.297, 2.05, -0.13}, // Nunki
            {14.111, -36.370, 2.06, 1.01}, // Menkent
            {1.162, 35.621, 2.05, 1.58}, // Mirach
            {0.140, 29.091, 2.06, -0.11}, // Alpheratz
            {17.582, 12.560, 2.08, 0.15}, // Rasalhague
            {14.845, 74.156, 2.08, 1.47}, // Kochab
            {5.796, -9.670, 2.09, -0.17}, // Saiph
            {11.818, 14.572, 2.14, 0.09}, // Denebola
            {3.136, 40.956, 2.12, -0.05}, // Algol
            {22.711, -46.885, 2.07, 1.60}, // beta Gruis
            {12.692, -48.960, 2.17, -0.01}, // gamma Centauri
            {9.285, -59.275, 2.21, 0.18}, // Aspidiske
            {9.133, -43.433, 2.21, 1.66}, // Suhail
            {15.578, 26.715, 2.22, -0.02}, // Alphecca
            {5.533, -0.299, 2.23, -0.22}, // Mintaka
            {20.370, 40.257, 2.23, 0.67}, // Sadr
            {17.943, 51.489, 2.23, 1.52}, // Eltanin
            {0.675, 56.537, 2.24, 1.17}, // Schedar
            {8.060, -40.003, 2.25, -0.26}, // Naos
            {2.065, 42.330, 2.10, 1.37}, // Almach
            {0.153, 59.150, 2.28, 0.34}, // Caph
            {14.750, 27.074, 2.37, 0.97}, // Izar
            {16.006, -22.622, 2.29, -0.12}, // Dschubba
            {16.836, -34.293, 2.29, 1.15}, // epsilon Scorpii
            {13.665, -53.466, 2.30, -0.17}, // epsilon Centauri
            {14.699, -47.388, 2.30, -0.15}, // alpha Lupi
            {11.031, 56.383, 2.37, -0.02}, // Merak
            {0.438, -42.306, 2.40, 1.09}, // Ankaa
            {21.736, 9.875, 2.38, 1.52}, // Enif
            {11.897, 53.695, 2.43, 0.04}, // Phecda
            {23.063, 28.083, 2.42, 1.67}, // Scheat
            {17.173, -15.725, 2.43, 0.06}, // Sabik
            {7.402, -29.303, 2.45, -0.08}, // Aludra
            {23.079, 15.205, 2.48, -0.04}, // Markab
            {21.310, 62.586, 2.45, 0.22}, // Alderamin
            {3.038, 4.090, 2.54, 1.64}, // Menkar
            {11.235, 20.524, 2.56, 0.12}, // Zosma
            {5.546, -17.822, 2.58, 0.21}, // Arneb
            {12.263, -17.542, 2.59, -0.11}, // Gienah (Corvus)
            {15.738, 6.426, 2.63, 1.17}, // Unukalhai
            {1.430, 60.235, 2.66, 0.13}, // Ruchbah
            {12.257, 57.033, 3.31, 0.08}, // Megrez
            {13.399, 54.925, 2.23, 0.02}, // Mizar
            {0.945, 60.717, 2.39, -0.15}, // gamma Cassiopeiae
            {1.907, 63.670, 3.38, -0.15}, // Segin
            {18.350, -29.828, 2.70, 1.38}, // Kaus Media
            {18.466, -25.422, 2.81, 1.04}, // Kaus Borealis
            {19.044, -29.880, 2.60, 0.08}, // Ascella
            {19.512, 27.960, 3.08, 1.13}, // Albireo
            {20.770, 33.970, 2.48, 1.03}, // Gienah (Cygnus)
            {19.750, 45.131, 2.87, -0.03}, // delta Cygni
            {0.220, 15.184, 2.83, -0.23}, // Algenib
            {13.036, 10.959, 2.83, 0.94}, // Vindemiatrix
            {12.694, -1.449, 2.74, 0.36}, // Porrima
            {3.791, 24.105, 2.87, -0.09}, // Alcyone (Pleiades)
            {3.748, 24.113, 3.70, -0.11}, // Electra
            {3.763, 24.368, 3.87, -0.07}, // Maia
            {3.772, 23.948, 4.18, -0.06}, // Merope
            {3.754, 24.467, 4.30, -0.11}, // Taygeta
            {3.819, 24.053, 3.62, -0.08}, // Atlas
            {19.771, 10.613, 2.72, 1.52}, // Tarazed
            {17.244, 14.390, 2.78, 1.16}, // Rasalgethi
            {16.504, 21.490, 2.77, 0.94}, // Kornephoros
            {14.848, -16.042, 2.75, 0.15}, // Zubenelgenubi
            {15.283, -9.383, 2.61, -0.07}, // Zubeneschamali
            {16.091, -19.805, 2.62, -0.07}, // Graffias
            {17.512, -37.296, 2.70, -0.22}, // Lesath
            {3.902, 31.884, 2.85, 0.27}, // Atik
            {4.950, 33.166, 2.69, 1.53}, // Hassaleh
            {6.732, 25.131, 2.98, 1.38}, // Mebsuta
            {6.383, 22.514, 2.88, 1.64}, // Tejat
            {1.911, 20.808, 2.64, 0.13}, // Sheratan
            {12.934, 38.318, 2.89, -0.12}, // Cor Caroli
            {18.982, 32.690, 3.25, -0.05}, // Sulafat
            {18.835, 33.363, 3.52, 0.00}, // Sheliak
            {14.073, 64.376, 3.65, -0.05}, // Thuban
            {17.507, 52.301, 2.79, 0.98}, // Rastaban
            {23.656, 77.632, 3.21, 1.03}, // Errai
            {5.585, 9.934, 3.39, -0.18}, // Meissa
            {12.252, -58.749, 2.79, -0.23}, // delta Crucis
            {10.715, -64.394, 2.76, -0.22}, // theta Carinae
            {8.159, -47.337, 1.83, -0.14}, // gamma Velorum
            {22.097, -0.320, 2.95, 0.97}, // Sadalmelik
            {21.526, -5.571, 2.90, 0.83}, // Sadalsuud
            {20.350, -14.781, 3.05, 0.79}, // Dabih
            {21.784, -16.127, 2.85, 0.18}, // Deneb Algedi
    };

    /** Equatorial unit vector, magnitude, colour (RGB 0..1), per star. */
    public record Star(double x, double y, double z, double magnitude, float r, float g, float b) {}

    /**
     * The stars of a sky: real bright ones (unless {@code epochYears} is past {@link #CONSTELLATION_YEARS}), then
     * generated ones from {@code seed}.
     */
    public static List<Star> stars(long seed, double epochYears) {
        List<Star> out = new ArrayList<>();
        boolean real = epochYears < CONSTELLATION_YEARS;
        if (real) {
            for (double[] s : BRIGHT) {
                double ra = Math.toRadians(s[0] * 15), dec = Math.toRadians(s[1]);
                float[] c = colour(s[3]);
                out.add(new Star(Math.cos(dec) * Math.cos(ra), Math.cos(dec) * Math.sin(ra), Math.sin(dec), s[2], c[0], c[1], c[2]));
            }
        }
        SplittableRandom r = new SplittableRandom(seed ^ 0x5741525341L);
        // cumulative counts on Earth's sky: roughly N(<m) = 4.6 x 10^(0.48 m) at the bright end, ~8,000 to 6.5
        double brightest = real ? 3.0 : -1.2;
        int total = (int) Math.round(4.6 * Math.pow(10, 0.48 * LIMIT));
        int already = (int) Math.round(4.6 * Math.pow(10, 0.48 * brightest));
        for (int n = Math.max(0, already); n < total; n++) {
            // magnitude from the cumulative law (inverse), so the counts follow it
            double m = Math.log10((n + r.nextDouble()) / 4.6) / 0.48;
            if (m < brightest) continue;
            // position: uniform on the sky, then kept with a chance that favours the galactic plane (more for faint stars)
            double[] v;
            double faint = Math.clamp((m - 1) / (LIMIT - 1), 0, 1);
            while (true) {
                double z = r.nextDouble() * 2 - 1, a = r.nextDouble() * 2 * Math.PI, c = Math.sqrt(1 - z * z);
                v = new double[]{c * Math.cos(a), c * Math.sin(a), z};
                double b = Math.toDegrees(Math.asin(Galaxy.latitudeOf(v)));
                double keep = (0.45 + (0.55 + 1.6 * faint) * Math.exp(-Math.abs(b) / (10 + 8 * (1 - faint)))) / (1 + 1.6 * faint);
                if (r.nextDouble() < keep) break;
            }
            float[] c = colour(colourIndex(r));
            out.add(new Star(v[0], v[1], v[2], m, c[0], c[1], c[2]));
        }
        return out;
    }

    /** A B-V drawn from the spread of naked-eye stars (most 0..1.5; a few hot blue ones). */
    static double colourIndex(SplittableRandom r) {
        double u = r.nextDouble();
        if (u < 0.15) return -0.25 + r.nextDouble() * 0.25; // B stars
        if (u < 0.45) return r.nextDouble() * 0.4; // A and F
        if (u < 0.6) return 0.5 + r.nextDouble() * 0.4; // G
        if (u < 0.95) return 0.9 + r.nextDouble() * 0.6; // K giants
        return 1.5 + r.nextDouble() * 0.4; // M
    }

    /**
     * A star's colour from its B-V: its temperature (Ballesteros' formula), then the colour of a black body at it,
     * softened (stars look mostly white to the eye; colour shows only in the bright ones).
     */
    static float[] colour(double bv) {
        double t = 4600 * (1 / (0.92 * bv + 1.7) + 1 / (0.92 * bv + 0.62));
        double r, g, b;
        // Tanner Helland's black-body fit (t in hundreds of kelvin)
        double h = t / 100;
        r = h <= 66 ? 255 : 329.698727446 * Math.pow(h - 60, -0.1332047592);
        g = h <= 66 ? 99.4708025861 * Math.log(h) - 161.1195681661 : 288.1221695283 * Math.pow(h - 60, -0.0755148492);
        b = h >= 66 ? 255 : h <= 19 ? 0 : 138.5177312231 * Math.log(h - 10) - 305.0447927307;
        double max = Math.max(r, Math.max(g, b));
        float[] c = {(float) (Math.clamp(r, 0, 255) / max), (float) (Math.clamp(g, 0, 255) / max), (float) (Math.clamp(b, 0, 255) / max)};
        for (int k = 0; k < 3; k++) c[k] = 0.45f + 0.55f * c[k];
        return c;
    }

    /** The galaxy's frame: the plane and centre of the Milky Way in equatorial coordinates (J2000). */
    public static final class Galaxy {
        /** The north galactic pole and the galactic centre (RA, Dec in degrees). */
        static final double POLE_RA = 192.85948, POLE_DEC = 27.12825, CENTRE_RA = 266.40499, CENTRE_DEC = -28.93617;

        private Galaxy() {
        }

        static double[] unit(double raDeg, double decDeg) {
            double ra = Math.toRadians(raDeg), dec = Math.toRadians(decDeg);
            return new double[]{Math.cos(dec) * Math.cos(ra), Math.cos(dec) * Math.sin(ra), Math.sin(dec)};
        }

        /** Sine of the galactic latitude of an equatorial direction. */
        static double latitudeOf(double[] v) {
            double[] p = unit(POLE_RA, POLE_DEC);
            return v[0] * p[0] + v[1] * p[1] + v[2] * p[2];
        }

        /**
         * Rows: towards the galactic centre, towards l = 90°, the north galactic pole (row-major 3×3, equatorial to
         * galactic), for the sky shader.
         */
        public static double[] equatorialToGalactic() {
            double[] pole = unit(POLE_RA, POLE_DEC), centre = unit(CENTRE_RA, CENTRE_DEC);
            // make the centre exactly perpendicular to the pole, then the third axis
            double d = centre[0] * pole[0] + centre[1] * pole[1] + centre[2] * pole[2];
            double[] x = Sky.normalise(new double[]{centre[0] - d * pole[0], centre[1] - d * pole[1], centre[2] - d * pole[2]});
            double[] y = {pole[1] * x[2] - pole[2] * x[1], pole[2] * x[0] - pole[0] * x[2], pole[0] * x[1] - pole[1] * x[0]};
            return new double[]{x[0], x[1], x[2], y[0], y[1], y[2], pole[0], pole[1], pole[2]};
        }
    }
}
