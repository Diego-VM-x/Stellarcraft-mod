package com.norelys.cieloreal.client;

import com.norelys.cieloreal.astronomy.ObserverSite;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/** Pure-Java checks of the chart's search/picking helpers (no Minecraft client classes needed). */
class SearchTest {
    private static SkySnapshot snap() { return SkyModel.compute(Instant.parse("2024-01-01T22:00:00Z"), ObserverSite.DEFAULT); }

    @Test
    void searchFindsMessierWithAndWithoutSpace() {
        SkySnapshot s = snap();
        ChartSelection a = SkyPicker.search(s, "M31");
        assertNotNull(a);
        assertEquals(ChartSelection.Kind.DSO, a.kind);
        assertEquals("M 31 · Galaxia de Andrómeda (Andromeda Galaxy)", a.name);
        ChartSelection b = SkyPicker.search(s, "m 42");
        assertNotNull(b);
        assertTrue(b.name.startsWith("M 42"), b.name);
        assertNotNull(SkyPicker.search(s, "Andromeda"));
        assertNotNull(SkyPicker.search(s, "Andrómeda"));
    }

    @Test
    void searchFindsStarsAndPlanetsWithSpanishAccents() {
        SkySnapshot s = snap();
        ChartSelection sirio = SkyPicker.search(s, "Sirio");
        assertNotNull(sirio);
        assertEquals(ChartSelection.Kind.STAR, sirio.kind);
        assertEquals("Sirius", sirio.name);
        assertEquals("Sirius", SkyPicker.search(s, "sirius").name);

        ChartSelection jup = SkyPicker.search(s, "Júpiter");
        assertNotNull(jup);
        assertEquals(ChartSelection.Kind.BODY, jup.kind);
        assertEquals("Júpiter", jup.name);
        assertEquals("Júpiter", SkyPicker.search(s, "jupiter").name);
        assertEquals("Marte", SkyPicker.search(s, "marte").name);
        assertNull(SkyPicker.search(s, "xyzzy"));
        assertNull(SkyPicker.search(s, "a"));
    }

    @Test
    void horizontalPositionOfSelectionMatchesSnapshotBodies() {
        SkySnapshot s = snap();
        ChartSelection sel = ChartSelection.fromBody(s.body("moon"));
        assertEquals(s.moon.altRad, sel.altRad(s), 1e-12);
        assertEquals(s.moon.azRad, sel.azRad(s), 1e-12);
        ChartSelection sirius = SkyPicker.search(s, "Sirio");
        double alt = sirius.altRad(s);
        assertTrue(alt >= -Math.PI / 2 && alt <= Math.PI / 2);
        assertTrue(sirius.azRad(s) >= 0 && sirius.azRad(s) < Math.PI * 2);
        // horizontal vector is a unit vector
        double[] h = sirius.horizontal(s);
        assertEquals(1.0, Math.sqrt(h[0]*h[0] + h[1]*h[1] + h[2]*h[2]), 1e-9);
    }
}
