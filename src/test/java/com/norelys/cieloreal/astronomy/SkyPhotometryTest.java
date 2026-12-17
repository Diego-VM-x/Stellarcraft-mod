package com.norelys.cieloreal.astronomy;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Naked-eye visibility model: twilight progression, magnitude ordering, extinction, Moon and weather. */
class SkyPhotometryTest {
    private static double starVis(SkyPhotometry.State s, double mag) {
        return SkyPhotometry.starVisibility(mag, 1.0, s); // at the zenith
    }

    @Test void brightDayHidesAllStars() {
        SkyPhotometry.State s = SkyPhotometry.compute(20.0, -20.0, 0.0, 0.0);
        assertEquals(0.0, starVis(s, -1.46), 1e-9); // even Sirius is lost in daylight
        assertEquals(0.0, starVis(s, 0.0), 1e-9);
        assertTrue(s.clearLimit < -4.0, "daylight limiting magnitude should be very bright: " + s.clearLimit);
        assertEquals(1.0, s.day, 1e-9);
    }

    @Test void twilightRevealsStarsGraduallyByMagnitude() {
        // Sun at the horizon: Milky Way and normal stars gone.
        SkyPhotometry.State horizon = SkyPhotometry.compute(0.0, -20.0, 0.0, 0.0);
        assertTrue(horizon.clearLimit < -2.0 && horizon.clearLimit > -4.5, "limit at sunset: " + horizon.clearLimit);
        assertEquals(0.0, starVis(horizon, 1.0), 1e-9);
        assertEquals(0.0, starVis(horizon, 3.0), 1e-9);

        // End of civil twilight (Sun -6 deg): only the brightest stars, faint ones still hidden.
        SkyPhotometry.State civil = SkyPhotometry.compute(-6.0, -20.0, 0.0, 0.0);
        assertTrue(civil.clearLimit > 0.3 && civil.clearLimit < 2.0, "limit at -6 deg: " + civil.clearLimit);
        assertTrue(starVis(civil, 0.0) > 0.5, "mag 0 star should be visible at end of civil twilight");
        assertEquals(0.0, starVis(civil, 4.0), 1e-9, "mag 4 star should still be hidden at -6 deg");
        assertTrue(starVis(civil, 0.0) > starVis(civil, 1.0));

        // Nautical twilight (-12 deg): many more stars than civil, still not the faintest.
        SkyPhotometry.State nautical = SkyPhotometry.compute(-12.0, -20.0, 0.0, 0.0);
        assertTrue(nautical.clearLimit > 3.5 && nautical.clearLimit < 5.0, "limit at -12 deg: " + nautical.clearLimit);
        assertTrue(starVis(nautical, 3.0) > 0.3);
        assertEquals(0.0, starVis(nautical, 6.2), 1e-9);

        // Astronomical twilight (-18 deg) is nearly dark; astronomical night (-24 deg) shows mag 6.5.
        SkyPhotometry.State astro = SkyPhotometry.compute(-18.0, -20.0, 0.0, 0.0);
        assertTrue(astro.clearLimit > 5.8 && astro.clearLimit < 6.45, "limit at -18 deg: " + astro.clearLimit);
        SkyPhotometry.State night = SkyPhotometry.compute(-24.0, -20.0, 0.0, 0.0);
        assertEquals(SkyPhotometry.NAKED_EYE_LIMIT, night.clearLimit, 1e-9);
        assertTrue(starVis(night, 6.0) > 0.5);
        assertTrue(starVis(night, 6.4) > 0.0 && starVis(night, 6.4) < starVis(night, 5.0), "faint stars fade smoothly");
        assertTrue(starVis(night, 6.5) > 0.0 && starVis(night, 6.5) < starVis(night, 6.4), "the faintest naked-eye stars are dim points");
        assertEquals(0.0, starVis(night, 6.8), 1e-9, "stars beyond the smooth fade-out stay hidden");
    }

    @Test void limitingMagnitudeAndVisibilityAreMonotonicWithDarkness() {
        double prevLimit = -100.0;
        double prevVis = -1.0;
        for (double sunAlt = -6.0; sunAlt >= -24.0; sunAlt -= 0.5) {
            SkyPhotometry.State s = SkyPhotometry.compute(sunAlt, -20.0, 0.0, 0.0);
            assertTrue(s.clearLimit >= prevLimit - 1e-9, "limit must darken monotonically at sun alt " + sunAlt);
            double v = starVis(s, 2.0);
            assertTrue(v >= prevVis - 1e-9, "star visibility must not drop as the Sun sinks: " + sunAlt);
            prevLimit = s.clearLimit;
            prevVis = v;
        }
    }

    @Test void fainterStarsNeverOutshineBrighterOnes() {
        SkyPhotometry.State s = SkyPhotometry.compute(-15.0, -20.0, 0.0, 0.0);
        double prev = Double.MAX_VALUE;
        for (double mag = -1.5; mag <= 6.6; mag += 0.25) {
            double v = starVis(s, mag);
            assertTrue(v <= prev + 1e-12, "visibility must decrease with magnitude at mag " + mag);
            prev = v;
        }
    }

    @Test void atmosphereExtinguishesStarsNearTheHorizon() {
        SkyPhotometry.State s = SkyPhotometry.compute(-24.0, -20.0, 0.0, 0.0);
        double zenith = SkyPhotometry.starVisibility(2.0, 1.0, s);
        double alt30 = SkyPhotometry.starVisibility(2.0, Math.sin(Math.toRadians(30.0)), s);
        double alt8 = SkyPhotometry.starVisibility(2.0, Math.sin(Math.toRadians(8.0)), s);
        assertTrue(zenith > alt30 && alt30 > alt8, "lower altitude must mean more extinction");
        assertEquals(0.0, SkyPhotometry.starVisibility(2.0, Math.sin(Math.toRadians(-1.0)), s), 1e-9, "below the horizon");
        assertTrue(SkyPhotometry.airmass(90.0) == 1.0 && SkyPhotometry.airmass(30.0) > 1.9 && SkyPhotometry.airmass(30.0) < 2.1);
    }

    @Test void fullMoonAndRainWashOutFaintStars() {
        SkyPhotometry.State dark = SkyPhotometry.compute(-24.0, -20.0, 0.0, 0.0);
        SkyPhotometry.State moonlit = SkyPhotometry.compute(-24.0, 60.0, 1.0, 0.0);
        assertTrue(moonlit.clearLimit < dark.clearLimit - 1.0, "full Moon must raise sky brightness");
        assertTrue(starVis(moonlit, 6.0) < starVis(dark, 6.0));
        assertEquals(0.0, moonlit.deepSky, 1e-9, "Milky Way is washed out by a full Moon");
        assertTrue(dark.deepSky > 0.95);

        SkyPhotometry.State drizzle = SkyPhotometry.compute(-24.0, -20.0, 0.0, 0.35);
        SkyPhotometry.State storm = SkyPhotometry.compute(-24.0, -20.0, 0.0, 1.0);
        assertTrue(storm.limit < drizzle.limit && drizzle.limit < dark.limit);
        assertEquals(0.0, starVis(storm, 0.0), 1e-9, "full rain hides the stars");
        assertTrue(storm.deepSky < 0.01 && storm.meteors < 0.01);
    }

    @Test void pristineChartStateShowsFullNakedEyeSky() {
        SkyPhotometry.State s = SkyPhotometry.pristine();
        assertEquals(SkyPhotometry.NAKED_EYE_LIMIT, s.clearLimit, 1e-9);
        assertEquals(1.0, s.skyTransmission, 1e-9);
        assertTrue(starVis(s, 6.5) >= 0.0 && starVis(s, 3.524) > 0.9);
    }
}
