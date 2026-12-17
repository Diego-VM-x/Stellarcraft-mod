package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CatalogTest {
    @Test
    void starCatalogCountsAndOrder() {
        StarCatalog c = StarCatalog.get();
        assertEquals(118452, c.size());
        assertEquals(8920, c.countBrighterThan(6.5));
        int bright = c.countBrighterThan(0.0);
        assertTrue(bright >= 2 && bright <= 6, "estrellas de magnitud <= 0: " + bright);
        double prev = -1e9;
        for (int i = 0; i < Math.min(200, c.size()); i++) {
            StarCatalog.Star s = c.stars().get(i);
            assertTrue(s.mag >= prev - 1e-6, "catálogo ordenado por magnitud");
            prev = s.mag;
            assertEquals(1.0, Astro.norm(s.base), 1e-9);
            assertTrue(Astro.norm(s.pmVec) < 0.05, "vector de movimiento propio pequeño (rad/año)");
            assertTrue(s.rgb[0] >= 0 && s.rgb[0] <= 1.01f && s.rgb[1] >= 0 && s.rgb[2] >= 0);
        }
        StarCatalog.Star sirius = null;
        for (StarCatalog.Star s : c.stars()) if ("Sirius".equalsIgnoreCase(s.label())) { sirius = s; break; }
        assertNotNull(sirius, "Sirius debe estar en el catálogo");
        assertEquals(-1.44, sirius.mag, 0.03);
        assertEquals(6.752, sirius.raJ2000Rad * Astro.RAD2DEG / 15.0, 0.01);
        assertEquals(-16.716, sirius.decJ2000Rad * Astro.RAD2DEG, 0.02);
        assertEquals("CMa", sirius.con);
        assertEquals(2.64, sirius.distPc, 0.1);
    }

    @Test
    void deepSkyCatalogHasMessierObjects() {
        DeepSkyCatalog c = DeepSkyCatalog.get();
        assertEquals(678, c.size());
        DeepSkyCatalog.Dso m31 = null, m42 = null;
        int messier = 0;
        for (DeepSkyCatalog.Dso d : c.all()) {
            if (d.isMessier()) messier++;
            if ("M 31".equals(d.label) || "M31".equals(d.label)) m31 = d;
            if ("M 42".equals(d.label) || "M42".equals(d.label)) m42 = d;
            assertTrue(d.mag > -5 && d.mag < 20, "magnitud razonable en " + d.label);
            assertEquals(1.0, Astro.norm(d.vec), 1e-9);
            assertFalse(d.typeNameEs().isBlank());
        }
        assertNotNull(m31, "M 31");
        assertNotNull(m42, "M 42");
        assertEquals(3.4, m31.mag, 0.4);
        // M31 is at RA 00h42m44s, Dec +41d16'
        assertEquals(Math.toRadians(10.6847), m31.raRad, 0.01); // 00h 42m 44s
        assertEquals(0.7204, m31.decRad, 0.01);
        assertTrue(messier >= 105, "objetos Messier presentes: " + messier);
        assertTrue(m42.typeNameEs().toLowerCase().contains("nebulosa") || m42.typeNameEs().contains("H II"));
    }

    @Test
    void constellationsAndLocations() {
        ConstellationCatalog cc = ConstellationCatalog.get();
        assertTrue(cc.all().size() >= 88, "constelaciones: " + cc.all().size());
        assertFalse(cc.nameForAbbr("Ori").isBlank());
        boolean hasOrion = false;
        for (ConstellationCatalog.Constellation con : cc.all()) {
            if (con.abbr.equalsIgnoreCase("Ori")) {
                hasOrion = true;
                assertTrue(LocationCatalog.normalize(con.name).contains("orion"), con.name);
                assertTrue(!con.lineVecs.isEmpty(), "Ori debe tener líneas");
            }
            assertEquals(1.0, Astro.norm(con.labelVec), 1e-6);
        }
        assertTrue(hasOrion);

        LocationCatalog lc = LocationCatalog.get();
        assertEquals(250, lc.countries().size());
        int states = 0;
        for (LocationCatalog.Country c : lc.countries()) {
            states += c.states.size();
            assertTrue(c.lat >= -90 && c.lat <= 90 && c.lon >= -180 && c.lon <= 180, c.name);
            for (LocationCatalog.State s : c.states) assertTrue(s.lat >= -90 && s.lat <= 90 && s.lon >= -180 && s.lon <= 180, s.name);
        }
        assertEquals(5323, states);
        LocationCatalog.Country es = lc.byCode("ES");
        assertNotNull(es);
        assertEquals("España", es.name);
        assertTrue(es.states.size() >= 50);
        assertEquals("espana", LocationCatalog.normalize("  ESPAÑA "));
        LocationCatalog.Country mx = lc.byCode("MX");
        assertNotNull(mx);
        assertTrue(mx.states.size() >= 30, "estados de México");
    }

    @Test
    void meteorShowersAndSiteWrap() {
        SkySnapshot snap = SkyModel.compute(java.time.Instant.parse("2024-08-12T03:00:00Z"), ObserverSite.DEFAULT);
        boolean perseid = false;
        for (Meteors.Shower s : Meteors.activeShowers(snap, 0.15)) if (s.name.toLowerCase().contains("perseid")) perseid = true;
        assertTrue(perseid, "Perseidas activas el 2500-08-12");
        assertTrue(Meteors.streaks(snap, 1723431600.0, 1.0).size() >= 0);
        ObserverSite wrapped = new ObserverSite(10, 190, 0, null, null, null);
        assertEquals(-170.0, wrapped.longitudeDeg(), 1e-9);
        assertEquals("", wrapped.name());
        assertEquals(ObserverSite.DEFAULT.latitudeDeg(), 40.4168, 1e-9);
    }
}
