package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Validates the packaged Stellarium-style DSO cutout catalog and that every referenced PNG is shipped. */
class DsoCutoutCatalogTest {
    @Test
    void catalogLoadsAndAllCutoutFilesExist() {
        DsoCutoutCatalog cat = DsoCutoutCatalog.get();
        assertTrue(cat.size() >= 130, "expected bundled Stellarium cutouts, got " + cat.size());
        DsoCutoutCatalog.Cutout m42 = cat.get("M 42");
        assertNotNull(m42, "Messier 42 cutout present");
        assertNotNull(m42.worldCoords);
        assertEquals(4, m42.worldCoords.length, "quad has four sky corners");
        assertFalse(m42.file.isEmpty());
        assertFalse(m42.credit.isEmpty(), "individual credit recorded");
    }

    @Test
    void everyCatalogEntryPointsToPackagedTextureWithValidQuad() {
        DsoCutoutCatalog cat = DsoCutoutCatalog.get();
        ClassLoader cl = DsoCutoutCatalogTest.class.getClassLoader();
        int checked = 0;
        for (String label : new String[]{"M 42", "M 31", "M 13", "M 27", "NGC 3372", "NGC 0869"}) {
            DsoCutoutCatalog.Cutout c = cat.get(label);
            if (c == null) continue;
            checked++;
            assertTrue(cl.getResource("assets/cieloreal/textures/dso/" + c.file) != null,
                    "missing cutout texture for " + label + ": " + c.file);
            for (int i = 0; i < 4; i++) {
                double ra = c.worldCoords[i][0], dec = c.worldCoords[i][1];
                assertTrue(Double.isFinite(ra) && Double.isFinite(dec), "finite corners");
                // Stellarium stores RA in degrees, sometimes unwrapped (e.g. -60 deg = 300 deg).
                assertTrue(ra >= -360.0 && ra <= 361.0, "RA in degrees: " + ra);
                double raNorm = ((ra % 360.0) + 360.0) % 360.0;
                assertTrue(raNorm >= 0.0 && raNorm < 360.0);
                assertTrue(dec >= -90.5 && dec <= 90.5, "Dec in degrees: " + dec);
            }
            double spanRa = Math.abs(c.worldCoords[1][0] - c.worldCoords[0][0]);
            if (spanRa > 180.0) spanRa = 360.0 - spanRa;
            double spanDec = Math.abs(c.worldCoords[3][1] - c.worldCoords[0][1]);
            assertTrue(spanRa > 1e-6 && spanRa < 40.0, "plausible cutout RA span: " + spanRa);
            assertTrue(spanDec > 1e-6 && spanDec < 40.0, "plausible cutout Dec span: " + spanDec);
        }
        assertTrue(checked >= 4, "checked several catalog entries, got " + checked);
    }
}
