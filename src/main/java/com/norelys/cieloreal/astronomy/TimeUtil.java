package com.norelys.cieloreal.astronomy;

import java.time.Instant;

/** Time scales, Earth rotation and equatorial/horizontal conversions. */
public final class TimeUtil {
    public static final double UNIX_EPOCH_JD = 2440587.5;
    public static final double TT_MINUS_UTC_SECONDS = 69.184; // TAI-UTC 37 s + 32.184 s, valid for the present era
    private TimeUtil() {}

    public static double julianDateUtc(Instant instant) {
        return UNIX_EPOCH_JD + instant.toEpochMilli() / 86_400_000.0;
    }
    public static Instant instantFromJdUtc(double jd) {
        return Instant.ofEpochMilli(Math.round((jd - UNIX_EPOCH_JD) * 86_400_000.0));
    }
    public static double julianDateTtUtc(double jdUtc) { return jdUtc + TT_MINUS_UTC_SECONDS / 86400.0; }
    public static double julianDateTdb(double jdUtc) {
        double t = jdUtc - Astro.J2000;
        double g = Math.toRadians(357.53 + 0.9856003 * t);
        double corr = 0.001657 * Math.sin(g) + 0.000014 * Math.sin(2.0 * g);
        return jdUtc + (TT_MINUS_UTC_SECONDS + corr) / 86400.0;
    }

    /** Greenwich mean sidereal time, IAU 1982 expression. */
    public static double gmstRad(double jdUtc) {
        double d = jdUtc - Astro.J2000;
        double T = d / 36525.0;
        double deg = 280.46061837 + 360.98564736629 * d + 0.000387933 * T * T - T * T * T / 38710000.0;
        return Astro.norm2pi(Math.toRadians(deg));
    }
    public static double localSiderealTimeRad(double gmstRad, double lonEastRad) { return Astro.norm2pi(gmstRad + lonEastRad); }

    /** IAU 1976 precession (mean equator and equinox of J2000 -> mean of date). */
    public static Mat3 precessionMatrixJ2000ToDate(double jdTt) {
        double T = (jdTt - Astro.J2000) / 36525.0;
        double zeta = (2306.2181*T + 0.30188*T*T + 0.017998*T*T*T) * Astro.ARCSEC2RAD;
        double z = (2306.2181*T + 1.09468*T*T + 0.018203*T*T*T) * Astro.ARCSEC2RAD;
        double theta = (2004.3109*T - 0.42665*T*T - 0.041833*T*T*T) * Astro.ARCSEC2RAD;
        double[] c0 = precessVector(new double[]{1,0,0}, zeta, z, theta);
        double[] c1 = precessVector(new double[]{0,1,0}, zeta, z, theta);
        double[] c2 = precessVector(new double[]{0,0,1}, zeta, z, theta);
        return Mat3.fromColumns(c0, c1, c2);
    }
    public static double[] precessVector(double[] v, double zeta, double z, double theta) {
        double ra = Math.atan2(v[1], v[0]), dec = Math.asin(Astro.clamp(v[2], -1.0, 1.0));
        double a = ra + zeta;
        double A = Math.cos(dec) * Math.sin(a);
        double B = Math.cos(theta) * Math.cos(dec) * Math.cos(a) - Math.sin(theta) * Math.sin(dec);
        double C = Math.sin(theta) * Math.cos(dec) * Math.cos(a) + Math.cos(theta) * Math.sin(dec);
        double ra2 = Math.atan2(A, B) + z;
        double dec2 = Math.asin(Astro.clamp(C, -1.0, 1.0));
        return Astro.raDecToVec(ra2, dec2);
    }

    /**
     * Rows are the local basis vectors East, North and Zenith, expressed in the true/mean equator of date.
     * h = H * e gives the horizontal components (East, North, Up) of an equatorial-of-date unit vector.
     */
    public static Mat3 horizontalBasis(double latRad, double lstRad) {
        double sphy = Math.sin(latRad), cphy = Math.cos(latRad);
        double sl = Math.sin(lstRad), cl = Math.cos(lstRad);
        double[] east = {-sl, cl, 0.0};
        double[] north = {-sphy * cl, -sphy * sl, cphy};
        double[] zenith = {cphy * cl, cphy * sl, sphy};
        return new Mat3(
                east[0], east[1], east[2],
                north[0], north[1], north[2],
                zenith[0], zenith[1], zenith[2]);
    }

    /** alt/az in radians; az is measured from North (0) toward East (+PI/2). */
    public static double[] altAz(double raRad, double decRad, double latRad, double lstRad) {
        double[] h = horizontalBasis(latRad, lstRad).apply(Astro.raDecToVec(raRad, decRad));
        double alt = Math.asin(Astro.clamp(h[2], -1.0, 1.0));
        double az = Astro.norm2pi(Math.atan2(h[0], h[1]));
        return new double[]{alt, az};
    }

    /** Inverse of altAz; returns {ra, dec}) in radians. */
    public static double[] equatorialFromAltAz(double altRad, double azRad, double latRad, double lstRad) {
        double ca = Math.cos(altRad), sa = Math.sin(altRad);
        double hE = ca * Math.sin(azRad), hN = ca * Math.cos(azRad), hU = sa;
        double sl = Math.sin(lstRad), cl = Math.cos(lstRad), sp = Math.sin(latRad), cp = Math.cos(latRad);
        double ex = -sl*hE - sp*cl*hN + cp*cl*hU;
        double ey =  cl*hE - sp*sl*hN + cp*sl*hU;
        double ez =  cp*hN + sp*hU;
        return new double[]{Astro.norm2pi(Math.atan2(ey, ex)), Math.asin(Astro.clamp(ez, -1.0, 1.0))};
    }

    /** Bennett refraction, returned in degrees (positive raises the object). */
    public static double refractionDeg(double altDeg) {
        if (altDeg < -2.0) return 0.0;
        double h = Math.max(altDeg, -1.0);
        double rArcMin = 1.02 / Math.tan(Math.toRadians(h + 10.3 / (h + 5.11)));
        return Math.max(0.0, rArcMin / 60.0);
    }

    /** Angular separation between two directions, radians. */
    public static double angularSeparation(double[] a, double[] b) {
        return Math.acos(Astro.clamp(Astro.dot(a, b), -1.0, 1.0));
    }
}
