package com.norelys.cieloreal.astronomy;

/** Basic astronomical and mathematical helpers. Angles are in radians unless a name says otherwise. */
public final class Astro {
    public static final double PI = Math.PI;
    public static final double TWO_PI = Math.PI * 2.0;
    public static final double HALF_PI = Math.PI / 2.0;
    public static final double DEG2RAD = Math.PI / 180.0;
    public static final double RAD2DEG = 180.0 / Math.PI;
    public static final double ARCSEC2RAD = Math.PI / (180.0 * 3600.0);
    public static final double MAS2RAD = ARCSEC2RAD / 1000.0;
    public static final double J2000 = 2451545.0;
    public static final double AU_KM = 149597870.7;
    public static final double C_KM_S = 299792.458;
    public static final double EARTH_RADIUS_KM = 6378.137;
    public static final double LY_PER_PC = 3.261563777;

    private Astro() {}

    public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }
    public static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
    public static double norm360(double deg) { deg %= 360.0; return deg < 0 ? deg + 360.0 : deg; }
    public static double norm180(double deg) { deg = norm360(deg); return deg >= 180.0 ? deg - 360.0 : deg; }
    public static double norm2pi(double rad) { rad %= TWO_PI; return rad < 0 ? rad + TWO_PI : rad; }
    public static double wrapPi(double rad) { rad = norm2pi(rad); return rad > PI ? rad - TWO_PI : rad; }
    public static double smoothstep(double e0, double e1, double x) {
        double t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }
    public static double[] vec(double x, double y, double z) { return new double[]{x, y, z}; }
    public static double dot(double[] a, double[] b) { return a[0]*b[0] + a[1]*b[1] + a[2]*b[2]; }
    public static double[] cross(double[] a, double[] b) {
        return new double[]{a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]};
    }
    public static double[] add(double[] a, double[] b) { return new double[]{a[0]+b[0], a[1]+b[1], a[2]+b[2]}; }
    public static double[] sub(double[] a, double[] b) { return new double[]{a[0]-b[0], a[1]-b[1], a[2]-b[2]}; }
    public static double[] scale(double[] a, double s) { return new double[]{a[0]*s, a[1]*s, a[2]*s}; }
    public static double norm(double[] a) { return Math.sqrt(dot(a, a)); }
    public static double[] normalize(double[] a) {
        double n = norm(a);
        return n < 1e-30 ? new double[]{0,0,0} : new double[]{a[0]/n, a[1]/n, a[2]/n};
    }

    public static double[] raDecToVec(double raRad, double decRad) {
        double cd = Math.cos(decRad);
        return new double[]{cd * Math.cos(raRad), cd * Math.sin(raRad), Math.sin(decRad)};
    }
    public static double vecToRa(double x, double y) { return norm2pi(Math.atan2(y, x)); }
    public static double vecToDec(double z) { return Math.asin(clamp(z, -1.0, 1.0)); }

    /** J2000 ICRF approximate equatorial -> galactic direction cosines. l=0 points to the galactic centre. */
    private static final double[] GAL_X = normalize(new double[]{-0.0548755604, -0.8734370902, -0.4838350155});
    private static final double[] GAL_Z = new double[]{-0.8676661490, -0.1980763734, 0.4559837762};
    private static final double[] GAL_Y = cross(GAL_Z, GAL_X);

    /** Returns {l, b} in radians, l in [-PI, PI]. */
    public static double[] eqVecToGalactic(double[] v) {
        double gx = dot(v, GAL_X), gy = dot(v, GAL_Y), gz = dot(v, GAL_Z);
        return new double[]{Math.atan2(gy, gx), Math.asin(clamp(gz, -1.0, 1.0))};
    }

    /** Inverse of {@link #eqVecToGalactic}: galactic (l, b) direction to a J2000 equatorial unit vector. */
    public static double[] galacticToEqVec(double lRad, double bRad) {
        double cb = Math.cos(bRad);
        double gx = cb * Math.cos(lRad), gy = cb * Math.sin(lRad), gz = Math.sin(bRad);
        return new double[]{
            gx * GAL_X[0] + gy * GAL_Y[0] + gz * GAL_Z[0],
            gx * GAL_X[1] + gy * GAL_Y[1] + gz * GAL_Z[1],
            gx * GAL_X[2] + gy * GAL_Y[2] + gz * GAL_Z[2]};
    }

    /** Approximate sRGB colour of a star from its B-V colour index. */
    public static float[] starColorRgb(double bv) {
        bv = clamp(bv, -0.4, 2.0);
        double t = 4600.0 * (1.0 / (0.92 * bv + 1.7) + 1.0 / (0.92 * bv + 0.62));
        double r, g, b;
        double tt = clamp(t / 100.0, 10.0, 400.0);
        if (tt <= 66) {
            r = 255;
            g = 99.4708025861 * Math.log(tt) - 161.1195681661;
        } else {
            r = 329.698727446 * Math.pow(tt - 60, -0.1332047592);
            g = 288.1221695283 * Math.pow(tt - 60, -0.0755148492);
        }
        if (tt >= 66) b = 255;
        else if (tt <= 19) b = 0;
        else b = 138.5177312231 * Math.log(tt - 10) - 305.0447927307;
        r = clamp(r / 255.0, 0.0, 1.0); g = clamp(g / 255.0, 0.0, 1.0); b = clamp(b / 255.0, 0.0, 1.0);
        // slightly desaturate extreme blackbody colours; human vision sees stars as near-white
        double l = 0.2126*r + 0.7152*g + 0.0722*b;
        double s = 0.55;
        return new float[]{(float)(l + (r-l)*s), (float)(l + (g-l)*s), (float)(l + (b-l)*s)};
    }

    /** Linear flux ratio relative to magnitude zero. */
    public static double fluxFromMag(double mag) { return Math.pow(10.0, -0.4 * mag); }
}
