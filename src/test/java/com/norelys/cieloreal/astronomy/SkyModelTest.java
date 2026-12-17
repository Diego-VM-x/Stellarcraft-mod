package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SkyModelTest {
    private static final ObserverSite MADRID = ObserverSite.DEFAULT;

    @Test
    void solsticeNoonSunAltitudeAtMadrid() {
        // 2024-06-21 13:15 UTC ~ local solar noon in Madrid (UTC+2 in summer; equation of time about -2 min)
        double maxAlt = -90; SkySnapshot best = null;
        // scan around local solar noon (~12:16 UTC) to find culmination; should be 90 - lat + obliquity ~ 73.0 deg
        for (int m = -90; m <= 90; m += 2) {
            SkySnapshot s = SkyModel.compute(Instant.parse("2024-06-21T11:45:00Z").plusSeconds(m * 60L), MADRID);
            double alt = s.sun.altRad * Astro.RAD2DEG;
            if (alt > maxAlt) { maxAlt = alt; best = s; }
        }
        assertNotNull(best);
        assertEquals(73.02, maxAlt, 0.3, "culminacion solar: instante=" + best.instant + " dec=" + (best.sun.decRad * Astro.RAD2DEG)
                + " ra=" + (best.sun.raRad * Astro.RAD2DEG) + " lst=" + (best.lstRad * Astro.RAD2DEG) + " alt=" + maxAlt);
    }

    @Test
    void winterNoonSunAltitudeAtMadrid() {
        double maxAlt = -90;
        for (int m = -40; m <= 40; m += 4) {
            SkySnapshot s = SkyModel.compute(Instant.parse("2024-12-21T12:15:00Z").plusSeconds(m * 60L), MADRID);
            maxAlt = Math.max(maxAlt, s.sun.altRad * Astro.RAD2DEG);
        }
        assertEquals(26.6, maxAlt, 0.6);
    }

    @Test
    void allBodiesPresentWithSanePhysics() {
        SkySnapshot snap = SkyModel.compute(Instant.parse("2024-01-01T00:00:00Z"), MADRID);
        assertTrue(snap.bodies.size() >= 10, "cuerpos: " + snap.bodies.size()); // 10 cuerpos DE440s + satélites planetarios
        assertNotNull(snap.sun);
        assertNotNull(snap.moon);
        for (String id : new String[]{"sun", "moon", "mercury", "venus", "mars", "jupiter", "saturn", "uranus", "neptune", "pluto"}) {
            SolarBody b = snap.body(id);
            assertNotNull(b, id);
            assertTrue(Double.isFinite(b.raRad) && Double.isFinite(b.decRad) && Double.isFinite(b.magnitude), id);
            assertTrue(b.illumination >= 0.0 && b.illumination <= 1.0 + 1e-9, id + " illumination");
            assertTrue(b.phaseAngleDeg >= 0.0 && b.phaseAngleDeg <= 180.0 + 1e-9, id + " phase angle");
        }
        // Solar angular radius at 1 AU is 15.99' = 0.2665 deg; January is near perihelion so slightly larger
        assertEquals(0.271, snap.sun.angularRadiusDeg, 0.005);
        assertEquals(1.0, snap.sun.illumination, 1e-9);
        // Moon geocentric distance 360,000 .. 406,000 km
        assertTrue(snap.moon.distanceKm > 350_000 && snap.moon.distanceKm < 410_000, "distancia lunar " + snap.moon.distanceKm);
        assertTrue(snap.moon.angularRadiusDeg > 0.24 && snap.moon.angularRadiusDeg < 0.29);
        // Earth-Sun distance in early January is about 0.9833 AU (perihelion); the Sun's own 'heliocentric' radius is 0
        assertEquals(0.9833, snap.sun.distanceAu, 0.0015);
        assertEquals(0.0, snap.sun.heliocentricAu, 1e-12);
        assertEquals(0.723, snap.body("venus").heliocentricAu, 0.01);
        assertEquals(5.20, snap.body("jupiter").heliocentricAu, 0.25);
        // Bright planets have realistic magnitudes
        SolarBody venus = snap.body("venus"), jup = snap.body("jupiter"), sat = snap.body("saturn");
        assertTrue(venus.magnitude < -3.5 && venus.magnitude > -5.0, "Venus mag " + venus.magnitude);
        assertTrue(jup.magnitude < -1.5 && jup.magnitude > -3.2, "Júpiter mag " + jup.magnitude);
        assertTrue(sat.magnitude < 1.5 && sat.magnitude > -1.0, "Saturno mag " + sat.magnitude);
        assertTrue(Math.abs(sat.ringTiltDeg) < 30.0);
        // Horizontal coordinates are consistent with RA/Dec of date and sidereal time
        double[] aa = TimeUtil.altAz(venus.raRad, venus.decRad, MADRID.latRad(), snap.lstRad);
        assertEquals(aa[0], venus.altRad, 1e-12);
        assertEquals(aa[1], venus.azRad, 1e-12);
        assertEquals(TimeUtil.localSiderealTimeRad(snap.gmstRad, MADRID.lonRad()), snap.lstRad, 1e-12);
    }

    @Test
    void moonPhaseMatchesElongation() {
        // Full moon 2024-01-25 17:54 UTC: phase angle near 0-10 deg, illumination > 0.97
        SkySnapshot full = SkyModel.compute(Instant.parse("2024-01-25T17:54:00Z"), MADRID);
        assertTrue(full.moon.illumination > 0.97, "full moon illum " + full.moon.illumination);
        assertTrue(full.moon.phaseAngleDeg < 12.0);
        // New moon 2024-01-11 11:57 UTC: illumination < 0.03
        SkySnapshot newo = SkyModel.compute(Instant.parse("2024-01-11T11:57:00Z"), MADRID);
        assertTrue(newo.moon.illumination < 0.03, "new moon illum " + newo.moon.illumination);
        assertTrue(newo.moon.phaseAngleDeg > 168.0);
    }

    @Test
    void instantRoundTripAndClamp() {
        Instant t = Instant.parse("2025-03-20T09:01:30Z");
        assertEquals(t, TimeUtil.instantFromJdUtc(TimeUtil.julianDateUtc(t)));
        Instant clamped = SkyModel.clampInstant(Instant.parse("1700-01-01T00:00:00Z"));
        assertEquals(SkyModel.minInstant(), clamped);
        assertTrue(SkyModel.inEphemerisRange(Instant.parse("2024-01-01T00:00:00Z")));
    }

    @Test
    void observerGeocentricPositionIsAboutEarthRadius() {
        double[] p = SolarSystem.observerGeocentricEqDateKm(MADRID, 0.0);
        double r = Astro.norm(p);
        assertTrue(r > 6360 && r < 6375, "radio topocéntrico " + r);
        double[] pole = SolarSystem.observerGeocentricEqDateKm(new ObserverSite(90, 0, 0, "P", "", ""), 0.0);
        assertEquals(pole[2], 6356.75, 0.2);
        double[] eq = SolarSystem.observerGeocentricEqDateKm(new ObserverSite(0, 0, 0, "E", "", ""), 0.0);
        assertEquals(eq[0], 6378.14, 0.01);
    }
}
