package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Compares the pure-Java SPK reader against positions produced independently with Python jplephem for DE440s. */
class SpkFileTest {
    private static final Object[][] REF = {
        { 2451545, 399, new double[]{ -27566740.482806046, 132361381.15354352, 57418653.286251314 } },
        { 2451545, 301, new double[]{ -27858348.86743948, 132094664.32014929, 57342550.79915141 } },
        { 2451545, 5, new double[]{ 597499876.792548, 408990313.93175864, 160756281.9387201 } },
        { 2451545, 6, new double[]{ 957317417.4143425, 923319621.8969914, 340162800.3886153 } },
        { 2451545, 9, new double[]{ -1478399372.8144453, -4185975131.4077697, -860878050.544811 } },
        { 2451545, 10, new double[]{ -1067706.805380953, -396036.184795946, -138065.184286881 } },
        { 2460310.5008, 399, new double[]{ -26005044.52114979, 132621722.1696684, 57523890.393755145 } },
        { 2460310.5008, 301, new double[]{ -26373025.369218215, 132764443.2427902, 57613204.841307014 } },
        { 2460310.5008, 5, new double[]{ 521378137.0406601, 493060163.20611656, 198651083.5726113 } },
        { 2460310.5008, 6, new double[]{ 1344601699.3401258, -493006432.69612837, -261550599.14873606 } },
        { 2460310.5008, 9, new double[]{ 2573383044.9690957, -4061585550.1921124, -2042849416.8116515 } },
        { 2460310.5008, 10, new double[]{ -1191988.621841999, -411404.826774961, -144074.972494539 } },
        { 2470000.5, 399, new double[]{ 52605151.527594276, -131384088.98695882, -56945354.167946436 } },
        { 2470000.5, 301, new double[]{ 52894011.10807227, -131160679.30673724, -56843420.99396747 } },
        { 2470000.5, 5, new double[]{ -538375722.5368804, 530887025.58432955, 240637869.59465387 } },
        { 2470000.5, 6, new double[]{ 841744333.1010811, -1123020046.627749, -500227343.7076457 } },
        { 2470000.5, 9, new double[]{ 5643318462.451218, -1466000451.5243032, -2157800020.292442 } },
        { 2470000.5, 10, new double[]{ 260442.472551243, -380593.675159464, -165412.476324714 } },
    };

    @Test
    void matchesJplephemReference() throws Exception {
        SpkFile spk;
        try (InputStream in = getClass().getResourceAsStream("/assets/cieloreal/ephemeris/de440s.bsp")) {
            assertNotNull(in, "de440s.bsp debe estar en los recursos");
            spk = new SpkFile(in);
        }
        assertTrue(spk.hasSegment(399, 3), "Earth relative to Earth-Moon barycentre");
        assertTrue(spk.hasSegment(301, 3), "Moon relative to Earth-Moon barycentre");
        double worst = 0.0;
        for (Object[] r : REF) {
            double jd = ((Number) r[0]).doubleValue(); int target = ((Number) r[1]).intValue();
            double[] ref = (double[]) r[2];
            double[] got = spk.positionKm(target, 0, jd);
            for (int i = 0; i < 3; i++) {
                double err = Math.abs(got[i] - ref[i]);
                worst = Math.max(worst, err);
                assertEquals(ref[i], got[i], 0.01, "target " + target + " at JD " + jd + " axis " + i);
            }
        }
        assertTrue(worst < 0.01, "peor error " + worst + " km");
    }

    @Test
    void coverageMatchesDe440s() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/assets/cieloreal/ephemeris/de440s.bsp")) {
            SpkFile spk = new SpkFile(in);
            double startJd = Astro.J2000 + spk.coverageStartSec() / 86400.0;
            double endJd = Astro.J2000 + spk.coverageEndSec() / 86400.0;
            // DE440s: 1849-12-26 .. 2150-01-22
            // JD 2396752.5 = 1849-12-26 00:00 TT, JD 2506352.5 = 2150-01-22 00:00 TT (jplephem coverage)
            assertEquals(2396752.5, startJd, 1.0);
            assertEquals(2506352.5, endJd, 1.0);
            assertTrue(SolarSystem.available());
            assertTrue(SolarSystem.get().coverageStartJd < startJd + 5.0);
            assertTrue(SolarSystem.get().coverageEndJd > endJd - 5.0);
        }
    }
}
