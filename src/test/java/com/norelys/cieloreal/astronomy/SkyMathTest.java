package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SkyMathTest {
    @Test
    void gmstAtJ2000() {
        // IAU 1982: GMST at 2000-01-01 12:00 UT is 18h 41m 50.54841s = 280.46061837 deg
        double gmst = TimeUtil.gmstRad(2451545.0);
        assertEquals(Math.toRadians(280.46061837), gmst, 1e-8);
    }

    @Test
    void julianDates() {
        Instant j2000 = Instant.parse("2000-01-01T12:00:00Z");
        assertEquals(2451545.0, TimeUtil.julianDateUtc(j2000), 1e-9);
        assertEquals(j2000, TimeUtil.instantFromJdUtc(2451545.0));
        double ttMinusUtc = TimeUtil.julianDateTdb(2451545.0) - 2451545.0;
        assertTrue(ttMinusUtc * 86400.0 > 69.0 && ttMinusUtc * 86400.0 < 69.3, "TDB-TT ~ 1.6 ms, TT-UTC 69.184 s");
    }

    @Test
    void precessionMatrixIsOrthonormalAndMovesVernalEquinox() {
        Mat3 p = TimeUtil.precessionMatrixJ2000ToDate(2451545.0 + 36525.0); // J2100
        double[] e = new double[]{1, 2, 3};
        double[] pe = p.apply(e);
        double[] back = p.transpose().apply(pe);
        for (int i = 0; i < 3; i++) assertEquals(e[i], back[i], 1e-12);
        assertEquals(1.0, Astro.norm(pe) / Astro.norm(e), 1e-12);
        // Precession in right ascension over a century: m = 4612.4" = 1.2812 deg (at RA=0, dec=0)
        double[] eq = p.apply(new double[]{1, 0, 0});
        double ra = Astro.vecToRa(eq[0], eq[1]);
        assertEquals(Math.toRadians(1.2812), ra, Math.toRadians(0.002));
    }

    @Test
    void horizontalCoordinatesAndInverse() {
        double lat = Math.toRadians(40.4168), lst = 1.234, ra = 2.1, dec = -0.3;
        double[] aa = TimeUtil.altAz(ra, dec, lat, lst);
        double[] rd = TimeUtil.equatorialFromAltAz(aa[0], aa[1], lat, lst);
        assertEquals(ra, rd[0], 1e-12);
        assertEquals(dec, rd[1], 1e-12);
        // An object at the zenith has dec = latitude and RA = LST
        double[] zen = TimeUtil.altAz(lst, lat, lat, lst);
        assertEquals(Astro.HALF_PI, zen[0], 1e-12);
        // Polaris-like star (dec ~ 90) stays within ~lat of the pole: alt ~ latitude, az ~ north
        double[] pol = TimeUtil.altAz(0.0, Astro.HALF_PI, lat, lst);
        assertEquals(lat, pol[0], 1e-9);
        // East of the meridian (hour angle H = LST - RA < 0) on the celestial equator: az between 0 and 180 deg
        double[] east = TimeUtil.altAz(lst + Math.toRadians(40.0), 0.0, 0.5, lst);
        assertTrue(east[1] > 0 && east[1] < Math.PI, "objeto al este tiene az entre 0 y 180");
        double[] west = TimeUtil.altAz(lst - Math.toRadians(40.0), 0.0, 0.5, lst);
        assertTrue(west[1] > Math.PI && west[1] < Astro.TWO_PI, "objeto al oeste tiene az entre 180 y 360");
    }

    @Test
    void refractionAtHorizonIsAboutHalfADegree() {
        double r = TimeUtil.refractionDeg(0.0);
        assertTrue(r > 0.45 && r < 0.60, "refracción en el horizonte: " + r);
        assertEquals(0.0, TimeUtil.refractionDeg(-5.0), 1e-12);
    }

    @Test
    void galacticCentreIsAtExpectedEquatorialPosition() {
        // Galactic centre (l=0,b=0) is near RA 17h45m, Dec -28.9 deg (Sgr A*)
        double[] v = Astro.galacticToEqVec(0.0, 0.0);
        double ra = Astro.vecToRa(v[0], v[1]) * Astro.RAD2DEG, dec = Astro.vecToDec(v[2]) * Astro.RAD2DEG;
        assertEquals(266.4, ra, 0.6);
        assertEquals(-28.94, dec, 0.4);
    }
}
