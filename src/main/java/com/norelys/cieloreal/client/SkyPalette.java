package com.norelys.cieloreal.client;

import com.norelys.cieloreal.astronomy.SkyPhotometry;

/**
 * Colours for the sky dome, horizon fog and clouds, derived from the current sky photometry state.
 * The horizon formula here mirrors the GLSL sky-dome shader so terrain fog blends seamlessly into the sky.
 */
public final class SkyPalette {
    private static final double[] H = {-24, -18, -14, -10, -6, -3, 0, 2, 12, 30};
    private static final double[][] ZEN = {
        {0.0008, 0.0014, 0.0042}, {0.0012, 0.0020, 0.0062}, {0.0028, 0.0048, 0.015}, {0.0075, 0.0135, 0.040},
        {0.020, 0.038, 0.115}, {0.045, 0.085, 0.240}, {0.085, 0.175, 0.420}, {0.110, 0.250, 0.580},
        {0.115, 0.285, 0.640}, {0.110, 0.280, 0.660}};
    private static final double[][] HOR = {
        {0.0025, 0.0038, 0.010}, {0.0038, 0.0056, 0.014}, {0.0090, 0.013, 0.030}, {0.032, 0.040, 0.080},
        {0.100, 0.110, 0.200}, {0.200, 0.190, 0.300}, {0.360, 0.300, 0.380}, {0.500, 0.550, 0.750},
        {0.500, 0.690, 0.920}, {0.500, 0.690, 0.920}};
    private static final double[][] GND = {
        {0.0015, 0.002, 0.005}, {0.002, 0.003, 0.007}, {0.005, 0.007, 0.015}, {0.015, 0.018, 0.036},
        {0.045, 0.050, 0.090}, {0.100, 0.100, 0.160}, {0.180, 0.140, 0.130}, {0.340, 0.400, 0.520},
        {0.310, 0.430, 0.580}, {0.310, 0.430, 0.580}};
    private static final double[] CH = {-24, -18, -12, -6, 0, 2, 12};
    private static final double[][] CLOUD = {
        {0.070, 0.085, 0.130}, {0.080, 0.100, 0.155}, {0.150, 0.165, 0.235}, {0.400, 0.300, 0.340},
        {1.000, 0.800, 0.660}, {1.000, 0.950, 0.920}, {1.000, 1.000, 1.000}};

    public final float[] zenith = new float[3], horizon = new float[3], ground = new float[3];
    public final float[] warmColor = {0.95f, 0.38f, 0.10f};
    public final float[] antiColor = {0.50f, 0.22f, 0.36f};
    public final float[] ocHor = new float[3], ocZen = new float[3], ocGround = new float[3];
    public final float[] sunDir = {0f, 0f, 1f};
    public final float[] moonDir = {0f, 0f, -1f};
    public final float[] cloudColor = new float[3];
    public float warmStrength, antiStrength, moonGlow, overcast, dayFactor;

    private SkyPalette() {}

    public static SkyPalette of(SkyPhotometry.State ph, double[] sunDirH, double[] moonDirH) {
        SkyPalette p = new SkyPalette();
        double h = ph.sunAltDeg;
        p.set3(p.zenith, interp3(H, ZEN, h));
        p.set3(p.horizon, interp3(H, HOR, h));
        p.set3(p.ground, interp3(H, GND, h));
        p.warmStrength = (float) (1.15 * Math.exp(-sq((h + 2.5) / 4.2)));
        p.antiStrength = (float) (0.55 * Math.exp(-sq((h + 5.5) / 3.0)));
        p.overcast = (float) ph.overcast;
        p.dayFactor = (float) ph.day;
        double ocMix = SkyPhotometry.smoothstep(-10.0, 8.0, h);
        p.set3(p.ocHor, mix3(new double[]{0.012, 0.014, 0.020}, new double[]{0.46, 0.49, 0.54}, ocMix));
        p.set3(p.ocZen, mix3(new double[]{0.018, 0.022, 0.032}, new double[]{0.33, 0.38, 0.45}, ocMix));
        p.set3(p.ocGround, mix3(new double[]{0.006, 0.007, 0.010}, new double[]{0.24, 0.26, 0.29}, ocMix));
        if (sunDirH != null) p.set3(p.sunDir, normalize3(sunDirH, new double[]{0, 0.3, 0.95}));
        if (moonDirH != null) {
            p.set3(p.moonDir, normalize3(moonDirH, new double[]{0, 1, 0.3}));
            double moonUp = SkyPhotometry.smoothstep(-3.0, 6.0, ph.moonAltDeg);
            p.moonGlow = (float) (0.55 * Math.pow(ph.moonIllum, 1.5) * moonUp * (1.0 - ph.overcast));
        }
        double[] cc = interp3(CH, CLOUD, h);
        double boost = 0.28 * Math.pow(ph.moonIllum, 1.3) * SkyPhotometry.smoothstep(-3.0, 10.0, ph.moonAltDeg) * (1.0 - ph.overcast);
        cc[0] += boost * 0.85; cc[1] += boost * 0.92; cc[2] += boost * 1.05;
        double[] occ = mix3(new double[]{0.035, 0.038, 0.046}, new double[]{0.58, 0.60, 0.64}, ocMix);
        for (int i = 0; i < 3; i++) p.cloudColor[i] = (float) SkyPhotometry.clamp(cc[i] + (occ[i] - cc[i]) * ph.overcast, 0.0, 1.0);
        return p;
    }

    /** Horizon colour at the given horizontal direction unit vector (East, North); mirrors the GLSL shader at alt=0. */
    public float[] horizonColorAt(double azE, double azN) {
        double nl = Math.hypot(azE, azN);
        if (nl < 1e-6) { azE = 0.0; azN = 1.0; nl = 1.0; }
        azE /= nl; azN /= nl;
        double sl = Math.hypot(sunDir[0], sunDir[1]);
        double azDot = 0.0, dotH = 0.0;
        if (sl > 1e-4) {
            azDot = azE * (sunDir[0] / sl) + azN * (sunDir[1] / sl);
            dotH = sl * Math.max(0.0, azDot);
        }
        double warm = warmStrength * (Math.pow(Math.max(azDot, 0.0), 3.0) + 0.55 * Math.pow(Math.max(dotH, 0.0), 14.0));
        double anti = Math.pow(Math.max(-azDot, 0.0), 2.0) * antiStrength;
        double r = horizon[0] + warmColor[0] * warm + antiColor[0] * anti;
        double g = horizon[1] + warmColor[1] * warm + antiColor[1] * anti;
        double b = horizon[2] + warmColor[2] * warm + antiColor[2] * anti;
        double ml = Math.hypot(moonDir[0], moonDir[1]);
        if (moonGlow > 0f && ml > 1e-4) {
            double mdot = Math.max(0.0, (azE * moonDir[0] + azN * moonDir[1]) / ml);
            double md = ml * mdot;
            double glow = moonGlow * (Math.pow(md, 40.0) * 0.55 + Math.pow(md, 6.0) * 0.08);
            r += 0.35 * glow; g += 0.42 * glow; b += 0.55 * glow;
        }
        double oc = overcast;
        r = r * (1.0 - oc) + ocHor[0] * oc;
        g = g * (1.0 - oc) + ocHor[1] * oc;
        b = b * (1.0 - oc) + ocHor[2] * oc;
        return new float[]{(float) r, (float) g, (float) b};
    }

    private void set3(float[] dst, double[] src) { dst[0] = (float) src[0]; dst[1] = (float) src[1]; dst[2] = (float) src[2]; }

    private static double sq(double v) { return v * v; }

    private static double[] normalize3(double[] v, double[] fallback) {
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len < 1e-9) return new double[]{fallback[0], fallback[1], fallback[2]};
        return new double[]{v[0] / len, v[1] / len, v[2] / len};
    }

    private static double[] mix3(double[] a, double[] b, double t) {
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    private static double[] interp3(double[] xs, double[][] ys, double x) {
        if (x <= xs[0]) return ys[0].clone();
        int n = xs.length;
        if (x >= xs[n - 1]) return ys[n - 1].clone();
        for (int i = 0; i < n - 1; i++) {
            if (x <= xs[i + 1]) {
                double t = (x - xs[i]) / (xs[i + 1] - xs[i]);
                return mix3(ys[i], ys[i + 1], t);
            }
        }
        return ys[n - 1].clone();
    }
}
